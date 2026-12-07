package net.funky_nightshade.funkysenchants.gui;

import net.funky_nightshade.funkysenchants.ModRarity;

/** Which art a mod card is drawn on (see {@link CardLayout}); sent to the client by its ordinal. */
public enum CardArt {
    /** The plain card art, with nothing laid out on it (no mod uses it any more). */
    PLAIN,
    COMMON,
    EPIC,
    LEGENDARY,
    /** Curses. (Last, so the others keep their ids.) */
    CURSED,
    /** Tainted mods. */
    TAINTED;

    public static CardArt of(ModRarity rarity) {
        return switch (rarity) {
            case COMMON -> COMMON;
            case EPIC -> EPIC;
            case LEGENDARY -> LEGENDARY;
            case CURSE -> CURSED;
        };
    }

    public static CardArt byId(int id) {
        CardArt[] values = values();
        return id >= 0 && id < values.length ? values[id] : PLAIN;
    }
}
