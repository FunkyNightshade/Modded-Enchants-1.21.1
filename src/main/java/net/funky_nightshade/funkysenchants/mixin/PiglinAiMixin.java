package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.CurseOfHostilityEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PiglinAi.class)
public abstract class PiglinAiMixin {
    // Gold is what keeps piglins neutral, so it stops counting for a cursed player
    @Inject(method = "isWearingGold", at = @At("HEAD"), cancellable = true)
    private static void funkysenchants$ignoreGoldWhenCursed(LivingEntity entity, CallbackInfoReturnable<Boolean> callback) {
        if (entity instanceof Player player && CurseOfHostilityEffect.hasCurse(player)) {
            callback.setReturnValue(false);
        }
    }
}
