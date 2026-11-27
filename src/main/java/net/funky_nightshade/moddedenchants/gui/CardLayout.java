package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Where things go on a rarity's card art: a title plate, a slot under it for the drain, the description below and a
 * row of level pips near the bottom. Positions are relative to the top-left of the {@link #WIDTH} x {@link #HEIGHT}
 * card area, which is the common card art's size; art of another size is drawn centered on it, so every card's body
 * lines up with the others'.
 */
public final class CardLayout {
    public static final int WIDTH = 122;
    public static final int HEIGHT = 170;
    private static final int TEX_SIZE = 256;

    /** common_card_gui.png (122x170): grey, with diamonds. */
    public static final CardLayout COMMON = new CardLayout("common_card_gui", 0, 0, 0, 0, 122, 170,
            // The plate's light inside is pixels x 16..105, y 17..45 (the diamond dips into its top in the middle)
            16, 17, 90, 29,
            // The slot's flat inside is pixels x 54..67, y 50..58
            61.0F, 54.5F, 0x59EED5, 0x219783,
            0x404040, 51);

    /**
     * epic_card_gui.png: purple, trimmed with gold and amethyst, drawn from where it sits in its texture (x 43..182,
     * y 17..204). Its gold-framed body is pixels x 53..172, y 28..193 (120x166), and it's drawn centered on the
     * common card's body, so its corner crystals stick out past it.
     */
    public static final CardLayout EPIC = new CardLayout("epic_card_gui", 43, 17, -9, -9, 140, 188,
            // The plate's purple inside is pixels x 69..156, y 46..70 of the texture
            17, 20, 88, 25,
            // The gold slot's light inside is pixels x 105..119, y 75..84 of the texture
            60.5F, 54.0F, 0xDA8CFF, 0x7A00A9,
            // Bright gold; the plate's frame ends at y 75
            0xFFF04D, 50);

    /**
     * legendary_card_gui.png: brown, trimmed with emeralds, drawn from where it sits in its texture (x 46..169,
     * y 27..210). Its body is 118x176, narrower and taller than the common card's, and the art is drawn so the body
     * sits centered on the common card's: then its title plate and drain slot land centered just where the
     * others' do.
     */
    public static final CardLayout LEGENDARY = new CardLayout("legendary_card_gui", 46, 27, -1, -7, 124, 184,
            // The plate's light inside is pixels x 64..151, y 54..77 of the texture where the text goes (the crest
            // above and the notch below dip into its middle)
            17, 20, 88, 24,
            // The slot's flat inside is pixels x 101..114, y 84..92 of the texture
            61.0F, 54.5F, 0x41F384, 0x007B18,
            0x41F384, 52);

    private final ResourceLocation texture;
    // Where the art sits in its texture
    private final int u, v;
    // Where the art goes, relative to the card area, and its size
    private final int artX, artY, artW, artH;
    // The inside of the title plate
    private final int titleLeft, titleTop, titleW, titleH;
    // The exact middle of the drain slot's flat inside (which can fall between pixels), and the drain's colours
    private final float drainCenterX, drainCenterY;
    private final int drainColor, drainEdgeColor;
    private final int textColor;
    // The bottom edge of the title plate's frame, which the description is centered below
    private final int descAreaTop;

    private static final int TITLE_MARGIN = 3;
    /** How tall capital letters and digits are, which is what text is centered by. */
    private static final int CAPS_HEIGHT = 7;
    /** How big the drain number is drawn compared to normal text. */
    private static final float DRAIN_SCALE = 0.75F;
    /** The level pips' row, a bit above the bottom border. */
    public static final int ICONS_Y = 151;
    // Never higher than this, so a long description can't run into the drain slot (which ends at y 60)
    private static final int DESC_MIN_Y = 62;

    private CardLayout(String texture, int u, int v, int artX, int artY, int artW, int artH,
                       int titleLeft, int titleTop, int titleW, int titleH,
                       float drainCenterX, float drainCenterY, int drainColor, int drainEdgeColor,
                       int textColor, int descAreaTop) {
        this.texture = ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "textures/gui/" + texture + ".png");
        this.u = u;
        this.v = v;
        this.artX = artX;
        this.artY = artY;
        this.artW = artW;
        this.artH = artH;
        this.titleLeft = titleLeft;
        this.titleTop = titleTop;
        this.titleW = titleW;
        this.titleH = titleH;
        this.drainCenterX = drainCenterX;
        this.drainCenterY = drainCenterY;
        this.drainColor = drainColor;
        this.drainEdgeColor = drainEdgeColor;
        this.textColor = textColor;
        this.descAreaTop = descAreaTop;
    }

    /** The layout for this art, or null for the plain card art, which ModCardRenderer lays out itself. */
    @Nullable
    public static CardLayout of(CardArt art) {
        return switch (art) {
            case COMMON -> COMMON;
            case EPIC -> EPIC;
            case LEGENDARY -> LEGENDARY;
            case PLAIN -> null;
        };
    }

    public int textColor() {
        return textColor;
    }

    public void drawArt(GuiGraphics g, int x, int y) {
        g.blit(texture, x + artX, y + artY, u, v, artW, artH, TEX_SIZE, TEX_SIZE);
    }

    /** The y the description's first line goes at, given how many lines it wraps to and the line step used. */
    public int descriptionY(int lineCount, int lineStep) {
        if (lineCount <= 0) return DESC_MIN_Y;
        int blockH = lineCount * lineStep - (lineStep - CAPS_HEIGHT); // the last line's capitals are 7px tall
        int y = descAreaTop + (ICONS_Y - descAreaTop - blockH) / 2;
        return Math.max(DESC_MIN_Y, y);
    }

    /**
     * The title as plain text. Enchantment names carry their own color (gray, or red for curses) that would override
     * the card's text color.
     */
    public static Component plainTitle(Component title) {
        return Component.literal(title.getString());
    }

    /**
     * The title centered in the title plate, wrapped onto two (or more) centered lines if it doesn't fit. Centered
     * exactly, by its capitals, even when that falls between pixels.
     */
    public void drawTitle(GuiGraphics g, Font font, Component title, int x, int y) {
        List<FormattedCharSequence> lines = font.split(plainTitle(title), titleW - TITLE_MARGIN * 2);
        int step = font.lineHeight;
        float blockH = (lines.size() - 1) * step + CAPS_HEIGHT;
        float lineY = y + titleTop + (titleH - blockH) / 2.0F;
        for (FormattedCharSequence line : lines) {
            drawCentered(g, font, line, x + titleLeft + titleW / 2.0F, lineY, textColor);
            lineY += step;
        }
    }

    /**
     * Text centered exactly on {@code centerX}, even when that falls between pixels: font.width() counts 1px of
     * trailing space after the last character, which would push it half a pixel left.
     */
    public static void drawCentered(GuiGraphics g, Font font, FormattedCharSequence text, float centerX, float top,
                                    int color) {
        g.pose().pushPose();
        g.pose().translate(centerX - (font.width(text) - 1) / 2.0F, top, 0.0F);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    /** The drain as an outlined number like the experience level, in the card's own colours, in its slot. */
    public void drawDrain(GuiGraphics g, Font font, int drain, int x, int y) {
        String text = String.valueOf(drain);
        // The glyphs are 7px tall, and font.width() counts 1px of trailing space after the last character
        float glyphW = font.width(text) - 1;
        float glyphH = 7;
        g.pose().pushPose();
        // Scale around the slot's exact center (which falls between pixels), then center the text on it
        g.pose().translate(x + drainCenterX, y + drainCenterY, 0);
        g.pose().scale(DRAIN_SCALE, DRAIN_SCALE, 1);
        g.pose().translate(-glyphW / 2.0F, -glyphH / 2.0F, 0);
        g.drawString(font, text, 1, 0, drainEdgeColor, false);
        g.drawString(font, text, -1, 0, drainEdgeColor, false);
        g.drawString(font, text, 0, 1, drainEdgeColor, false);
        g.drawString(font, text, 0, -1, drainEdgeColor, false);
        g.drawString(font, text, 0, 0, drainColor, false);
        g.pose().popPose();
    }
}
