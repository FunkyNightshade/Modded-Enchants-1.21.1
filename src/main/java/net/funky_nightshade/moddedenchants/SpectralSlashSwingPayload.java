package net.funky_nightshade.moddedenchants;

import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import io.netty.buffer.ByteBuf;

/** Tells the server the player swung at air or a block, which the server otherwise can't tell apart from other swings. */
public record SpectralSlashSwingPayload() implements CustomPacketPayload {
    public static final Type<SpectralSlashSwingPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "spectral_slash_swing"));
    public static final StreamCodec<ByteBuf, SpectralSlashSwingPayload> STREAM_CODEC =
            StreamCodec.unit(new SpectralSlashSwingPayload());

    @Override
    public Type<SpectralSlashSwingPayload> type() {
        return TYPE;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, SpectralSlashSwingPayload::handle);
    }

    private static void handle(SpectralSlashSwingPayload payload, IPayloadContext context) {
        // Only the client ever sends this, so everything it claims has to be checked again here
        if (SpectralSlashEffect.canFire(context.player())) {
            SpectralSlashEffect.fire(context.player(), null);
            // Vanilla only resets the server's charge on hits, and a missed swing must spend it too
            context.player().resetAttackStrengthTicker();
        }
    }
}
