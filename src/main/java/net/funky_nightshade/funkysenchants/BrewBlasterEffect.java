package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingGetProjectileEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Brew Blaster (crossbows): the crossbow loads potions instead of arrows, fireworks or fire charges, finding them the
 * way it finds arrows (in either hand first, then the first in the inventory). Fired, the potion bursts from the
 * crossbow as a cone of spray (a splash or lingering one is shot whole instead, as an arrow would be): 7 to 14 trails of its colour fanning out up to 7 blocks. The trails further out from
 * the middle fall short a little sooner (the reach shrinks exponentially with the angle), so the cone's front is
 * rounded rather than flat. Whatever the spray reaches gets the potion, as a splash potion gives it, but scaled: at
 * its strongest 3 blocks out, weaker closer in, further out and toward the sides.
 */
public final class BrewBlasterEffect {
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "brew_blaster"));

    /** How many trails a blast fans out into, at least and at most. */
    private static final int MIN_TRAILS = 7, MAX_TRAILS = 14;
    /** How far the middle of the cone reaches, in blocks. */
    private static final double RANGE = 7.0;
    /** How far out the spray is at its strongest. */
    private static final double PEAK = 3.0;
    /** How wide the cone opens: the angle from its middle to its edge. */
    private static final double HALF_ANGLE = Math.toRadians(30.0);
    /**
     * How quickly the reach falls off toward the cone's edge: a trail at the edge reaches e^-this of the middle's
     * (0.9: about 41%, under 3 blocks), one halfway out e^-(this / 2) (about 64%, 4.5 blocks).
     */
    private static final double EDGE_FALLOFF = 0.9;

    /** How strong the spray is at the muzzle and at the far end of its reach, against its peak. */
    private static final double MUZZLE_STRENGTH = 0.5, FAR_STRENGTH = 0.15;
    /** How much weaker the spray is at the cone's edge than down its middle. */
    private static final double EDGE_WEAKENING = 0.5;
    /** How fast the spray travels, in blocks a tick, and how closely its particles sit along each trail. */
    private static final double SPEED = 1.75, SPACING = 0.3;
    /** How far in front of the shooter's eyes the spray starts. */
    private static final double MUZZLE_OFFSET = 0.5;

    private static final List<Blast> BLASTS = new ArrayList<>();

    private record Trail(Vec3 direction, double reach) {}

    private static final class Blast {
        final ServerLevel level;
        final LivingEntity shooter;
        final Vec3 origin;
        final Vec3 forward;
        final List<Trail> trails;
        final PotionContents potion;
        /** A Cursing potion: what it reaches may be cursed (more likely the stronger the spray), rather than dosed. */
        final boolean cursing;
        /** The Swift Reload shot this blast is, or -1. */
        int shot = -1;
        /** How many blocks the spray can pass through (the crossbow's Phase). */
        int phase;
        final ColorParticleOption particle;
        final Set<LivingEntity> reached = new HashSet<>();
        /** How much bigger the whole cone is than usual: the crossbow's Velocity stretches it. */
        final double scale;
        /** How far out the spray has got. */
        double front;

        Blast(ServerLevel level, LivingEntity shooter, Vec3 origin, Vec3 forward, List<Trail> trails, PotionContents potion,
              boolean cursing, double scale) {
            this.level = level;
            this.scale = scale;
            this.shooter = shooter;
            this.origin = origin;
            this.forward = forward;
            this.trails = trails;
            this.potion = potion;
            this.cursing = cursing;
            this.particle = ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT,
                    0xFF000000 | (cursing ? FunkysEnchants.CURSING_POTION_COLOR : potion.getColor()));
        }
    }

    BrewBlasterEffect() {}

    public static boolean has(ItemStack crossbow) {
        return !crossbow.isEmpty() && ModdedGear.netLevel(crossbow, KEY) > 0;
    }

    /** What the crossbow loads instead: a potion of any kind, Cursing potions included. */
    public static boolean isAmmo(ItemStack stack) {
        return stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION)
                || stack.is(FunkysEnchants.CURSING_POTION_ITEM.get()) || stack.is(FunkysEnchants.CURSING_SPLASH_POTION_ITEM.get());
    }

    /**
     * A potion made to be thrown (splash, lingering, Cursing splash) is shot whole, as an arrow is: it flies as far as
     * one, and breaks where it lands (see CrossbowItemMixin). Only drinkable ones burst as a cone.
     */
    public static boolean isThrown(ItemStack stack) {
        return stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION)
                || stack.is(FunkysEnchants.CURSING_SPLASH_POTION_ITEM.get());
    }

    /** A loaded splash or lingering potion as the thrown potion the crossbow shoots, or null for any other ammo. */
    @Nullable
    public static net.minecraft.world.entity.projectile.Projectile thrownPotion(Level level, LivingEntity shooter,
                                                                                ItemStack weapon, ItemStack ammo) {
        if (!has(weapon) || !isThrown(ammo)) return null;
        net.minecraft.world.entity.projectile.ThrowableItemProjectile thrown =
                ammo.is(FunkysEnchants.CURSING_SPLASH_POTION_ITEM.get())
                        ? new ThrownCursingPotion(level, shooter)
                        : new net.minecraft.world.entity.projectile.ThrownPotion(level, shooter);
        thrown.setItem(ammo.copyWithCount(1));
        SwiftReloadEffect.tagProjectile(weapon, thrown);
        // Sets off at the speed that carries it its Velocity's range (see afterShot); it falls as a thrown potion does
        thrown.getPersistentData().putDouble(SPEED_TAG, throwSpeed(VelocityEffect.level(weapon)));
        // Phase lets it through walls, a block a level
        int phase = ModdedGear.netLevel(weapon, PhaseEffect.PHASE_KEY);
        if (phase > 0) thrown.getPersistentData().putInt(PHASE_TAG, phase);
        return thrown;
    }

    /** On a shot potion: how many more blocks it can pass through (Phase). */
    private static final String PHASE_TAG = FunkysEnchants.MODID + ":brew_blaster_phase";
    /** The blocks it has passed through already, which it keeps passing through. */
    private static final String PHASED_TAG = FunkysEnchants.MODID + ":brew_blaster_phased";

    /**
     * A shot potion from a Phase crossbow passes through a wall instead of bursting on it: through a block a level,
     * through its sides or underside, never down through its top (it bursts on floors). Unbreakable blocks stop it.
     * Runs before anything else hears of the impact, so a pass-through isn't taken for a burst.
     */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGHEST)
    public void onPotionPhase(net.neoforged.neoforge.event.entity.ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof net.minecraft.world.entity.projectile.ThrowableItemProjectile thrown)
                || thrown.level().isClientSide()
                || !(event.getRayTraceResult() instanceof net.minecraft.world.phys.BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK) return;
        var data = thrown.getPersistentData();
        if (!data.contains(PHASE_TAG)) return;
        long pos = hit.getBlockPos().asLong();
        long[] phased = data.getLongArray(PHASED_TAG);
        for (long done : phased) {
            if (done == pos) {
                // Still inside (or on its way into) a block it's already going through
                event.setCanceled(true);
                return;
            }
        }
        int remaining = data.getInt(PHASE_TAG);
        Level level = thrown.level();
        if (remaining <= 0 || hit.getDirection() == net.minecraft.core.Direction.UP
                || level.getBlockState(hit.getBlockPos()).getDestroySpeed(level, hit.getBlockPos()) < 0.0F) return;
        long[] grown = java.util.Arrays.copyOf(phased, phased.length + 1);
        grown[phased.length] = pos;
        data.putLongArray(PHASED_TAG, grown);
        data.putInt(PHASE_TAG, remaining - 1);
        event.setCanceled(true);
    }

    /** Saved on a shot potion: the speed it sets off at, in blocks a tick. */
    private static final String SPEED_TAG = FunkysEnchants.MODID + ":brew_blaster_speed";
    /** How far a shot potion carries at its best angle with Velocity V, in blocks. */
    private static final double FULL_VELOCITY_RANGE = 32.0;
    /** How fast a thrown potion leaves a player's hand, in blocks a tick (vanilla's). */
    private static final double HAND_THROW_SPEED = 0.5;
    /** A thrown potion's gravity and air drag, as vanilla has them. */
    private static final double POTION_GRAVITY = 0.05, POTION_DRAG = 0.99;
    /** Launch speed for each Velocity level, worked out once. */
    private static final java.util.Map<Integer, Double> SPEEDS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * How fast a shot potion sets off for this Velocity: with no Velocity it carries twice as far as a hand-thrown
     * potion, with V {@link #FULL_VELOCITY_RANGE}, and each level between an even step further (a negative trait
     * steps it back, never short of a hand throw). Only the speed changes: it arcs as any thrown potion does.
     */
    private static double throwSpeed(int velocity) {
        return SPEEDS.computeIfAbsent(velocity, level -> {
            double hand = bestRange(HAND_THROW_SPEED);
            double base = 2.0 * hand;
            double target = Math.max(hand, base + (FULL_VELOCITY_RANGE - base) * level / 5.0);
            // The range only grows with speed: close in on the speed that reaches the target
            double low = 0.0, high = 8.0;
            for (int i = 0; i < 40; i++) {
                double mid = (low + high) / 2.0;
                if (bestRange(mid) < target) low = mid;
                else high = mid;
            }
            return (low + high) / 2.0;
        });
    }

    /** How far a thrown potion setting off this fast carries over flat ground, at whichever angle carries it furthest. */
    private static double bestRange(double speed) {
        double best = 0.0;
        for (int degrees = 5; degrees <= 75; degrees++) {
            double angle = Math.toRadians(degrees);
            double dx = speed * Math.cos(angle), dy = speed * Math.sin(angle), x = 0.0, y = 0.0;
            // As vanilla moves it: by its motion, then drag, then gravity
            for (int tick = 0; tick < 1200; tick++) {
                x += dx;
                y += dy;
                dx *= POTION_DRAG;
                dy = dy * POTION_DRAG - POTION_GRAVITY;
                if (y < 0.0) break;
            }
            best = Math.max(best, x);
        }
        return best;
    }

    /**
     * A shot splash potion counts as a hit for Swift Reload if it bursts with an enemy in its reach (as vanilla
     * reaches: 4 blocks). A lingering one leaves that to its cloud, which carries the shot on (see onCloud).
     */
    @SubscribeEvent
    public void onPotionImpact(net.neoforged.neoforge.event.entity.ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof net.minecraft.world.entity.projectile.ThrowableItemProjectile thrown)
                || thrown.level().isClientSide() || !isThrown(thrown.getItem())
                || !(thrown.getOwner() instanceof LivingEntity shooter)) return;
        int shot = SwiftReloadEffect.shotOf(thrown);
        if (shot < 0 || thrown.getItem().is(Items.LINGERING_POTION)) return;
        for (LivingEntity entity : thrown.level().getEntitiesOfClass(LivingEntity.class,
                thrown.getBoundingBox().inflate(4.0, 2.0, 4.0), LivingEntity::isAffectedByPotions)) {
            if (thrown.distanceToSqr(entity) < 16.0) SwiftReloadEffect.countHit(shot, shooter, entity);
        }
    }

    /** A shot lingering potion's cloud takes on its shot, to count for Swift Reload once it reaches an enemy. */
    @SubscribeEvent
    public void onCloudJoin(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()
                || !(event.getEntity() instanceof net.minecraft.world.entity.AreaEffectCloud cloud)) return;
        // Made as the potion bursts, while it's still there
        for (net.minecraft.world.entity.projectile.ThrowableItemProjectile thrown : event.getLevel().getEntitiesOfClass(
                net.minecraft.world.entity.projectile.ThrowableItemProjectile.class, cloud.getBoundingBox().inflate(2.0),
                thrown -> SwiftReloadEffect.shotOf(thrown) >= 0 && thrown.getItem().is(Items.LINGERING_POTION))) {
            SwiftReloadEffect.tagShot(cloud, SwiftReloadEffect.shotOf(thrown));
            return;
        }
    }

    /** Every so often, as the cloud gives out its effect, checks for an enemy standing in it. */
    @SubscribeEvent
    public void onCloud(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof net.minecraft.world.entity.AreaEffectCloud cloud)
                || cloud.level().isClientSide() || cloud.tickCount % 5 != 0 || cloud.isWaiting()) return;
        int shot = SwiftReloadEffect.shotOf(cloud);
        if (shot < 0 || !(cloud.getOwner() instanceof LivingEntity shooter)) return;
        double radius = cloud.getRadius();
        for (LivingEntity entity : cloud.level().getEntitiesOfClass(LivingEntity.class, cloud.getBoundingBox(),
                LivingEntity::isAffectedByPotions)) {
            double dx = entity.getX() - cloud.getX(), dz = entity.getZ() - cloud.getZ();
            if (dx * dx + dz * dz <= radius * radius) SwiftReloadEffect.countHit(shot, shooter, entity);
        }
    }

    /** Sets a just-shot potion off at its own speed in place of the shot's arrow speed, keeping the aim and spread. */
    public static void afterShot(net.minecraft.world.entity.projectile.Projectile projectile) {
        var data = projectile.getPersistentData();
        if (!data.contains(SPEED_TAG)) return;
        Vec3 motion = projectile.getDeltaMovement();
        if (motion.lengthSqr() > 1.0E-6) projectile.setDeltaMovement(motion.normalize().scale(data.getDouble(SPEED_TAG)));
    }

    /**
     * With no potion to load, a player in creative would be handed an arrow: they load nothing instead. (A mob given
     * the crossbow carries no potions, so it keeps loading arrows, and shoots them as usual.)
     */
    @SubscribeEvent
    public void onGetProjectile(LivingGetProjectileEvent event) {
        if (event.getEntity() instanceof Player && has(event.getProjectileWeaponItemStack())
                && !isAmmo(event.getProjectileItemStack())) {
            event.setProjectileItemStack(ItemStack.EMPTY);
        }
    }

    /**
     * A crossbow with a potion loaded fires it as a blast, in place of the shot (see CrossbowItemMixin). Returns false
     * when there's no potion loaded, for the shot to go ahead as usual.
     */
    public static boolean tryBlast(Level level, LivingEntity shooter, InteractionHand hand, ItemStack weapon,
                                   @Nullable LivingEntity target) {
        ChargedProjectiles loaded = weapon.get(DataComponents.CHARGED_PROJECTILES);
        if (loaded == null || loaded.isEmpty()) return false;
        ItemStack potion = loaded.getItems().stream().filter(BrewBlasterEffect::isAmmo).findFirst().orElse(ItemStack.EMPTY);
        // A splash or lingering potion is shot as it is, as an arrow would be
        if (potion.isEmpty() || isThrown(potion)) return false;
        if (!(level instanceof ServerLevel server)) return true;
        if (shooter instanceof Player player
                && net.neoforged.neoforge.event.EventHooks.onArrowLoose(weapon, level, player, 1, true) < 0) return true;
        weapon.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
        SwiftReloadEffect.onShoot(weapon);
        Blast blast = blast(server, shooter, potion, target, VelocityEffect.rangeScale(weapon),
                Math.max(0, ModdedGear.netLevel(weapon, PhaseEffect.PHASE_KEY)));
        blast.shot = SwiftReloadEffect.currentShot(weapon);
        weapon.hurtAndBreak(1, shooter, LivingEntity.getSlotForHand(hand));
        level.playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(), SoundEvents.CROSSBOW_SHOOT,
                shooter.getSoundSource(), 1.0F, 1.0F);
        level.playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(), SoundEvents.SPLASH_POTION_BREAK,
                shooter.getSoundSource(), 0.8F, 1.2F + shooter.getRandom().nextFloat() * 0.2F);
        if (shooter instanceof ServerPlayer player) {
            net.minecraft.advancements.CriteriaTriggers.SHOT_CROSSBOW.trigger(player, weapon);
            player.awardStat(net.minecraft.stats.Stats.ITEM_USED.get(weapon.getItem()));
        }
        return true;
    }

    /** Lays out the cone's trails, each stopped by the first block in its way, and sets the spray going. */
    private static Blast blast(ServerLevel level, LivingEntity shooter, ItemStack potionItem, @Nullable LivingEntity target,
                               double scale, int phase) {
        Vec3 eyes = shooter.getEyePosition();
        Vec3 forward = target != null ? target.getEyePosition().subtract(eyes).normalize() : shooter.getLookAngle();
        Vec3 origin = eyes.add(0.0, -0.1, 0.0).add(forward.scale(MUZZLE_OFFSET));
        // Two directions square to the cone's middle, to swing the trails out around it
        Vec3 right = forward.cross(new Vec3(0.0, 1.0, 0.0));
        if (right.lengthSqr() < 1.0E-6) right = new Vec3(1.0, 0.0, 0.0);
        right = right.normalize();
        Vec3 up = right.cross(forward).normalize();

        RandomSource random = shooter.getRandom();
        int count = MIN_TRAILS + random.nextInt(MAX_TRAILS - MIN_TRAILS + 1);
        List<Trail> trails = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            // Spread evenly over the cone's face (the square root keeps them from crowding the middle), each turned
            // a share of the way round, nudged so they don't line up
            double out = Math.sqrt(random.nextDouble());
            double turn = (i + random.nextDouble() * 0.8) * Math.PI * 2.0 / count;
            double angle = out * HALF_ANGLE;
            Vec3 direction = forward.scale(Math.cos(angle))
                    .add(right.scale(Math.cos(turn) * Math.sin(angle)))
                    .add(up.scale(Math.sin(turn) * Math.sin(angle)));
            double reach = reachAt(out, scale) * (0.95 + random.nextDouble() * 0.1);
            reach = clearReach(level, origin, origin.add(direction.scale(reach)), phase, shooter);
            trails.add(new Trail(direction, reach));
        }
        PotionContents contents = potionItem.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        Blast blast = new Blast(level, shooter, origin, forward, trails, contents,
                potionItem.is(FunkysEnchants.CURSING_POTION_ITEM.get()), scale);
        blast.phase = phase;
        BLASTS.add(blast);
        return blast;
    }

    /**
     * How far from {@code from} toward {@code to} the spray gets: stopped by the first block in its way, or with Phase,
     * through up to that many blocks and stopped by the next (bedrock and other unbreakable blocks always stop it).
     */
    private static double clearReach(ServerLevel level, Vec3 from, Vec3 to, int phase, LivingEntity shooter) {
        double full = from.distanceTo(to);
        if (phase <= 0) {
            HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter));
            return hit.getType() == HitResult.Type.MISS ? full : hit.getLocation().distanceTo(from);
        }
        ClipContext context = new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter);
        int[] passed = {0};
        net.minecraft.world.phys.BlockHitResult stop = net.minecraft.world.level.BlockGetter.traverseBlocks(from, to, context,
                (ctx, pos) -> {
                    var state = level.getBlockState(pos);
                    var hit = level.clipWithInteractionOverride(from, to, pos, ctx.getBlockShape(state, level, pos), state);
                    if (hit == null) return null;
                    // Through this one if Phase has a block left for it
                    if (passed[0] < phase && state.getDestroySpeed(level, pos) >= 0.0F) {
                        passed[0]++;
                        return null;
                    }
                    return hit;
                }, ctx -> null);
        return stop == null ? full : stop.getLocation().distanceTo(from);
    }

    /**
     * How far the spray reaches this far out from the cone's middle (0 down the middle, 1 at its edge), with the
     * cone stretched by {@code scale}.
     */
    private static double reachAt(double out, double scale) {
        return RANGE * scale * Math.exp(-EDGE_FALLOFF * out);
    }

    /** The spray moves out each tick, its trails drawn as it goes, and touches whatever it passes. */
    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        Iterator<Blast> iterator = BLASTS.iterator();
        while (iterator.hasNext()) {
            Blast blast = iterator.next();
            double from = blast.front;
            double to = from + SPEED;
            blast.front = to;
            for (Trail trail : blast.trails) {
                double end = Math.min(to, trail.reach());
                // Particles every SPACING along the stretch it covered this tick (counted from the muzzle, so the
                // steps line up from tick to tick)
                for (double at = Math.ceil(from / SPACING) * SPACING; at <= end; at += SPACING) {
                    Vec3 point = blast.origin.add(trail.direction().scale(at));
                    blast.level.sendParticles(blast.particle, point.x, point.y, point.z, 1, 0.03, 0.03, 0.03, 0.0);
                }
            }
            reach(blast, to);
            if (to >= RANGE * blast.scale) iterator.remove();
        }
    }

    /** Gives the potion to everything the spray's front has passed, once each. */
    private static void reach(Blast blast, double to) {
        AABB area = new AABB(blast.origin, blast.origin).inflate(RANGE * blast.scale + 1.0);
        for (LivingEntity entity : blast.level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> entity != blast.shooter && entity.isAlive() && entity.isAffectedByPotions())) {
            if (blast.reached.contains(entity)) continue;
            Vec3 centre = entity.getBoundingBox().getCenter();
            Vec3 offset = centre.subtract(blast.origin);
            double distance = offset.length();
            // Reached once the front has got as far out as it is
            if (distance < 1.0E-3 || distance > to) continue;
            // How far out from the cone's middle it is, its own width taken off (a big creature's edge can be in
            // the spray when its middle isn't)
            double angle = Math.acos(Mth.clamp(offset.dot(blast.forward) / distance, -1.0, 1.0));
            angle = Math.max(0.0, angle - Math.atan2(entity.getBbWidth() / 2.0, distance));
            double out = angle / HALF_ANGLE;
            if (out > 1.0 || distance > reachAt(out, blast.scale)) continue;
            // Not through walls (with Phase, through as many blocks as its level)
            if (clearReach(blast.level, blast.origin, centre, blast.phase, blast.shooter) < distance - 1.0E-3) continue;
            blast.reached.add(entity);
            // Getting the potion on an enemy counts as a hit for Swift Reload
            SwiftReloadEffect.countHit(blast.shot, blast.shooter, entity);
            apply(blast, entity, strength(distance, out, blast.scale));
        }
    }

    /**
     * How strong the spray is here, from 0 to 1: building up from the muzzle to its peak 3 blocks out, then fading
     * to the end of its reach, and weaker toward the cone's edge. A stretched cone stretches the peak with it.
     */
    private static double strength(double distance, double out, double scale) {
        double reach = reachAt(out, scale);
        double peak = PEAK * scale;
        double along = distance <= peak
                ? MUZZLE_STRENGTH + (1.0 - MUZZLE_STRENGTH) * distance / peak
                : 1.0 - (1.0 - FAR_STRENGTH) * Mth.clamp((distance - peak) / Math.max(0.1, reach - peak), 0.0, 1.0);
        return Mth.clamp(along * (1.0 - EDGE_WEAKENING * out), 0.0, 1.0);
    }

    /** The potion as a splash potion gives it, scaled: instant effects weaker, the rest shorter. */
    private static void apply(Blast blast, LivingEntity entity, double scale) {
        // A curse can't be given by halves: the stronger the spray, the likelier it takes. Only what a Cursing splash
        // would curse: players (their inventory) and wolves and horses wearing armor
        if (blast.cursing) {
            if (blast.level.random.nextDouble() >= scale) return;
            if (entity instanceof Player player && !player.isSpectator()) {
                net.funky_nightshade.funkysenchants.item.CursingPotionItem.applyTo(player);
            } else if (entity instanceof net.minecraft.world.entity.Mob pet && ArmoredPets.isArmoredPetType(pet)
                    && !pet.getBodyArmorItem().isEmpty()) {
                net.funky_nightshade.funkysenchants.item.CursingPotionItem.applyTo(pet);
            }
            return;
        }
        for (MobEffectInstance instance : blast.potion.getAllEffects()) {
            Holder<MobEffect> effect = instance.getEffect();
            if (effect.value().isInstantenous()) {
                effect.value().applyInstantenousEffect(blast.shooter, blast.shooter, entity, instance.getAmplifier(), scale);
            } else {
                int duration = instance.mapDuration(ticks -> (int) (scale * ticks + 0.5));
                MobEffectInstance scaled = new MobEffectInstance(effect, duration, instance.getAmplifier(),
                        instance.isAmbient(), instance.isVisible());
                if (!scaled.endsWithin(20)) entity.addEffect(scaled, blast.shooter);
            }
        }
    }
}
