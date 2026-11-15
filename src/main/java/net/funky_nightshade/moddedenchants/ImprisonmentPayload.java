package net.funky_nightshade.moddedenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Tells nearby clients (and the target, if it's a player) that an entity has been chained down, so they can draw the
 * chains and, for the target's own client, hold the camera.
 *
 * @param x, y, z where it was standing, which the chains are staked into the ground around
 * @param chains  how many chains to draw, 2 to 5
 * @param seed    shapes where the chains go, so everyone sees the same ones
 */
public record ImprisonmentPayload(int entityId, double x, double y, double z, int ticks, int chains, long seed)
        implements CustomPacketPayload {
    public static final Type<ImprisonmentPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "imprisonment"));
    // Seven fields is one more than StreamCodec.composite takes
    public static final StreamCodec<ByteBuf, ImprisonmentPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeInt(payload.entityId());
                buf.writeDouble(payload.x());
                buf.writeDouble(payload.y());
                buf.writeDouble(payload.z());
                buf.writeInt(payload.ticks());
                buf.writeByte(payload.chains());
                buf.writeLong(payload.seed());
            },
            buf -> new ImprisonmentPayload(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readInt(), buf.readByte(), buf.readLong()));

    @Override
    public Type<ImprisonmentPayload> type() {
        return TYPE;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, ImprisonmentPayload::handle);
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server.
    private static void handle(ImprisonmentPayload payload, IPayloadContext context) {
        ImprisonmentClient.start(payload);
    }
}
