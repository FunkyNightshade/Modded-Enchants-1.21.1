package net.funky_nightshade.moddedenchants.mixin;

import net.funky_nightshade.moddedenchants.AnimalHusbandryEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.world.entity.animal.Fox$FoxAlertableEntitiesSelector")
public abstract class FoxAlertSelectorMixin {
    // Foxes normally wake up and refuse to sleep while a player is close
    @Inject(method = "test(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private void moddedenchants$ignoreHusbandryWearers(LivingEntity entity, CallbackInfoReturnable<Boolean> callback) {
        if (entity instanceof Player player && AnimalHusbandryEffect.isWearing(player)) callback.setReturnValue(false);
    }
}
