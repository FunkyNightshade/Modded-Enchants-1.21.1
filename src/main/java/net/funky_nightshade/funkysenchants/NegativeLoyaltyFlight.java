package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Negative Loyalty's long pulls. Vanilla's entity motion packet cuts every axis of a velocity off at 3.9 blocks per
 * tick, which with the air's drag caps a push at about 40 blocks. Rather than change that packet (for every entity, and
 * every other mod), the pull is sent in its own message, which only this mod's client reads: where the trident is and
 * how fast to fly. The client works out the launch itself, from where the player really is.
 * <p>
 * The flight hurts like an elytra's when it hits a wall: the thrower's client, the only side that moves them, sees
 * the hit and reports the speed it lost, and the server deals the damage (accepted only during a pull's flight).
 */
public final class NegativeLoyaltyFlight {
    /**
     * The fastest launch, in blocks per tick (the velocity's full length). The server turns a player back if they
     * move more than 10 blocks in a tick, so it stays under that.
     */
    static final double MAX_LAUNCH_SPEED = 9.0;
    /** How long after a launch the server takes wall hits from that flight. */
    private static final int FLIGHT_TICKS = 80;
    /** No hit can lose more speed than the fastest launch: the most damage one can do, as an elytra works it out. */
    private static final float MAX_IMPACT_DAMAGE = (float) (MAX_LAUNCH_SPEED * 10.0 - 3.0);

    /** Each player in a pull's flight, and the game time it's over by. */
    private static final Map<ServerPlayer, Long> FLYING_UNTIL = new WeakHashMap<>();

    private NegativeLoyaltyFlight() {}

    /** Whether this player's client knows the launch message (so the long pull works for them). */
    static boolean canLaunch(ServerPlayer player) {
        return player.connection.hasChannel(LaunchPayload.TYPE);
    }

    /**
     * Starts a pull to {@code target} at about {@code speed} blocks per tick, and listens for wall hits. The player's
     * client does the hop and the launch: only it knows exactly where the player is and whether they're on the ground
     * (the server hears a tick or two late), and a launch worked out from the wrong spot misses.
     */
    static void start(ServerPlayer player, Vec3 target, double speed) {
        FLYING_UNTIL.put(player, player.level().getGameTime() + TaintedNegativeEffects.PULL_HOP_WAIT_TICKS
                + FLIGHT_TICKS);
        PacketDistributor.sendToPlayer(player, new LaunchPayload(target.x, target.y, target.z, speed));
    }

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(LaunchPayload.TYPE, LaunchPayload.STREAM_CODEC, LaunchPayload::handle);
        registrar.playToServer(ImpactPayload.TYPE, ImpactPayload.STREAM_CODEC, ImpactPayload::handle);
    }

    /** Server to client: where the trident is (x, y, z) and how fast to fly there on average. */
    public record LaunchPayload(double x, double y, double z, double speed) implements CustomPacketPayload {
        public static final Type<LaunchPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "negative_loyalty_launch"));
        public static final StreamCodec<ByteBuf, LaunchPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, LaunchPayload::x, ByteBufCodecs.DOUBLE, LaunchPayload::y,
                ByteBufCodecs.DOUBLE, LaunchPayload::z, ByteBufCodecs.DOUBLE, LaunchPayload::speed,
                LaunchPayload::new);

        @Override
        public Type<LaunchPayload> type() {
            return TYPE;
        }

        // Only runs on the client, so the client-only class is never loaded on a dedicated server.
        private static void handle(LaunchPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> NegativeLoyaltyFlightClient.start(
                    new Vec3(payload.x(), payload.y(), payload.z()), payload.speed()));
        }
    }

    /** Client to server: the flight hit a wall, doing this much damage the way an elytra works it out. */
    public record ImpactPayload(float damage) implements CustomPacketPayload {
        public static final Type<ImpactPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "negative_loyalty_impact"));
        public static final StreamCodec<ByteBuf, ImpactPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, ImpactPayload::damage, ImpactPayload::new);

        @Override
        public Type<ImpactPayload> type() {
            return TYPE;
        }

        private static void handle(ImpactPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player) || !player.isAlive()) return;
                Long until = FLYING_UNTIL.get(player);
                if (until == null || player.level().getGameTime() > until) return;
                float damage = Math.min(payload.damage(), MAX_IMPACT_DAMAGE);
                if (!(damage > 0)) return; // (also turns away NaN)
                var sounds = player.getFallSounds();
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        damage > 4 ? sounds.big() : sounds.small(), SoundSource.PLAYERS, 1.0F, 1.0F);
                player.hurt(player.damageSources().flyIntoWall(), damage);
            });
        }
    }
}
