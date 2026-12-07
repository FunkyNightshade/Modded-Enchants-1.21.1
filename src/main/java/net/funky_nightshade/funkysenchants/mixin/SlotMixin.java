package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.ShulkerStacking;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Shulker essence: player inventory slots take the doubled stack size. Vanilla caps a slot at the item's own max,
 * so clicks, shift-clicks and hotbar swaps would otherwise stop at 64. Slots with their own lower cap (armor) keep
 * it.
 */
@Mixin(Slot.class)
public abstract class SlotMixin {
    @Shadow @Final public Container container;

    @Shadow
    public abstract int getMaxStackSize();

    @Inject(method = "getMaxStackSize(Lnet/minecraft/world/item/ItemStack;)I", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$shulkerStacking(ItemStack stack, CallbackInfoReturnable<Integer> callback) {
        if (container instanceof Inventory inventory && ShulkerStacking.active(inventory.player)) {
            callback.setReturnValue(Math.min(getMaxStackSize(), ShulkerStacking.doubledMax(stack)));
        }
    }
}
