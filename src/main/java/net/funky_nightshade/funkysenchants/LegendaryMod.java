package net.funky_nightshade.funkysenchants;

import java.util.List;

final class LegendaryMod extends ModDropTier {
    LegendaryMod() {
        super("legendary", 0.005F, List.of(
                bossMob("elder_guardian", "fortune"),
                bossMob("warden", "mending"),
                mobMod("warden", "funkysenchants:berserkers_edge", 0.20F),
                mobMod("warden", "funkysenchants:augmenting_protection", 0.30F),
                lootMod("nether_bridge", "funkysenchants:berserkers_edge"),
                lootMod("trial_chambers", "funkysenchants:berserkers_edge"),
                lootMod("chests/bastion_", "funkysenchants:berserkers_edge"),
                mob("enderman", "silk_touch"),
                mob("pillager", "quick_charge"),
                loot("end_city_treasure", "fortune"),
                loot("nether_bridge", "fortune"),
                loot("abandoned_mineshaft", "fortune"),
                loot("simple_dungeon", "fortune"),
                loot("chests/desert_pyramid", "fortune"),
                loot("piglin_bartering", "looting"),
                lootMod("piglin_bartering", "funkysenchants:translation"),
                mobMod("wither", "funkysenchants:deteriorating_aspect", 0.10F),
                mobMod("ender_dragon", "funkysenchants:draconic_overguard", 0.3333F),
                mobMod("evoker", "funkysenchants:summoner", 0.50F),
                lootMod("chests/end_city_treasure", "funkysenchants:summoner"),
                mobMod("zombie", "funkysenchants:infecting_aspect"),
                lootMod("woodland_mansion", "funkysenchants:conscription"),
                lootMod("stronghold", "funkysenchants:conscription"),
                mobMod("vex", "funkysenchants:conscription"),
                lootMod("pillager_outpost", "funkysenchants:conscription"),
                lootMod("chests/igloo", "funkysenchants:conscription"),
                lootMod("abandoned_mineshaft", "funkysenchants:scaling_efficiency"),
                lootMod("nether_bridge", "funkysenchants:scaling_efficiency"),
                lootMod("simple_dungeon", "funkysenchants:scaling_efficiency"),
                lootMod("chests/end_city_treasure", "funkysenchants:containment"),
                mobMod("shulker", "funkysenchants:containment", 0.10F)
        ));
    }
}
