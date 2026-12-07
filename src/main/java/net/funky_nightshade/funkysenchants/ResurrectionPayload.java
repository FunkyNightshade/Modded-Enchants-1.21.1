package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Tells nearby clients to show the gold firework burst at the feet of a resurrected player. */
public record ResurrectionPayload(double x, double y, double z) implements CustomPacketPayload {
    public static final Type<ResurrectionPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "resurrection"));
    public static final StreamCodec<ByteBuf, ResurrectionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, ResurrectionPayload::x,
            ByteBufCodecs.DOUBLE, ResurrectionPayload::y,
            ByteBufCodecs.DOUBLE, ResurrectionPayload::z,
            ResurrectionPayload::new);

    @Override
    public Type<ResurrectionPayload> type() {
        return TYPE;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, ResurrectionPayload::handle);
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server.
    private static void handle(ResurrectionPayload payload, IPayloadContext context) {
        ResurrectionFireworkClient.spawn(payload);
    }
}
