package net.funky_nightshade.moddedenchants;

import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.FastColor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.DragonFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * A dragon fireball tinted the color of a Potion of Cursing. Instead of leaving dragon's breath, it bursts like a
 * splash Potion of Cursing over a much larger area.
 */
public class CursedDragonFireball extends AbstractHurtingProjectile {
    private static final float CURSED_CHANCE = 0.30F;
    private static final double SPLASH_RADIUS = 8.0;
    private static final double SPLASH_HEIGHT = 4.0;
    private static final int SPLASH_PARTICLES = 150;

    public CursedDragonFireball(EntityType<? extends CursedDragonFireball> type, Level level) {
        super(type, level);
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        // Like the vanilla fireball, it passes through the dragon itself
        if (result instanceof EntityHitResult entityHit && ownedBy(entityHit.getEntity())) return;
        if (level().isClientSide) return;

        ThrownCursingPotion.curseArea(this, SPLASH_RADIUS, SPLASH_HEIGHT);
        // The splash potion's level event would also play glass breaking, so send its colored burst by hand
        // and keep the vanilla dragon fireball's impact sound
        if (level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(getTrailParticle(), getX(), getY(), getZ(),
                    SPLASH_PARTICLES, SPLASH_RADIUS / 3.0, 0.5, SPLASH_RADIUS / 3.0, 1.0);
        }
        if (!isSilent()) {
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.DRAGON_FIREBALL_EXPLODE, SoundSource.HOSTILE,
                    1.0F, random.nextFloat() * 0.1F + 0.9F);
        }
        discard();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    protected ParticleOptions getTrailParticle() {
        return ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT,
                FastColor.ARGB32.opaque(ModdedEnchants.CURSING_POTION_COLOR));
    }

    @Override
    protected boolean shouldBurn() {
        return false;
    }

    /** Swaps some of the dragon's fireballs for cursed ones as they're fired. */
    public static final class Spawner {
        Spawner() {}

        @SubscribeEvent
        public void onEntityJoin(EntityJoinLevelEvent event) {
            if (event.getLevel().isClientSide || event.loadedFromDisk()) return;
            if (!(event.getEntity() instanceof DragonFireball original)
                    || original.getType() != EntityType.DRAGON_FIREBALL
                    || !(original.getOwner() instanceof EnderDragon dragon)
                    || dragon.getRandom().nextFloat() >= CURSED_CHANCE) return;

            CursedDragonFireball cursed = new CursedDragonFireball(ModdedEnchants.CURSED_DRAGON_FIREBALL.get(), event.getLevel());
            cursed.setOwner(dragon);
            cursed.moveTo(original.getX(), original.getY(), original.getZ(), original.getYRot(), original.getXRot());
            cursed.setDeltaMovement(original.getDeltaMovement());
            cursed.accelerationPower = original.accelerationPower;
            event.setCanceled(true);
            event.getLevel().addFreshEntity(cursed);
        }
    }
}
