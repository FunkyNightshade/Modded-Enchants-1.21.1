package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.FastColor;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.SpectralArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Bow mod. On impact, a plain arrow sets off a tiny explosion that doesn't break blocks, and is used up by it.
 * A tipped or spectral arrow instead silently bursts its effect (Glowing, for spectral) over everything within
 * {@link #BURST_RADIUS} blocks, then carries on as a plain arrow that can still be picked up.
 */
public final class ExplosiveArrowsEffect {
    public static final ResourceKey<Enchantment> EXPLOSIVE_ARROWS_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "explosive_arrows")
    );
    /** Saved on the arrow, so it still explodes after a reload. */
    private static final String EXPLOSIVE_TAG = FunkysEnchants.MODID + ":explosive_arrow";
    static final float EXPLOSION_POWER = 1.0F;
    private static final double BURST_RADIUS = 2.0;
    private static final int BURST_PARTICLES = 60;
    /** As long as a spectral arrow's own hit makes its target glow. */
    private static final int SPECTRAL_GLOW_TICKS = 200;

    /** Cuts the explosion's push so creatures are knocked back 1-2 blocks instead of flung across the area. */
    private static final float KNOCKBACK_MULTIPLIER = 0.3F;

    /**
     * Leaves dropped items alone, so loot from a kill isn't blown away by the same arrow, and softens the
     * knockback.
     */
    static final ExplosionDamageCalculator SPARE_ITEMS = new ExplosionDamageCalculator() {
        @Override
        public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
            return !(entity instanceof ItemEntity) && super.shouldDamageEntity(explosion, entity);
        }

        @Override
        public float getKnockbackMultiplier(Entity entity) {
            return KNOCKBACK_MULTIPLIER;
        }
    };

    private record Impact(Vec3 position, @Nullable Entity hit) {}

    // Filled on impact and handled after the arrow's tick, once its own hit has landed: an explosion first would
    // leave the target briefly invulnerable and cancel the arrow's damage
    private static final Map<AbstractArrow, Impact> pendingImpacts = new WeakHashMap<>();

    ExplosiveArrowsEffect() {}

    @SubscribeEvent
    public void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()
                || !(event.getEntity() instanceof AbstractArrow arrow) || arrow instanceof ThrownTrident) return;
        ItemStack weapon = arrow.getWeaponItem();
        if (weapon != null && weapon.getItem() instanceof BowItem
                && ModdedGear.netLevel(weapon, EXPLOSIVE_ARROWS_KEY) > 0) {
            arrow.getPersistentData().putBoolean(EXPLOSIVE_TAG, true);
        }
    }

    @SubscribeEvent
    public void onImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof AbstractArrow arrow) || arrow.level().isClientSide()
                || !arrow.getPersistentData().getBoolean(EXPLOSIVE_TAG)) return;
        Entity hit = event.getRayTraceResult() instanceof EntityHitResult entityHit ? entityHit.getEntity() : null;
        pendingImpacts.putIfAbsent(arrow, new Impact(event.getRayTraceResult().getLocation(), hit));
    }

    @SubscribeEvent
    public void onArrowTicked(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof AbstractArrow arrow) || !(arrow.level() instanceof ServerLevel level)) return;
        Impact impact = pendingImpacts.remove(arrow);
        if (impact == null) return;
        arrow.getPersistentData().remove(EXPLOSIVE_TAG);

        PotionContents coating = coatingOf(arrow);
        boolean spectral = arrow instanceof SpectralArrow;
        if (spectral || coating.hasEffects()) {
            if (spectral) {
                burst(level, arrow, List.of(new MobEffectInstance(MobEffects.GLOWING, SPECTRAL_GLOW_TICKS)),
                        MobEffects.GLOWING.value().getColor(), impact);
            } else {
                burst(level, arrow, arrowEffects(coating), coating.getColor(), impact);
            }
            // Not used up: it goes on as a plain arrow, stuck where it landed or dropped where it hit
            arrow.getSlot(0).set(new ItemStack(Items.ARROW));
            if (arrow.isRemoved() && arrow.pickup == AbstractArrow.Pickup.ALLOWED) {
                Vec3 at = impact.position();
                level.addFreshEntity(new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.ARROW)));
            }
        } else {
            Vec3 at = impact.position();
            level.explode(arrow, level.damageSources().explosion(arrow, arrow.getOwner()), SPARE_ITEMS,
                    at.x, at.y, at.z, EXPLOSION_POWER, false, Level.ExplosionInteraction.NONE);
            arrow.discard();
        }
    }

    static PotionContents coatingOf(AbstractArrow arrow) {
        return arrow.getPickupItemStackOrigin().getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
    }

    /** The arrow's effects, at the strength an arrow hit gives: potion effects last an eighth as long. */
    static List<MobEffectInstance> arrowEffects(PotionContents coating) {
        List<MobEffectInstance> effects = new ArrayList<>();
        coating.potion().ifPresent(potion -> {
            for (MobEffectInstance effect : potion.value().getEffects()) {
                effects.add(new MobEffectInstance(effect.getEffect(),
                        Math.max(effect.mapDuration(duration -> duration / 8), 1),
                        effect.getAmplifier(), effect.isAmbient(), effect.isVisible()));
            }
        });
        coating.customEffects().forEach(effect -> effects.add(new MobEffectInstance(effect)));
        return effects;
    }

    /** A silent cloud of the effect's particles, giving the effect to everything inside it. */
    private static void burst(ServerLevel level, AbstractArrow arrow, List<MobEffectInstance> effects, int color,
                              Impact impact) {
        Vec3 at = impact.position();
        level.sendParticles(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, FastColor.ARGB32.opaque(color)),
                at.x, at.y, at.z, BURST_PARTICLES, BURST_RADIUS / 2.0, BURST_RADIUS / 2.0, BURST_RADIUS / 2.0, 0.0);

        Entity source = arrow.getOwner() != null ? arrow.getOwner() : arrow;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(at, 2 * BURST_RADIUS,
                2 * BURST_RADIUS, 2 * BURST_RADIUS), EntitySelector.NO_SPECTATORS)) {
            // The arrow's own hit already gave its target the effect
            if (target == impact.hit() || !target.isAffectedByPotions()) continue;
            if (target.getBoundingBox().distanceToSqr(at) > BURST_RADIUS * BURST_RADIUS) continue;
            for (MobEffectInstance effect : effects) {
                target.addEffect(new MobEffectInstance(effect), source);
            }
        }
    }
}
