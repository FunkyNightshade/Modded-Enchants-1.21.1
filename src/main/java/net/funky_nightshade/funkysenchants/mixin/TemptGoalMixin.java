package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.AnimalHusbandryEffect;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;

@Mixin(TemptGoal.class)
public abstract class TemptGoalMixin {
    @Shadow @Nullable protected Player player;

    // Cats and ocelots normally give up following food if the player moves or turns too quickly
    @Inject(method = "canScare", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$calmAroundHusbandryWearers(CallbackInfoReturnable<Boolean> callback) {
        if (player != null && AnimalHusbandryEffect.isWearing(player)) callback.setReturnValue(false);
    }
}
