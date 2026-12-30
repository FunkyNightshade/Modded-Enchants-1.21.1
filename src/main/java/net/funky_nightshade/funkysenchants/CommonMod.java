package net.funky_nightshade.funkysenchants;

import java.util.List;

final class CommonMod extends ModDropTier {
    CommonMod() {
        super("common", 0.025F, List.of(
                mob("guardian", "aqua_affinity"),
                loot("abandoned_mineshaft", "bane_of_arthropods"),
                loot("abandoned_mineshaft", "blast_protection"),
                loot("chests/desert_pyramid", "blast_protection"),
                mob("drowned", "channeling"),
                loot("shipwreck", "channeling"),
                loot("underwater_ruin", "channeling"),
                loot("trial_chambers", "density"),
                mob("drowned", "depth_strider"),
                loot("gameplay/fishing", "depth_strider"),
                mob("magma_cube", "fire_protection", 0.01F),
                mobLooting("polar_bear", "frost_walker", 0.2F),
                mob("guardian", "impaling"),
                mobLooting("hoglin", "knockback", 0.05F),
                mobLooting("ravager", "knockback", 0.05F),
                bossMob("elder_guardian", "loyalty"),
                loot("gameplay/fishing", "lure"),
                mob("pillager", "piercing"),
                lootMod("chests/jungle_temple", "minecraft:projectile_protection", 0.5F),
                mobLooting("hoglin", "punch", 0.05F),
                mobLooting("ravager", "punch", 0.05F),
                bossMob("elder_guardian", "riptide"),
                mob("husk", "smite"),
                mobLooting("cat", "swift_sneak", 0.10F),
                mobLooting("ocelot", "swift_sneak", 0.10F),
                loot("trial_chambers", "wind_burst"),
                mobMod("spider", "funkysenchants:spider_legs"),
                mobMod("cave_spider", "funkysenchants:spider_legs"),
                mobMod("blaze", "funkysenchants:blaze_chamber"),
                mobMod("vindicator", "funkysenchants:disarming"),
                lootMod("piglin_bartering", "funkysenchants:gambler"),
                mobMod("piglin_brute", "funkysenchants:shield_bash", 0.10F)
        ));
    }
}
