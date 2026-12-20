package net.funky_nightshade.funkysenchants;

import java.util.List;

final class CommonMod extends ModDropTier {
    CommonMod() {
        super("common", 0.025F, List.of(
                mob("guardian", "aqua_affinity"),
                loot("abandoned_mineshaft", "bane_of_arthropods"),
                loot("abandoned_mineshaft", "blast_protection"),
                mob("drowned", "channeling"),
                loot("shipwreck", "channeling"),
                loot("underwater_ruin", "channeling"),
                loot("trial_chambers", "density"),
                mob("drowned", "depth_strider"),
                loot("gameplay/fishing", "depth_strider"),
                mob("magma_cube", "fire_protection", 0.01F),
                mob("polar_bear", "frost_walker"),
                mob("guardian", "impaling"),
                mobLooting("hoglin", "knockback", 0.05F),
                bossMob("elder_guardian", "loyalty"),
                loot("gameplay/fishing", "lure"),
                mob("pillager", "piercing"),
                mobLooting("hoglin", "punch", 0.05F),
                bossMob("elder_guardian", "riptide"),
                mob("husk", "smite"),
                mob("wither_skeleton", "soul_speed"),
                mob("husk", "sweeping_edge"),
                mob("cat", "swift_sneak"),
                mob("ocelot", "swift_sneak"),
                mob("iron_golem", "unbreaking"),
                loot("trial_chambers", "wind_burst"),
                specialMobMod("spider", "funkysenchants:spider_legs", SpecialModType.SPIDER_LEGS, -1.0F),
                specialMobMod("cave_spider", "funkysenchants:spider_legs", SpecialModType.SPIDER_LEGS, -1.0F),
                mobMod("iron_golem", "funkysenchants:disarming"),
                mobMod("vindicator", "funkysenchants:disarming"),
                mobMod("creeper", "funkysenchants:defuser"),
                mobMod("drowned", "funkysenchants:tracer"),
                mobMod("skeleton", "funkysenchants:shrapnel"),
                mobMod("piglin_brute", "funkysenchants:shield_bash", 0.10F)
        ));
    }
}
