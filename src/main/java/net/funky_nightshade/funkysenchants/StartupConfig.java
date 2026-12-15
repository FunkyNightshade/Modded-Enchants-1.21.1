package net.funky_nightshade.funkysenchants;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Settings read before any world loads (config/funkysenchants-common.toml), for what has to be decided up front, like
 * which built-in data packs exist. Changes take effect after restarting the game.
 */
public final class StartupConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue OUTPOST_BASEMENT = BUILDER
            .comment("Whether pillager outposts generated from now on can have a basement under the tower (3 in 10 do), through a trapdoor by its back wall.",
                    "Off, the outpost files this mod overrides (the outpost's base plate pool and both towers) are left as vanilla, so mods that change outposts are untouched.")
            .translation(FunkysEnchants.MODID + ".configuration.outpost_basement")
            .gameRestart()
            .define("structures.outpost_basement", true);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private StartupConfig() {}

    /** On unless switched off; the default if asked before the file is read. */
    public static boolean outpostBasement() {
        return !SPEC.isLoaded() || OUTPOST_BASEMENT.get();
    }
}
