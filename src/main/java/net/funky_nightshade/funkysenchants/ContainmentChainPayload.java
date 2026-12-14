package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Tells clients near a Containment box that its chains set out for a creature (its entity id) or are drawn back (-1).
 * Not a block event: those carry their value in one byte, which cuts any entity id over 255 down to another entity's.
 */
public record ContainmentChainPayload(BlockPos pos, int entityId) implements CustomPacketPayload {
    public static final Type<ContainmentChainPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "containment_chain"));
    public static final StreamCodec<ByteBuf, ContainmentChainPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ContainmentChainPayload::pos,
            ByteBufCodecs.VAR_INT, ContainmentChainPayload::entityId,
            ContainmentChainPayload::new);

    @Override
    public Type<ContainmentChainPayload> type() {
        return TYPE;
    }

    /** Sends the box's chains out for this creature (or draws them back, for -1) to everyone who can see the box. */
    static void send(ServerLevel level, BlockPos pos, int entityId) {
        PacketDistributor.sendToPlayersTrackingChunk(level, new ChunkPos(pos), new ContainmentChainPayload(pos, entityId));
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, ContainmentChainPayload::handle);
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server.
    private static void handle(ContainmentChainPayload payload, IPayloadContext context) {
        ContainmentChains.onChain(payload.pos(), payload.entityId());
    }
}
