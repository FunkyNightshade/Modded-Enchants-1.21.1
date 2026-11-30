package net.funky_nightshade.moddedenchants;

import java.util.List;

final class LegendaryMod extends ModDropTier {
    LegendaryMod() {
        super("legendary", 0.005F, List.of(
                bossMob("elder_guardian", "fortune"),
                bossMob("warden", "mending"),
                specialMob("warden", "sharpness", SpecialModType.COMBAT_SHARPENING, 0.20F),
                mobMod("warden", "moddedenchants:augmenting_protection", 0.30F),
                specialLoot("nether_bridge", "sharpness", SpecialModType.COMBAT_SHARPENING),
                specialLoot("trial_chambers", "sharpness", SpecialModType.COMBAT_SHARPENING),
                specialLoot("chests/bastion_", "sharpness", SpecialModType.COMBAT_SHARPENING),
                mob("enderman", "silk_touch"),
                mob("pillager", "quick_charge"),
                loot("end_city_treasure", "fortune"),
                loot("nether_bridge", "fortune"),
                loot("piglin_bartering", "looting"),
                lootMod("piglin_bartering", "moddedenchants:translation"),
                mobMod("wither", "moddedenchants:deteriorating_aspect", 0.10F),
                mobMod("evoker", "moddedenchants:summoner", SummonerEffect.EVOKER_DROP_CHANCE),
                lootMod("woodland_mansion", "moddedenchants:conscription"),
                lootMod("stronghold", "moddedenchants:conscription")
        ));
    }
}
