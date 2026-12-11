package net.funky_nightshade.funkysenchants.mixin;

import net.minecraft.world.item.BookItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Books can't be enchanted at an enchanting table: this mod has no enchanted books, so one would only be deleted
 * (with the lapis and levels spent on it).
 */
@Mixin(BookItem.class)
public abstract class BookItemMixin {
    @Inject(method = "isEnchantable", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$notEnchantable(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(false);
    }
}
