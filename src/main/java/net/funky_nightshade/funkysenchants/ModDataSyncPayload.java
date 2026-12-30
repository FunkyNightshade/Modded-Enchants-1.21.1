package net.funky_nightshade.funkysenchants;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.HashMap;
import java.util.Map;

/**
 * Sends the server's {@code enchant_mods}, {@code mod_drops} and {@code item_mods} data files to a player, so their client knows each
 * mod's settings and rarity. The benches draw mod cards on the client, and without this they'd only match the
 * right-click card in singleplayer. Sent when a player joins and after every {@code /reload}.
 */
public record ModDataSyncPayload(Map<ResourceLocation, String> settingsFiles,
                                 Map<ResourceLocation, String> dropFiles,
                                 Map<ResourceLocation, String> itemModFiles) implements CustomPacketPayload {
    public static final Type<ModDataSyncPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "mod_data_sync"));
    private static final StreamCodec<ByteBuf, Map<ResourceLocation, String>> FILES = ByteBufCodecs.map(
            HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.stringUtf8(1 << 18));
    public static final StreamCodec<ByteBuf, ModDataSyncPayload> STREAM_CODEC = StreamCodec.composite(
            FILES, ModDataSyncPayload::settingsFiles,
            FILES, ModDataSyncPayload::dropFiles,
            FILES, ModDataSyncPayload::itemModFiles,
            ModDataSyncPayload::new);

    @Override
    public Type<ModDataSyncPayload> type() {
        return TYPE;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, ModDataSyncPayload::handle);
    }

    // On join the event names the one player; after /reload it names none and everyone gets the new data
    static void onDatapackSync(OnDatapackSyncEvent event) {
        ModDataSyncPayload payload = new ModDataSyncPayload(
                toStrings(ModSettingsManager.files()), toStrings(ModDropTableManager.files()),
                toStrings(ItemMods.files()));
        ServerPlayer player = event.getPlayer();
        if (player != null) {
            PacketDistributor.sendToPlayer(player, payload);
        } else {
            for (ServerPlayer each : event.getPlayerList().getPlayers()) {
                PacketDistributor.sendToPlayer(each, payload);
            }
        }
    }

    private static void handle(ModDataSyncPayload payload, IPayloadContext context) {
        // In singleplayer (or for the LAN host) the client shares the server's data already
        if (context.connection().isMemoryConnection()) return;
        context.enqueueWork(() -> {
            ModSettingsManager.load(toJson(payload.settingsFiles()));
            ModDropTableManager.load(toJson(payload.dropFiles()));
            ItemMods.load(toJson(payload.itemModFiles()), context.player().registryAccess());
        });
    }

    private static Map<ResourceLocation, String> toStrings(Map<ResourceLocation, JsonElement> files) {
        Map<ResourceLocation, String> result = new HashMap<>();
        files.forEach((id, json) -> result.put(id, json.toString()));
        return result;
    }

    private static Map<ResourceLocation, JsonElement> toJson(Map<ResourceLocation, String> files) {
        Map<ResourceLocation, JsonElement> result = new HashMap<>();
        files.forEach((id, json) -> result.put(id, JsonParser.parseString(json)));
        return result;
    }
}
