package tw.xingluo.stacklimit;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Location;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * StackLimit 1.0.3
 *
 * Key implementation detail:
 * Paper 1.20.5+ exposes ItemMeta#setMaxStackSize(Integer). The component is
 * copied with an ItemStack, allowing Minecraft/Paper's normal inventory code
 * to handle left/right clicks, shift-clicks, hotbar swaps, double-clicks and
 * drag operations without this plugin cancelling and recreating those actions.
 */
public final class StackLimitPlugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {

    private static final int[] SHOP_SLOTS = {11, 12, 13, 14, 15};
    private static final int[] PACKAGE_AMOUNTS = {1, 4, 8, 16, 32};
    private static final double[] PACKAGE_PRICES = {5000, 15000, 30000, 65000, 140000};

    private final Map<UUID, Integer> upgrades = new HashMap<>();
    private Economy economy;
    private File dataFile;
    private YamlConfiguration data;
    private File messagesFile;
    private YamlConfiguration messages;
    private int maxBonusStack;
    private int containerMaxStackSize;
    private BukkitTask refreshTask;
    private UpdateChecker updateChecker;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadConfig();
        loadMessages();
        maxBonusStack = Math.max(0, Math.min(32, getConfig().getInt("max-bonus-stack", 32)));
        containerMaxStackSize = 64;
        loadPlayerData();

        if (!setupEconomy()) {
            getLogger().severe(rawMessage("log.vault-missing"));
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        registerCommand("stackshop");
        registerCommand("stackadmin");
        Bukkit.getPluginManager().registerEvents(this, this);

        startRefreshTask();
        updateChecker = new UpdateChecker(this);
        updateChecker.start();

        // Also handles plugin-manager hot re-enable while players are online.
        for (Player player : Bukkit.getOnlinePlayers()) {
            scheduleRefresh(player, true);
        }

        getLogger().info(rawMessage("log.enabled", "max_bonus", maxBonusStack));
        getLogger().info(rawMessage("log.storage-mode"));
    }

    /** Start (or restart after /stackadmin reload) the low-frequency safety refresh task. */
    private void startRefreshTask() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }

        long interval = Math.max(20L, getConfig().getLong("refresh-interval-ticks", 100L));
        refreshTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                // Catch items introduced by /give or other plugins, not only purchase/pickup events.
                refreshPlayer(player, false);
            }
        }, 1L, interval);
    }

    @Override
    public void onDisable() {
        savePlayerData();
        if (updateChecker != null) {
            updateChecker.stop();
            updateChecker = null;
        }
        economy = null;
        // Bukkit automatically cancels this plugin's scheduled tasks and unregisters its listeners.
        getLogger().info(rawMessage("log.disabled"));
    }

    private void registerCommand(String name) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            getLogger().severe(rawMessage("log.command-missing", "command", name));
            return;
        }
        command.setExecutor(this);
        command.setTabCompleter(this);
    }

    private boolean setupEconomy() {
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) {
            return false;
        }
        RegisteredServiceProvider<Economy> registration =
                getServer().getServicesManager().getRegistration(Economy.class);
        if (registration == null) {
            return false;
        }
        economy = registration.getProvider();
        return economy != null;
    }

    private void loadPlayerData() {
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            getLogger().warning(rawMessage("log.data-folder-failed"));
        }
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        upgrades.clear();

        if (data.isConfigurationSection("players")) {
            for (String key : data.getConfigurationSection("players").getKeys(false)) {
                try {
                    UUID uuid = UUID.fromString(key);
                    // Preserve purchased progress (up to the hard-supported +32) even if
                    // max-bonus-stack is temporarily lowered in config.yml.
                    int value = Math.max(0, Math.min(32, data.getInt("players." + key, 0)));
                    if (value > 0) {
                        upgrades.put(uuid, value);
                    }
                } catch (IllegalArgumentException exception) {
                    getLogger().warning(rawMessage("log.invalid-uuid", "uuid", key));
                }
            }
        }
    }

    private void savePlayerData() {
        if (dataFile == null) {
            return;
        }
        if (data == null) {
            data = new YamlConfiguration();
        }
        data.set("players", null);
        for (Map.Entry<UUID, Integer> entry : upgrades.entrySet()) {
            data.set("players." + entry.getKey(), entry.getValue());
        }
        try {
            data.save(dataFile);
        } catch (IOException exception) {
            getLogger().severe(rawMessage("log.save-data-failed", "error", exception.getMessage()));
        }
    }

    private int getUpgrade(UUID uuid) {
        // Apply the currently configured cap without deleting the player's saved upgrade.
        return Math.max(0, Math.min(maxBonusStack, upgrades.getOrDefault(uuid, 0)));
    }

    private int getAllowedStack(Player player, ItemStack item) {
        if (isEmpty(item)) {
            return 0;
        }
        int vanilla = item.getType().getMaxStackSize();
        if (vanilla <= 1) {
            return 1;
        }

        int wanted = Math.min(99, vanilla + getUpgrade(player.getUniqueId()));
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasMaxStackSize()) {
            int stored = meta.getMaxStackSize();
            // A component in StackLimit 1.0.2's historical range belongs to the old
            // implementation; evaluate it against the receiving player's purchase.
            // An explicit vanilla-sized component is behaviorally identical to
            // having no component. Canonicalize it to this player's limit so it
            // cannot make an otherwise identical stack fail Minecraft's component
            // equality check.
            if (stored == vanilla || (stored > vanilla && stored <= Math.min(99, vanilla + 32))) {
                return wanted;
            }
            return stored;
        }
        return wanted;
    }

    /**
     * Apply the current player's limit. StackLimit 1.0.2 did not tag ownership of
     * its max_stack_size component, so values in its historical vanilla+1..+32
     * range are migrated to the current player's value (or removed for non-buyers).
     * Components outside that range are left untouched for other plugins.
     */
    private boolean applyPlayerStackLimit(Player player, ItemStack item) {
        if (isEmpty(item)) {
            return false;
        }

        int vanilla = item.getType().getMaxStackSize();
        if (vanilla <= 1) {
            return false;
        }
        int wanted = Math.min(99, vanilla + getUpgrade(player.getUniqueId()));
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }

        if (meta.hasMaxStackSize()) {
            int existing = meta.getMaxStackSize();
            int legacyUpperBound = Math.min(99, vanilla + 32);
            // A component equal to the vanilla limit is redundant: normalize it
            // just like an absent component. This avoids two otherwise identical
            // stacks differing only by an explicit "64" max_stack_size component.
            boolean vanillaEquivalent = existing == vanilla;
            boolean legacyStackLimit = existing > vanilla && existing <= legacyUpperBound;
            if (!vanillaEquivalent && !legacyStackLimit) {
                return false; // Preserve non-vanilla components owned by other plugins.
            }
            // Do not lower an over-sized stack's component before its overflow
            // has been safely placed elsewhere. normalizeStorageOverflow preflights it.
            if (item.getAmount() > wanted) {
                return false;
            }
            if (wanted <= vanilla) {
                meta.setMaxStackSize(null);
                return item.setItemMeta(meta);
            }
            if (existing == wanted) {
                return false;
            }
            meta.setMaxStackSize(wanted);
            return item.setItemMeta(meta);
        }

        if (wanted <= vanilla) {
            return false;
        }
        meta.setMaxStackSize(wanted);
        return item.setItemMeta(meta);
    }

    private void applyPlayerInventoryLimits(Player player) {
        PlayerInventory inventory = player.getInventory();
        preparePlayerInventory(player);
        ItemStack[] contents = inventory.getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (!isEmpty(item) && applyPlayerStackLimit(player, item)) {
                inventory.setItem(slot, item);
            }
        }
        ItemStack cursor = player.getItemOnCursor();
        if (!isEmpty(cursor) && applyPlayerStackLimit(player, cursor)) {
            player.setItemOnCursor(cursor);
        }
    }

    // ---------- Events: apply the component, but do not cancel normal inventory actions ----------

    /**
     * Real block storage inventories need a 99-slot stack ceiling before vanilla
     * processes a click. The stored ItemStack keeps its own max_stack_size component.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onStorageOpen(InventoryOpenEvent event) {
        prepareStorageInventory(event.getInventory());
        if (!normalizeStorageInventory(event.getInventory()) && event.getPlayer() instanceof Player player) {
            player.sendMessage(msg("general.no-space-to-split"));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryClickPrepare(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof ShopHolder) {
            return;
        }

        Inventory top = event.getView().getTopInventory();
        prepareStorageInventory(top);
        applyPlayerInventoryLimits(player);

        // A legacy overstack in a full container cannot be split without a free slot.
        // Block direct interaction with that slot until the player makes room elsewhere.
        if (event.getClickedInventory() == top) {
            ItemStack clicked = event.getCurrentItem();
            if (!isEmpty(clicked) && clicked.getAmount() > clicked.getType().getMaxStackSize()) {
                event.setCancelled(true);
                player.sendMessage(msg("general.no-space-to-split"));
            }
        }

        scheduleRefresh(player, false);
        scheduleContainerNormalization(top, player);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryDragPrepare(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof ShopHolder) {
            return;
        }

        Inventory top = event.getView().getTopInventory();
        prepareStorageInventory(top);
        applyPlayerInventoryLimits(player);
        // Never let a drag push a legacy overstack from a container into another inventory.
        if (!isEmpty(event.getOldCursor())
                && event.getOldCursor().getAmount() > event.getOldCursor().getType().getMaxStackSize()
                && event.getRawSlots().stream().anyMatch(slot -> slot < top.getSize())) {
            event.setCancelled(true);
            player.sendMessage(msg("general.no-space-to-split"));
        }

        scheduleRefresh(player, false);
        scheduleContainerNormalization(top, player);
    }

    /**
     * Paper does not guarantee that Inventory#setMaxStackSize is preserved between
     * opens/operations, so reapply it when hoppers move items as well.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onStorageMove(InventoryMoveItemEvent event) {
        prepareStorageInventory(event.getSource());
        prepareStorageInventory(event.getDestination());
        ItemStack moving = event.getItem();
        if (!isEmpty(moving) && moving.getAmount() > moving.getType().getMaxStackSize()) {
            // The transfer object may have been cloned before the source was normalized.
            // Cancel this attempt; the next hopper tick will pick up a vanilla-sized stack.
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onStoragePickup(InventoryPickupItemEvent event) {
        prepareStorageInventory(event.getInventory());
        Item entity = event.getItem();
        ItemStack stack = entity.getItemStack();
        if (isEmpty(stack)) {
            return;
        }
        int vanilla = stack.getType().getMaxStackSize();
        if (stack.getAmount() <= vanilla) {
            if (stripLegacyStackLimitComponent(stack)) {
                entity.setItemStack(stack);
            }
            return;
        }

        event.setCancelled(true);
        splitGroundItemEntity(entity, vanilla, vanilla, true);
    }

    /**
     * Split an oversized ground Item entity without losing items.
     * The primary stack keeps up to keepAmount items; dropped remainders are
     * stripped of legacy StackLimit components and chunked at remainderMax.
     * Returns true if the entity was split.
     */
    private boolean splitGroundItemEntity(Item entity, int keepAmount, int remainderMax, boolean stripPrimary) {
        if (entity == null || entity.isDead() || !entity.isValid()) {
            return false;
        }

        ItemStack original = entity.getItemStack();
        if (isEmpty(original) || keepAmount <= 0 || original.getAmount() <= keepAmount) {
            return false;
        }

        Location location = entity.getLocation();
        if (location.getWorld() == null) {
            return false;
        }

        int chunkSize = Math.max(1, remainderMax);
        int originalAmount = original.getAmount();
        int remaining = originalAmount - keepAmount;
        ItemStack remainderTemplate = original.clone();
        stripLegacyStackLimitComponent(remainderTemplate);

        ItemStack primary = original.clone();
        primary.setAmount(keepAmount);
        if (stripPrimary) {
            stripLegacyStackLimitComponent(primary);
        }

        // Spawn all remainder entities before changing the source entity. If any
        // spawn fails, remove the partial remainder set and leave the source intact.
        List<Item> spawned = new ArrayList<>();
        try {
            while (remaining > 0) {
                int amount = Math.min(chunkSize, remaining);
                ItemStack part = remainderTemplate.clone();
                part.setAmount(amount);
                Item extra = location.getWorld().dropItemNaturally(location, part);
                if (extra == null || !extra.isValid()) {
                    throw new IllegalStateException("Could not create a remainder item entity");
                }
                extra.setPickupDelay(10);
                spawned.add(extra);
                remaining -= amount;
            }

            entity.setItemStack(primary);
            return true;
        } catch (RuntimeException exception) {
            for (Item extra : spawned) {
                if (extra != null && extra.isValid()) {
                    extra.remove();
                }
            }
            // Restore the original stack if the source update failed after spawning.
            if (entity.isValid()) {
                entity.setItemStack(original);
            }
            getLogger().severe("Failed to split oversized ground item; source stack was preserved: "
                    + exception.getMessage());
            return false;
        }
    }

    /** Player inventory slots must be able to hold the expanded per-item limit. */
    private void preparePlayerInventory(Player player) {
        // Keep the player inventory ceiling high enough for up to 64+32 stacks.
        player.getInventory().setMaxStackSize(99);
    }

    /**
     * Expand only real storage containers. Custom chest GUIs are deliberately excluded.
     * This covers normal/double chests, barrels, shulker boxes, hoppers and ender chests.
     */
    private void prepareStorageInventory(Inventory inventory) {
        prepareStorageInventory(inventory, null);
    }

    private boolean isRealStorageInventory(Inventory inventory) {
        if (inventory == null) {
            return false;
        }
        InventoryType type = inventory.getType();
        boolean supportedType = type == InventoryType.CHEST
                || type == InventoryType.BARREL
                || type == InventoryType.SHULKER_BOX
                || type == InventoryType.HOPPER
                || type == InventoryType.ENDER_CHEST;
        if (!supportedType) {
            return false;
        }
        Object holder = inventory.getHolder();
        return holder instanceof Container || holder instanceof DoubleChest
                || type == InventoryType.ENDER_CHEST;
    }

    private void prepareStorageInventory(Inventory inventory, Player ignoredInteractingPlayer) {
        if (!isRealStorageInventory(inventory)) {
            return;
        }
        if (inventory.getMaxStackSize() != 64) {
            inventory.setMaxStackSize(64);
        }
        // Stored items never inherit a player's purchased limit. Normalize them to
        // vanilla item data and split old expanded stacks only after a full preflight.
        normalizeStorageInventory(inventory);
    }

    /**
     * Migration for StackLimit 1.0.2: that version wrote max_stack_size directly
     * onto ItemMeta. There is no ownership marker in those items, so the legacy
     * StackLimit range (vanilla+1 through vanilla+32, max 99) is the only safe
     * signature available. It is removed from real storage before sorting/moving.
     */
    /**
     * Canonicalize only max_stack_size values that StackLimit can safely identify
     * as vanilla-equivalent or written by the legacy StackLimit 1.0.2 range.
     * Other plugins' custom limits are deliberately preserved.
     */
    private boolean stripLegacyStackLimitComponent(ItemStack item) {
        if (isEmpty(item) || item.getType().getMaxStackSize() <= 1) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasMaxStackSize()) {
            return false;
        }

        int vanilla = item.getType().getMaxStackSize();
        int stored = meta.getMaxStackSize();
        int legacyUpperBound = Math.min(99, vanilla + 32);
        boolean vanillaEquivalent = stored == vanilla;
        boolean legacyStackLimit = stored > vanilla && stored <= legacyUpperBound;
        if (!vanillaEquivalent && !legacyStackLimit) {
            return false;
        }

        // Removing an explicit vanilla value makes it component-identical to an
        // otherwise identical stack that never had max_stack_size set.
        meta.setMaxStackSize(null);
        return item.setItemMeta(meta);
    }

    private ItemStack[] cloneItems(ItemStack[] source) {
        ItemStack[] copy = new ItemStack[source.length];
        for (int slot = 0; slot < source.length; slot++) {
            copy[slot] = isEmpty(source[slot]) ? null : source[slot].clone();
        }
        return copy;
    }

    private boolean insertOverflow(ItemStack[] contents, int excludedSlot,
                                   ItemStack template, int amount, int maxStack) {
        int remaining = amount;
        for (int slot = 0; slot < contents.length && remaining > 0; slot++) {
            if (slot == excludedSlot) {
                continue;
            }
            ItemStack target = contents[slot];
            if (isEmpty(target) || !target.isSimilar(template) || target.getAmount() >= maxStack) {
                continue;
            }
            int moved = Math.min(maxStack - target.getAmount(), remaining);
            target.setAmount(target.getAmount() + moved);
            remaining -= moved;
        }
        for (int slot = 0; slot < contents.length && remaining > 0; slot++) {
            if (slot == excludedSlot || !isEmpty(contents[slot])) {
                continue;
            }
            int moved = Math.min(maxStack, remaining);
            ItemStack part = template.clone();
            part.setAmount(moved);
            contents[slot] = part;
            remaining -= moved;
        }
        return remaining == 0;
    }

    private boolean normalizeStorageInventory(Inventory inventory) {
        if (!isRealStorageInventory(inventory)) {
            return true;
        }
        if (inventory.getMaxStackSize() != 64) {
            inventory.setMaxStackSize(64);
        }
        ItemStack[] planned = cloneItems(inventory.getContents());
        ItemStack[] safeStripped = cloneItems(inventory.getContents());
        boolean changed = false;
        boolean strippedAnySafe = false;
        for (int slot = 0; slot < planned.length; slot++) {
            ItemStack stack = planned[slot];
            if (isEmpty(stack)) {
                continue;
            }
            int vanilla = stack.getType().getMaxStackSize();
            if (stack.getAmount() <= vanilla && stripLegacyStackLimitComponent(safeStripped[slot])) {
                strippedAnySafe = true;
            }
            if (stripLegacyStackLimitComponent(stack)) {
                changed = true;
            }
        }
        for (int slot = 0; slot < planned.length; slot++) {
            ItemStack stack = planned[slot];
            if (isEmpty(stack)) {
                continue;
            }
            int vanilla = stack.getType().getMaxStackSize();
            if (stack.getAmount() <= vanilla) {
                continue;
            }
            int overflow = stack.getAmount() - vanilla;
            ItemStack template = stack.clone();
            stack.setAmount(vanilla);
            if (!insertOverflow(planned, slot, template, overflow, vanilla)) {
                // Keep oversized stacks untouched so nothing is lost, but still strip
                // legacy components from non-oversized slots so sorters cannot merge them.
                if (strippedAnySafe) {
                    inventory.setContents(safeStripped);
                }
                return false;
            }
            changed = true;
        }
        if (changed) {
            inventory.setContents(planned);
        }
        return true;
    }

    private void scheduleContainerNormalization(Inventory inventory, Player player) {
        if (!isRealStorageInventory(inventory)) {
            return;
        }
        Bukkit.getScheduler().runTask(this, () -> {
            if (!isEnabled()) {
                return;
            }
            if (!normalizeStorageInventory(inventory) && player != null && player.isOnline()) {
                player.sendMessage(msg("general.no-space-to-split"));
            }
        });
    }

    private void notifyNoSplitSpace(Player player) {
        if (player != null && player.isOnline()) {
            player.sendMessage(msg("general.no-space-to-split"));
        }
    }

    private boolean isJmcAutoPickupEnabled() {
        org.bukkit.plugin.Plugin autoPickup = Bukkit.getPluginManager().getPlugin("AutoPickup");
        return autoPickup != null && autoPickup.isEnabled();
    }

    /**
     * JadedMC AutoPickup 1.3 does not use EntityPickupItemEvent for its main paths.
     * It inserts ItemStacks directly with Inventory#addItem from BlockBreakEvent,
     * EntityDeathEvent and PlayerFishEvent. Prepare both sides before those calls.
     * plugin.yml uses loadbefore: AutoPickup so same-priority handlers/tasks run first.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onAutoPickupBlockBreak(BlockBreakEvent event) {
        if (!isJmcAutoPickupEnabled()
                || event.getPlayer().getGameMode() == org.bukkit.GameMode.CREATIVE) {
            return;
        }
        Player player = event.getPlayer();
        Location location = event.getBlock().getLocation();
        // AutoPickup schedules its own collection one tick later. This task is queued
        // first because StackLimit is declared loadbefore: AutoPickup.
        Bukkit.getScheduler().runTaskLater(this, () -> prepareAutoPickupEntities(player, location), 1L);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onAutoPickupMobDrops(EntityDeathEvent event) {
        if (!isJmcAutoPickupEnabled()) {
            return;
        }
        Player killer = event.getEntity().getKiller();
        if (killer == null || event.getEntity() instanceof Player) {
            return;
        }
        prepareAutoPickupInventory(killer, event.getDrops());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onAutoPickupFishing(PlayerFishEvent event) {
        if (!isJmcAutoPickupEnabled() || !(event.getCaught() instanceof Item caught)) {
            return;
        }
        Player player = event.getPlayer();
        Location location = caught.getLocation().clone();
        // AutoPickup also collects nearby item entities one tick after this event.
        Bukkit.getScheduler().runTaskLater(this, () -> prepareAutoPickupEntities(player, location), 1L);
    }

    private void prepareAutoPickupInventory(Player player, Collection<ItemStack> incoming) {
        if (player == null || !player.isOnline()) {
            return;
        }
        applyPlayerInventoryLimits(player);
        if (incoming != null) {
            for (ItemStack stack : incoming) {
                if (!isEmpty(stack)) {
                    stripLegacyStackLimitComponent(stack);
                    applyPlayerStackLimit(player, stack);
                }
            }
        }
        // AutoPickup 1.3 checks firstEmpty() before calling addItem(). Compacting
        // identical stacks first can free slots and lets addItem compare matching components.
        if (compactStorage(player)) {
            player.updateInventory();
        }
    }

    private void prepareAutoPickupEntities(Player player, Location center) {
        if (player == null || !player.isOnline() || center == null || center.getWorld() == null) {
            return;
        }
        prepareAutoPickupInventory(player, List.of());
        for (Entity entity : center.getWorld().getNearbyEntities(center, 1.0, 1.0, 1.0)) {
            if (entity instanceof Item dropped) {
                ItemStack stack = dropped.getItemStack();
                if (!isEmpty(stack)) {
                    stripLegacyStackLimitComponent(stack);
                    applyPlayerStackLimit(player, stack);
                    dropped.setItemStack(stack);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPickupPrepare(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        applyPlayerInventoryLimits(player);
        Item itemEntity = event.getItem();
        ItemStack groundStack = itemEntity.getItemStack();
        if (!isEmpty(groundStack)) {
            int vanilla = groundStack.getType().getMaxStackSize();
            int allowed = getAllowedStack(player, groundStack);
            if (allowed > 0 && groundStack.getAmount() > allowed) {
                // Split on the ground before pickup so a free or lower-tier player
                // never receives a single oversized slot, even if their inventory is full.
                event.setCancelled(true);
                int remainderMax = Math.max(1, vanilla);
                if (splitGroundItemEntity(itemEntity, allowed, remainderMax, true)) {
                    ItemStack updated = itemEntity.getItemStack();
                    if (!isEmpty(updated) && applyPlayerStackLimit(player, updated)) {
                        itemEntity.setItemStack(updated);
                    }
                }
                scheduleRefresh(player, true);
                return;
            }
            // Migrate old dropped stacks first, then apply only this receiver's upgrade.
            stripLegacyStackLimitComponent(groundStack);
            applyPlayerStackLimit(player, groundStack);
            itemEntity.setItemStack(groundStack);
        }
        scheduleRefresh(player, true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDropPrepare(PlayerDropItemEvent event) {
        ItemStack dropped = event.getItemDrop().getItemStack();
        if (!isEmpty(dropped)) {
            // Strip the component only when the amount already fits the vanilla stack;
            // preserve oversized ground stacks until pickup can safely normalize them.
            if (dropped.getAmount() <= dropped.getType().getMaxStackSize()) {
                stripLegacyStackLimitComponent(dropped);
                event.getItemDrop().setItemStack(dropped);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommandCompatibility(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        scheduleRefresh(player, false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClickCompatibilityFinish(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player
                && !(event.getView().getTopInventory().getHolder() instanceof ShopHolder)) {
            scheduleContainerNormalization(event.getView().getTopInventory(), player);
            scheduleRefresh(player, false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryDragCompatibilityFinish(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player
                && !(event.getView().getTopInventory().getHolder() instanceof ShopHolder)) {
            scheduleContainerNormalization(event.getView().getTopInventory(), player);
            scheduleRefresh(player, false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryCloseNormalize(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            scheduleContainerNormalization(event.getInventory(), player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        scheduleRefresh(event.getPlayer(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        scheduleRefresh(event.getPlayer(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        // Purchased upgrade data is persistent; item limits are refreshed on next join.
        savePlayerData();
    }

    private void scheduleRefresh(Player player, boolean compact) {
        Bukkit.getScheduler().runTask(this, () -> {
            if (player.isOnline() && isEnabled()) {
                refreshPlayer(player, compact);
            }
        });
    }

    /**
     * Refresh player-owned items and split stacks that exceed this player's current limit.
     * Container normalization is handled by inventory open/click/drag and hopper events, not here.
     * Compaction is only requested after pickup/join/purchase/admin changes.
     */
    private void refreshPlayer(Player player, boolean compact) {
        if (!player.isOnline()) {
            return;
        }
        boolean changed = false;
        preparePlayerInventory(player);
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getContents();
        // First normalize metadata on every player-inventory slot so isSimilar() compares
        // the same stack-size component for otherwise identical items.
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (!isEmpty(item) && applyPlayerStackLimit(player, item)) {
                inventory.setItem(slot, item);
                changed = true;
            }
        }

        changed |= normalizeStorageOverflow(player);
        if (compact) {
            changed |= compactStorage(player);
        }
        changed |= normalizeCursor(player);

        if (changed) {
            player.updateInventory();
        }
    }

    private boolean normalizeStorageOverflow(Player player) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] planned = cloneItems(inventory.getStorageContents());
        boolean changed = false;
        for (int slot = 0; slot < planned.length; slot++) {
            ItemStack stack = planned[slot];
            if (isEmpty(stack)) {
                continue;
            }
            int allowed = getAllowedStack(player, stack);
            if (stack.getAmount() <= allowed) {
                if (applyPlayerStackLimit(player, stack)) {
                    changed = true;
                }
                continue;
            }
            int overflow = stack.getAmount() - allowed;
            stack.setAmount(allowed);
            applyPlayerStackLimit(player, stack);
            ItemStack template = stack.clone();
            if (!insertOverflow(planned, slot, template, overflow, allowed)) {
                return false; // Do not reduce the source stack unless every item has a destination.
            }
            changed = true;
        }

        ItemStack offhand = inventory.getItemInOffHand();
        ItemStack plannedOffhand = null;
        boolean offhandChanged = false;
        if (!isEmpty(offhand)) {
            plannedOffhand = offhand.clone();
            int allowed = getAllowedStack(player, plannedOffhand);
            if (plannedOffhand.getAmount() <= allowed) {
                if (applyPlayerStackLimit(player, plannedOffhand)) {
                    offhandChanged = true;
                }
            } else {
                int overflow = plannedOffhand.getAmount() - allowed;
                plannedOffhand.setAmount(allowed);
                applyPlayerStackLimit(player, plannedOffhand);
                ItemStack template = plannedOffhand.clone();
                if (!insertOverflow(planned, -1, template, overflow, allowed)) {
                    return false; // Keep storage and offhand unchanged unless every item fits.
                }
                offhandChanged = true;
                changed = true;
            }
        }

        if (changed) {
            inventory.setStorageContents(planned);
        }
        if (offhandChanged) {
            inventory.setItemInOffHand(plannedOffhand);
        }
        return changed || offhandChanged;
    }

    private boolean compactStorage(Player player) {
        PlayerInventory inventory = player.getInventory();
        boolean changed = false;
        for (int i = 0; i < 36; i++) {
            ItemStack first = inventory.getItem(i);
            if (isEmpty(first)) {
                continue;
            }
            int max = getAllowedStack(player, first);
            for (int j = i + 1; j < 36 && first.getAmount() < max; j++) {
                ItemStack second = inventory.getItem(j);
                if (isEmpty(second) || !first.isSimilar(second)) {
                    continue;
                }
                int move = Math.min(max - first.getAmount(), second.getAmount());
                if (move <= 0) {
                    continue;
                }
                first.setAmount(first.getAmount() + move);
                second.setAmount(second.getAmount() - move);
                inventory.setItem(i, first);
                inventory.setItem(j, isEmpty(second) ? null : second);
                changed = true;
            }
        }
        return changed;
    }

    private boolean normalizeCursor(Player player) {
        ItemStack cursor = player.getItemOnCursor();
        if (isEmpty(cursor)) {
            return false;
        }
        boolean changed = applyPlayerStackLimit(player, cursor);
        int allowed = getAllowedStack(player, cursor);
        if (cursor.getAmount() <= allowed) {
            if (changed) {
                player.setItemOnCursor(cursor);
            }
            return changed;
        }

        int overflow = cursor.getAmount() - allowed;
        PlayerInventory inventory = player.getInventory();
        ItemStack[] planned = cloneItems(inventory.getStorageContents());
        ItemStack normalizedCursor = cursor.clone();
        normalizedCursor.setAmount(allowed);
        applyPlayerStackLimit(player, normalizedCursor);
        if (!insertOverflow(planned, -1, normalizedCursor, overflow, allowed)) {
            player.setItemOnCursor(cursor);
            return false; // Keep the entire cursor stack unchanged; never discard its overflow.
        }
        inventory.setStorageContents(planned);
        player.setItemOnCursor(normalizedCursor);
        return true;
    }

    private int getPackageAmount(int index) {
        int fallback = PACKAGE_AMOUNTS[index];
        int configured = getConfig().getInt("packages." + (index + 1) + ".amount", fallback);
        // Keep the package's configured face value visible. The purchase handler
        // separately rejects a purchase that would exceed max-bonus-stack.
        return Math.max(1, Math.min(32, configured));
    }

    private double getPackagePrice(int index) {
        double fallback = PACKAGE_PRICES[index];
        double configured = getConfig().getDouble("packages." + (index + 1) + ".price", fallback);
        return Math.max(0.0D, configured);
    }

    private String getPackageOldPrice(int index) {
        return getConfig().getString("packages." + (index + 1) + ".old-price", "");
    }

    // ---------- GUI shop ----------

    private static final class ShopHolder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private void openShop(Player player) {
        ShopHolder holder = new ShopHolder();
        Inventory inventory = Bukkit.createInventory(holder, 27, msg("shop.title"));
        holder.inventory = inventory;
        int current = getUpgrade(player.getUniqueId());
        for (int i = 0; i < PACKAGE_AMOUNTS.length; i++) {
            inventory.setItem(SHOP_SLOTS[i], createPackageItem(i, current));
        }
        player.openInventory(inventory);
    }

    private ItemStack createPackageItem(int index, int current) {
        int amount = getPackageAmount(index);
        double price = getPackagePrice(index);
        ItemStack item = new ItemStack(Material.ANVIL);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(msg("shop.item-name", "amount", amount));
            List<String> lore = new ArrayList<>();
            lore.add(msg("shop.lore-current", "current", current, "max", maxBonusStack));
            String oldPrice = getPackageOldPrice(index);
            if (oldPrice != null && !oldPrice.isBlank()) {
                lore.add(msg("shop.lore-old-price", "old_price", oldPrice, "price", economy.format(price)));
            } else {
                lore.add(msg("shop.lore-price", "price", economy.format(price)));
            }
            lore.add(msg("shop.lore-spacer"));
            lore.add(msg("shop.lore-click", "amount", amount));
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onShopClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!(event.getView().getTopInventory().getHolder() instanceof ShopHolder)) {
            return;
        }
        event.setCancelled(true);
        if (event.getClickedInventory() == event.getView().getTopInventory()) {
            handleShopClick(player, event.getRawSlot());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onShopDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ShopHolder) {
            event.setCancelled(true);
        }
    }

    private void handleShopClick(Player player, int rawSlot) {
        int packageIndex = -1;
        for (int i = 0; i < SHOP_SLOTS.length; i++) {
            if (SHOP_SLOTS[i] == rawSlot) {
                packageIndex = i;
                break;
            }
        }
        if (packageIndex < 0) return;

        int add = getPackageAmount(packageIndex);
        double price = getPackagePrice(packageIndex);
        int current = getUpgrade(player.getUniqueId());

        if (current + add > maxBonusStack) {
            player.sendMessage(msg("shop.error-over-cap", "max", maxBonusStack));
            return;
        }
        if (!economy.has(player, price)) {
            player.sendMessage(msg("shop.error-insufficient-funds"));
            return;
        }

        EconomyResponse response = economy.withdrawPlayer(player, price);
        if (!response.transactionSuccess()) {
            player.sendMessage(msg("shop.error-withdraw", "error", response.errorMessage));
            return;
        }

        int next = current + add;
        upgrades.put(player.getUniqueId(), next);
        savePlayerData();
        scheduleRefresh(player, true);
        player.sendMessage(msg("shop.purchase-success", "next", next));
        Bukkit.getScheduler().runTask(this, () -> {
            if (player.isOnline() && isEnabled()) openShop(player);
        });
    }

    // ---------- Admin commands ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("stackshop")) {
            if (!sender.hasPermission("stackshop.use")) {
                sender.sendMessage(msg("general.no-permission"));
                return true;
            }
            if (!(sender instanceof Player player)) {
                sender.sendMessage(msg("general.player-only"));
                return true;
            }
            openShop(player);
            return true;
        }

        if (!sender.hasPermission("stacklimit.admin")) {
            sender.sendMessage(msg("general.no-permission"));
            return true;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadPluginSettings(sender);
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("update")) {
            if (updateChecker != null) {
                sender.sendMessage(msg("update.check-started"));
                updateChecker.checkNow();
            }
            return true;
        }

        if (args.length < 2) {
            sendAdminHelp(sender);
            return true;
        }

        String action = args[0].toLowerCase(Locale.ROOT);
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
        UUID uuid = target.getUniqueId();

        switch (action) {
            case "view" -> sender.sendMessage(msg("admin.view", "player", safeName(target), "value", getUpgrade(uuid)));
            case "set" -> {
                if (args.length < 3) {
                    sender.sendMessage(msg("admin.usage-set"));
                    return true;
                }
                int value;
                try {
                    value = Integer.parseInt(args[2]);
                } catch (NumberFormatException exception) {
                    sender.sendMessage(msg("admin.invalid-number"));
                    return true;
                }
                if (value < 0 || value > maxBonusStack) {
                    sender.sendMessage(msg("admin.value-out-of-range", "max", maxBonusStack));
                    return true;
                }
                if (value == 0) upgrades.remove(uuid); else upgrades.put(uuid, value);
                savePlayerData();
                Player online = Bukkit.getPlayer(uuid);
                if (online != null) scheduleRefresh(online, true);
                sender.sendMessage(msg("admin.set-success", "player", safeName(target), "value", value));
            }
            case "reset" -> {
                upgrades.remove(uuid);
                savePlayerData();
                Player online = Bukkit.getPlayer(uuid);
                if (online != null) scheduleRefresh(online, true);
                sender.sendMessage(msg("admin.reset-success", "player", safeName(target)));
            }
            default -> sendAdminHelp(sender);
        }
        return true;
    }

    /** Reload configuration only; never discard or reload the in-memory purchase data. */
    private void reloadPluginSettings(CommandSender sender) {
        reloadConfig();
        loadMessages();

        maxBonusStack = Math.max(0, Math.min(32, getConfig().getInt("max-bonus-stack", 32)));
        containerMaxStackSize = 64;

        // Apply the new refresh interval without registering duplicate repeating tasks.
        startRefreshTask();
        if (updateChecker != null) {
            updateChecker.restart();
        }

        int onlineCount = 0;
        for (Player player : Bukkit.getOnlinePlayers()) {
            onlineCount++;
            scheduleRefresh(player, true);

            // If the player currently has the StackLimit shop open, rebuild it with new prices/lore.
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof ShopHolder) {
                Bukkit.getScheduler().runTask(this, () -> {
                    if (player.isOnline() && isEnabled()) {
                        openShop(player);
                    }
                });
            }
        }

        getLogger().info(rawMessage("log.configuration-reloaded", "max_bonus", maxBonusStack,
                "container_max", containerMaxStackSize, "online", onlineCount));
        sender.sendMessage(msg("reload.success"));
        sender.sendMessage(msg("reload.details", "max_bonus", maxBonusStack,
                "container_max", containerMaxStackSize, "online", onlineCount));
        sender.sendMessage(msg("reload.data-preserved"));
    }

    /** Load the separately customizable messages.yml file. */
    private void loadMessages() {
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            getLogger().warning(rawMessage("log.messages-folder-failed"));
        }
        messagesFile = new File(getDataFolder(), "messages.yml");
        if (!messagesFile.exists()) {
            saveResource("messages.yml", false);
        }
        messages = YamlConfiguration.loadConfiguration(messagesFile);
    }

    /** Return a raw configured string with %placeholder% substitutions. */
    private String rawMessage(String path, Object... replacements) {
        String value = messages == null ? null : messages.getString(path);
        if (value == null) {
            value = "[Missing messages.yml key: " + path + "]";
        }
        String prefix = messages == null ? "" : messages.getString("prefix", "");
        value = value.replace("%prefix%", prefix == null ? "" : prefix);
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            value = value.replace("%" + replacements[i] + "%", String.valueOf(replacements[i + 1]));
        }
        return value;
    }

    /** Return a configured message with legacy '&' color codes translated. */
    private String msg(String path, Object... replacements) {
        return color(rawMessage(path, replacements));
    }

    String message(String path, Object... replacements) {
        return msg(path, replacements);
    }

    void notifyUpdateAdmins(String path, Object... replacements) {
        if (!isEnabled()) {
            return;
        }
        try {
            Bukkit.getScheduler().runTask(this, () -> {
                String text = msg(path, replacements);
                getLogger().info(ChatColor.stripColor(text));
                if (!getConfig().getBoolean("updates.notify-ops", true)) {
                    return;
                }
                for (Player player : Bukkit.getOnlinePlayers()) {
                    if (player.isOp() && player.hasPermission("stacklimit.admin")) {
                        player.sendMessage(text);
                    }
                }
            });
        } catch (IllegalStateException ignored) {
            // The plugin may be disabling while an asynchronous GitHub request finishes.
        }
    }

    private String safeName(OfflinePlayer player) {
        return player.getName() == null ? player.getUniqueId().toString() : player.getName();
    }

    private void sendAdminHelp(CommandSender sender) {
        sender.sendMessage(msg("admin.help-title"));
        sender.sendMessage(msg("admin.help-reload"));
        sender.sendMessage(msg("admin.help-update"));
        sender.sendMessage(msg("admin.help-view"));
        sender.sendMessage(msg("admin.help-set"));
        sender.sendMessage(msg("admin.help-reset"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!command.getName().equalsIgnoreCase("stackadmin")) return List.of();
        if (!sender.hasPermission("stacklimit.admin")) return List.of();
        if (args.length == 1) {
            return List.of("reload", "update", "view", "set", "reset").stream()
                    .filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(s -> s.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("set")) {
            return List.of("0", "1", "4", "8", "16", "32").stream()
                    .filter(s -> s.startsWith(args[2])).toList();
        }
        return List.of();
    }

    private boolean isEmpty(ItemStack item) {
        return item == null || item.getType().isAir() || item.getAmount() <= 0;
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }
}

