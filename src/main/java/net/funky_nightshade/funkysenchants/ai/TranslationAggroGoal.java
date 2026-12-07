package net.funky_nightshade.funkysenchants.ai;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;

public final class TranslationAggroGoal extends Goal {
    private final Mob golem;
    private Player target;

    public TranslationAggroGoal(Mob golem) {
        this.golem = golem;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        target = golem.level().getEntitiesOfClass(
                        Player.class,
                        golem.getBoundingBox().inflate(maxAggroRadius()),
                        this::isValidTarget)
                .stream()
                .min((first, second) -> Double.compare(
                        golem.distanceToSqr(first), golem.distanceToSqr(second)))
                .orElse(null);
        return target != null;
    }

    @Override
    public boolean canContinueToUse() {
        return isValidTarget(target);
    }

    @Override
    public void start() {
        golem.setTarget(target);
    }

    @Override
    public void tick() {
        if (target != null && golem.getTarget() != target) {
            golem.setTarget(target);
        }
    }

    @Override
    public void stop() {
        if (target != null && golem.getTarget() == target) {
            golem.setTarget(null);
        }
        target = null;
    }

    private boolean isValidTarget(Player player) {
        if (player == null || !player.isAlive() || player.isSpectator()) return false;
        int radius = radiusFor(player);
        return radius > 0 && golem.distanceToSqr(player) <= (double) radius * radius;
    }

    private int maxAggroRadius() {
        return golem.level().players().stream()
                .mapToInt(this::radiusFor)
                .max()
                .orElse(0);
    }

    private int radiusFor(Player player) {
        return ModdedGear.translationLevels(player.getItemBySlot(EquipmentSlot.HEAD)).negativeLevel() * 16;
    }
}
