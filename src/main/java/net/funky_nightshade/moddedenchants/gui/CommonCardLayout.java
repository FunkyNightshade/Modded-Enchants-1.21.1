package net.funky_nightshade.moddedenchants.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * Where things go on common_card_gui.png (122x170). All positions are relative to the card art's top-left.
 */
public final class CommonCardLayout {
    public static final int WIDTH = 122;
    public static final int HEIGHT = 170;

    // The light inside of the title plate
    private static final int TITLE_LEFT = 16, TITLE_TOP = 19, TITLE_W = 90, TITLE_H = 26;
    private static final int TITLE_MARGIN = 3;
    private static final int TITLE_LINE_GAP = 1;
    // Nudges the centered title up; it reads better a touch above true center
    private static final int TITLE_RAISE = 1;

    // The dark slot hanging under the title plate (x 53..68, y 49..59)
    // The exact center of the slot's flat inside (pixels x 54..67, y 50..58)
    private static final float DRAIN_CENTER_X = 61f;
    private static final float DRAIN_CENTER_Y = 54.5f;
    /** How big the drain number is drawn compared to normal text. */
    private static final float DRAIN_SCALE = 0.75f;
    // The card's diamond colors
    private static final int DIAMOND = 0x59EED5;
    private static final int DIAMOND_EDGE = 0x219783;

    /** The level pips' row, a bit above the bottom border. */
    public static final int ICONS_Y = 151;

    // The description is centered between the title frame's bottom edge and the level pips
    private static final int DESC_AREA_TOP = 51;
    // Never higher than this, so a long description can't run into the drain slot (which ends at y 60)
    private static final int DESC_MIN_Y = 62;

    /** The y the description's first line goes at, given how many lines it wraps to and the line step used. */
    public static int descriptionY(int lineCount, int lineStep) {
        if (lineCount <= 0) return DESC_MIN_Y;
        int blockH = lineCount * lineStep - (lineStep - 7); // the last line's glyphs are 7px tall
        int y = DESC_AREA_TOP + (ICONS_Y - DESC_AREA_TOP - blockH) / 2;
        return Math.max(DESC_MIN_Y, y);
    }

    private CommonCardLayout() {}

    /**
     * The title as plain text. Enchantment names carry their own color (gray, or red for curses) that would override
     * the dark gray card text.
     */
    public static Component plainTitle(Component title) {
        return Component.literal(title.getString());
    }

    /** The title centered in the title plate, wrapped onto two (or more) centered lines if it doesn't fit. */
    public static void drawTitle(GuiGraphics g, Font font, Component title, int x, int y, int color) {
        List<FormattedCharSequence> lines = font.split(plainTitle(title), TITLE_W - TITLE_MARGIN * 2);
        int glyphH = font.lineHeight - 1;
        int step = glyphH + TITLE_LINE_GAP;
        int blockH = lines.size() * step - TITLE_LINE_GAP;
        int lineY = y + TITLE_TOP + (TITLE_H - blockH + 1) / 2 - TITLE_RAISE;
        for (FormattedCharSequence line : lines) {
            int lineX = x + TITLE_LEFT + (TITLE_W - font.width(line)) / 2;
            g.drawString(font, line, lineX, lineY, color, false);
            lineY += step;
        }
    }

    /** The drain as an outlined number like the experience level, but in the card's diamond colors. */
    public static void drawDrain(GuiGraphics g, Font font, int drain, int x, int y) {
        String text = String.valueOf(drain);
        // The glyphs are 7px tall, and font.width() counts 1px of trailing space after the last character
        float glyphW = font.width(text) - 1;
        float glyphH = 7;
        g.pose().pushPose();
        // Scale around the slot's exact center (which falls between pixels), then center the text on it
        g.pose().translate(x + DRAIN_CENTER_X, y + DRAIN_CENTER_Y, 0);
        g.pose().scale(DRAIN_SCALE, DRAIN_SCALE, 1);
        g.pose().translate(-glyphW / 2f, -glyphH / 2f, 0);
        g.drawString(font, text, 1, 0, DIAMOND_EDGE, false);
        g.drawString(font, text, -1, 0, DIAMOND_EDGE, false);
        g.drawString(font, text, 0, 1, DIAMOND_EDGE, false);
        g.drawString(font, text, 0, -1, DIAMOND_EDGE, false);
        g.drawString(font, text, 0, 0, DIAMOND, false);
        g.pose().popPose();
    }
}
