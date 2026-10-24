package net.funky_nightshade.moddedenchants.ai;

import net.funky_nightshade.moddedenchants.SpecialModType;
import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;

public class CatAuraGoal extends Goal {
    private static final int MAX_RADIUS = 16 + SpecialModType.CAT_AURA.maxLevel() * 16;
    private final Creeper creeper;
    private Player target;
    private boolean fleeing;

    public CatAuraGoal(Creeper creeper) {
        this.creeper = creeper;
    }

    @Override
    public boolean canUse() {
        findTarget();
        return target != null;
    }

    @Override
    public boolean canContinueToUse() {
        findTarget();
        return target != null;
    }

    @Override
    public void tick() {
        if (target == null) return;

        if (!fleeing) {
            creeper.setTarget(target);
            return;
        }
        creeper.setTarget(null);
        double dx = creeper.getX() - target.getX();
        double dz = creeper.getZ() - target.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance < 0.001) {
            dx = 1;
            dz = 0;
            distance = 1;
        }
        double fleeDistance = MAX_RADIUS;
        creeper.getNavigation().moveTo(
                creeper.getX() + dx / distance * fleeDistance,
                creeper.getY(),
                creeper.getZ() + dz / distance * fleeDistance,
                1.2);
    }

    private void findTarget() {
        AuraTarget selected = creeper.level().getEntitiesOfClass(
                        Player.class,
                        creeper.getBoundingBox().inflate(MAX_RADIUS),
                        player -> {
                            if (player.isSpectator()) return false;
                            ModdedGear.CatAuraLevels aura = auraLevels(player);
                            double distance = creeper.distanceTo(player);
                            return aura.positiveLevel() > 0
                                    && SpecialModType.CAT_AURA.radius(aura.positiveLevel()) >= distance
                                    || aura.negativeLevel() > 0
                                    && aggroRadius(aura.negativeLevel()) >= distance;
                        })
                .stream()
                .map(player -> new AuraTarget(player, auraLevels(player)))
                .min((first, second) -> {
                    boolean firstFleeing = first.levels().positiveLevel() > 0
                            && SpecialModType.CAT_AURA.radius(first.levels().positiveLevel())
                            >= creeper.distanceTo(first.player());
                    boolean secondFleeing = second.levels().positiveLevel() > 0
                            && SpecialModType.CAT_AURA.radius(second.levels().positiveLevel())
                            >= creeper.distanceTo(second.player());
                    if (firstFleeing != secondFleeing) return firstFleeing ? -1 : 1;
                    return Double.compare(creeper.distanceToSqr(first.player()), creeper.distanceToSqr(second.player()));
                })
                .orElse(null);
        target = selected == null ? null : selected.player();
        fleeing = selected != null && selected.levels().positiveLevel() > 0
                && SpecialModType.CAT_AURA.radius(selected.levels().positiveLevel()) >= creeper.distanceTo(selected.player());
    }

    private static int aggroRadius(int negativeLevel) {
        return 16 + negativeLevel * 16;
    }

    private static ModdedGear.CatAuraLevels auraLevels(Player player) {
        return ModdedGear.catAuraLevels(player.getItemBySlot(EquipmentSlot.CHEST));
    }

    private record AuraTarget(Player player, ModdedGear.CatAuraLevels levels) {}
}
