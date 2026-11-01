package net.funky_nightshade.moddedenchants.mixin;

import net.funky_nightshade.moddedenchants.CurseOfGluttonyEffect;
import net.funky_nightshade.moddedenchants.IcarusFlight;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerMixin {
    @Inject(method = "tryToStartFallFlying", at = @At("HEAD"), cancellable = true)
    private void moddedenchants$tryIcarusFlight(CallbackInfoReturnable<Boolean> callback) {
        Player player = (Player) (Object) this;
        if (IcarusFlight.canStartFlying(player)) {
            player.startFallFlying();
            callback.setReturnValue(true);
        }
    }

    @ModifyVariable(method = "causeFoodExhaustion", at = @At("HEAD"), argsOnly = true)
    private float moddedenchants$scaleFoodExhaustion(float exhaustion) {
        return CurseOfGluttonyEffect.scaleExhaustion((Player) (Object) this, exhaustion);
    }
}
