package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.ModRarity;

/** Which art a mod card is drawn on (see {@link CardLayout}); sent to the client by its ordinal. */
public enum CardArt {
    /** The plain card art: tainted mods. */
    PLAIN,
    COMMON,
    EPIC,
    LEGENDARY;

    public static CardArt of(ModRarity rarity) {
        return switch (rarity) {
            case COMMON -> COMMON;
            case EPIC -> EPIC;
            case LEGENDARY -> LEGENDARY;
            default -> PLAIN;
        };
    }

    public static CardArt byId(int id) {
        CardArt[] values = values();
        return id >= 0 && id < values.length ? values[id] : PLAIN;
    }
}
