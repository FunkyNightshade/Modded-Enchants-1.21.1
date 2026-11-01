package net.funky_nightshade.moddedenchants;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import io.netty.buffer.ByteBuf;

/** Tells the client to start the nausea wobble at full strength and taper it off over {@code ticks}. */
public record DisorientationWobblePayload(int ticks) implements CustomPacketPayload {
    public static final Type<DisorientationWobblePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "disorientation_wobble"));
    public static final StreamCodec<ByteBuf, DisorientationWobblePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DisorientationWobblePayload::ticks,
            DisorientationWobblePayload::new);

    @Override
    public Type<DisorientationWobblePayload> type() {
        return TYPE;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, DisorientationWobblePayload::handle);
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server.
    private static void handle(DisorientationWobblePayload payload, IPayloadContext context) {
        DisorientationWobbleClient.start(payload.ticks());
    }
}
