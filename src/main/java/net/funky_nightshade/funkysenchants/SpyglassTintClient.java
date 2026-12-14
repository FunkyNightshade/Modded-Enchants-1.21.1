package net.funky_nightshade.funkysenchants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * A spyglass with lenses in it (see {@link SpyglassLenses}) shows their colour as a small see-through square: over the
 * glass end of its icon, over both glass ends of the spyglass in hand (or on the ground, or in a frame), and, looking
 * through it, over the middle of the lens, inside the spyglass's ring.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class SpyglassTintClient {
    /** How strongly the zoomed view's square takes the tint, 0 to 255. */
    private static final int VIEW_ALPHA = 0x50;
    /** How strongly the icon's square does. */
    private static final int ICON_ALPHA = 0x90;
    /** How strongly the held spyglass's glass ends do. */
    private static final int HELD_ALPHA = 0x90;
    /**
     * The square's side, as a share of the scope's size: the whole of its clear window, which is square, running from
     * about pixel 18 to 238 of the 256 px scope texture (its edge fades out over pixels 16 to 19).
     */
    private static final float VIEW_SQUARE = 0.86F;
    /** The icon's glass end: a 4 x 4 patch from (10, 2) on the 16 x 16 sprite. */
    private static final int ICON_X = 10, ICON_Y = 2, ICON_SIZE = 4;

    private SpyglassTintClient() {}

    // After the camera overlays (the spyglass's ring among them), so the square shows over the lens
    @SubscribeEvent
    public static void onRenderLayer(RenderGuiLayerEvent.Post event) {
        if (!event.getName().equals(VanillaGuiLayers.CAMERA_OVERLAYS)) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || !player.isScoping() || !minecraft.options.getCameraType().isFirstPerson()) return;
        int tint = SpyglassLenses.tint(player.getUseItem());
        if (tint == -1) return;
        var g = event.getGuiGraphics();
        // The scope's size this frame, as vanilla draws it: this much of the screen's shorter side, growing from 0.5
        // to 1.125 as it zooms in
        float scopeScale = ((net.funky_nightshade.funkysenchants.mixin.client.GuiAccessor) minecraft.gui).funkysenchants$getScopeScale();
        int side = Math.round(Math.min(g.guiWidth(), g.guiHeight()) * scopeScale * VIEW_SQUARE);
        int x = (g.guiWidth() - side) / 2, y = (g.guiHeight() - side) / 2;
        g.fill(x, y, x + side, y + side, VIEW_ALPHA << 24 | (tint & 0xFFFFFF));
    }

    /** The icon's square, drawn over the spyglass wherever it's shown in a slot. */
    @EventBusSubscriber(modid = FunkysEnchants.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Decorations {
        private Decorations() {}

        /**
         * The held spyglass (vanilla's spyglass_in_hand model, overridden with a pane on each glass end at tint index
         * 1): the panes take the lenses' colour, part see-through, or vanish with no lenses. Its icon (tint index 0)
         * is left as it is.
         */
        @SubscribeEvent
        public static void registerColors(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Item event) {
            event.register((stack, tintIndex) -> {
                if (tintIndex != 1) return -1;
                int tint = SpyglassLenses.tint(stack);
                return tint == -1 ? 0x00FFFFFF : HELD_ALPHA << 24 | (tint & 0xFFFFFF);
            }, Items.SPYGLASS);
        }

        @SubscribeEvent
        public static void register(RegisterItemDecorationsEvent event) {
            event.register(Items.SPYGLASS, (g, font, stack, x, y) -> {
                int tint = SpyglassLenses.tint(stack);
                if (tint == -1) return false;
                g.pose().pushPose();
                // Over the item, which draws a little above the slot
                g.pose().translate(0, 0, 200);
                g.fill(x + ICON_X, y + ICON_Y, x + ICON_X + ICON_SIZE, y + ICON_Y + ICON_SIZE,
                        ICON_ALPHA << 24 | (tint & 0xFFFFFF));
                g.pose().popPose();
                return false;
            });
        }
    }
}
