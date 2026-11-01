package net.funky_nightshade.moddedenchants.mixin;

import net.funky_nightshade.moddedenchants.AnimalHusbandryEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.animal.Ocelot;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.function.Predicate;

@Mixin(AvoidEntityGoal.class)
public abstract class AvoidEntityGoalMixin<T extends LivingEntity> {
    @Shadow @Final protected PathfinderMob mob;
    @Shadow @Final protected Class<T> avoidClass;

    // These animals skip Animal Husbandry wearers, but still run from any other player nearby
    @ModifyArg(
            method = "<init>(Lnet/minecraft/world/entity/PathfinderMob;Ljava/lang/Class;Ljava/util/function/Predicate;FDDLjava/util/function/Predicate;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;selector(Ljava/util/function/Predicate;)Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;")
    )
    private Predicate<LivingEntity> moddedenchants$ignoreHusbandryWearers(Predicate<LivingEntity> selector) {
        boolean scaredAnimal = mob instanceof Cat || mob instanceof Ocelot || mob instanceof Fox || mob instanceof Rabbit;
        if (!scaredAnimal || avoidClass != (Object) Player.class) return selector;
        return selector.and(entity -> !(entity instanceof Player player && AnimalHusbandryEffect.isWearing(player)));
    }
}
