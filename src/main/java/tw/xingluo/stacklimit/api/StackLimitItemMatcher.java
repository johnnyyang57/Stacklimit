package tw.xingluo.stacklimit.api;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Helper for shop/buyback plugins that compare configured items with player items.
 *
 * StackLimit uses Paper's standard max_stack_size component to enable native
 * over-stacking. This helper removes ONLY that component from temporary clones
 * before comparison; live inventory items are never modified. All other item
 * metadata (name, lore, enchantments, damage, custom model data, other components)
 * remains part of the comparison.
 *
 * Copy this class into a shop plugin, or depend on StackLimit and call it from
 * that plugin's item matching code.
 */
public final class StackLimitItemMatcher {
    private StackLimitItemMatcher() {
    }

    public static boolean isSimilarIgnoringMaxStackSize(ItemStack first, ItemStack second) {
        if (first == null || second == null) {
            return first == second;
        }
        return withoutMaxStackSize(first).isSimilar(withoutMaxStackSize(second));
    }

    public static ItemStack withoutMaxStackSize(ItemStack source) {
        if (source == null) {
            return null;
        }
        ItemStack copy = source.clone();
        ItemMeta meta = copy.getItemMeta();
        if (meta != null && meta.hasMaxStackSize()
                && meta.getMaxStackSize() > copy.getType().getMaxStackSize()) {
            // Remove only an expanded stack limit. Preserve deliberately smaller custom limits.
            meta.setMaxStackSize(null);
            copy.setItemMeta(meta);
        }
        return copy;
    }
}
