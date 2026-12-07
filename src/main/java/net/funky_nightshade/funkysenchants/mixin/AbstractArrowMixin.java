package net.funky_nightshade.funkysenchants.mixin;

import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Curse of Magnetism pulls stuck arrows back out of the ground on the server. The client works out "in ground" on
 * its own and never un-sticks, so when the server starts sending a stuck arrow motion again, free it here too.
 */
@Mixin(AbstractArrow.class)
public abstract class AbstractArrowMixin {
    @Shadow protected boolean inGround;

    @Inject(method = "lerpMotion", at = @At("TAIL"))
    private void funkysenchants$unstickOnMotion(double x, double y, double z, CallbackInfo ci) {
        if (inGround && x * x + y * y + z * z > 1.0E-6) inGround = false;
    }
}
