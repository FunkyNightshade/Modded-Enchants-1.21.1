package net.funky_nightshade.moddedenchants.mixin.client;

import net.funky_nightshade.moddedenchants.MobEssenceClient;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    // Piglin essence: the player model shakes from the cold, like a freezing mob
    @Inject(method = "isShaking", at = @At("RETURN"), cancellable = true)
    private void moddedenchants$piglinShiver(LivingEntity entity, CallbackInfoReturnable<Boolean> callback) {
        if (!callback.getReturnValue() && MobEssenceClient.isShivering(entity)) callback.setReturnValue(true);
    }
}
