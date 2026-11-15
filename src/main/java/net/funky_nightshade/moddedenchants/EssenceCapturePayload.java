package net.funky_nightshade.moddedenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Tells nearby clients to draw essence tendrils from a killed mob to the player who captured it. */
public record EssenceCapturePayload(double x, double y, double z, int playerId, int tendrils, int duration)
        implements CustomPacketPayload {
    public static final Type<EssenceCapturePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "essence_capture"));
    public static final StreamCodec<ByteBuf, EssenceCapturePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, EssenceCapturePayload::x,
            ByteBufCodecs.DOUBLE, EssenceCapturePayload::y,
            ByteBufCodecs.DOUBLE, EssenceCapturePayload::z,
            ByteBufCodecs.VAR_INT, EssenceCapturePayload::playerId,
            ByteBufCodecs.VAR_INT, EssenceCapturePayload::tendrils,
            ByteBufCodecs.VAR_INT, EssenceCapturePayload::duration,
            EssenceCapturePayload::new);

    @Override
    public Type<EssenceCapturePayload> type() {
        return TYPE;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, EssenceCapturePayload::handle);
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server.
    private static void handle(EssenceCapturePayload payload, IPayloadContext context) {
        MobEssenceClient.spawnTendrils(payload);
    }
}
