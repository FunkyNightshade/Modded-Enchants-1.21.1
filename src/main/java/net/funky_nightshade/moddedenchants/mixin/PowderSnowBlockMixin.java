package net.funky_nightshade.moddedenchants.mixin;

import net.funky_nightshade.moddedenchants.LightFootedEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.PowderSnowBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PowderSnowBlock.class)
public abstract class PowderSnowBlockMixin {
    // Light Footed: walk on powder snow as if in leather boots
    @Inject(method = "canEntityWalkOnPowderSnow", at = @At("HEAD"), cancellable = true)
    private static void moddedenchants$lightFooted(Entity entity, CallbackInfoReturnable<Boolean> callback) {
        if (LightFootedEffect.isWearing(entity)) callback.setReturnValue(true);
    }
}
