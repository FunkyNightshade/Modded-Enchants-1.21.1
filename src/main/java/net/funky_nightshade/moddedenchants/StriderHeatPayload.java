package net.funky_nightshade.moddedenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The Strider essence's heat, in ticks of contact out of {@link StriderHeat#MAX_HEAT}, for the bar over the hotbar. */
public record StriderHeatPayload(int heat, boolean overheated) implements CustomPacketPayload {
    public static final Type<StriderHeatPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "strider_heat"));
    public static final StreamCodec<ByteBuf, StriderHeatPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, StriderHeatPayload::heat,
            ByteBufCodecs.BOOL, StriderHeatPayload::overheated,
            StriderHeatPayload::new);

    @Override
    public Type<StriderHeatPayload> type() {
        return TYPE;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, StriderHeatPayload::handle);
    }

    // Only runs on the client, so the client-only class is never loaded on a dedicated server.
    private static void handle(StriderHeatPayload payload, IPayloadContext context) {
        StriderHeatClient.update(payload.heat(), payload.overheated());
    }
}
