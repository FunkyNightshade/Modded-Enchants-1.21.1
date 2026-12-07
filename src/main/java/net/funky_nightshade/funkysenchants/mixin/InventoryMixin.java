package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.ShulkerStacking;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Shulker essence: doubled stack sizes in the player's own inventory. See ShulkerStacking. */
@Mixin(Inventory.class)
public abstract class InventoryMixin {
    @Shadow @Final public Player player;

    // Overrides Container's defaults, which every add and merge into the inventory goes through
    public int getMaxStackSize() {
        return ShulkerStacking.containerMax(player);
    }

    public int getMaxStackSize(ItemStack stack) {
        return ShulkerStacking.maxFor(player, stack);
    }

    // Vanilla sizes this from the item alone. A slot already over that would make it split a negative amount forever.
    @Redirect(method = "placeItemBackInInventory(Lnet/minecraft/world/item/ItemStack;Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;getMaxStackSize()I"))
    private int funkysenchants$placeBackWithInventoryLimit(ItemStack stack) {
        return ShulkerStacking.maxFor(player, stack);
    }
}
