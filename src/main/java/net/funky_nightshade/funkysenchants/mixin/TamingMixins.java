package net.funky_nightshade.funkysenchants.mixin;

import net.funky_nightshade.funkysenchants.AnimalHusbandryEffect;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.RunAroundLikeCrazyGoal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Ocelot;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Each vanilla animal rolls its own taming chance, so each needs its own small hook. */
public final class TamingMixins {
    private TamingMixins() {}

    @Mixin(Wolf.class)
    public abstract static class WolfMixin {
        @Redirect(method = "tryToTame", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/RandomSource;nextInt(I)I"))
        private int funkysenchants$tamingRoll(RandomSource random, int bound, Player player) {
            return AnimalHusbandryEffect.tamingRoll(random, bound, player);
        }
    }

    @Mixin(Cat.class)
    public abstract static class CatMixin {
        @Redirect(method = "tryToTame", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/RandomSource;nextInt(I)I"))
        private int funkysenchants$tamingRoll(RandomSource random, int bound, Player player) {
            return AnimalHusbandryEffect.tamingRoll(random, bound, player);
        }
    }

    @Mixin(Ocelot.class)
    public abstract static class OcelotMixin {
        @Redirect(method = "mobInteract", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/RandomSource;nextInt(I)I"))
        private int funkysenchants$tamingRoll(RandomSource random, int bound, Player player, InteractionHand hand) {
            return AnimalHusbandryEffect.tamingRoll(random, bound, player);
        }
    }

    @Mixin(Parrot.class)
    public abstract static class ParrotMixin {
        @Redirect(method = "mobInteract", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/RandomSource;nextInt(I)I"))
        private int funkysenchants$tamingRoll(RandomSource random, int bound, Player player, InteractionHand hand) {
            return AnimalHusbandryEffect.tamingRoll(random, bound, player);
        }
    }

    // Horses, donkeys, mules and llamas: each time you're thrown off they gain temper, the chance of taming next time
    @Mixin(RunAroundLikeCrazyGoal.class)
    public abstract static class RideTamingMixin {
        @Shadow @Final private AbstractHorse horse;

        @ModifyArg(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/animal/horse/AbstractHorse;modifyTemper(I)I"))
        private int funkysenchants$fasterTemper(int amount) {
            return wearerRiding() ? AnimalHusbandryEffect.HORSE_TEMPER_GAIN : amount;
        }

        // The first roll decides when the horse next tries to buck. A wearer gets there much sooner.
        @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/RandomSource;nextInt(I)I",
                ordinal = 0))
        private int funkysenchants$fasterAttempts(RandomSource random, int bound) {
            return random.nextInt(wearerRiding()
                    ? Math.max(1, bound / AnimalHusbandryEffect.HORSE_ATTEMPT_SPEEDUP) : bound);
        }

        // The second roll is the taming check, which succeeds when it comes in under the horse's temper. Taking the
        // bonus off the roll gives a wearer a good chance even on the first try, when temper is still 0.
        @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/RandomSource;nextInt(I)I",
                ordinal = 1))
        private int funkysenchants$easierTaming(RandomSource random, int bound) {
            int roll = random.nextInt(bound);
            return wearerRiding() ? Math.max(0, roll - AnimalHusbandryEffect.HORSE_TAME_BONUS) : roll;
        }

        private boolean wearerRiding() {
            return horse.getFirstPassenger() instanceof Player player && AnimalHusbandryEffect.isWearing(player);
        }
    }
}
