package net.funky_nightshade.moddedenchants;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Shows the Enderman essence's teleport and the Silverfish essence's sniff recharging in place of the experience bar,
 * the same way the Strider and Ghast bars work. It fills back up from empty as the ability recharges, with a purple
 * gradient for the Enderman and a grayscale one for the Silverfish, and goes away once ready.
 * The server sends the cooldown when it starts and the client counts it down.
 */
@EventBusSubscriber(modid = ModdedEnchants.MODID, value = Dist.CLIENT)
public final class EnderTeleportBarClient {
    private static final ResourceLocation BACKGROUND_SPRITE =
            ResourceLocation.withDefaultNamespace("hud/experience_bar_background");
    private static final int WIDTH = 182;
    private static final int HEIGHT = 5;
    private static final int DARK_PURPLE = 0xFF4B0F8C;
    private static final int LIGHT_PURPLE = 0xFFE07BFF;
    private static final int DARK_GRAY = 0xFF2E2E2E;
    private static final int LIGHT_GRAY = 0xFFE6E6E6;

    private static int remaining;
    private static int total;

    private EnderTeleportBarClient() {}

    static void start(int newRemaining, int newTotal) {
        remaining = newRemaining;
        total = Math.max(1, newTotal);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        remaining = 0;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        // Paused singleplayer stops the server's cooldown too
        if (remaining > 0 && !Minecraft.getInstance().isPaused()) remaining--;
    }

    @SubscribeEvent
    public static void onRenderLayer(RenderGuiLayerEvent.Pre event) {
        boolean bar = event.getName().equals(VanillaGuiLayers.EXPERIENCE_BAR);
        if (!bar && !event.getName().equals(VanillaGuiLayers.EXPERIENCE_LEVEL)) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        // Same conditions as the other essence bars: only while recharging, and a horse's jump meter wins the spot
        if (remaining <= 0 || player == null || minecraft.gameMode == null || !minecraft.gameMode.hasExperience()
                || player.jumpableVehicle() != null) return;
        MobEssence essence = MobEssence.of(player);
        if (!MobEssenceAbilities.usesCooldownBar(essence)) return;

        event.setCanceled(true);
        if (bar) {
            boolean silverfish = essence == MobEssence.SILVERFISH;
            render(event.getGuiGraphics(), remaining, total,
                    silverfish ? DARK_GRAY : DARK_PURPLE, silverfish ? LIGHT_GRAY : LIGHT_PURPLE);
        }
    }

    /** A recharge bar in the experience bar's spot, filling from empty as {@code remaining} counts down. */
    static void render(GuiGraphics graphics, int remaining, int total, int dark, int light) {
        int x = graphics.guiWidth() / 2 - 91;
        int y = graphics.guiHeight() - 32 + 3;
        float recharged = 1.0F - Mth.clamp((float) remaining / Math.max(1, total), 0.0F, 1.0F);
        int filled = Math.round(recharged * WIDTH);

        RenderSystem.enableBlend();
        graphics.blitSprite(BACKGROUND_SPRITE, x, y, WIDTH, HEIGHT);
        RenderSystem.disableBlend();
        if (filled <= 2) return;

        // Dark at the left to light at the right, shaded like the other bars
        for (int column = 1; column < filled - 1; column++) {
            int color = FastColor.ARGB32.lerp((float) column / (WIDTH - 1), dark, light);
            int left = x + column;
            graphics.fill(left, y + 1, left + 1, y + HEIGHT - 1, color);
            graphics.fill(left, y + 1, left + 1, y + 2, StriderHeatClient.lighten(color, 0.35F));
            graphics.fill(left, y + HEIGHT - 2, left + 1, y + HEIGHT - 1, StriderHeatClient.darken(color, 0.3F));
        }
    }
}
