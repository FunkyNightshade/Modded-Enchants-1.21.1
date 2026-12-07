package net.funky_nightshade.funkysenchants;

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
                mobMod("shulker", "funkysenchants:homing"),
                mobMod("pillager", "funkysenchants:swift_reload"),
                mobMod("zombie", "funkysenchants:infecting_aspect"),
                mobMod("witch", "funkysenchants:experience_distillation"),
                mobMod("witch", "funkysenchants:overguard"),
                lootMod("chests/bastion_", "funkysenchants:spotter"),
                lootMod("chests/nether_bridge", "funkysenchants:spotter"),
                lootMod("chests/end_city_treasure", "funkysenchants:spotter"),
                lootMod("woodland_mansion", "funkysenchants:spotter"),
                lootMod("woodland_mansion", "funkysenchants:swift_reload")
        ));
    }
}
