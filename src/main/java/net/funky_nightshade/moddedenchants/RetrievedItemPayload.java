package net.funky_nightshade.moddedenchants;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The stack a Loyal Retriever wolf is carrying (empty once it lets go), so clients can draw it in its mouth. */
public record RetrievedItemPayload(int wolfId, ItemStack stack) implements CustomPacketPayload {
    public static final Type<RetrievedItemPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "retrieved_item"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RetrievedItemPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RetrievedItemPayload::wolfId,
            ItemStack.OPTIONAL_STREAM_CODEC, RetrievedItemPayload::stack,
            RetrievedItemPayload::new);

    @Override
    public Type<RetrievedItemPayload> type() {
        return TYPE;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, RetrievedItemPayload::handle);
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server.
    private static void handle(RetrievedItemPayload payload, IPayloadContext context) {
        RetrievedItemClient.update(payload.wolfId(), payload.stack());
    }
}
