package net.funky_nightshade.funkysenchants.ai;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.EquipmentSlot;

import java.util.EnumSet;

public class EnderEyesAggroGoal extends Goal {
    private static final double AGGRO_RADIUS = 32.0;
    private final EnderMan enderman;
    private Player target;

    public EnderEyesAggroGoal(EnderMan enderman) {
        this.enderman = enderman;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        target = enderman.level().getEntitiesOfClass(
                        Player.class,
                        enderman.getBoundingBox().inflate(AGGRO_RADIUS),
                        this::isValidTarget)
                .stream()
                .min((first, second) -> Double.compare(
                        enderman.distanceToSqr(first), enderman.distanceToSqr(second)))
                .orElse(null);
        return target != null;
    }

    @Override
    public boolean canContinueToUse() {
        return isValidTarget(target);
    }

    @Override
    public void start() {
        enderman.setTarget(target);
        enderman.setPersistentAngerTarget(target.getUUID());
        enderman.startPersistentAngerTimer();
    }

    @Override
    public void tick() {
        if (target != null && enderman.getTarget() != target) {
            enderman.setTarget(target);
        }
    }

    @Override
    public void stop() {
        if (target != null && enderman.getTarget() == target) {
            enderman.setTarget(null);
        }
        if (target != null && target.getUUID().equals(enderman.getPersistentAngerTarget())) {
            enderman.setPersistentAngerTarget(null);
            enderman.setRemainingPersistentAngerTime(0);
        }
        target = null;
    }

    private boolean isValidTarget(Player player) {
        return player != null && player.isAlive() && !player.isSpectator()
                && enderman.distanceToSqr(player) <= AGGRO_RADIUS * AGGRO_RADIUS
                && ModdedGear.hasNegativeEnderEyes(player.getItemBySlot(EquipmentSlot.HEAD));
    }
}
