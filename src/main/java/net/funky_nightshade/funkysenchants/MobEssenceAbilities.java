package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Mob Essence ability key: Enderman teleport, Ghast fireball, Squid ink and Silverfish ore sniffing fire on a press. The Guardian
 * beam is held: it locks onto a target and hits like a guardian's once it has charged.
 */
public final class MobEssenceAbilities {
    private static final double TELEPORT_RANGE = 32.0;
    private static final double INK_RADIUS = 4.0;
    private static final int INK_SPEED_TICKS = 100;
    private static final double[] INK_WAVE_HEIGHTS = {0.3, 0.9, 1.5};
    private static final int INK_WAVE_PARTICLES = 48;
    // Ink particles slow down quickly, so this carries them out about to the edge of the radius
    private static final double INK_WAVE_SPEED = 0.55;
    private static final int INK_BLINDNESS_TICKS = 100;
    private static final double BEAM_LOCK_RANGE = 16.0;
    // A locked beam holds a little past the lock-on range, so a target stepping back doesn't break it instantly
    private static final double BEAM_HOLD_RANGE = 20.0;
    /** Same charge time as a guardian's beam. */
    public static final int BEAM_CHARGE_TICKS = 80;
    private static final float BEAM_MAGIC_DAMAGE = 1.0F;
    private static final float BEAM_HARD_BONUS = 2.0F;
    private static final float BEAM_HIT_DAMAGE = 6.0F;

    private static final Map<UUID, Long> READY_AT = new HashMap<>();
    private static final Map<UUID, Long> SOUND_READY_AT = new HashMap<>();
    private static final int SOUND_COOLDOWN_TICKS = 20;
    private static final Map<UUID, Beam> BEAMS = new HashMap<>();

    private static final class Beam {
        final int targetId;
        int ticks;

        Beam(int targetId) {
            this.targetId = targetId;
        }
    }

    MobEssenceAbilities() {}

    /** Sent by the client when the ability key is pressed. */
    public record UsePayload() implements CustomPacketPayload {
        public static final Type<UsePayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "mob_essence_ability"));
        public static final StreamCodec<ByteBuf, UsePayload> STREAM_CODEC = StreamCodec.unit(new UsePayload());

        @Override
        public Type<UsePayload> type() {
            return TYPE;
        }
    }

    /** Sent by a Guardian essence client when the ability key goes down or up. */
    public record BeamKeyPayload(boolean held) implements CustomPacketPayload {
        public static final Type<BeamKeyPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "guardian_beam_key"));
        public static final StreamCodec<ByteBuf, BeamKeyPayload> STREAM_CODEC =
                ByteBufCodecs.BOOL.map(BeamKeyPayload::new, BeamKeyPayload::held);

        @Override
        public Type<BeamKeyPayload> type() {
            return TYPE;
        }
    }

    /** Tells clients a player's guardian beam locked onto a target, or stopped (target -1). */
    public record BeamPayload(int playerId, int targetId) implements CustomPacketPayload {
        public static final Type<BeamPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "guardian_beam"));
        public static final StreamCodec<ByteBuf, BeamPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, BeamPayload::playerId,
                ByteBufCodecs.VAR_INT, BeamPayload::targetId,
                BeamPayload::new);

        @Override
        public Type<BeamPayload> type() {
            return TYPE;
        }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(UsePayload.TYPE, UsePayload.STREAM_CODEC, MobEssenceAbilities::handleUse);
        registrar.playToServer(BeamKeyPayload.TYPE, BeamKeyPayload.STREAM_CODEC, MobEssenceAbilities::handleBeamKey);
        registrar.playToServer(SquidCrawl.CrawlPayload.TYPE, SquidCrawl.CrawlPayload.STREAM_CODEC, SquidCrawl::handle);
        registrar.playToServer(SummonerEffect.UsePayload.TYPE, SummonerEffect.UsePayload.STREAM_CODEC,
                SummonerEffect::handleUse);
        registrar.playToClient(BeamPayload.TYPE, BeamPayload.STREAM_CODEC, MobEssenceAbilities::handleBeam);
        registrar.playToClient(CooldownBarPayload.TYPE, CooldownBarPayload.STREAM_CODEC,
                MobEssenceAbilities::handleCooldownBar);
        registrar.playToClient(DestructiveSneakEffect.CooldownPayload.TYPE,
                DestructiveSneakEffect.CooldownPayload.STREAM_CODEC, DestructiveSneakEffect::handleCooldown);
        registrar.playToClient(SpotterEffect.ProgressPayload.TYPE, SpotterEffect.ProgressPayload.STREAM_CODEC,
                SpotterEffect::handleProgress);
        registrar.playToClient(SpotterEffect.MarkPayload.TYPE, SpotterEffect.MarkPayload.STREAM_CODEC,
                SpotterEffect::handleMark);
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server.
    private static void handleBeam(BeamPayload payload, IPayloadContext context) {
        MobEssenceClient.onBeam(payload.playerId(), payload.targetId());
    }

    private static int cooldownTicks(MobEssence essence) {
        return switch (essence) {
            case ENDERMAN -> 200;
            case GHAST, GUARDIAN -> 300;
            case SQUID -> 300;
            case SILVERFISH -> 500;
            default -> 0;
        };
    }

    /** True if the ability is ready; otherwise tells the player how long is left. */
    private static boolean isReady(ServerPlayer player) {
        long now = player.serverLevel().getGameTime();
        long readyAt = READY_AT.getOrDefault(player.getUUID(), 0L);
        if (now >= readyAt) return true;
        MobEssence essence = MobEssence.of(player);
        if (usesCooldownBar(essence)) {
            // The recharge bar shows this instead of a message. Resent here in case the client lost track of it,
            // like after rejoining while it was still recharging.
            sendCooldownBar(player, (int) (readyAt - now), cooldownTicks(essence));
        } else {
            player.displayClientMessage(Component.translatable(
                    "message.funkysenchants.ability_cooldown", (readyAt - now + 19) / 20), true);
        }
        return false;
    }

    private static void startCooldown(ServerPlayer player, MobEssence essence) {
        READY_AT.put(player.getUUID(), player.serverLevel().getGameTime() + cooldownTicks(essence));
        if (usesCooldownBar(essence)) sendCooldownBar(player, cooldownTicks(essence), cooldownTicks(essence));
    }

    /** Essences whose recharge shows as a bar in place of the experience bar, rather than a message. */
    static boolean usesCooldownBar(@Nullable MobEssence essence) {
        return essence == MobEssence.ENDERMAN || essence == MobEssence.SILVERFISH;
    }

    private static void sendCooldownBar(ServerPlayer player, int remaining, int total) {
        PacketDistributor.sendToPlayer(player, new CooldownBarPayload(remaining, total));
    }

    /** Starts the Enderman or Silverfish essence's recharge bar on the client, in ticks left out of the full cooldown. */
    public record CooldownBarPayload(int remaining, int total) implements CustomPacketPayload {
        public static final Type<CooldownBarPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "ability_cooldown_bar"));
        public static final StreamCodec<ByteBuf, CooldownBarPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, CooldownBarPayload::remaining,
                ByteBufCodecs.VAR_INT, CooldownBarPayload::total,
                CooldownBarPayload::new);

        @Override
        public Type<CooldownBarPayload> type() {
            return TYPE;
        }
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server.
    private static void handleCooldownBar(CooldownBarPayload payload, IPayloadContext context) {
        EnderTeleportBarClient.start(payload.remaining(), payload.total());
    }

    private static void handleUse(UsePayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()) return;
        MobEssence essence = MobEssence.of(player);
        if (essence == null || essence == MobEssence.GUARDIAN) return;
        if (!essence.hasAbility()) {
            playCreatureSound(player, essence);
            return;
        }
        if (!isReady(player)) return;

        boolean used = switch (essence) {
            case ENDERMAN -> teleport(player);
            case GHAST -> fireball(player);
            case SQUID -> ink(player);
            case SILVERFISH -> SilverfishSniff.sniff(player);
            default -> false;
        };
        if (used) startCooldown(player, essence);
    }

    // ---------------------------------------------------------------- creature sounds

    /**
     * Essences without an ability make their creature's sound on the ability key instead, heard by everyone nearby.
     * A short cooldown stops holding the key from spamming it, with no message since nothing is recharging.
     */
    private static void playCreatureSound(ServerPlayer player, MobEssence essence) {
        long now = player.serverLevel().getGameTime();
        if (now < SOUND_READY_AT.getOrDefault(player.getUUID(), 0L)) return;
        SoundEvent sound = creatureSound(essence);
        if (sound == null) return;
        SOUND_READY_AT.put(player.getUUID(), now + SOUND_COOLDOWN_TICKS);
        // The same pitch variation mobs use for their own ambient sounds
        float pitch = (player.getRandom().nextFloat() - player.getRandom().nextFloat()) * 0.2F + 1.0F;
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS,
                1.0F, pitch);
    }

    @Nullable
    private static SoundEvent creatureSound(MobEssence essence) {
        return switch (essence) {
            case PIGLIN -> SoundEvents.PIGLIN_AMBIENT;
            case SKELETON -> SoundEvents.SKELETON_AMBIENT;
            case ZOMBIE -> SoundEvents.ZOMBIE_AMBIENT;
            case CHICKEN -> SoundEvents.CHICKEN_AMBIENT;
            // Iron golems have no idle sound, so the swing of their attack stands in
            case IRON_GOLEM -> SoundEvents.IRON_GOLEM_ATTACK;
            case PILLAGER -> SoundEvents.PILLAGER_AMBIENT;
            case CAT -> SoundEvents.CAT_AMBIENT;
            // Mooshrooms use the cow's sounds
            case COW, MOOSHROOM -> SoundEvents.COW_AMBIENT;
            case DOLPHIN -> SoundEvents.DOLPHIN_AMBIENT;
            case WITHER_SKELETON -> SoundEvents.WITHER_SKELETON_AMBIENT;
            case SPIDER -> SoundEvents.SPIDER_AMBIENT;
            case WOLF -> SoundEvents.WOLF_AMBIENT;
            case STRIDER -> SoundEvents.STRIDER_AMBIENT;
            case WITCH -> SoundEvents.WITCH_AMBIENT;
            case SNIFFER -> SoundEvents.SNIFFER_IDLE;
            case FOX -> SoundEvents.FOX_AMBIENT;
            case SHULKER -> SoundEvents.SHULKER_AMBIENT;
            default -> null;
        };
    }

    // ---------------------------------------------------------------- guardian beam

    private static void handleBeamKey(BeamKeyPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        if (!payload.held()) {
            stopBeam(player);
            return;
        }
        if (BEAMS.containsKey(player.getUUID()) || !player.isAlive() || player.isSpectator()
                || !MobEssence.is(player, MobEssence.GUARDIAN) || !isReady(player)) return;

        LivingEntity target = findTarget(player, BEAM_LOCK_RANGE);
        if (target == null) {
            player.displayClientMessage(Component.translatable("message.funkysenchants.ability_no_target"), true);
            return;
        }
        BEAMS.put(player.getUUID(), new Beam(target.getId()));
        broadcastBeam(player, target.getId());
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GUARDIAN_ATTACK,
                SoundSource.PLAYERS, 1.0F, 1.0F);
    }

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Beam beam = BEAMS.get(player.getUUID());
        if (beam == null) return;

        Entity entity = player.serverLevel().getEntity(beam.targetId);
        if (!(entity instanceof LivingEntity target) || !target.isAlive() || !player.isAlive()
                || !MobEssence.is(player, MobEssence.GUARDIAN) || !player.hasLineOfSight(target)
                || player.distanceTo(target) > BEAM_HOLD_RANGE) {
            stopBeam(player);
            return;
        }

        if (++beam.ticks < BEAM_CHARGE_TICKS) return;
        // A guardian's hit: magic damage that's stronger on Hard, then its regular attack
        float magic = BEAM_MAGIC_DAMAGE;
        if (player.serverLevel().getDifficulty() == Difficulty.HARD) magic += BEAM_HARD_BONUS;
        target.hurt(player.damageSources().indirectMagic(player, player), magic);
        target.hurt(player.damageSources().playerAttack(player), BEAM_HIT_DAMAGE);
        stopBeam(player);
        startCooldown(player, MobEssence.GUARDIAN);
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        BEAMS.remove(event.getEntity().getUUID());
    }

    private static void stopBeam(ServerPlayer player) {
        if (BEAMS.remove(player.getUUID()) != null) broadcastBeam(player, -1);
    }

    private static void broadcastBeam(ServerPlayer player, int targetId) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new BeamPayload(player.getId(), targetId));
    }

    // ---------------------------------------------------------------- press abilities

    /** Teleports to where the player is looking, landing on the ground below like an enderman. */
    private static boolean teleport(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        BlockHitResult hit = level.clip(new ClipContext(
                eye, eye.add(look.scale(TELEPORT_RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 target = hit.getLocation();
        if (hit.getType() == HitResult.Type.BLOCK) {
            // Stand on top of a floor, otherwise stop just short of the wall
            target = hit.getDirection() == net.minecraft.core.Direction.UP
                    ? target : target.subtract(look.scale(0.6));
        }

        Vec3 from = player.position();
        // A fall in progress carries through the teleport, so it can't be used to dodge fall damage
        float fallDistance = player.fallDistance;
        double distance = target.distanceTo(eye);
        for (double back = 0.0; back < distance; back += 1.0) {
            Vec3 attempt = target.subtract(look.scale(back));
            if (player.randomTeleport(attempt.x, attempt.y, attempt.z, true)) {
                player.fallDistance = fallDistance;
                level.playSound(null, from.x, from.y, from.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 1.0F);
                player.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 1.0F);
                return true;
            }
        }
        return false;
    }

    private static boolean fireball(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 look = player.getViewVector(1.0F);
        LargeFireball fireball = new LargeFireball(level, player, look, 1);
        Vec3 start = player.getEyePosition().add(look.scale(1.5));
        fireball.setPos(start.x, start.y - 0.25, start.z);
        level.addFreshEntity(fireball);
        float pitch = (player.getRandom().nextFloat() - player.getRandom().nextFloat()) * 0.2F + 1.0F;
        // A ghast's attack: its screech and the shot
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GHAST_WARN,
                SoundSource.PLAYERS, 3.0F, pitch);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GHAST_SHOOT,
                SoundSource.PLAYERS, 3.0F, pitch);
        return true;
    }

    /** A wave of ink bursting out around the player, blinding everything else within a few blocks. */
    private static boolean ink(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        // Rings of ink at a few heights, each particle sent flying outwards so the wave spreads to the edge
        for (double height : INK_WAVE_HEIGHTS) {
            double y = player.getY() + height;
            for (int i = 0; i < INK_WAVE_PARTICLES; i++) {
                double angle = Math.PI * 2.0 * i / INK_WAVE_PARTICLES;
                double dx = Math.cos(angle);
                double dz = Math.sin(angle);
                // With a count of 0, the offsets are the particle's direction and the speed scales it
                level.sendParticles(ParticleTypes.SQUID_INK, player.getX() + dx * 0.5, y, player.getZ() + dz * 0.5,
                        0, dx, 0.0, dz, INK_WAVE_SPEED);
            }
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SQUID_SQUIRT,
                SoundSource.PLAYERS, 1.5F, 0.8F);

        AABB area = player.getBoundingBox().inflate(INK_RADIUS);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area, entity -> entity != player
                && entity.isAlive() && !entity.isSpectator() && entity.distanceTo(player) <= INK_RADIUS)) {
            target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, INK_BLINDNESS_TICKS), player);
        }
        // A squid jets away from its ink
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, INK_SPEED_TICKS, 0), player);
        return true;
    }

    /** The first living thing in the player's line of sight, not behind a block. */
    @Nullable
    private static LivingEntity findTarget(ServerPlayer player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        Vec3 end = player.level().clip(new ClipContext(
                eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
        AABB area = player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, area,
                entity -> entity instanceof LivingEntity && entity.isPickable() && !entity.isSpectator(),
                eye.distanceToSqr(end));
        Entity entity = hit == null ? null : hit.getEntity();
        return entity instanceof LivingEntity living ? living : null;
    }
}
