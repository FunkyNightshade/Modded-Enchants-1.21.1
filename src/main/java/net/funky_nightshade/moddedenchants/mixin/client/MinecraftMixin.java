package net.funky_nightshade.moddedenchants.mixin.client;

import net.funky_nightshade.moddedenchants.MobEssenceClient;
import net.funky_nightshade.moddedenchants.SpotterClient;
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
    private void moddedenchants$wolfSniffGlow(Entity entity, CallbackInfoReturnable<Boolean> callback) {
        if (!callback.getReturnValue() && MobEssenceClient.isSniffed(entity)) callback.setReturnValue(true);
    }

    // Spotter: the marked target glows for the player who marked it only
    @Inject(method = "shouldEntityAppearGlowing", at = @At("RETURN"), cancellable = true)
    private void moddedenchants$spotterMarkGlow(Entity entity, CallbackInfoReturnable<Boolean> callback) {
        if (!callback.getReturnValue() && SpotterClient.isMarked(entity)) callback.setReturnValue(true);
    }
}
