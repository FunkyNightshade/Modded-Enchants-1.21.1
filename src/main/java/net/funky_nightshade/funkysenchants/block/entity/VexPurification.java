package net.funky_nightshade.funkysenchants.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

/**
 * A splash Potion of Weakness landing close enough to a mod infuser's caught vex, or to the infuser itself, weakens
 * the vex, reaching as far as the splash reaches a mob. (A lingering one's cloud is checked by the infuser.)
 */
public final class VexPurification {
    /** How far a splash reaches: the box vanilla checks mobs in, and the distance within it. */
    private static final double SPLASH_XZ = 4.0, SPLASH_Y = 2.0, SPLASH_DISTANCE = 4.0;

    @SubscribeEvent
    public void onImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof ThrownPotion potion) || potion.getItem().is(Items.LINGERING_POTION)) return;
        Level level = potion.level();
        if (level.isClientSide) return;
        PotionContents contents = potion.getItem().getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (!ModInfuserEntity.hasWeakness(contents)) return;
        AABB reach = potion.getBoundingBox().inflate(SPLASH_XZ, SPLASH_Y, SPLASH_XZ);
        BlockPos center = potion.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-5, -3, -5), center.offset(5, 3, 5))) {
            if (!(level.getBlockEntity(pos) instanceof ModInfuserEntity infuser) || !infuser.hasVex()) continue;
            if (splashes(potion, reach, infuser.vexPosition()) || splashes(potion, reach, Vec3.atCenterOf(pos))) {
                infuser.weakenVex();
            }
        }
    }

    private static boolean splashes(ThrownPotion potion, AABB reach, Vec3 at) {
        return reach.contains(at) && potion.position().distanceToSqr(at) < SPLASH_DISTANCE * SPLASH_DISTANCE;
    }

    /** Whether a cloud covers a point, give or take {@code margin}: within its radius across, and its height up. */
    static boolean cloudTouches(AreaEffectCloud cloud, Vec3 at, double margin) {
        double dx = at.x - cloud.getX(), dz = at.z - cloud.getZ();
        double radius = cloud.getRadius() + margin;
        return dx * dx + dz * dz <= radius * radius
                && at.y >= cloud.getY() - margin && at.y <= cloud.getY() + cloud.getBbHeight() + margin;
    }
}
