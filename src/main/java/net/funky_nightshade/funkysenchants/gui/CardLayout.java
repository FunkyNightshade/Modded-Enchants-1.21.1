package net.funky_nightshade.funkysenchants.gui;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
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
    /** For a card whose text has no drop shadow. */
    private static final int NO_SHADOW = -1;

    /** common_card_gui.png (122x170): grey, with diamonds. */
    public static final CardLayout COMMON = new CardLayout("common_card_gui", 0, 0, 0, 0, 122, 170,
            // The plate's light inside is pixels x 16..105, y 17..45 (the diamond dips into its top in the middle)
            16, 17, 90, 29,
            // The slot's flat inside is pixels x 54..67, y 50..58
            61.0F, 54.5F, 0x59EED5, 0x219783,
            0x404040, NO_SHADOW, 51);

    /**
     * epic_card_gui.png: purple, trimmed with gold and amethyst, drawn from where it sits in its texture (x 43..182,
     * y 17..204). Its gold-framed body is pixels x 53..172, y 28..193 (120x166), and it's drawn centered on the
     * common card's body, so its corner crystals stick out past it.
     */
    public static final CardLayout EPIC = new CardLayout("epic_card_gui", 43, 17, -9, -9, 140, 188,
            // The plate's purple inside is pixels x 69..156, y 46..70 of the texture; the title sits 1px higher in it
            17, 19, 88, 25,
            // The gold slot's light inside is pixels x 105..119, y 75..84 of the texture, centered half a pixel left
            // of the card's middle (a shadow column on its right evens it out); the drain goes on the card's middle,
            // half a pixel below the inside's exact middle, which looked high
            61.0F, 54.5F, 0xDA8CFF, 0x7A00A9,
            // Rich gold, over a darkened gold shadow to stand out from the light purple; the plate's frame ends at y 75
            0xFFEB21, 0x8A6A12, 50);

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
            0x41F384, NO_SHADOW, 52);

    /**
     * cursed_card_gui.png: blood red, trimmed with gold and rubies, a padlock on its title plate. The same shape and
     * size as the epic card (x 45..184, y 20..207 of its texture: 2px right and 3px down of where the epic art sits),
     * drawn the same way, so its plate and slot land where the epic card's do.
     */
    public static final CardLayout CURSED = new CardLayout("cursed_card_gui", 45, 20, -9, -9, 140, 188,
            // The plate's red inside is pixels x 71..158, y 46..73 of the texture (the padlock dips into its top in
            // the middle): text goes in y 49..73
            17, 20, 88, 25,
            // The gold slot's light inside is pixels x 108..121, y 79..87 of the texture; the drain in ruby red
            61.0F, 54.5F, 0xE0115F, 0x5C0020,
            // Bright gold; the plate's frame ends at y 78
            0xFFF04D, NO_SHADOW, 50);

    /**
     * tainted_card_gui.png: end stone framed in purpur, peaked top and bottom, drawn from where it sits in its texture
     * (x 60..191, y 14..221). Its frame's straight sides are pixels x 66..185 (120 wide, as the epic card's body), and
     * the whole art is centered on the common card, which puts its title plate and drain slot where the others' are.
     */
    public static final CardLayout TAINTED = new CardLayout("tainted_card_gui", 60, 14, -5, -19, 132, 208,
            // The plate's end stone inside is pixels x 81..170, y 51..77 of the texture; its bottom 3 rows are shaded
            // darker, so the title sits a little above the middle
            16, 18, 90, 26,
            // The purpur slot's inside is pixels x 118..133, y 82..92 of the texture, with a shadow down its right and
            // along its bottom; the drain goes on the card's middle, half a pixel above the middle of its flat light part
            // (y 84..91), in end stone yellow edged in darkened end stone
            61.0F, 54.5F, 0xF6FABD, 0x7A7448,
            // Light purpur, still darker than the positive traits' light purple; the plate's frame ends at y 84
            0xBE78BE, NO_SHADOW, 51);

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
    // A drop shadow under the title and description, 1px down and right, or NO_SHADOW
    private final int textShadowColor;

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
                       int textColor, int textShadowColor, int descAreaTop) {
        this.texture = ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/" + texture + ".png");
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
        this.textShadowColor = textShadowColor;
    }

    /** The layout for this art, or null for the plain card art, which ModCardRenderer lays out itself. */
    @Nullable
    public static CardLayout of(CardArt art) {
        return switch (art) {
            case COMMON -> COMMON;
            case EPIC -> EPIC;
            case LEGENDARY -> LEGENDARY;
            case CURSED -> CURSED;
            case TAINTED -> TAINTED;
            case PLAIN -> null;
        };
    }

    /** Whether this card's text has a drop shadow (then its tainted traits get one too). */
    public boolean hasTextShadow() {
        return textShadowColor != NO_SHADOW;
    }

    /** The color of this card's text shadow, also used under a tainted mod's traits. */
    public int textShadowColor() {
        return textShadowColor;
    }

    public int textColor() {
        return textColor;
    }

    public void drawArt(GuiGraphics g, int x, int y) {
        g.blit(texture, x + artX, y + artY, u, v, artW, artH, TEX_SIZE, TEX_SIZE);
    }

    /** How tall the description can be, from its highest start to just above the level pips. */
    public static int descriptionSpace() {
        return ICONS_Y - 2 - DESC_MIN_Y;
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
            drawText(g, font, line, x + titleLeft + titleW / 2.0F, lineY);
            lineY += step;
        }
    }

    /** Text centered on {@code centerX} in the card's text color, over its drop shadow if it has one. */
    public void drawText(GuiGraphics g, Font font, FormattedCharSequence text, float centerX, float top) {
        if (textShadowColor != NO_SHADOW) {
            drawCentered(g, font, text, centerX + 1, top + 1, textShadowColor);
        }
        drawCentered(g, font, text, centerX, top, textColor);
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
