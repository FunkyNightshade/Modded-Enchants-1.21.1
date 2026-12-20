package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.CurseOfHostilityEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.sensing.AxolotlAttackablesSensor;
import net.minecraft.world.entity.ai.sensing.Sensor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Curse of Hostility on axolotls: a cursed player, wolf or horse in the water nearby (the 8 blocks an axolotl hunts
 * in) is something to attack, as drowned and guardians are.
 */
@Mixin(AxolotlAttackablesSensor.class)
public abstract class AxolotlAttackablesSensorMixin {
    @Inject(method = "isMatchingEntity", at = @At("RETURN"), cancellable = true)
    private void funkysenchants$attackCursed(LivingEntity attacker, LivingEntity target,
                                             CallbackInfoReturnable<Boolean> callback) {
        if (callback.getReturnValueZ() || attacker == target) return;
        if (CurseOfHostilityEffect.hasCurse(target) && target.isInWaterOrBubble()
                && target.distanceToSqr(attacker) <= AxolotlAttackablesSensor.TARGET_DETECTION_DISTANCE
                        * AxolotlAttackablesSensor.TARGET_DETECTION_DISTANCE
                && Sensor.isEntityAttackable(attacker, target)) {
            callback.setReturnValue(true);
        }
    }
}
