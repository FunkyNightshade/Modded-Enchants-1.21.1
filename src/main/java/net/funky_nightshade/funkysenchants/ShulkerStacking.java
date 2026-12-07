package net.funky_nightshade.funkysenchants;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Shulker essence: stackable items hold twice as many in the wearer's own inventory (64 becomes 128, 16 becomes
 * 32). Unstackable items stay unstackable, and other containers keep their normal limits.
 * <p>
 * The limits themselves are raised by InventoryMixin and SlotMixin. Vanilla only saves stacks of up to 99, so
 * ExtraCodecsMixin raises that cap to {@link #MAX_COUNT}, and ItemStackMixin lets creative-mode packets carry the
 * bigger stacks.
 */
public final class ShulkerStacking {
    /** Twice vanilla's 99 cap, the most any stack can reach. */
    public static final int MAX_COUNT = 198;
    /** Vanilla's cap on any container slot. */
    private static final int VANILLA_CONTAINER_MAX = 99;

    private ShulkerStacking() {}

    public static boolean active(Player player) {
        return MobEssence.is(player, MobEssence.SHULKER);
    }

    /** What this item stacks to with the essence. */
    public static int doubledMax(ItemStack stack) {
        int max = stack.getMaxStackSize();
        return max > 1 ? Math.min(max * 2, MAX_COUNT) : max;
    }

    /** The whole-container cap for this player's inventory. */
    public static int containerMax(Player player) {
        return active(player) ? MAX_COUNT : VANILLA_CONTAINER_MAX;
    }

    /** How many of this item fit in one of this player's inventory slots. */
    public static int maxFor(Player player, ItemStack stack) {
        return active(player)
                ? doubledMax(stack)
                : Math.min(VANILLA_CONTAINER_MAX, stack.getMaxStackSize());
    }

    /**
     * Once the essence is gone, splits any stack over its normal size. The extra items go into free inventory space
     * first, and whatever doesn't fit is dropped at the player's feet. Checks the stack held on the cursor too.
     */
    static void enforceNormalLimits(Player player) {
        Inventory inventory = player.getInventory();
        List<ItemStack> extra = null;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            int max = maxFor(player, stack);
            if (stack.getCount() > max) {
                if (extra == null) extra = new ArrayList<>();
                extra.add(stack.split(stack.getCount() - max));
                inventory.setChanged();
            }
        }
        ItemStack carried = player.containerMenu.getCarried();
        if (carried.getCount() > carried.getMaxStackSize()) {
            if (extra == null) extra = new ArrayList<>();
            extra.add(carried.split(carried.getCount() - carried.getMaxStackSize()));
        }
        if (extra == null) return;

        for (ItemStack stack : extra) {
            inventory.add(stack);
            if (!stack.isEmpty()) player.drop(stack, false);
        }
    }
}
