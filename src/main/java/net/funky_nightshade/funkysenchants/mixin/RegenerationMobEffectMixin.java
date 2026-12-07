package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.OverguardEffect;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Overguard: Regeneration's healing fills the overguard hearts. Past full health it never calls heal, so the half
 * heart it would give goes straight into them here; below full, the heal is marked and its overflow goes in (see
 * OverguardEffect.onHeal). The class is package-private, hence targeting it by name.
 */
@Mixin(targets = "net.minecraft.world.effect.RegenerationMobEffect")
public abstract class RegenerationMobEffectMixin {
    @Inject(method = "applyEffectTick", at = @At("HEAD"))
    private void funkysenchants$startOverguardHeal(LivingEntity entity, int amplifier,
                                                   CallbackInfoReturnable<Boolean> callback) {
        if (entity.getHealth() >= entity.getMaxHealth()) OverguardEffect.fill(entity, 1.0F);
        else OverguardEffect.setPotionHealing(true);
    }

    @Inject(method = "applyEffectTick", at = @At("RETURN"))
    private void funkysenchants$endOverguardHeal(LivingEntity entity, int amplifier,
                                                 CallbackInfoReturnable<Boolean> callback) {
        OverguardEffect.setPotionHealing(false);
    }
}
