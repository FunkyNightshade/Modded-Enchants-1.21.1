package net.funky_nightshade.moddedenchants.mixin.client;

import net.funky_nightshade.moddedenchants.TransmuterHeadPicker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    // A Tainted Transmuter's floating skull can be aimed at and clicked like the block itself
    @Inject(method = "pick(F)V", at = @At("TAIL"))
    private void moddedenchants$pickTransmuterHead(float partialTick, CallbackInfo callback) {
        TransmuterHeadPicker.pick(partialTick);
    }
}
