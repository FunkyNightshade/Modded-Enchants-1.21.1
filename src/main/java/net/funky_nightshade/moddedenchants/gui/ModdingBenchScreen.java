package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

public class ModdingBenchScreen extends AbstractContainerScreen<ModdingBenchMenu> {
    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/modding_bench.png");
    private static final ResourceLocation LOCK_SPRITE =
            ResourceLocation.withDefaultNamespace("container/cartography_table/locked");
    private static final int LOCK_WIDTH = 5, LOCK_HEIGHT = 7; // half of the 10x14 sprite
    private static final int LOCK_Z = 300;
    private static final ResourceLocation XP_ORB_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/entity/experience_orb.png");
    // The smallest orb: the 8x8 pixels at the middle of the sheet's first 16x16 frame, drawn as wide as the lock
    private static final int ORB_U = 4, ORB_V = 4, ORB_PIXELS = 8;
    private static final int ORB_SIZE = LOCK_WIDTH;

    public ModdingBenchScreen(ModdingBenchMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
        this.inventoryLabelY = imageHeight - 94;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.blit(BG, leftPos, topPos, 0f, 0f, imageWidth, imageHeight, 256, 256);

        drawSlotFrame(g, leftPos + ModdingBenchMenu.GEAR_X, topPos + ModdingBenchMenu.GEAR_Y);
        if (menu.hasGear()) {
            for (int i = 0; i < ModdingBenchMenu.MOD_SLOTS; i++) {
                drawSlotFrame(g, leftPos + ModdingBenchMenu.MODS_X + i * 18, topPos + ModdingBenchMenu.MODS_Y);
            }
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        super.renderLabels(g, mouseX, mouseY);
        if (!menu.hasGear()) {
            Component hint = Component.literal("Place a tool, weapon or armor");
            g.drawString(font, hint, (imageWidth - font.width(hint)) / 2, 46, 0x404040, false);
        } else {
            Component points = Component.translatable(
                    "gui.moddedenchants.points", menu.pointUsage(), menu.pointCapacity());
            drawXpText(g, points, (imageWidth - font.width(points)) / 2, 68,
                    fullnessColor(menu.pointUsage(), menu.pointCapacity()));
        }
    }

    /**
     * Green when the gear has all its points free, through yellow at half, to red when it's full. Goes by the share
     * used rather than the count, so 20/40 on upgraded gear is the same yellow as 10/20.
     */
    private static int fullnessColor(int used, int capacity) {
        float full = capacity > 0 ? Mth.clamp((float) used / capacity, 0.0F, 1.0F) : 1.0F;
        // Hue 1/3 is green and 0 is red, passing through yellow, so the middle stays bright rather than muddy
        return Mth.hsvToRgb((1.0F - full) / 3.0F, 0.85F, 1.0F);
    }

    /** Draws text the way the hotbar draws the player's experience level: black-outlined, in the given colour. */
    private void drawXpText(GuiGraphics g, Component text, int x, int y, int color) {
        g.drawString(font, text, x + 1, y, 0x000000, false);
        g.drawString(font, text, x - 1, y, 0x000000, false);
        g.drawString(font, text, x, y + 1, 0x000000, false);
        g.drawString(font, text, x, y - 1, 0x000000, false);
        g.drawString(font, text, x, y, color, false);
    }

    /**
     * The drain reducer badge: an experience orb in the slot's top-right corner. The orb texture is gray, so it's
     * tinted and pulsed green-yellow the same way the game draws real orbs.
     */
    private static void drawXpOrb(GuiGraphics g, int x, int y) {
        // A tenth of the speed real orbs pulse at
        float time = (net.minecraft.Util.getMillis() % 10_000_000L) / 1000.0F;
        float red = (Mth.sin(time) + 1.0F) * 0.5F;
        float blue = (Mth.sin(time + 4.1887903F) + 1.0F) * 0.1F;
        g.setColor(red, 1.0F, blue, 1.0F);
        g.blit(XP_ORB_TEXTURE, x, y, ORB_SIZE, ORB_SIZE, ORB_U, ORB_V, ORB_PIXELS, ORB_PIXELS, 64, 64);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    // Draws a vanilla-style slot frame around a slot's 16x16 item area
    private static void drawSlotFrame(GuiGraphics g, int x, int y) {
        int l = x - 1, t = y - 1;
        g.fill(l, t, l + 18, t + 18, 0xFF8B8B8B);
        g.fill(l, t, l + 17, t + 1, 0xFF373737);
        g.fill(l, t, l + 1, t + 17, 0xFF373737);
        g.fill(l + 1, t + 17, l + 18, t + 18, 0xFFFFFFFF);
        g.fill(l + 17, t + 1, l + 18, t + 18, 0xFFFFFFFF);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        if (menu.hasGear()) {
            for (int i = 0; i < ModdingBenchMenu.MOD_SLOTS; i++) {
                if (menu.slotReductions(i) > 0) {
                    int x = leftPos + ModdingBenchMenu.MODS_X + i * 18 + 16 - ORB_SIZE;
                    int y = topPos + ModdingBenchMenu.MODS_Y;
                    g.pose().pushPose();
                    g.pose().translate(0, 0, LOCK_Z); // above the slot's item, below the tooltip
                    drawXpOrb(g, x, y);
                    g.pose().popPose();
                }
                if (menu.isSlotBound(i)) {
                    int x = leftPos + ModdingBenchMenu.MODS_X + i * 18;
                    int y = topPos + ModdingBenchMenu.MODS_Y;
                    g.pose().pushPose();
                    g.pose().translate(0, 0, LOCK_Z); // above the slot's item, below the tooltip
                    g.blitSprite(LOCK_SPRITE, x, y, LOCK_WIDTH, LOCK_HEIGHT);
                    g.pose().popPose();
                }
            }
        }
        renderTooltip(g, mouseX, mouseY);
    }
}
