package net.funky_nightshade.funkysenchants;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

import java.util.Set;

/**
 * Tainted mods' names, rolled with their traits: End-touched relics, named for what they go on. Either an epithet and
 * the item ("Voidbitten Arbalest") or the item and where in the End it's from ("Fang of the Outer Isles").
 * <p>
 * Kept as translatable text, so a name shows in whatever language the player has; the words are in the lang file
 * under funkysenchants.tainted_name.
 */
public final class TaintedModNames {
    private static final String KEY = "funkysenchants.tainted_name.";
    private static final int EPITHETS = 46;
    private static final int PLACES = 27;
    /** The item types with words of their own, by the last part of a target tag's path; each has NOUNS of them. */
    private static final Set<String> TARGETS = Set.of("swords", "pickaxes", "axes", "shovels", "hoes", "helmets",
            "chestplates", "leggings", "boots", "bows", "crossbows", "tridents", "fishing_rods", "maces", "elytra",
            "shields");
    /** Words for each item type, and for a target with none of its own (one added in a config). */
    private static final int NOUNS = 8;
    private static final String GENERIC = "generic";

    private TaintedModNames() {}

    public static Component roll(ResourceLocation targetTag, RandomSource random) {
        String path = targetTag.getPath();
        String target = path.substring(path.lastIndexOf('/') + 1);
        if (!TARGETS.contains(target)) target = GENERIC;
        Component noun = Component.translatable(KEY + "noun." + target + "." + random.nextInt(NOUNS));
        if (random.nextBoolean()) {
            return Component.translatable(KEY + "epithet_noun",
                    Component.translatable(KEY + "epithet." + random.nextInt(EPITHETS)), noun);
        }
        return Component.translatable(KEY + "noun_place", noun,
                Component.translatable(KEY + "place." + random.nextInt(PLACES)));
    }
}
