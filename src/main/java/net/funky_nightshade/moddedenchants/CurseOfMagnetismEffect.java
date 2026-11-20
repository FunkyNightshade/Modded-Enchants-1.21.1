package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.funky_nightshade.moddedenchants.mixin.AbstractArrowAccessor;
import net.funky_nightshade.moddedenchants.mixin.ItemEntityAccessor;
import net.funky_nightshade.moddedenchants.mixin.ThrownTridentAccessor;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Armor with this curse makes the wearer magnetic. Dropped items within {@link #RANGE} blocks are pulled toward
 * them, accelerating harder the closer they get: acceleration = {@link #STRENGTH} / distance³. Items keep the
 * momentum they build up (ground friction doesn't bleed it off) and hurt the wearer when they slam into them,
 * harder the faster they were going.
 *
 * <p>Projectiles in flight aren't affected. Arrows and tridents stuck in the ground are pulled back out and home
 * in on the wearer like a Spotter shot, dealing their normal damage.
 *
 * <p>Things are only pulled while they have a clear path to the wearer. When a wall or ledge is in the way, the
 * pull curves up or down around it if it can: the item heads for a waypoint
 * straight above/below itself or straight above/below the wearer, whichever opens a clear line first.
 *
 * <p>Runs after the level's entities tick and before players do, so a hit is dealt before the item can be picked
 * up. Items the wearer drops fly back to them too. Stuck arrows and tridents are pulled out if a player (the
 * wearer included) or a hostile mob shot them.
 */
public final class CurseOfMagnetismEffect {
    private static final ResourceKey<Enchantment> CURSE_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "curse_of_magnetism")
    );
    public static final ResourceKey<DamageType> DAMAGE_TYPE = ResourceKey.create(
            Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "magnetism"));

    /** How far away things start being pulled, in blocks. */
    private static final double RANGE = 16.0;
    /** Acceleration = STRENGTH / distance³ (blocks/tick²). 12 gives ~0.003 at 16 blocks, ~0.19 at 4 blocks. */
    private static final double STRENGTH = 12.0;
    /** Cap on the acceleration, so it doesn't blow up as the distance approaches zero. */
    private static final double MAX_ACCELERATION = 0.3;
    /** Items can't be pulled faster than this (blocks/tick). Projectiles keep their own speed if it's higher. */
    private static final double MAX_SPEED = 2.5;
    /** Momentum kept by a pulled item each tick: a little drag so it spirals in instead of orbiting. */
    private static final double ITEM_DRAG = 0.98;
    /** Most an item can hurt for, at {@link #MAX_SPEED}: 1 heart. Slower hits scale down from there. */
    private static final double MAX_ITEM_DAMAGE = 2.0;
    private static final double DAMAGE_PER_SPEED = MAX_ITEM_DAMAGE / MAX_SPEED;
    /** Items slower than this just bump into the wearer harmlessly. */
    private static final double MIN_HIT_SPEED = 0.3;
    /** After hitting, an item drops at the wearer's feet and isn't pulled for this long (2 seconds). */
    private static final int HIT_COOLDOWN_TICKS = 40;
    /** Items a player drops aren't pulled until they've been on the ground this long (2 seconds). */
    private static final int DROP_DELAY_TICKS = 40;
    /** Furthest a stuck arrow is nudged to free it from the block it's in. */
    private static final double MAX_DISLODGE = 1.0;
    /** Speed a pulled-out arrow launches at, and never drops below, in blocks/tick. */
    private static final double RETRIEVE_LAUNCH_SPEED = 0.8;
    /** Ticks a pulled-out arrow flies along its launch line before turning toward the wearer. */
    private static final int RETRIEVE_CLIMB_TICKS = 1;
    /** How fast an attracted arrow turns toward the wearer, in radians/tick (~11.5°). Turn radius = speed / rate. */
    private static final double RETRIEVE_TURN_RATE = 0.2;
    /** An arrow has to be stuck this long before it's pulled out (1 second). */
    private static final int STUCK_DELAY_TICKS = 20;
    /** Saved on a trident once it has been pulled out of the ground, so it isn't pulled out again. */
    private static final String TRIDENT_PULLED_TAG = ModdedEnchants.MODID + ":magnetism_pulled";
    /** Furthest a detour waypoint is placed above or below, in blocks. */
    private static final int MAX_DETOUR = 8;
    /** How often a blocked item looks for a new detour, in ticks. */
    private static final int PATH_RECHECK_TICKS = 5;
    /** How long a pulled projectile keeps flying without gravity after losing its path, in ticks. */
    private static final int PATH_GRACE_TICKS = 20;
    /** Most things pulled toward one wearer at once. */
    private static final int MAX_PULLED = 128;

    private static final Map<Entity, Pull> pulled = new WeakHashMap<>();

    private static final class Pull {
        final boolean hadNoGravity;
        Vec3 lastPos;
        long lastTick;
        long cooldownUntil;
        long nextPathTick;
        long climbUntil;
        /** An arrow pulled out of the ground, flying in like a Spotter shot. */
        boolean retrieved;
        long lastPathTick;
        Vec3 waypoint;
        boolean active = true;

        Pull(Entity entity) {
            this.hadNoGravity = entity.isNoGravity();
            this.lastPos = entity.position();
        }
    }

    CurseOfMagnetismEffect() {}

    public static boolean hasCurse(Player player) {
        for (ItemStack armor : player.getArmorSlots()) {
            if (ModdedGear.modKeys(armor).contains(CURSE_KEY)) return true;
        }
        return false;
    }

    private static boolean isMagnetic(Player player) {
        return player.isAlive() && !player.isSpectator() && !player.isCreative() && hasCurse(player);
    }

    @SubscribeEvent
    public void onLevelTickPost(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        long now = level.getGameTime();

        List<Player> magnets = new ArrayList<>();
        for (Player player : level.players()) {
            if (isMagnetic(player)) magnets.add(player);
        }

        for (Player player : magnets) {
            AABB area = player.getBoundingBox().inflate(RANGE);
            List<Entity> nearby = level.getEntitiesOfClass(Entity.class, area, e -> isAttractable(e, player));
            int count = 0;
            for (Entity entity : nearby) {
                if (count++ >= MAX_PULLED) break;
                Pull state = pulled.get(entity);
                if (state != null && state.lastTick == now) continue; // already pulled by a closer wearer
                Player magnet = nearest(entity, magnets);
                if (magnet == null) continue;
                if (state == null) {
                    state = new Pull(entity);
                    pulled.put(entity, state);
                }
                pull(level, entity, magnet, state, now);
                state.lastTick = now;
            }
        }

        // Let go of anything no longer in range of a wearer (or whose wearer took the armor off)
        Iterator<Map.Entry<Entity, Pull>> it = pulled.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Entity, Pull> entry = it.next();
            Entity entity = entry.getKey();
            if (entity.level() != level) continue;
            if (entity.isRemoved()) {
                it.remove();
            } else if (entry.getValue().lastTick != now) {
                release(entity, entry.getValue());
                it.remove();
            }
        }
    }

    private static boolean isAttractable(Entity entity, Player player) {
        if (entity instanceof ItemEntity item) {
            // Includes items the wearer drops themselves: they fly back, but only after a short delay. Display items
            // that can never be picked up are left where they are.
            if (item.getAge() < DROP_DELAY_TICKS && item.getOwner() instanceof Player) return false;
            return !item.getItem().isEmpty() && !isUnpickable(item);
        }
        if (entity instanceof Projectile projectile) {
            if (projectile instanceof FishingHook) return false;
            if (projectile instanceof AbstractArrow arrow) {
                if (arrow.isNoPhysics()) return false; // a Loyalty trident on its way home
                AbstractArrowAccessor access = (AbstractArrowAccessor) arrow;
                if (access.moddedenchants$isInGround()) {
                    // Arrows and tridents stuck in the ground get pulled out if a player (the wearer included) or a
                    // hostile mob (skeleton, pillager, drowned...) shot them, once they have been stuck for a second
                    // (so one that hits a wall or the ground on its way in rests a moment before it's pulled out again)
                    if (access.moddedenchants$getInGroundTime() < STUCK_DELAY_TICKS) return false;
                    // A trident is only pulled out once: after that it stays put until someone picks it up (throwing
                    // it again makes a new entity, so the next throw can be pulled again)
                    if (arrow instanceof ThrownTrident && arrow.getPersistentData().getBoolean(TRIDENT_PULLED_TAG)) {
                        return false;
                    }
                    Entity owner = arrow.getOwner();
                    return owner instanceof Player || owner instanceof Enemy;
                }
                // A trident that has already hit something can't hit again until it's been in the ground (vanilla),
                // so it would just circle the wearer: let it drop, and pull it back out once it lands
                if (arrow instanceof ThrownTrident trident && ((ThrownTridentAccessor) trident).moddedenchants$hasDealtDamage()) {
                    return false;
                }
                // Once pulled out of the ground it stays pulled, even if the wearer shot it
                Pull state = pulled.get(arrow);
                return state != null && state.retrieved;
            }
            // Projectiles in flight (shot by players or mobs) aren't pulled: they fly normally
            return false;
        }
        return false;
    }

    private static boolean isUnpickable(ItemEntity item) {
        // setNeverPickUp() sets the delay to 32767
        return ((ItemEntityAccessor) item).moddedenchants$getPickupDelay() == Short.MAX_VALUE;
    }

    private static Player nearest(Entity entity, List<Player> magnets) {
        Player best = null;
        double bestDist = RANGE * RANGE;
        for (Player player : magnets) {
            double dist = center(player).distanceToSqr(entity.getBoundingBox().getCenter());
            if (dist <= bestDist) {
                bestDist = dist;
                best = player;
            }
        }
        return best;
    }

    private static void pull(ServerLevel level, Entity entity, Player player, Pull state, long now) {
        Vec3 from = entity.getBoundingBox().getCenter();
        Vec3 target = center(player);
        boolean isItem = entity instanceof ItemEntity;

        // A stuck arrow is checked from the spot just outside its block it would be pulled out to
        AbstractArrow stuckArrow = null;
        Vec3 freeSpot = null;
        if (entity instanceof AbstractArrow arrow && ((AbstractArrowAccessor) arrow).moddedenchants$isInGround()) {
            freeSpot = freeSpot(arrow, target);
            if (freeSpot == null) return;
            stuckArrow = arrow;
            from = freeSpot;
        }

        if (isItem && now < state.cooldownUntil) {
            // Just hit: drop to the ground like a normal item until the cooldown runs out
            setGravity(entity, state, false);
            state.lastPos = entity.position();
            return;
        }

        // Momentum: for items, the distance actually travelled last tick (including collisions), so vanilla
        // friction doesn't drain it. Projectiles barely have drag, so their own velocity is fine.
        Vec3 velocity;
        if (isItem && state.active && state.lastTick == now - 1) {
            velocity = entity.position().subtract(state.lastPos).scale(ITEM_DRAG);
        } else {
            velocity = entity.getDeltaMovement();
        }

        if (isItem && hitsWearer((ItemEntity) entity, player, state)) {
            double speed = velocity.length();
            if (speed >= MIN_HIT_SPEED) {
                player.hurt(damageSource(level, entity), (float) Math.min(MAX_ITEM_DAMAGE, speed * DAMAGE_PER_SPEED));
            }
            // No bounce: it drops at the wearer's feet (and gets picked up if it can be)
            entity.setDeltaMovement(Vec3.ZERO);
            entity.hasImpulse = true;
            state.cooldownUntil = now + HIT_COOLDOWN_TICKS;
            state.waypoint = null;
            setGravity(entity, state, false);
            state.lastPos = entity.position();
            return;
        }

        // Only pulled while there's a clear path to the wearer: a straight line, or a detour over/under a ledge.
        // Otherwise it's let go (gravity and friction take over) until a path opens up again.
        Vec3 aim = aim(entity, from, target, state, now);
        if (aim == null && stuckArrow == null && state.active && !isItem && now - state.lastPathTick < PATH_GRACE_TICKS) {
            // A projectile that was being pulled and only just lost its path coasts on without gravity for a
            // moment rather than dropping straight away, in case the path opens back up
            entity.hasImpulse = true;
            state.lastPos = entity.position();
            return;
        }
        if (aim == null) {
            if (stuckArrow == null && state.active) {
                setGravity(entity, state, false);
                entity.hasImpulse = true;
            }
            state.lastPos = entity.position();
            return;
        }
        if (stuckArrow != null) {
            // Rip it out tip-first, up into the air, so it arcs over instead of skimming the ground and burying
            // itself again
            Vec3 launch = dislodge(stuckArrow, freeSpot, target, state, now);
            state.retrieved = true;
            setGravity(entity, state, true);
            entity.setDeltaMovement(launch);
            syncNow(entity);
            state.lastPos = entity.position();
            return;
        }
        // Arrows and tridents pulled out of the ground home in. Ones shot at the wearer just feel the pull below.
        if (state.retrieved && entity instanceof AbstractArrow arrow) {
            homeIn(arrow, from, target, aim, state, now);
            return;
        }

        double distance = Math.max(from.distanceTo(target), 0.05);
        double acceleration = Math.min(MAX_ACCELERATION, STRENGTH / (distance * distance * distance));
        Vec3 direction = aim.subtract(from);
        if (direction.lengthSqr() > 1.0E-6) {
            velocity = velocity.add(direction.normalize().scale(acceleration));
        }

        double maxSpeed = isItem ? MAX_SPEED : Math.max(MAX_SPEED, entity.getDeltaMovement().length());
        if (velocity.length() > maxSpeed) velocity = velocity.normalize().scale(maxSpeed);

        setGravity(entity, state, true);
        entity.setDeltaMovement(velocity);
        // Items and projectiles only sync once a second by default; this sends the motion every tick
        entity.hasImpulse = true;
        state.lastPos = entity.position();
    }

    /**
     * Where a stuck arrow would be pulled out to: it's embedded slightly, so the nearest free spot back along the
     * way it flew in, toward the wearer, or upward. Null if there's no free spot nearby.
     */
    private static Vec3 freeSpot(AbstractArrow arrow, Vec3 target) {
        Vec3 pos = arrow.position();
        Vec3 motion = arrow.getDeltaMovement();
        Vec3 back = motion.lengthSqr() > 1.0E-6 ? motion.normalize().reverse() : null;
        Vec3[] directions = {back, target.subtract(pos).normalize(), new Vec3(0.0, 1.0, 0.0)};
        for (double step = 0.1; step <= MAX_DISLODGE; step += 0.1) {
            for (Vec3 direction : directions) {
                if (direction == null) continue;
                Vec3 spot = pos.add(direction.scale(step));
                if (arrow.level().noCollision(new AABB(spot, spot).inflate(0.06))) return spot;
            }
        }
        return null;
    }

    /**
     * Frees a stuck arrow at the given spot and returns its launch velocity: steeply upward with a lean toward
     * the wearer. Under a low ceiling it climbs for less time (or launches flatter), so it doesn't stick into it.
     * The arrow is turned to face that way so it leaves tip-first.
     */
    private static Vec3 dislodge(AbstractArrow arrow, Vec3 spot, Vec3 target, Pull state, long now) {
        arrow.setPos(spot);
        ((AbstractArrowAccessor) arrow).moddedenchants$setInGround(false);
        // Reset the stuck timer too: a trident checks it at the start of its tick and, still over 4, would mark
        // itself as having already hit (and stop being able to hit anything)
        ((AbstractArrowAccessor) arrow).moddedenchants$setInGroundTime(0);
        arrow.shakeTime = 0;
        // A trident that already hit something can't hit again; pulled back out, it gets another go at the wearer
        if (arrow instanceof ThrownTrident trident) {
            ((ThrownTridentAccessor) trident).moddedenchants$setDealtDamage(false);
            trident.getPersistentData().putBoolean(TRIDENT_PULLED_TAG, true);
        }

        double maxRise = RETRIEVE_LAUNCH_SPEED * RETRIEVE_CLIMB_TICKS;
        Vec3 top = spot.add(0.0, maxRise + 0.5, 0.0);
        HitResult above = arrow.level().clip(new ClipContext(spot, top, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, arrow));
        double headroom = above.getType() == HitResult.Type.MISS ? maxRise + 0.5 : above.getLocation().y - spot.y;
        int climbTicks = (int) Math.max(0, Math.min(RETRIEVE_CLIMB_TICKS,
                Math.floor((headroom - 0.5) / RETRIEVE_LAUNCH_SPEED)));
        state.climbUntil = now + climbTicks;

        Vec3 flat = new Vec3(target.x - spot.x, 0.0, target.z - spot.z);
        Vec3 toward = flat.lengthSqr() > 1.0E-6 ? flat.normalize() : Vec3.ZERO;
        // Room to climb: up at about 45° toward the wearer. No room: a shallow launch that turns in at once.
        Vec3 direction = climbTicks > 0 ? toward.add(0.0, 1.0, 0.0) : toward.add(0.0, 0.3, 0.0);
        Vec3 launch = direction.normalize().scale(RETRIEVE_LAUNCH_SPEED);

        // Same facing math vanilla uses when an arrow is shot
        double horizontal = launch.horizontalDistance();
        arrow.setYRot((float) (Math.atan2(launch.x, launch.z) * (180.0 / Math.PI)));
        arrow.setXRot((float) (Math.atan2(launch.y, horizontal) * (180.0 / Math.PI)));
        arrow.yRotO = arrow.getYRot();
        arrow.xRotO = arrow.getXRot();
        return launch;
    }

    /**
     * Flight of an arrow or trident pulled out of the ground, like a Spotter shot. It climbs briefly, then
     * turns toward the
     * wearer at a limited rate (so it curves over rather than snapping round), then flies straight in, picking up
     * speed from the pull as it closes in.
     */
    private static void homeIn(AbstractArrow arrow, Vec3 from, Vec3 target, Vec3 aim, Pull state, long now) {
        Vec3 motion = arrow.getDeltaMovement();
        Vec3 toAim = aim.subtract(from);
        Vec3 heading = motion.lengthSqr() > 1.0E-8 ? motion.normalize()
                : toAim.lengthSqr() > 1.0E-8 ? toAim.normalize() : new Vec3(0.0, 1.0, 0.0);
        // Arrows lose a little speed to drag each tick; the launch speed is the floor
        double speed = Math.max(motion.length(), RETRIEVE_LAUNCH_SPEED);

        if (now >= state.climbUntil) {
            if (toAim.lengthSqr() > 1.0E-8) {
                heading = SpotterEffect.turnToward(heading, toAim.normalize(), RETRIEVE_TURN_RATE);
            }
            double distance = Math.max(from.distanceTo(target), 0.05);
            speed += Math.min(MAX_ACCELERATION, STRENGTH / (distance * distance * distance));
        }
        // Capped, but never slowed below what it was already flying at (a full-power bow shot is faster)
        speed = Math.min(speed, Math.max(MAX_SPEED, motion.length()));

        arrow.setNoGravity(true);
        state.active = true;
        arrow.setDeltaMovement(heading.scale(speed));
        syncNow(arrow);
        state.lastPos = arrow.position();
    }

    /** Items and projectiles only sync once a second by default; this sends position and motion this tick. */
    private static void syncNow(Entity entity) {
        entity.hasImpulse = true;
        entity.hurtMarked = true;
    }

    /**
     * Whether a pulled item has reached the wearer: inside the box players pick items up from, or it passed
     * through it last tick. Checked before the wearer gets a chance to pick it up.
     */
    private static boolean hitsWearer(ItemEntity item, Player player, Pull state) {
        AABB reach = player.getBoundingBox().inflate(1.0, 0.5, 1.0);
        if (reach.intersects(item.getBoundingBox())) return true;
        return state.active && reach.clip(state.lastPos, item.position()).isPresent();
    }

    /**
     * Where to steer: straight at the wearer if nothing's in the way, otherwise a waypoint above or below
     * (the item itself, or the wearer) that has a clear line both ways, so the pull curves over or under ledges.
     * Null if there's no clear path at all.
     */
    private static Vec3 aim(Entity entity, Vec3 from, Vec3 target, Pull state, long now) {
        if (clear(entity, from, target)) {
            state.waypoint = null;
            state.lastPathTick = now;
            return target;
        }
        if (state.waypoint != null && from.distanceToSqr(state.waypoint) > 0.5 && clear(entity, from, state.waypoint)) {
            state.lastPathTick = now;
            return state.waypoint;
        }
        // A waypoint that was just reached or blocked is replaced right away; the wait only applies when the
        // last search found nothing
        boolean hadWaypoint = state.waypoint != null;
        state.waypoint = null;
        if (hadWaypoint || now >= state.nextPathTick) {
            state.waypoint = findWaypoint(entity, from, target);
            // Things with no path at all (behind a wall, in another room) look again less often
            state.nextPathTick = now + (state.waypoint != null ? PATH_RECHECK_TICKS : PATH_RECHECK_TICKS * 2);
        }
        if (state.waypoint != null) state.lastPathTick = now;
        return state.waypoint;
    }

    private static Vec3 findWaypoint(Entity entity, Vec3 from, Vec3 target) {
        int first = target.y >= from.y ? 1 : -1;
        for (int k = 1; k <= MAX_DETOUR; k++) {
            for (int sign : new int[] {first, -first}) {
                for (Vec3 anchor : new Vec3[] {from, target}) {
                    Vec3 waypoint = anchor.add(0.0, sign * k, 0.0);
                    if (clear(entity, from, waypoint) && clear(entity, waypoint, target)) return waypoint;
                }
            }
        }
        return null;
    }

    private static boolean clear(Entity entity, Vec3 from, Vec3 to) {
        return entity.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                entity)).getType() == HitResult.Type.MISS;
    }

    private static void setGravity(Entity entity, Pull state, boolean pulling) {
        state.active = pulling;
        entity.setNoGravity(pulling || state.hadNoGravity);
    }

    private static void release(Entity entity, Pull state) {
        entity.setNoGravity(state.hadNoGravity);
        entity.hasImpulse = true;
    }

    private static Vec3 center(Player player) {
        return player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
    }

    private static DamageSource damageSource(ServerLevel level, Entity item) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(DAMAGE_TYPE), item);
    }
}
