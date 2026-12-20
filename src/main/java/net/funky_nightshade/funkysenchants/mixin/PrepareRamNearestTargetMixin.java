package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.CurseOfHostilityEffect;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.PrepareRamNearestTarget;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.animal.goat.Goat;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Curse of Hostility on goats: when a goat picks something to ram, a cursed player, wolf or horse in sight comes first,
 * ahead of whatever is nearest. (How often it rams is CurseOfHostilityEffect's.)
 */
@Mixin(PrepareRamNearestTarget.class)
public abstract class PrepareRamNearestTargetMixin {
    @Shadow @Final private TargetingConditions ramTargeting;

    @Shadow
    protected abstract void chooseRamPosition(PathfinderMob pathfinder, LivingEntity entity);

    @Inject(method = "start(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/PathfinderMob;J)V",
            at = @At("HEAD"), cancellable = true)
    private void funkysenchants$ramCursedFirst(ServerLevel level, PathfinderMob entity, long gameTime, CallbackInfo callback) {
        if (!(entity instanceof Goat)) return;
        entity.getBrain().getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES)
                .flatMap(visible -> visible.findClosest(
                        target -> CurseOfHostilityEffect.hasCurse(target) && ramTargeting.test(entity, target)))
                .ifPresent(target -> {
                    chooseRamPosition(entity, target);
                    callback.cancel();
                });
    }
}
