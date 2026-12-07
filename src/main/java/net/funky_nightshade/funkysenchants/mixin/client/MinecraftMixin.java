package net.funky_nightshade.funkysenchants.mixin.client;

import net.funky_nightshade.funkysenchants.MobEssenceClient;
import net.funky_nightshade.funkysenchants.SpotterClient;
import net.funky_nightshade.funkysenchants.TracerClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    // Wolf essence: enemies it sniffs out glow for this player only
    @Inject(method = "shouldEntityAppearGlowing", at = @At("RETURN"), cancellable = true)
    private void funkysenchants$wolfSniffGlow(Entity entity, CallbackInfoReturnable<Boolean> callback) {
        if (!callback.getReturnValue() && MobEssenceClient.isSniffed(entity)) callback.setReturnValue(true);
    }

    // Spotter: the marked target glows for the player who marked it only
    @Inject(method = "shouldEntityAppearGlowing", at = @At("RETURN"), cancellable = true)
    private void funkysenchants$spotterMarkGlow(Entity entity, CallbackInfoReturnable<Boolean> callback) {
        if (!callback.getReturnValue() && SpotterClient.isMarked(entity)) callback.setReturnValue(true);
    }

    // Tracer: the player's own traced trident glows for them only
    @Inject(method = "shouldEntityAppearGlowing", at = @At("RETURN"), cancellable = true)
    private void funkysenchants$tracerGlow(Entity entity, CallbackInfoReturnable<Boolean> callback) {
        if (!callback.getReturnValue() && TracerClient.isTraced(entity)) callback.setReturnValue(true);
    }
}
