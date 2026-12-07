package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/**
 * Tells nearby clients to draw a Lightning Aspect chain.
 *
 * @param segments bolt endpoints in pairs: start, end, start, end...
 * @param targets  the centre of every struck target, where the smoke puffs out
 * @param arcs     targets the lightning arcs around, in pairs: centre, then (half width, half height, 0)
 */
public record LightningAspectPayload(List<Vec3> segments, List<Vec3> targets, List<Vec3> arcs)
        implements CustomPacketPayload {
    public static final Type<LightningAspectPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "lightning_aspect"));
    private static final StreamCodec<ByteBuf, Vec3> VEC3 = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Vec3::x,
            ByteBufCodecs.DOUBLE, Vec3::y,
            ByteBufCodecs.DOUBLE, Vec3::z,
            Vec3::new);
    // Bumped whenever the payload's layout changes, so mismatched clients are told rather than misreading it
    private static final String VERSION = "2";
    public static final StreamCodec<ByteBuf, LightningAspectPayload> STREAM_CODEC = StreamCodec.composite(
            VEC3.apply(ByteBufCodecs.list(512)), LightningAspectPayload::segments,
            VEC3.apply(ByteBufCodecs.list(256)), LightningAspectPayload::targets,
            VEC3.apply(ByteBufCodecs.list(512)), LightningAspectPayload::arcs,
            LightningAspectPayload::new);

    @Override
    public Type<LightningAspectPayload> type() {
        return TYPE;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(VERSION).playToClient(TYPE, STREAM_CODEC, LightningAspectPayload::handle);
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server.
    private static void handle(LightningAspectPayload payload, IPayloadContext context) {
        LightningAspectClient.start(payload);
    }
}
