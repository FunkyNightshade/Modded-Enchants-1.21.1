package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.BlazeChamberEffect;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

@Mixin(ProjectileWeaponItem.class)
public abstract class ProjectileWeaponItemMixin {
    /** A crossbow with Blaze Chamber also loads fire charges held in either hand, as it does fireworks. */
    @Inject(method = "getSupportedHeldProjectiles(Lnet/minecraft/world/item/ItemStack;)Ljava/util/function/Predicate;",
            at = @At("RETURN"), cancellable = true)
    private void funkysenchants$blazeChamber(ItemStack weapon, CallbackInfoReturnable<Predicate<ItemStack>> cir) {
        if ((Object) this instanceof CrossbowItem && BlazeChamberEffect.has(weapon)) {
            cir.setReturnValue(cir.getReturnValue().or(BlazeChamberEffect::isAmmo));
        }
    }
}