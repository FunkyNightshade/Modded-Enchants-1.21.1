package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.funky_nightshade.moddedenchants.mixin.AbstractArrowAccessor;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.FastColor;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Bow mod. Arrows leave a trail along their flight that lingers for {@link #TRAIL_TICKS} ticks and hurts anyone
 * who touches it. A tipped arrow's coating is stripped off when it's shot (it flies and lands as a plain arrow) and
 * goes into the trail instead: the trail takes on its colour and gives its effect along with the damage.
 */
public final class ResidualHarmEffect {
    public static final ResourceKey<Enchantment> RESIDUAL_HARM_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "residual_harm")
    );
    private static final int TRAIL_TICKS = 60;
    private static final float TOUCH_DAMAGE = 1.0F;
    /** How often the same entity can be hurt by trails. */
    private static final int HIT_COOLDOWN_TICKS = 10;
    private static final double TOUCH_MARGIN = 0.2;
    private static final int PARTICLE_INTERVAL = 3;
    private static final double PARTICLE_SPACING = 0.6;

    private record Trail(PotionContents coating, @Nullable Entity owner) {}

    private record Segment(ServerLevel level, Vec3 from, Vec3 to, long expiresAt, Trail trail) {}

    // Arrows still laying down trail, and where each one hit, so the trail reaches the target instead of stopping
    // a tick short of it
    private static final Map<AbstractArrow, Trail> flyingArrows = new WeakHashMap<>();
    private static final Map<AbstractArrow, Vec3> impacts = new WeakHashMap<>();
    private static final List<Segment> segments = new ArrayList<>();
    private static final Map<LivingEntity, Long> lastHurt = new WeakHashMap<>();

    ResidualHarmEffect() {}

    @SubscribeEvent
    public void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()
                || !(event.getEntity() instanceof AbstractArrow arrow) || arrow instanceof ThrownTrident) return;
        ItemStack weapon = arrow.getWeaponItem();
        if (weapon == null || !(weapon.getItem() instanceof BowItem)
                || ModdedGear.netLevel(weapon, RESIDUAL_HARM_KEY) <= 0) return;

        PotionContents coating = ExplosiveArrowsEffect.coatingOf(arrow);
        // The coating goes into the trail, so the arrow itself is shot plain
        if (coating.hasEffects()) arrow.getSlot(0).set(new ItemStack(Items.ARROW));
        flyingArrows.put(arrow, new Trail(coating, arrow.getOwner()));
    }

    @SubscribeEvent
    public void onImpact(ProjectileImpactEvent event) {
        if (event.getProjectile() instanceof AbstractArrow arrow && flyingArrows.containsKey(arrow)) {
            impacts.put(arrow, event.getRayTraceResult().getLocation());
        }
    }

    @SubscribeEvent
    public void onArrowTicked(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof AbstractArrow arrow) || !(arrow.level() instanceof ServerLevel level)) return;
        Trail trail = flyingArrows.get(arrow);
        if (trail == null) return;

        Vec3 from = new Vec3(arrow.xo, arrow.yo, arrow.zo);
        Vec3 impact = impacts.remove(arrow);
        Vec3 to = impact != null && arrow.isRemoved() ? impact : arrow.position();
        if (from.distanceToSqr(to) > 1.0E-4) {
            segments.add(new Segment(level, from, to, level.getGameTime() + TRAIL_TICKS, trail));
        }
        if (arrow.isRemoved() || ((AbstractArrowAccessor) arrow).moddedenchants$isInGround()) {
            flyingArrows.remove(arrow);
        }
    }

    @SubscribeEvent
    public void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || segments.isEmpty()) return;
        long now = level.getGameTime();
        boolean showParticles = now % PARTICLE_INTERVAL == 0;
        Iterator<Segment> iterator = segments.iterator();
        while (iterator.hasNext()) {
            Segment segment = iterator.next();
            if (segment.level() != level) continue;
            if (now >= segment.expiresAt()) {
                iterator.remove();
                continue;
            }
            if (showParticles) showSegment(level, segment);
            hurtTouching(level, segment, now);
        }
    }

    @SubscribeEvent
    public void onLevelUnload(LevelEvent.Unload event) {
        segments.removeIf(segment -> segment.level() == event.getLevel());
    }

    private static void showSegment(ServerLevel level, Segment segment) {
        PotionContents coating = segment.trail().coating();
        ParticleOptions particle = coating.hasEffects()
                ? ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, FastColor.ARGB32.opaque(coating.getColor()))
                : ParticleTypes.CRIT;
        Vec3 path = segment.to().subtract(segment.from());
        int points = Math.max(1, (int) Math.ceil(path.length() / PARTICLE_SPACING));
        for (int i = 0; i < points; i++) {
            Vec3 point = segment.from().add(path.scale((i + level.random.nextDouble()) / points));
            level.sendParticles(particle, point.x, point.y, point.z, 1, 0.05, 0.05, 0.05, 0.0);
        }
    }

    private static void hurtTouching(ServerLevel level, Segment segment, long now) {
        Vec3 from = segment.from();
        Vec3 to = segment.to();
        Entity owner = segment.trail().owner();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(from, to).inflate(1.0), EntitySelector.NO_CREATIVE_OR_SPECTATOR)) {
            if (target == owner || !target.isAlive()) continue;
            Long hurtAt = lastHurt.get(target);
            if (hurtAt != null && now - hurtAt < HIT_COOLDOWN_TICKS && now >= hurtAt) continue;
            AABB box = target.getBoundingBox().inflate(TOUCH_MARGIN);
            if (!box.contains(from) && box.clip(from, to).isEmpty()) continue;

            lastHurt.put(target, now);
            DamageSource source = owner != null
                    ? level.damageSources().indirectMagic(owner, owner)
                    : level.damageSources().magic();
            target.hurt(source, TOUCH_DAMAGE);
            if (target.isAffectedByPotions()) {
                for (MobEffectInstance effect : ExplosiveArrowsEffect.arrowEffects(segment.trail().coating())) {
                    target.addEffect(effect, owner);
                }
            }
        }
    }
}
