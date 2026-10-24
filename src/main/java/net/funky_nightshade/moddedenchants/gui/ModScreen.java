package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.ModSettings;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;

public class ModScreen extends AbstractContainerScreen<ModMenu> {
    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/card_gui.png");

    // The real pixel size of card_gui.png (check in your image editor)
    private static final int TEX_W = 256;
    private static final int TEX_H = 256;

    // The size of the card art inside that PNG
    private static final int CARD_W = 118;
    private static final int CARD_H = 166;

    public ModScreen(ModMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = CARD_W;
        this.imageHeight = CARD_H;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        // draw the CARD_W x CARD_H region starting at (0,0) of the PNG
        g.blit(BG, leftPos, topPos, 0f, 0f, CARD_W, CARD_H, TEX_W, TEX_H);

        for (ModSettings.Overlay o : menu.settings().overlays()) {
            if (menu.level() >= o.minLevel()) {
                g.blit(o.texture(), leftPos + o.x(), topPos + o.y(),
                        0f, 0f, o.width(), o.height(), o.width(), o.height());
            }
        }
    }

    private static final ResourceLocation LEVEL_EMPTY =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/mod_level_indicator_empty.png");
    private static final ResourceLocation LEVEL_FULL =
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/mod_level_indicator_full.png");

    private static final int ICON_SIZE = 9;
    private static final int ICON_SPACING = 10;
    private static final int PER_ROW = 15;

    private static final int TITLE_Y = 18;
    private static final int ICONS_Y = 152;
    private static final int ICONS_CENTER_X = CARD_W / 2; // change if the art's middle isn't the card's middle
    private static final int DESC_Y = 50;
    private static final int DESC_MARGIN = 12;

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        ModSettings s = menu.settings();

        // Title, centered
        int titleX = (imageWidth - font.width(this.title)) / 2;
        g.drawString(font, this.title, titleX, TITLE_Y, 0x404040, false);

        // Level icons, each row centered on ICONS_CENTER_X
        int max = menu.maxLevel();
        int filled = Math.min(menu.level(), max);
        for (int i = 0; i < max; i++) {
            int row = i / PER_ROW;
            int col = i % PER_ROW;
            int inThisRow = Math.min(PER_ROW, max - row * PER_ROW);
            int rowWidth = inThisRow * ICON_SPACING - (ICON_SPACING - ICON_SIZE);
            int x = ICONS_CENTER_X - rowWidth / 2 + col * ICON_SPACING;
            int y = ICONS_Y + row * ICON_SPACING;
            g.blit(i < filled ? LEVEL_FULL : LEVEL_EMPTY, x, y, 0f, 0f, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
        }

        // Description at a fixed spot, wrapped and centered
        int y = DESC_Y;
        int wrapWidth = imageWidth - DESC_MARGIN * 2;
        if (!menu.cardLines().isEmpty()) {
            for (ModMenu.CardLine line : menu.cardLines()) {
                Component text = line.component();
                int color = line.positive() ? 0x206020 : 0xFF5555;
                for (FormattedCharSequence part : font.split(text, wrapWidth)) {
                    g.drawString(font, part, DESC_MARGIN, y, color, false);
                    y += font.lineHeight + 1;
                }
            }
        } else {
            for (String line : s.description()) {
                for (FormattedCharSequence part : font.split(Component.literal(line), wrapWidth)) {
                    int x = (imageWidth - font.width(part)) / 2;
                    g.drawString(font, part, x, y, 0x404040, false);
                    y += font.lineHeight + 1;
                }
            }
        }
        int taintedTextOffset = menu.targetKey().isEmpty() ? 0 : -5;
        Component drain = Component.translatable("gui.moddedenchants.card.drain", menu.drain());
        g.drawString(font, drain, (imageWidth - font.width(drain)) / 2,
                130 + taintedTextOffset, 0x404040, false);
        if (!menu.targetKey().isEmpty()) {
            Component target = Component.translatable(menu.targetKey());
            g.drawString(font, target, (imageWidth - font.width(target)) / 2,
                    141 + taintedTextOffset, 0x404040, false);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}