package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.joml.Vector3f;

import java.util.List;

/**
 * Tells nearby clients a mob was severed apart: where it stood and which way it faced, which of its six parts were
 * severed (a bitmask), whether it bleeds, and how fast each part flies off.
 */
public record DismembermentPayload(int entityId, Vector3f origin, float yaw, float scale, int severed, boolean bloody,
                            List<Vector3f> velocities) implements CustomPacketPayload {
    public static final Type<DismembermentPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "dismemberment"));
    private static final StreamCodec<ByteBuf, List<Vector3f>> VELOCITIES = ByteBufCodecs.VECTOR3F.apply(ByteBufCodecs.list());
    // Seven fields, one more than StreamCodec.composite takes, so written out by hand
    public static final StreamCodec<ByteBuf, DismembermentPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                ByteBufCodecs.VAR_INT.encode(buffer, payload.entityId());
                ByteBufCodecs.VECTOR3F.encode(buffer, payload.origin());
                ByteBufCodecs.FLOAT.encode(buffer, payload.yaw());
                ByteBufCodecs.FLOAT.encode(buffer, payload.scale());
                ByteBufCodecs.VAR_INT.encode(buffer, payload.severed());
                ByteBufCodecs.BOOL.encode(buffer, payload.bloody());
                VELOCITIES.encode(buffer, payload.velocities());
            },
            buffer -> new DismembermentPayload(
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.VECTOR3F.decode(buffer),
                    ByteBufCodecs.FLOAT.decode(buffer),
                    ByteBufCodecs.FLOAT.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.BOOL.decode(buffer),
                    VELOCITIES.decode(buffer)));

    @Override
    public Type<DismembermentPayload> type() {
        return TYPE;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, DismembermentPayload::handle);
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server
    private static void handle(DismembermentPayload payload, IPayloadContext context) {
        DismembermentClient.dismember(payload);
    }
}
