package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Tells nearby clients to show the multiplier from a Gambler hit, since only the server knows the roll. */
public record GamblerHitPayload(double x, double y, double z, float multiplier) implements CustomPacketPayload {
    public static final Type<GamblerHitPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "gambler_hit"));
    public static final StreamCodec<ByteBuf, GamblerHitPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, GamblerHitPayload::x,
            ByteBufCodecs.DOUBLE, GamblerHitPayload::y,
            ByteBufCodecs.DOUBLE, GamblerHitPayload::z,
            ByteBufCodecs.FLOAT, GamblerHitPayload::multiplier,
            GamblerHitPayload::new);

    @Override
    public Type<GamblerHitPayload> type() {
        return TYPE;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, GamblerHitPayload::handle);
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server.
    private static void handle(GamblerHitPayload payload, IPayloadContext context) {
        GamblerHitParticle.spawn(payload);
    }
}
