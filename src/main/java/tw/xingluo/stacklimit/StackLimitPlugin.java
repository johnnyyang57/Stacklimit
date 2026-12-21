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
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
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

    /**
     * A player's entitlement is always derived from UUID data, never from an
     * ItemStack that may have travelled through a shared container.
     */
    private int getAllowedStack(Player player, ItemStack item) {
        if (isEmpty(item)) {
            return 0;
        }
        int vanilla = item.getType().getMaxStackSize();
        if (vanilla <= 1) {
            return 1;
        }
        return Math.min(99, vanilla + getUpgrade(player.getUniqueId()));
    }

    /**
     * Apply this player's exact entitlement to the stack component.
     * StackLimit owns max_stack_size on player-held stacks; when the player has
     * no upgrade, the component is removed so ordinary items remain vanilla.
     */
    private boolean applyPlayerStackLimit(Player player, ItemStack item) {
        if (isEmpty(item)) {
            return false;
        }

        int vanilla = item.getType().getMaxStackSize();
        int wanted = vanilla <= 1 ? 1 : Math.min(99, vanilla + getUpgrade(player.getUniqueId()));
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }

        if (wanted <= vanilla) {
            if (!meta.hasMaxStackSize()) {
                return false;
            }
            meta.setMaxStackSize(null);
            return item.setItemMeta(meta);
        }

        if (meta.hasMaxStackSize() && meta.getMaxStackSize() == wanted) {
            return false;
        }
        meta.setMaxStackSize(wanted);
        return item.setItemMeta(meta);
    }

    private ItemStack copyWithStackPolicy(ItemStack source, Player owner) {
        ItemStack copy = source.clone();
        if (owner == null) {
            ItemMeta meta = copy.getItemMeta();
            if (meta != null && meta.hasMaxStackSize()) {
                meta.setMaxStackSize(null);
                copy.setItemMeta(meta);
            }
        } else {
            applyPlayerStackLimit(owner, copy);
        }
        return copy;
    }

    private int getInventoryStackLimit(Inventory inventory, ItemStack item, Player owner) {
        int itemLimit;
        if (owner == null) {
            itemLimit = item.getType().getMaxStackSize();
        } else {
            itemLimit = getAllowedStack(owner, item);
        }
        return Math.max(1, Math.min(inventory.getMaxStackSize(), itemLimit));
    }

    private ItemStack[] cloneStorageContents(ItemStack[] contents) {
        ItemStack[] copy = new ItemStack[contents.length];
        for (int i = 0; i < contents.length; i++) {
            copy[i] = isEmpty(contents[i]) ? null : contents[i].clone();
        }
        return copy;
    }

    /**
     * Normalize stack metadata for the current context and split oversized stacks
     * only when every remainder item can be placed. The method first works on
     * cloned contents and commits the complete result only after a full split.
     * If there is insufficient room, the original amount is preserved; only its
     * max-stack component is changed to the current context's limit.
     *
     * This method never drops, deletes, or truncates an item.
     */
    private boolean normalizeInventorySafely(Inventory inventory, Player owner) {
        if (inventory == null) {
            return false;
        }

        if (owner == null) {
            inventory.setMaxStackSize(64);
        } else {
            preparePlayerInventory(owner);
        }

        ItemStack[] original = inventory.getStorageContents();
        if (original == null || original.length == 0) {
            return false;
        }

        ItemStack[] working = cloneStorageContents(original);
        boolean changed = false;

        // First make every stack's component match the current owner. Do not change amounts yet.
        for (int slot = 0; slot < working.length; slot++) {
            ItemStack existing = working[slot];
            if (isEmpty(existing)) {
                continue;
            }

            ItemStack normalized = copyWithStackPolicy(existing, owner);
            if (!normalized.equals(existing)) {
                working[slot] = normalized;
                changed = true;
            }
        }

        // Next split each over-limit stack atomically. Failed splits leave the complete
        // amount in its original slot, with the current owner's max-stack component.
        for (int slot = 0; slot < working.length; slot++) {
            ItemStack source = working[slot];
            if (isEmpty(source)) {
                continue;
            }

            int limit = getInventoryStackLimit(inventory, source, owner);
            if (source.getAmount() <= limit) {
                continue;
            }

            int remaining = source.getAmount() - limit;
            ItemStack[] trial = cloneStorageContents(working);
            ItemStack firstPart = source.clone();
            firstPart.setAmount(limit);
            trial[slot] = firstPart;

            // Fill already-normalized partial stacks with the same complete item data.
            for (int targetSlot = 0; targetSlot < trial.length && remaining > 0; targetSlot++) {
                if (targetSlot == slot || isEmpty(trial[targetSlot])) {
                    continue;
                }

                ItemStack target = trial[targetSlot];
                if (!target.isSimilar(firstPart)) {
                    continue;
                }

                int targetLimit = getInventoryStackLimit(inventory, target, owner);
                int room = targetLimit - target.getAmount();
                if (room <= 0) {
                    continue;
                }

                int move = Math.min(room, remaining);
                target.setAmount(target.getAmount() + move);
                remaining -= move;
            }

            // Then use empty slots.
            for (int targetSlot = 0; targetSlot < trial.length && remaining > 0; targetSlot++) {
                if (targetSlot == slot || !isEmpty(trial[targetSlot])) {
                    continue;
                }

                int put = Math.min(limit, remaining);
                ItemStack part = firstPart.clone();
                part.setAmount(put);
                trial[targetSlot] = part;
                remaining -= put;
            }

            if (remaining == 0) {
                working = trial;
                changed = true;
            }
            // Otherwise discard the trial: no item amount or destination slot is changed.
        }

        if (changed) {
            inventory.setStorageContents(working);
        }
        return changed;
    }

    /**
     * Apply the player's component to the cursor. If an old oversized cursor
     * cannot be split completely into the player's inventory, leave it untouched.
     */
    private boolean normalizeCursor(Player player) {
        ItemStack cursor = player.getItemOnCursor();
        if (isEmpty(cursor)) {
            return false;
        }

        ItemStack normalized = copyWithStackPolicy(cursor, player);
        PlayerInventory inventory = player.getInventory();
        preparePlayerInventory(player);
        int limit = getInventoryStackLimit(inventory, normalized, player);

        if (normalized.getAmount() <= limit) {
            if (!normalized.equals(cursor)) {
                player.setItemOnCursor(normalized);
                return true;
            }
            return false;
        }

        int remaining = normalized.getAmount() - limit;
        ItemStack[] trial = cloneStorageContents(inventory.getStorageContents());

        // First normalize existing stacks that already fit the player's limit.
        for (int slot = 0; slot < trial.length; slot++) {
            if (isEmpty(trial[slot])) {
                continue;
            }
            ItemStack prepared = copyWithStackPolicy(trial[slot], player);
            if (prepared.getAmount() <= getInventoryStackLimit(inventory, prepared, player)) {
                trial[slot] = prepared;
            }
        }

        for (int slot = 0; slot < trial.length && remaining > 0; slot++) {
            ItemStack target = trial[slot];
            if (isEmpty(target) || !target.isSimilar(normalized)) {
                continue;
            }
            int room = getInventoryStackLimit(inventory, target, player) - target.getAmount();
            if (room <= 0) {
                continue;
            }
            int move = Math.min(room, remaining);
            target.setAmount(target.getAmount() + move);
            remaining -= move;
        }

        for (int slot = 0; slot < trial.length && remaining > 0; slot++) {
            if (!isEmpty(trial[slot])) {
                continue;
            }
            int put = Math.min(limit, remaining);
            ItemStack part = normalized.clone();
            part.setAmount(put);
            trial[slot] = part;
            remaining -= put;
        }

        if (remaining > 0) {
            // Keep the cursor unchanged. The caller can block the current operation.
            return false;
        }

        normalized.setAmount(limit);
        inventory.setStorageContents(trial);
        player.setItemOnCursor(normalized);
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

