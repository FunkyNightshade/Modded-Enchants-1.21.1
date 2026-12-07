package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.MobEssence;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityMixin {
    // Cat essence: always counts as sneaking for the name tag and for how easily mobs notice the player
    @Inject(method = "isDiscrete", at = @At("RETURN"), cancellable = true)
    private void funkysenchants$catEssenceDiscrete(CallbackInfoReturnable<Boolean> callback) {
        if (!callback.getReturnValue() && (Object) this instanceof LivingEntity living
                && MobEssence.is(living, MobEssence.CAT)) {
            callback.setReturnValue(true);
        }
    }

    // Cat essence: also silences steps on carpets and snow layers, which skip Player.playStepSound
    @Inject(method = "playCombinationStepSounds", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$catEssenceCombinedSteps(BlockState primaryState, BlockState secondaryState,
                                                        BlockPos primaryPos, BlockPos secondaryPos,
                                                        CallbackInfo callback) {
        if ((Object) this instanceof LivingEntity living && MobEssence.is(living, MobEssence.CAT)) {
            callback.cancel();
        }
    }

    // Spider essence: walks through cobwebs without getting stuck
    @Inject(method = "makeStuckInBlock", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$spiderEssenceCobwebs(BlockState state, Vec3 motionMultiplier, CallbackInfo callback) {
        if (state.is(Blocks.COBWEB) && (Object) this instanceof LivingEntity living
                && MobEssence.is(living, MobEssence.SPIDER)) {
            callback.cancel();
        }
    }
}
