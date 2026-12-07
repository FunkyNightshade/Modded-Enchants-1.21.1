package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Tells a player that their thrown trident with this entity id has Tracer. Sent again every so often. */
public record TracerPayload(int tridentId) implements CustomPacketPayload {
    public static final Type<TracerPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "tracer"));
    public static final StreamCodec<ByteBuf, TracerPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TracerPayload::tridentId,
            TracerPayload::new);

    @Override
    public Type<TracerPayload> type() {
        return TYPE;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, TracerPayload::handle);
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server.
    private static void handle(TracerPayload payload, IPayloadContext context) {
        TracerClient.onTraced(payload.tridentId());
    }
}
