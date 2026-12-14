package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * Capacity (shulker boxes): each level adds a row to the box, from vanilla's 3 up to 8 at level V. A placed shulker
 * box (through the shulker box mixin, which implements this) holds as many rows as its Capacity gives. If the item
 * held more than those (Capacity ground off, or lowered, while full), the box throws the rest out as it's placed.
 * Breaking it keeps its mods on the item (see {@link ShulkerComponentsLootModifier}).
 */
public interface CapacityShulker {
    ResourceKey<Enchantment> KEY = ResourceKey.create(
            Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "capacity"));
    int VANILLA_ROWS = 3;
    int MAX_ROWS = VANILLA_ROWS + 5;
    int COLUMNS = 9;

    int funkysenchants$rows();

    /** How many players have the box open (Endbound's ender chest sounds go with its own, on the first and last). */
    int funkysenchants$openers();

    /** Resizes the box to this many rows, never losing what it holds. */
    void funkysenchants$setRows(int rows);

    /** The rows a box placed from this item holds: its Capacity's, whatever it holds. */
    static int rowsFor(ItemStack box) {
        return Math.clamp(VANILLA_ROWS + ModdedGear.netLevel(box, KEY), VANILLA_ROWS, MAX_ROWS);
    }

    /**
     * What a box placed from this item holds beyond its rows: left there by Capacity taken off (a grindstone) or
     * lowered. The box throws it all out as it's placed (see {@link ShulkerBoxBehaviour}).
     */
    static java.util.List<ItemStack> overflow(ItemStack box, int rows) {
        ItemContainerContents contents = box.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        java.util.List<ItemStack> overflow = new java.util.ArrayList<>();
        for (int slot = rows * COLUMNS; slot < contents.getSlots(); slot++) {
            ItemStack stack = contents.getStackInSlot(slot);
            if (!stack.isEmpty()) overflow.add(stack.copy());
        }
        return overflow;
    }

    /** Items the box has yet to throw out: what it was placed holding beyond its rows (saved with the box). */
    java.util.List<ItemStack> funkysenchants$toEject();
}
