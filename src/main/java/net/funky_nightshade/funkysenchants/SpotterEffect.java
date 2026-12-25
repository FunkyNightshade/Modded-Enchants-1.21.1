package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.mixin.AbstractArrowAccessor;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Bow and crossbow mod (a crossbow counts as a "bow" below). With a Spotter bow anywhere in the inventory, looking through a spyglass straight at a creature for
 * {@link #LOCK_TICKS} without looking away marks it for {@link #MARK_TICKS}. The marked target glows for the
 * player who marked it, and gets the Marked effect, which does nothing but let a marked player know.
 * <p>
 * Arrows the Spotter bow fires while its owner has a mark (and fire charges and firework rockets from a Spotter crossbow) ignore gravity and curve toward the mark at the same turn
 * rate as Homing, but up and down as well as sideways, so they almost always land. The arrow keeps chasing the mark
 * it was fired at even if the mark runs out mid-flight.
 */
public final class SpotterEffect {
    public static final ResourceKey<Enchantment> SPOTTER_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "spotter")
    );
    // A glance this short doesn't count as a lost lock-on, so sweeping across mobs doesn't play the shatter.
    // The lock-on sounds themselves are played by SpotterClient.
    private static final int MIN_TICKS_FOR_FAIL_SOUND = 5;
    /** Sent as the progress when a lock-on is lost part way, so the client plays the shatter. */
    public static final int LOCK_FAILED = -1;
    // Some slack around the target's hitbox, so a steady hand on a moving mob doesn't keep slipping off it
    private static final double AIM_SLACK = 0.5;
    // Homing's turn rate
    private static final double TURN_RADIUS = 108.0;
    // A missed arrow without gravity would fly on forever, so it falls normally again after this long
    private static final int MAX_GUIDED_TICKS = 10 * 20;
    /** Saved on the arrow: the UUID of the mark it chases. */
    private static final String TARGET_TAG = FunkysEnchants.MODID + ":spotter_target";

    private record Lock(int targetId, int ticks) {}
    private record Mark(UUID target, long expiresAt) {}

    private final Map<UUID, Lock> locks = new HashMap<>();
    private final Map<UUID, Mark> marks = new HashMap<>();
    // Game time each player can start locking on again after a mark
    private final Map<UUID, Long> lockReadyAt = new HashMap<>();

    SpotterEffect() {}

    // ---------------------------------------------------------------- locking on

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ServerLevel level = player.serverLevel();
        UUID id = player.getUUID();

        boolean recharging = level.getGameTime() < lockReadyAt.getOrDefault(id, 0L);
        if (!player.isAlive() || player.isSpectator() || !player.isScoping() || !hasSpotterBow(player)
                || recharging) {
            Lock lost = locks.remove(id);
            if (lost != null) {
                lockFailed(player, lost);
                sendProgress(player, 0);
            }
            return;
        }

        LivingEntity target = lookedAt(player);
        Lock lock = locks.get(id);
        // Looking away, or at something else, starts over from zero
        int ticks = target != null && lock != null && lock.targetId() == target.getId() ? lock.ticks() + 1 : 0;
        if (lock != null && ticks == 0) lockFailed(player, lock);
        if (target == null) {
            if (lock != null && lock.ticks() > 0) sendProgress(player, 0);
            locks.put(id, new Lock(-1, 0));
            return;
        }

        if (ticks >= FunkysConfig.TUNING_SPOTTER_LOCK_ON_TIME.get()) {
            mark(level, player, target);
            // A short wait before the next lock-on can start, which can then renew the mark or move it
            lockReadyAt.put(id, level.getGameTime() + FunkysConfig.TUNING_SPOTTER_RELOCK_DELAY.get());
            locks.remove(id);
            sendProgress(player, 0);
            return;
        }
        locks.put(id, new Lock(target.getId(), ticks));
        sendProgress(player, ticks);
    }

    /** A lock-on that got going and was lost before it finished: the crystal shatters. */
    private static void lockFailed(ServerPlayer player, Lock lost) {
        if (lost.ticks() >= MIN_TICKS_FOR_FAIL_SOUND) {
            sendProgress(player, LOCK_FAILED);
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        locks.remove(event.getEntity().getUUID());
        marks.remove(event.getEntity().getUUID());
        lockReadyAt.remove(event.getEntity().getUUID());
    }

    private void mark(ServerLevel level, ServerPlayer player, LivingEntity target) {
        marks.put(player.getUUID(), new Mark(target.getUUID(), level.getGameTime() + FunkysConfig.TUNING_SPOTTER_MARK_DURATION.get()));
        target.addEffect(new MobEffectInstance(FunkysEnchants.MARKED, FunkysConfig.TUNING_SPOTTER_MARK_DURATION.get(), 0, false, false, true), player);
        PacketDistributor.sendToPlayer(player, new MarkPayload(target.getId(), FunkysConfig.TUNING_SPOTTER_MARK_DURATION.get()));
    }

    /** The creature the player's crosshair is on, if nothing solid is in the way. */
    @Nullable
    private static LivingEntity lookedAt(Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        Vec3 end = eye.add(look.scale(FunkysConfig.TUNING_SPOTTER_RANGE.get()));
        double reach = FunkysConfig.TUNING_SPOTTER_RANGE.get();
        HitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS) reach = block.getLocation().distanceTo(eye);

        LivingEntity best = null;
        double bestDistance = reach;
        AABB area = player.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0);
        for (LivingEntity candidate : player.level().getEntitiesOfClass(LivingEntity.class, area,
                target -> HomingEffect.canTarget(target, player))) {
            var hit = candidate.getBoundingBox().inflate(AIM_SLACK).clip(eye, end);
            if (hit.isEmpty()) continue;
            double distance = hit.get().distanceTo(eye);
            if (distance < bestDistance) {
                best = candidate;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static boolean hasSpotterBow(Player player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (isSpotterBow(inventory.getItem(i))) return true;
        }
        return false;
    }

    static boolean isSpotterBow(@Nullable ItemStack stack) {
        return stack != null && (stack.getItem() instanceof BowItem || stack.getItem() instanceof net.minecraft.world.item.CrossbowItem)
                && ModdedGear.netLevel(stack, SPOTTER_KEY) > 0;
    }

    @Nullable
    private UUID activeMark(ServerLevel level, Player player) {
        Mark mark = marks.get(player.getUUID());
        if (mark == null) return null;
        if (level.getGameTime() >= mark.expiresAt()) {
            marks.remove(player.getUUID());
            return null;
        }
        return mark.target();
    }

    private static void sendProgress(ServerPlayer player, int ticks) {
        PacketDistributor.sendToPlayer(player, new ProgressPayload(ticks));
    }

    // ---------------------------------------------------------------- guided arrows

    /** Arrows from a Spotter bow or crossbow, and fire charges and firework rockets from a Spotter crossbow (see BlazeChamberEffect). */
    @SubscribeEvent
    public void onArrowJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.loadedFromDisk()) return;
        boolean guided = event.getEntity() instanceof AbstractArrow arrow && !(arrow instanceof ThrownTrident)
                && isSpotterBow(arrow.getWeaponItem())
                || event.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile shot
                && !(shot instanceof AbstractArrow) && BlazeChamberEffect.spotterShot(shot);
        if (!guided || !(((net.minecraft.world.entity.projectile.Projectile) event.getEntity()).getOwner() instanceof Player owner)) return;
        UUID target = activeMark(level, owner);
        if (target == null) return;
        event.getEntity().getPersistentData().putUUID(TARGET_TAG, target);
        // Fireballs and rockets shot from a crossbow already fly without gravity
        if (event.getEntity() instanceof AbstractArrow arrow) arrow.setNoGravity(true);
    }

    // Before the tick so the arrow moves along the new heading right away
    @SubscribeEvent
    public void onArrowTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile arrow)
                || !(arrow.level() instanceof ServerLevel level)
                || !arrow.getPersistentData().hasUUID(TARGET_TAG)) return;
        // Sent back by Seeking Deflection: it's after its shooter now, not the spotted mark
        if (arrow instanceof AbstractArrow sent && SeekingDeflectionEffect.isSeeking(sent)) {
            arrow.getPersistentData().remove(TARGET_TAG);
            return;
        }

        Entity target = level.getEntity(arrow.getPersistentData().getUUID(TARGET_TAG));
        boolean stuck = arrow instanceof AbstractArrow stuckArrow && ((AbstractArrowAccessor) stuckArrow).funkysenchants$isInGround();
        if (stuck || arrow.tickCount > MAX_GUIDED_TICKS || target == null || !target.isAlive()) {
            release(arrow);
            return;
        }

        Vec3 motion = arrow.getDeltaMovement();
        double speed = motion.length();
        if (speed < 1.0E-4) return;
        Vec3 toTarget = target.getBoundingBox().getCenter().subtract(arrow.position()).normalize();
        Vec3 turned = turnToward(motion.scale(1.0 / speed), toTarget, speed / TURN_RADIUS);
        arrow.setDeltaMovement(turned.scale(speed));
        // Arrows are only synced once a second, so the client would otherwise keep drawing it flying straight
        arrow.hurtMarked = true;
    }

    /** Back to a normal arrow, falling with gravity (a fireball just flies straight on). */
    private static void release(net.minecraft.world.entity.projectile.Projectile arrow) {
        arrow.getPersistentData().remove(TARGET_TAG);
        if (arrow instanceof AbstractArrow) arrow.setNoGravity(false);
    }

    /** Rotates the unit vector {@code from} toward the unit vector {@code to} by at most {@code maxAngle} radians. */
    static Vec3 turnToward(Vec3 from, Vec3 to, double maxAngle) {
        double cos = Math.max(-1.0, Math.min(1.0, from.dot(to)));
        double angle = Math.acos(cos);
        if (angle <= maxAngle) return to;
        // The part of "to" at right angles to "from" is the way to turn
        Vec3 side = to.subtract(from.scale(cos));
        if (side.lengthSqr() < 1.0E-8) return from; // Straight behind: no way to pick, keep flying
        side = side.normalize();
        return from.scale(Math.cos(maxAngle)).add(side.scale(Math.sin(maxAngle)));
    }

    // ---------------------------------------------------------------- network

    /** How far the spyglass lock-on has got, in ticks out of {@link #LOCK_TICKS}. 0 hides the bar. */
    public record ProgressPayload(int ticks) implements CustomPacketPayload {
        public static final Type<ProgressPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "spotter_progress"));
        public static final StreamCodec<ByteBuf, ProgressPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ProgressPayload::ticks, ProgressPayload::new);

        @Override
        public Type<ProgressPayload> type() {
            return TYPE;
        }
    }

    /** The marked entity, which glows for the marking player for {@code ticks}. */
    public record MarkPayload(int entityId, int ticks) implements CustomPacketPayload {
        public static final Type<MarkPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "spotter_mark"));
        public static final StreamCodec<ByteBuf, MarkPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, MarkPayload::entityId,
                ByteBufCodecs.VAR_INT, MarkPayload::ticks,
                MarkPayload::new);

        @Override
        public Type<MarkPayload> type() {
            return TYPE;
        }
    }

    // Only run on the client, so the client-only class is never loaded on a dedicated server.
    static void handleProgress(ProgressPayload payload, IPayloadContext context) {
        SpotterClient.setProgress(payload.ticks());
    }

    static void handleMark(MarkPayload payload, IPayloadContext context) {
        SpotterClient.mark(payload.entityId(), payload.ticks());
    }
}
