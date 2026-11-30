package net.funky_nightshade.moddedenchants;

import java.util.List;

final class EpicMod extends ModDropTier {
    EpicMod() {
        super("epic", 0.015F, List.of(
                mob("piglin_brute", "sharpness", 0.25F),
                loot("trial_chambers", "breach"),
                mob("ravager", "efficiency", 0.50F),
                mob("phantom", "feather_falling"),
                mob("blaze", "fire_aspect"),
                mob("iron_golem", "protection"),
                mob("ghast", "flame", 0.15F),
                loot("gameplay/fishing", "luck_of_the_sea"),
                mob("wither", "infinity"),
                mob("stray", "power"),
                mob("pillager", "multishot"),
                bossMob("elder_guardian", "respiration"),
                mobMod("shulker", "moddedenchants:homing"),
                mobMod("pillager", "moddedenchants:swift_reload"),
                mobMod("zombie", "moddedenchants:infecting_aspect"),
                lootMod("chests/bastion_", "moddedenchants:spotter"),
                lootMod("chests/nether_bridge", "moddedenchants:spotter"),
                lootMod("chests/end_city_treasure", "moddedenchants:spotter"),
                lootMod("woodland_mansion", "moddedenchants:spotter"),
                lootMod("woodland_mansion", "moddedenchants:swift_reload")
        ));
    }
}
