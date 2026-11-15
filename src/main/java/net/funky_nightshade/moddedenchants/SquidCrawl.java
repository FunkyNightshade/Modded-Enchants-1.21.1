package net.funky_nightshade.moddedenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Squid essence: double-tapping sneak drops the player into the crawling pose, which holds until sneak is let go.
 * The client spots the double tap ({@link SquidCrawlClient}) and sets its own pose straight away, and tells the server
 * so everyone else sees it too.
 */
public final class SquidCrawl {
    private static final Set<UUID> CRAWLING = new HashSet<>();

    SquidCrawl() {}

    /** Sent by the client when the crawl starts or stops. */
    public record CrawlPayload(boolean crawling) implements CustomPacketPayload {
        public static final Type<CrawlPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "squid_crawl"));
        public static final StreamCodec<ByteBuf, CrawlPayload> STREAM_CODEC =
                ByteBufCodecs.BOOL.map(CrawlPayload::new, CrawlPayload::crawling);

        @Override
        public Type<CrawlPayload> type() {
            return TYPE;
        }
    }

    /** Whether the player is in a state where the crawl can start or carry on. */
    static boolean canCrawl(Player player) {
        return player.isAlive() && !player.isSpectator() && MobEssence.is(player, MobEssence.SQUID)
                && !player.getAbilities().flying && !player.isPassenger() && !player.isFallFlying();
    }

    static void handle(CrawlPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        if (payload.crawling() && canCrawl(player)) {
            player.setForcedPose(Pose.SWIMMING);
            CRAWLING.add(player.getUUID());
        } else {
            stop(player);
        }
    }

    private static void stop(ServerPlayer player) {
        // Only clears a pose this set, and the usual pose checks keep the player crawling under a low ceiling
        if (CRAWLING.remove(player.getUUID()) && player.getForcedPose() == Pose.SWIMMING) player.setForcedPose(null);
    }

    // In case the client never says it stopped, like taking the chestplate off or mounting something mid-crawl
    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !CRAWLING.contains(player.getUUID())) return;
        if (!canCrawl(player)) stop(player);
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        CRAWLING.remove(event.getEntity().getUUID());
    }

    // A respawned player is a fresh entity without the forced pose
    @SubscribeEvent
    public void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        CRAWLING.remove(event.getEntity().getUUID());
    }
}
