package net.funky_nightshade.funkysenchants;

import java.util.List;

final class EpicMod extends ModDropTier {
    EpicMod() {
        super("epic", 0.015F, List.of(
                mob("piglin_brute", "sharpness", 0.25F),
                loot("trial_chambers", "breach"),
                loot("abandoned_mineshaft", "efficiency"),
                loot("simple_dungeon", "efficiency"),
                loot("chests/bastion_", "efficiency"),
                mob("blaze", "fire_aspect"),
                mobMod("blaze", "funkysenchants:ignition"),
                mob("iron_golem", "protection"),
                mob("ghast", "flame", 0.15F),
                loot("gameplay/fishing", "luck_of_the_sea"),
                lootMod("gameplay/fishing", "funkysenchants:live_reel"),
                mob("wither", "infinity", 0.3333F),
                mobLooting("stray", "power", 0.075F),
                mob("pillager", "multishot"),
                bossMob("elder_guardian", "respiration"),
                mobMod("breeze", "funkysenchants:homing"),
                mobMod("breeze", "funkysenchants:updraft"),
                lootMod("trial_chambers", "funkysenchants:homing"),
                mobModLooting("bogged", "funkysenchants:seeking_deflection", 0.075F),
                mobMod("pillager", "funkysenchants:swift_reload"),
                mobMod("witch", "funkysenchants:overguard"),
                mobMod("witch", "funkysenchants:coating"),
                mobMod("shulker", "funkysenchants:capacity"),
                lootMod("chests/end_city_treasure", "funkysenchants:capacity"),
                lootMod("chests/end_city_treasure", "funkysenchants:afterburner", 0.075F),
                lootMod("chests/end_city_treasure", "funkysenchants:avian_flight", 0.075F),
                mobMod("enderman", "funkysenchants:endbound"),
                lootMod("chests/end_city_treasure", "funkysenchants:suction"),
                mobMod("allay", "funkysenchants:suction"),
                lootMod("chests/end_city_treasure", "funkysenchants:endbound"),
                lootMod("chests/bastion_", "funkysenchants:spotter"),
                lootMod("chests/nether_bridge", "funkysenchants:spotter"),
                lootMod("chests/end_city_treasure", "funkysenchants:spotter"),
                lootMod("woodland_mansion", "funkysenchants:spotter"),
                lootMod("woodland_mansion", "funkysenchants:swift_reload")
        ));
    }
}
