package net.funky_nightshade.moddedenchants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Pose;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Spots the Squid essence's double-tapped sneak and holds the crawl until sneak is released. The pose is set here
 * straight away so the crawl feels instant, and the server is told so other players see it.
 */
@EventBusSubscriber(modid = ModdedEnchants.MODID, value = Dist.CLIENT)
public final class SquidCrawlClient {
    /** The most ticks allowed between the two presses of a double tap, the same window as double-tap sprinting. */
    private static final int DOUBLE_TAP_TICKS = 7;

    private static boolean crawling;
    private static boolean wasDown;
    private static int ticks;
    private static int lastPress = -DOUBLE_TAP_TICKS - 1;
    private static LocalPlayer lastPlayer;

    private SquidCrawlClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ticks++;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player != lastPlayer) {
            // A new player entity (rejoining, respawning, changing dimension) starts out standing
            lastPlayer = player;
            crawling = false;
            wasDown = false;
        }
        if (player == null) return;

        boolean down = minecraft.options.keyShift.isDown();
        boolean able = SquidCrawl.canCrawl(player);
        if (crawling) {
            if (!down || !able) stop(player);
        } else if (down && !wasDown && able) {
            if (ticks - lastPress <= DOUBLE_TAP_TICKS) {
                start(player);
            } else {
                lastPress = ticks;
            }
        }
        wasDown = down;
    }

    private static void start(LocalPlayer player) {
        crawling = true;
        lastPress = -DOUBLE_TAP_TICKS - 1;
        player.setForcedPose(Pose.SWIMMING);
        PacketDistributor.sendToServer(new SquidCrawl.CrawlPayload(true));
    }

    private static void stop(LocalPlayer player) {
        crawling = false;
        if (player.getForcedPose() == Pose.SWIMMING) player.setForcedPose(null);
        PacketDistributor.sendToServer(new SquidCrawl.CrawlPayload(false));
    }
}
