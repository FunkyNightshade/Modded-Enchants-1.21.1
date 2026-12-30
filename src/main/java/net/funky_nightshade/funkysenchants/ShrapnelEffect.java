package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * Shrapnel (shields): an arrow blocked with the shield has a 25% chance a level to burst on it, blasting a shotgun spray
 * of debris out the front of the shield, the way the blocker is facing. All the pieces together carry the arrow's damage. Each piece flies in a straight line until it
 * hits a block or a creature; everything a piece hits takes the explosion damage of all the pieces that struck it, as
 * one hit (so they aren't lost to the hurt cooldown), from the blocker. Thrown tridents bounce off as normal.
 */
public final class ShrapnelEffect {
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "shrapnel"));

    /** How wide a piece of debris is when it comes to hitting something. */
    private static final float PIECE_WIDTH = 0.3F;
    /** One spark of a piece's trail every this many blocks. */
    private static final double TRAIL_STEP = 0.6;

    ShrapnelEffect() {}

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onShieldBlock(LivingShieldBlockEvent event) {
        LivingEntity blocker = event.getEntity();
        if (!event.getBlocked() || !(blocker.level() instanceof ServerLevel level)
                || !(event.getDamageSource().getDirectEntity() instanceof AbstractArrow arrow)
                || arrow instanceof ThrownTrident || arrow.isRemoved()) return;
        int modLevel = ModdedGear.netLevel(blocker.getUseItem(), KEY);
        if (modLevel <= 0) return;
        if (blocker.getRandom().nextDouble() >= FunkysConfig.TUNING_SHRAPNEL_CHANCE.get() * modLevel) return;
        burst(level, blocker, arrow, event.getDamageContainer().getOriginalDamage());
        // The arrow is spent: nothing left to bounce off or pick up
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        arrow.discard();
    }

    private static void burst(ServerLevel level, LivingEntity blocker, AbstractArrow arrow, float arrowDamage) {
        Vec3 facing = blocker.getLookAngle();
        // From the face of the shield, just in front of the blocker at chest height
        Vec3 origin = blocker.getEyePosition().add(0.0, -0.3, 0.0).add(facing.scale(0.6));
        double range = FunkysConfig.TUNING_SHRAPNEL_RANGE.get();
        double spread = Math.tan(Math.toRadians(FunkysConfig.TUNING_SHRAPNEL_SPREAD.get()));
        // All the pieces together come to the arrow's own damage (times the configured multiplier)
        int pieces = FunkysConfig.TUNING_SHRAPNEL_PIECES.get();
        float pieceDamage = arrowDamage * FunkysConfig.TUNING_SHRAPNEL_DAMAGE_MULTIPLIER.get() / pieces;
        RandomSource random = blocker.getRandom();
        Map<LivingEntity, Float> hits = new HashMap<>();

        for (int i = 0; i < pieces; i++) {
            // Scattered around the facing, most pieces near the middle of the cone
            Vec3 direction = facing.add(
                    random.nextGaussian() * spread * 0.5,
                    random.nextGaussian() * spread * 0.5,
                    random.nextGaussian() * spread * 0.5).normalize();
            Vec3 end = origin.add(direction.scale(range));
            BlockHitResult wall = level.clip(new ClipContext(origin, end, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, blocker));
            if (wall.getType() != HitResult.Type.MISS) end = wall.getLocation();
            EntityHitResult struck = ProjectileUtil.getEntityHitResult(level, blocker, origin, end,
                    new AABB(origin, end).inflate(1.0), entity -> canHit(blocker, entity), PIECE_WIDTH);
            if (struck != null && struck.getEntity() instanceof LivingEntity victim) {
                end = struck.getLocation();
                hits.merge(victim, pieceDamage, Float::sum);
            }
            trail(level, origin, end);
        }

        // The arrow snapping apart
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.BAMBOO_WOOD_BREAK,
                blocker.getSoundSource(), 1.0F, 0.9F + random.nextFloat() * 0.2F);

        DamageSource source = level.damageSources().explosion(arrow, blocker);
        hits.forEach((victim, damage) -> victim.hurt(source, damage));
    }

    private static boolean canHit(LivingEntity blocker, Entity entity) {
        return entity instanceof LivingEntity && entity != blocker && entity.isAlive() && entity.isPickable()
                && !entity.isSpectator() && !blocker.isAlliedTo(entity) && !blocker.isPassengerOfSameVehicle(entity);
    }

    private static void trail(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 path = to.subtract(from);
        int steps = Math.max(1, (int) (path.length() / TRAIL_STEP));
        for (int s = 1; s <= steps; s++) {
            Vec3 at = from.add(path.scale((double) s / steps));
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
        }
        level.sendParticles(ParticleTypes.SMOKE, to.x, to.y, to.z, 2, 0.05, 0.05, 0.05, 0.01);
    }
}
