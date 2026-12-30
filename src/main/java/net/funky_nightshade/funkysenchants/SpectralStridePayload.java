package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Spectral Stride's stamina, from 0 (empty) to 1 (full), for the bar over the hotbar. */
public record SpectralStridePayload(float stamina) implements CustomPacketPayload {
    public static final Type<SpectralStridePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "spectral_stride"));
    public static final StreamCodec<ByteBuf, SpectralStridePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, SpectralStridePayload::stamina,
            SpectralStridePayload::new);

    @Override
    public Type<SpectralStridePayload> type() {
        return TYPE;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, SpectralStridePayload::handle);
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server.
    private static void handle(SpectralStridePayload payload, IPayloadContext context) {
        SpectralStrideBarClient.update(payload.stamina());
    }
}
