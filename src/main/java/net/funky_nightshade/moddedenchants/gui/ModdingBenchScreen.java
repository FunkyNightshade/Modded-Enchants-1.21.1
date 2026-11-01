package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

public class ModdingBenchScreen extends AbstractContainerScreen<ModdingBenchMenu> {
    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/modding_bench.png");
    private static final ResourceLocation LOCK_SPRITE =
            ResourceLocation.withDefaultNamespace("container/cartography_table/locked");
    private static final int LOCK_WIDTH = 5, LOCK_HEIGHT = 7; // half of the 10x14 sprite
    private static final int LOCK_Z = 300;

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
            for (int i = 0; i < ModdingBenchMenu.MOD_SLOTS; i++) {
                int reductions = menu.slotReductions(i);
                if (reductions > 0) {
                    int badgeX = ModdingBenchMenu.MODS_X + i * 18 + 10;
                    int badgeY = ModdingBenchMenu.MODS_Y + 1;
                    g.fill(badgeX - 1, badgeY - 1, badgeX + 7, badgeY + 8, 0xCC000000);
                    g.drawString(font, "✓", badgeX, badgeY, 0xFFFFFFFF, false);
                }
            }
            Component points = Component.translatable(
                    "gui.moddedenchants.points", menu.pointUsage(), menu.pointCapacity());
            g.drawString(font, points, (imageWidth - font.width(points)) / 2, 68, 0x404040, false);
        }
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
                    int x = leftPos + ModdingBenchMenu.MODS_X + i * 18 + 10;
                    int y = topPos + ModdingBenchMenu.MODS_Y + 1;
                    g.fill(x - 1, y - 1, x + 7, y + 8, 0xFF168A35);
                    g.drawString(font, "\u2713", x, y, 0xFFFFFFFF, false);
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
