package net.funky_nightshade.funkysenchants.gui;

import net.funky_nightshade.funkysenchants.ModSettings;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

/**
 * Draws a {@link ModCard}. Used by right-clicking a mod and by the benches, so a card looks the same everywhere.
 * <p>
 * Positions are the top-left of a {@link #WIDTH} x {@link #HEIGHT} area: the size of the common card art. The other
 * card art is {@link #PAD} px smaller on every side and is drawn centered in it.
 */
public final class ModCardRenderer {
    public static final int WIDTH = CardLayout.WIDTH;
    public static final int HEIGHT = CardLayout.HEIGHT;

    // card_gui.png / card_gui_empty.png
    public static final int CARD_W = 118;
    public static final int CARD_H = 166;
    public static final int PAD = (WIDTH - CARD_W) / 2;
    private static final int TEX_SIZE = 256;

    private static final ResourceLocation CARD_BG =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/card_gui.png");
    private static final ResourceLocation EMPTY_CARD_BG =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/card_gui_empty.png");
    private static final ResourceLocation LEVEL_EMPTY =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/mod_level_indicator_empty.png");
    private static final ResourceLocation LEVEL_FULL =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/mod_level_indicator_full.png");
    private static final ResourceLocation LEGENDARY_LEVEL_FULL =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/legendary_level_indicator.png");
    private static final ResourceLocation EPIC_LEVEL_FULL =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/epic_level_indicator.png");
    private static final ResourceLocation EPIC_LEVEL_EMPTY =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/epic_indicator_empty.png");

    private static final int TEXT_COLOR = 0x404040;
    private static final int ICON_SIZE = 9;
    private static final int ICON_SPACING = 10;
    // The pip textures are 16x16, drawn at ICON_SIZE; their drawing is pixels 2..14, so its middle is at 8.5
    private static final int ICON_TEX = 16;
    private static final float ICON_SCALE = (float) ICON_SIZE / ICON_TEX;
    private static final float ICON_ART_CENTER = 8.5F;
    private static final int PER_ROW = 15;

    // Positions on the regular card art (relative to the area's top-left, so they include PAD)
    private static final int TITLE_Y = PAD + 18;
    private static final int ICONS_Y = PAD + 152;
    private static final int CENTER_X = PAD + CARD_W / 2;
    private static final int DESC_Y = PAD + 50;
    private static final int DESC_MARGIN = PAD + 12;
    private static final int DRAIN_Y = PAD + 130;
    private static final int TARGET_Y = PAD + 141;
    private static final int TAINTED_TEXT_OFFSET = -5;

    private ModCardRenderer() {}

    /** The empty card art shown in a bench with no mod in it. */
    public static void renderEmpty(GuiGraphics g, int x, int y) {
        g.blit(EMPTY_CARD_BG, x + PAD, y + PAD, 0f, 0f, CARD_W, CARD_H, TEX_SIZE, TEX_SIZE);
    }

    /** The plain card art with nothing on it, for a mod that has no card yet (an ungenerated tainted mod). */
    public static void renderBlank(GuiGraphics g, int x, int y) {
        g.blit(CARD_BG, x + PAD, y + PAD, 0f, 0f, CARD_W, CARD_H, TEX_SIZE, TEX_SIZE);
    }

    public static void render(GuiGraphics g, Font font, ModCard card, int x, int y) {
        // Common and epic cards have their own art and layout; the rest use the plain card's
        CardLayout layout = CardLayout.of(card.art());
        int textColor = layout != null ? layout.textColor() : TEXT_COLOR;
        if (layout != null) {
            layout.drawArt(g, x, y);
        } else {
            renderBlank(g, x, y);
        }

        for (ModSettings.Overlay o : card.overlays()) {
            if (card.level() >= o.minLevel()) {
                g.blit(o.texture(), x + PAD + o.x(), y + PAD + o.y(),
                        0f, 0f, o.width(), o.height(), o.width(), o.height());
            }
        }

        // Title: cards with a title plate center it there (wrapping if needed)
        if (layout != null) {
            layout.drawTitle(g, font, card.title(), x, y);
        } else {
            CardLayout.drawCentered(g, font, CardLayout.plainTitle(card.title()).getVisualOrderText(),
                    x + WIDTH / 2.0F, y + TITLE_Y, TEXT_COLOR);
        }

        // Level icons, each row centered. Curses can't be upgraded, so their cards have none
        int max = card.art() == CardArt.CURSED ? 0 : card.maxLevel();
        int filled = Math.min(card.level(), max);
        int iconsY = layout != null ? CardLayout.ICONS_Y : ICONS_Y;
        // Epic and legendary cards fill their levels with their own pips
        ResourceLocation full = switch (card.art()) {
            case EPIC -> EPIC_LEVEL_FULL;
            case LEGENDARY -> LEGENDARY_LEVEL_FULL;
            default -> LEVEL_FULL;
        };
        ResourceLocation empty = card.art() == CardArt.EPIC ? EPIC_LEVEL_EMPTY : LEVEL_EMPTY;
        for (int i = 0; i < max; i++) {
            int row = i / PER_ROW;
            int col = i % PER_ROW;
            int inThisRow = Math.min(PER_ROW, max - row * PER_ROW);
            // Centered exactly, even between pixels: the row on the card's middle, each pip's drawing on its spot
            float centerX = x + CENTER_X + (col - (inThisRow - 1) / 2.0F) * ICON_SPACING;
            float centerY = y + iconsY + ICON_SIZE / 2.0F + row * ICON_SPACING;
            g.pose().pushPose();
            g.pose().translate(centerX - ICON_ART_CENTER * ICON_SCALE, centerY - ICON_ART_CENTER * ICON_SCALE, 0);
            g.pose().scale(ICON_SCALE, ICON_SCALE, 1);
            g.blit(i < filled ? full : empty, 0, 0, 0f, 0f, ICON_TEX, ICON_TEX, ICON_TEX, ICON_TEX);
            g.pose().popPose();
        }

        // Description: tainted trait lines left-aligned, otherwise the mod's description centered
        int wrapWidth = WIDTH - DESC_MARGIN * 2;
        int lineStep = font.lineHeight + 1;
        int lineY = y + DESC_Y;
        // A tainted mod with many traits has more lines than fit: they're drawn smaller, and wrap to match
        float traitScale = 1.0F;
        if (layout != null && !card.lines().isEmpty()) {
            int lineCount = traitLineCount(font, card.lines(), wrapWidth);
            int space = CardLayout.descriptionSpace();
            if (lineCount * lineStep > space) {
                traitScale = (float) space / (lineCount * lineStep);
                lineCount = traitLineCount(font, card.lines(), Math.round(wrapWidth / traitScale));
                traitScale = Math.min(1.0F, (float) space / (lineCount * lineStep));
                wrapWidth = Math.round((WIDTH - DESC_MARGIN * 2) / traitScale);
            }
        }
        if (layout != null) {
            int lineCount = 0;
            if (!card.lines().isEmpty()) {
                lineCount = Math.round(traitLineCount(font, card.lines(), wrapWidth) * traitScale);
            } else {
                for (String line : card.description()) {
                    lineCount += font.split(Component.literal(line), wrapWidth).size();
                }
            }
            lineY = y + layout.descriptionY(lineCount, lineStep);
        }
        if (!card.lines().isEmpty()) {
            // Scaled about the first line's left edge, so lineY counts in unscaled steps from there
            g.pose().pushPose();
            g.pose().translate(x + DESC_MARGIN, lineY, 0);
            g.pose().scale(traitScale, traitScale, 1);
            g.pose().translate(-(x + DESC_MARGIN), -lineY, 0);
            for (ModMenu.CardLine line : card.lines()) {
                // Light purple and red, the chat colors &d and &c
                int color = line.positive() ? 0xFF55FF : 0xFF5555;
                boolean shadow = layout != null && layout.hasTextShadow();
                // With a shadow, drawn as plain text: the line's own chat color would color the shadow too; the shadow is
                // the card's own text shadow, the same under every line
                Component text = shadow ? Component.literal(line.component().getString()) : line.component();
                for (FormattedCharSequence part : font.split(text, wrapWidth)) {
                    if (shadow) {
                        g.drawString(font, part, x + DESC_MARGIN + 1, lineY + 1, layout.textShadowColor(), false);
                    }
                    g.drawString(font, part, x + DESC_MARGIN, lineY, color, false);
                    lineY += lineStep;
                }
            }
            g.pose().popPose();
        } else {
            for (String line : card.description()) {
                for (FormattedCharSequence part : font.split(Component.literal(line), wrapWidth)) {
                    if (layout != null) layout.drawText(g, font, part, x + WIDTH / 2.0F, lineY);
                    else CardLayout.drawCentered(g, font, part, x + WIDTH / 2.0F, lineY, textColor);
                    lineY += lineStep;
                }
            }
        }

        // Drain (and a tainted mod's target)
        if (layout != null) {
            layout.drawDrain(g, font, card.drain(), x, y);
            // A tainted mod's target goes in the level pips' row, which it has none of, in the card's text color
            if (!card.targetKey().isEmpty()) {
                Component target = Component.translatable(card.targetKey());
                layout.drawText(g, font, target.getVisualOrderText(), x + WIDTH / 2.0F,
                        y + CardLayout.ICONS_Y + 1);
            }
            return;
        }
        int offset = card.targetKey().isEmpty() ? 0 : TAINTED_TEXT_OFFSET;
        // Centered exactly on the card's middle, like the other cards' text
        Component drain = Component.translatable("gui.funkysenchants.card.drain", card.drain());
        CardLayout.drawCentered(g, font, drain.getVisualOrderText(), x + WIDTH / 2.0F, y + DRAIN_Y + offset,
                TEXT_COLOR);
        if (!card.targetKey().isEmpty()) {
            Component target = Component.translatable(card.targetKey());
            CardLayout.drawCentered(g, font, target.getVisualOrderText(), x + WIDTH / 2.0F, y + TARGET_Y + offset,
                    TEXT_COLOR);
        }
    }

    private static int traitLineCount(Font font, java.util.List<ModMenu.CardLine> lines, int wrapWidth) {
        int count = 0;
        for (ModMenu.CardLine line : lines) count += font.split(line.component(), wrapWidth).size();
        return count;
    }
}
