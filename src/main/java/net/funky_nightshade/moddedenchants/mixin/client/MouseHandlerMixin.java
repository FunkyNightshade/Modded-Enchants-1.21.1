package net.funky_nightshade.moddedenchants.mixin.client;

import net.funky_nightshade.moddedenchants.ImprisonmentClient;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    // Imprisoning Aspect: a chained player can only look a little way from where they were facing
    @Inject(method = "turnPlayer", at = @At("TAIL"))
    private void moddedenchants$holdChainedLook(double movementTime, CallbackInfo callback) {
        ImprisonmentClient.holdLocalLook();
    }
}
