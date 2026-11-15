package net.funky_nightshade.moddedenchants.mixin;

import net.funky_nightshade.moddedenchants.MobEssence;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityMixin {
    // Cat essence: always counts as sneaking for the name tag and for how easily mobs notice the player
    @Inject(method = "isDiscrete", at = @At("RETURN"), cancellable = true)
    private void moddedenchants$catEssenceDiscrete(CallbackInfoReturnable<Boolean> callback) {
        if (!callback.getReturnValue() && (Object) this instanceof LivingEntity living
                && MobEssence.is(living, MobEssence.CAT)) {
            callback.setReturnValue(true);
        }
    }

    // Cat essence: also silences steps on carpets and snow layers, which skip Player.playStepSound
    @Inject(method = "playCombinationStepSounds", at = @At("HEAD"), cancellable = true)
    private void moddedenchants$catEssenceCombinedSteps(BlockState primaryState, BlockState secondaryState,
                                                        BlockPos primaryPos, BlockPos secondaryPos,
                                                        CallbackInfo callback) {
        if ((Object) this instanceof LivingEntity living && MobEssence.is(living, MobEssence.CAT)) {
            callback.cancel();
        }
    }
}
