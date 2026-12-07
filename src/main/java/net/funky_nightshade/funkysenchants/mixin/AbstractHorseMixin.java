package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.HorseCompanionEffect;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractHorse.class)
public abstract class AbstractHorseMixin {
    // Equine Tether: a horse away from its owner keeps up instead of stopping to graze
    @Inject(method = "canEatGrass", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$tetheredGrazing(CallbackInfoReturnable<Boolean> callback) {
        if (HorseCompanionEffect.isTetheredAway((AbstractHorse) (Object) this)) callback.setReturnValue(false);
    }
}
