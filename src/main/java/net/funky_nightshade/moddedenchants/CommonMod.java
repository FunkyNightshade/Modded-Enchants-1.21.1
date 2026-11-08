package net.funky_nightshade.moddedenchants;

import java.util.List;

final class CommonMod extends ModDropTier {
    CommonMod() {
        super(0.10F, List.of(
                mob("guardian", "aqua_affinity"),
                loot("abandoned_mineshaft", "bane_of_arthropods"),
                loot("abandoned_mineshaft", "blast_protection"),
                mob("drowned", "channeling"),
                loot("shipwreck", "channeling"),
                loot("underwater_ruin", "channeling"),
                loot("trial_chambers", "density"),
                mob("drowned", "depth_strider"),
                loot("gameplay/fishing", "depth_strider"),
                mob("magma_cube", "fire_protection"),
                mob("polar_bear", "frost_walker"),
                mob("guardian", "impaling"),
                mob("hoglin", "knockback"),
                bossMob("elder_guardian", "loyalty"),
                loot("gameplay/fishing", "lure"),
                mob("pillager", "multishot"),
                mob("vindicator", "multishot"),
                mob("evoker", "multishot"),
                mob("illusioner", "multishot"),
                mob("pillager", "piercing"),
                mob("vindicator", "piercing"),
                mob("evoker", "piercing"),
                mob("illusioner", "piercing"),
                mob("parched", "projectile_protection"),
                mob("hoglin", "punch"),
                mob("pillager", "quick_charge"),
                mob("vindicator", "quick_charge"),
                mob("evoker", "quick_charge"),
                mob("illusioner", "quick_charge"),
                bossMob("elder_guardian", "riptide"),
                mob("husk", "smite"),
                mob("wither_skeleton", "soul_speed"),
                mob("husk", "sweeping_edge"),
                mob("cat", "swift_sneak"),
                mob("ocelot", "swift_sneak"),
                mob("pufferfish", "thorns"),
                mob("iron_golem", "unbreaking"),
                loot("trial_chambers", "wind_burst"),
                specialMobMod("spider", "moddedenchants:spider_legs", SpecialModType.SPIDER_LEGS, 0.05F),
                mobMod("iron_golem", "moddedenchants:disarming"),
                mobMod("vindicator", "moddedenchants:disarming"),
                mobMod("creeper", "moddedenchants:defuser")
        ));
    }
}
