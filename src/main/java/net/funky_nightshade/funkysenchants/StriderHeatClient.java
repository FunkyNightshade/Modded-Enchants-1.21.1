package net.funky_nightshade.funkysenchants;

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
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Draws the Strider essence's heat tolerance in place of the experience bar while it isn't full. The bar shows the
 * time left and shifts from yellow through orange to red as it runs down, then stays red while overheated.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class StriderHeatClient {
    private static final ResourceLocation BACKGROUND_SPRITE =
            ResourceLocation.withDefaultNamespace("hud/experience_bar_background");
    private static final int WIDTH = 182;
    private static final int HEIGHT = 5;
    private static final int YELLOW = 0xFFFFD83A;
    private static final int ORANGE = 0xFFFF8C1A;
    private static final int RED = 0xFFD8261C;

    private static int heat;
    private static boolean overheated;

    private StriderHeatClient() {}

    static void update(int newHeat, boolean newOverheated) {
        heat = newHeat;
        overheated = newOverheated;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        update(0, false);
    }

    @SubscribeEvent
    public static void onRenderLayer(RenderGuiLayerEvent.Pre event) {
        boolean bar = event.getName().equals(VanillaGuiLayers.EXPERIENCE_BAR);
        if (!bar && !event.getName().equals(VanillaGuiLayers.EXPERIENCE_LEVEL)) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        // Same conditions as the vanilla bar, plus a heat bar to show; a horse's jump meter takes this spot instead
        if (heat <= 0 || player == null || minecraft.gameMode == null || !minecraft.gameMode.hasExperience()
                || player.jumpableVehicle() != null || !MobEssence.is(player, MobEssence.STRIDER)) return;

        // The level number would sit on top of the heat bar, so it's hidden along with the experience bar
        event.setCanceled(true);
        if (bar) render(event.getGuiGraphics());
    }

    private static void render(GuiGraphics graphics) {
        int x = graphics.guiWidth() / 2 - 91;
        int y = graphics.guiHeight() - 32 + 3;
        float used = Mth.clamp((float) heat / StriderHeat.MAX_HEAT, 0.0F, 1.0F);
        // While overheated the heat cools from full, so the bar fills back up as it recharges
        int filled = Math.round((1.0F - used) * WIDTH);
        int color = overheated ? overheatedPulse() : colorFor(used);

        RenderSystem.enableBlend();
        graphics.blitSprite(BACKGROUND_SPRITE, x, y, WIDTH, HEIGHT);
        RenderSystem.disableBlend();
        if (filled <= 2) return;

        // Inset by a pixel like the vanilla progress sprite, with a lit top edge and a shaded bottom edge
        int right = x + filled;
        graphics.fill(x + 1, y + 1, right - 1, y + HEIGHT - 1, color);
        graphics.fill(x + 1, y + 1, right - 1, y + 2, lighten(color, 0.35F));
        graphics.fill(x + 1, y + HEIGHT - 2, right - 1, y + HEIGHT - 1, darken(color, 0.3F));
    }

    /** Yellow with the bar full, orange halfway, red when it's about to run out. */
    private static int colorFor(float used) {
        return used < 0.5F
                ? FastColor.ARGB32.lerp(used * 2.0F, YELLOW, ORANGE)
                : FastColor.ARGB32.lerp((used - 0.5F) * 2.0F, ORANGE, RED);
    }

    /** Red that throbs once a second, so an overheated bar can't be mistaken for one that's nearly out. */
    private static int overheatedPulse() {
        float phase = (float) (System.currentTimeMillis() % 1000L) / 1000.0F;
        float strength = 0.5F + 0.5F * Mth.sin(phase * Mth.TWO_PI);
        return FastColor.ARGB32.lerp(strength, darken(RED, 0.5F), RED);
    }

    static int lighten(int color, float amount) {
        return FastColor.ARGB32.lerp(amount, color, 0xFFFFFFFF);
    }

    static int darken(int color, float amount) {
        return FastColor.ARGB32.lerp(amount, color, 0xFF000000);
    }
}
