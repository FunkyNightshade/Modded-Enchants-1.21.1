package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.mixin.AbstractArrowAccessor;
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
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "residual_harm")
    );
    /** How often the same entity can be hurt by trails. */
    private static final int HIT_COOLDOWN_TICKS = 10;
    private static final double TOUCH_MARGIN = 0.2;
    private static final int PARTICLE_INTERVAL = 3;
    private static final double PARTICLE_SPACING = 0.6;
    /** A plain (untipped) arrow's trail does this share of the configured damage. */
    private static final float PLAIN_DAMAGE_SCALE = 0.5F;
    /** A coated elytra's trail is wider than an arrow's: touched this far from its line, its particles spread as far. */
    private static final double ELYTRA_TOUCH_MARGIN = 0.9;
    /**
     * A coated elytra's trail works on what's in it as a lingering potion's cloud does: once a second, instant effects
     * (Harming, Healing) at half strength.
     */
    private static final int ELYTRA_HIT_COOLDOWN_TICKS = 20;
    private static final double ELYTRA_INSTANT_SCALE = 0.5;
    private static final double ELYTRA_PARTICLE_SPREAD = 0.35;
    private static final int ELYTRA_PARTICLES_PER_POINT = 3;

    /**
     * What a trail carries: an arrow's tipping ({@code coating}, given at arrow strength, with the trail's damage), or
     * a coated elytra's potion ({@code elytraPotion}, given as a coated hit gives it, with no damage).
     */
    private record Trail(PotionContents coating, @Nullable Entity owner, @Nullable ItemStack elytraPotion) {}

    /** Wearers whose cursing elytra trail cursed someone this tick, to be cleared away once the tick's checks are done. */
    private static final java.util.Set<Entity> cursedTrails = new java.util.HashSet<>();

    /** A stretch of a cursing elytra trail whose wearer's trail has already cursed someone. */
    private static boolean isCursedTrail(Segment segment) {
        ItemStack potion = segment.trail().elytraPotion();
        return potion != null && CoatingEffect.isCursing(potion) && segment.trail().owner() != null
                && cursedTrails.contains(segment.trail().owner());
    }

    private record Segment(ServerLevel level, Vec3 from, Vec3 to, long expiresAt, Trail trail, boolean[] ownerClear) {
        Segment(ServerLevel level, Vec3 from, Vec3 to, long expiresAt, Trail trail) {
            this(level, from, to, expiresAt, trail, new boolean[1]);
        }

        /**
         * Whether the one who laid it has got clear of it yet: an arrow's trail starts at the archer, and a coated
         * elytra's is laid right where its wearer is, so it only catches them once they've passed it and come back.
         */
        boolean isOwnerClear() {
            return ownerClear[0];
        }

        void markOwnerClear() {
            ownerClear[0] = true;
        }
    }

    // Arrows still laying down trail, and where each one hit, so the trail reaches the target instead of stopping
    // a tick short of it
    private static final Map<AbstractArrow, Trail> flyingArrows = new WeakHashMap<>();
    private static final Map<AbstractArrow, Vec3> impacts = new WeakHashMap<>();
    private static final List<Segment> segments = new ArrayList<>();
    private static final Map<LivingEntity, Long> lastHurt = new WeakHashMap<>();
    /** When each entity last took a tipped arrow trail's instant effect: those come once a second, as a lingering cloud's. */
    private static final Map<LivingEntity, Long> lastInstant = new WeakHashMap<>();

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
        flyingArrows.put(arrow, new Trail(coating, arrow.getOwner(), null));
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
            segments.add(new Segment(level, from, to, level.getGameTime() + FunkysConfig.TUNING_RESIDUAL_HARM_TRAIL_DURATION.get(), trail));
        }
        if (arrow.isRemoved() || ((AbstractArrowAccessor) arrow).funkysenchants$isInGround()) {
            flyingArrows.remove(arrow);
        }
    }

    /**
     * A stretch of a coated elytra's trail, from {@code from} to {@code to}: lingers as an arrow's does, putting the
     * coating's potion on anyone but {@code owner} who touches it, with no damage of its own.
     */
    static void addCoatingTrail(ServerLevel level, Vec3 from, Vec3 to, ItemStack potion, Entity owner) {
        if (from.distanceToSqr(to) <= 1.0E-4) return;
        PotionContents contents = potion.getOrDefault(net.minecraft.core.component.DataComponents.POTION_CONTENTS,
                PotionContents.EMPTY);
        segments.add(new Segment(level, from, to,
                level.getGameTime() + FunkysConfig.TUNING_RESIDUAL_HARM_TRAIL_DURATION.get(),
                new Trail(contents, owner, potion)));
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
        // A cursing elytra trail that has cursed someone is gone, all of it, and the boost lays no more
        if (!cursedTrails.isEmpty()) {
            segments.removeIf(segment -> isCursedTrail(segment));
            cursedTrails.forEach(CoatingEffect::endTrail);
            cursedTrails.clear();
        }
    }

    @SubscribeEvent
    public void onLevelUnload(LevelEvent.Unload event) {
        segments.removeIf(segment -> segment.level() == event.getLevel());
    }

    private static void showSegment(ServerLevel level, Segment segment) {
        PotionContents coating = segment.trail().coating();
        // A Potion of Cursing has no colour of its own: its trail is the witch's
        ParticleOptions particle = coating.hasEffects()
                ? ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, FastColor.ARGB32.opaque(coating.getColor()))
                : segment.trail().elytraPotion() != null ? ParticleTypes.WITCH : ParticleTypes.CRIT;
        boolean elytra = segment.trail().elytraPotion() != null;
        double spread = elytra ? ELYTRA_PARTICLE_SPREAD : 0.05;
        int count = elytra ? ELYTRA_PARTICLES_PER_POINT : 1;
        Vec3 path = segment.to().subtract(segment.from());
        int points = Math.max(1, (int) Math.ceil(path.length() / PARTICLE_SPACING));
        for (int i = 0; i < points; i++) {
            Vec3 point = segment.from().add(path.scale((i + level.random.nextDouble()) / points));
            level.sendParticles(particle, point.x, point.y, point.z, count, spread, spread, spread, 0.0);
        }
    }

    /** Whether the entity (grown by {@code margin}) touches the stretch of trail from {@code from} to {@code to}. */
    private static boolean touches(LivingEntity entity, Vec3 from, Vec3 to, double margin) {
        AABB box = entity.getBoundingBox().inflate(margin);
        return box.contains(from) || box.clip(from, to).isPresent();
    }

    private static void hurtTouching(ServerLevel level, Segment segment, long now) {
        Vec3 from = segment.from();
        Vec3 to = segment.to();
        Entity owner = segment.trail().owner();
        double margin = segment.trail().elytraPotion() != null ? ELYTRA_TOUCH_MARGIN : TOUCH_MARGIN;
        // Whoever laid it (the archer, or the elytra's wearer) only counts once they've left this stretch of it
        if (!segment.isOwnerClear()
                && (!(owner instanceof LivingEntity wearer) || !touches(wearer, from, to, margin))) {
            segment.markOwnerClear();
        }
        // Already spent on someone this tick
        if (isCursedTrail(segment)) return;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(from, to).inflate(1.0 + margin), EntitySelector.NO_CREATIVE_OR_SPECTATOR)) {
            // A trail catches whoever laid it too, as a lingering potion does its thrower, but only once they've
            // got clear of it and come back
            if (!target.isAlive() || (target == owner && !segment.isOwnerClear())) continue;
            Long hurtAt = lastHurt.get(target);
            int cooldown = segment.trail().elytraPotion() != null ? ELYTRA_HIT_COOLDOWN_TICKS : HIT_COOLDOWN_TICKS;
            if (hurtAt != null && now - hurtAt < cooldown && now >= hurtAt) continue;
            if (!touches(target, from, to, margin)) continue;

            lastHurt.put(target, now);
            ItemStack elytraPotion = segment.trail().elytraPotion();
            if (elytraPotion != null) {
                boolean took = CoatingEffect.applyTo(elytraPotion, target, owner, ELYTRA_INSTANT_SCALE, false);
                // A cursing trail curses once, then dissipates
                if (took && owner != null && CoatingEffect.isCursing(elytraPotion)) {
                    cursedTrails.add(owner);
                    return;
                }
                continue;
            }
            DamageSource source = owner != null
                    ? level.damageSources().indirectMagic(owner, owner)
                    : level.damageSources().magic();
            // A plain arrow's trail does half the damage of a tipped one's
            float damage = FunkysConfig.TUNING_RESIDUAL_HARM_DAMAGE.get();
            if (!segment.trail().coating().hasEffects()) damage *= PLAIN_DAMAGE_SCALE;
            target.hurt(source, damage);
            if (target.isAffectedByPotions()) {
                // Instant effects (Harming, Healing) work as a lingering potion's cloud does: half strength, once a second
                Long instantAt = lastInstant.get(target);
                boolean instantReady = instantAt == null || now - instantAt >= ELYTRA_HIT_COOLDOWN_TICKS || now < instantAt;
                for (MobEffectInstance effect : ExplosiveArrowsEffect.arrowEffects(segment.trail().coating())) {
                    if (effect.getEffect().value().isInstantenous()) {
                        if (!instantReady) continue;
                        lastInstant.put(target, now);
                        effect.getEffect().value().applyInstantenousEffect(owner, owner, target, effect.getAmplifier(),
                                ELYTRA_INSTANT_SCALE);
                    } else {
                        target.addEffect(effect, owner);
                    }
                }
            }
        }
    }
}
