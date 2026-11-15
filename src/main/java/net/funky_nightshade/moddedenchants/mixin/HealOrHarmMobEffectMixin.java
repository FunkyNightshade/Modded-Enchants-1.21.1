package net.funky_nightshade.moddedenchants.mixin;

import net.funky_nightshade.moddedenchants.MobEssenceEffects;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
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
 * The class is package-private, hence targeting it by name.
 */
@Mixin(targets = "net.minecraft.world.effect.HealOrHarmMobEffect")
public abstract class HealOrHarmMobEffectMixin {
    @Inject(method = "applyInstantenousEffect", at = @At("HEAD"))
    private void moddedenchants$cureSepsisInstantly(@Nullable Entity source, @Nullable Entity indirectSource,
                                                    LivingEntity target, int amplifier, double health,
                                                    CallbackInfo callback) {
        moddedenchants$cureSepsis(target);
        moddedenchants$allowUndeadHeal(target);
    }

    @Inject(method = "applyEffectTick", at = @At("HEAD"))
    private void moddedenchants$cureSepsisOnTick(LivingEntity target, int amplifier,
                                                 CallbackInfoReturnable<Boolean> callback) {
        moddedenchants$cureSepsis(target);
        moddedenchants$allowUndeadHeal(target);
    }

    @Inject(method = "applyInstantenousEffect", at = @At("RETURN"))
    private void moddedenchants$endUndeadHeal(@Nullable Entity source, @Nullable Entity indirectSource,
                                              LivingEntity target, int amplifier, double health,
                                              CallbackInfo callback) {
        MobEssenceEffects.setAllowingHeal(false);
    }

    @Inject(method = "applyEffectTick", at = @At("RETURN"))
    private void moddedenchants$endUndeadHealOnTick(LivingEntity target, int amplifier,
                                                    CallbackInfoReturnable<Boolean> callback) {
        MobEssenceEffects.setAllowingHeal(false);
    }

    // Undead mob essences can't heal from much, but Instant Damage still heals them like real undead
    @Unique
    private void moddedenchants$allowUndeadHeal(LivingEntity target) {
        if ((Object) this == MobEffects.HARM.value() && target.isInvertedHealAndHarm()) {
            MobEssenceEffects.setAllowingHeal(true);
        }
    }

    // Instant Health hurts undead, and Instant Damage shares this class, so only real healing counts
    @Unique
    private void moddedenchants$cureSepsis(LivingEntity target) {
        if ((Object) this == MobEffects.HEAL.value() && !target.isInvertedHealAndHarm()
                && !target.level().isClientSide) {
            target.removeEffect(ModdedEnchants.SEPSIS);
        }
    }
}
