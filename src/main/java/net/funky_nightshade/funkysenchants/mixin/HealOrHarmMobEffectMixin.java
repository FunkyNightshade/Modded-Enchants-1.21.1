package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.MobEssenceEffects;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.OverguardEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;

/**
 * Instant Health cures Sepsis however it's applied: drunk, splashed, lingering, or from a tipped arrow.
 * It also fills Overguard hearts with whatever it heals past full health.
 * The class is package-private, hence targeting it by name.
 */
@Mixin(targets = "net.minecraft.world.effect.HealOrHarmMobEffect")
public abstract class HealOrHarmMobEffectMixin {
    @Inject(method = "applyInstantenousEffect", at = @At("HEAD"))
    private void funkysenchants$cureSepsisInstantly(@Nullable Entity source, @Nullable Entity indirectSource,
                                                    LivingEntity target, int amplifier, double health,
                                                    CallbackInfo callback) {
        funkysenchants$cureSepsis(target);
        funkysenchants$allowUndeadHeal(target);
        funkysenchants$startOverguardHeal(target);
    }

    @Inject(method = "applyEffectTick", at = @At("HEAD"))
    private void funkysenchants$cureSepsisOnTick(LivingEntity target, int amplifier,
                                                 CallbackInfoReturnable<Boolean> callback) {
        funkysenchants$cureSepsis(target);
        funkysenchants$allowUndeadHeal(target);
        funkysenchants$startOverguardHeal(target);
    }

    @Inject(method = "applyInstantenousEffect", at = @At("RETURN"))
    private void funkysenchants$endUndeadHeal(@Nullable Entity source, @Nullable Entity indirectSource,
                                              LivingEntity target, int amplifier, double health,
                                              CallbackInfo callback) {
        MobEssenceEffects.setAllowingHeal(false);
        OverguardEffect.setPotionHealing(false);
    }

    @Inject(method = "applyEffectTick", at = @At("RETURN"))
    private void funkysenchants$endUndeadHealOnTick(LivingEntity target, int amplifier,
                                                    CallbackInfoReturnable<Boolean> callback) {
        MobEssenceEffects.setAllowingHeal(false);
        OverguardEffect.setPotionHealing(false);
    }

    // Overguard: Instant Health past full health fills the overguard hearts (not Instant Damage healing undead)
    @Unique
    private void funkysenchants$startOverguardHeal(LivingEntity target) {
        if ((Object) this == MobEffects.HEAL.value() && !target.isInvertedHealAndHarm()) {
            OverguardEffect.setPotionHealing(true);
        }
    }

    // Undead mob essences can't heal from much, but Instant Damage still heals them like real undead
    @Unique
    private void funkysenchants$allowUndeadHeal(LivingEntity target) {
        if ((Object) this == MobEffects.HARM.value() && target.isInvertedHealAndHarm()) {
            MobEssenceEffects.setAllowingHeal(true);
        }
    }

    // Instant Health hurts undead, and Instant Damage shares this class, so only real healing counts
    @Unique
    private void funkysenchants$cureSepsis(LivingEntity target) {
        if ((Object) this == MobEffects.HEAL.value() && !target.isInvertedHealAndHarm()
                && !target.level().isClientSide) {
            target.removeEffect(FunkysEnchants.SEPSIS);
        }
    }
}
