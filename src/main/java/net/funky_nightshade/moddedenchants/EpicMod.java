package net.funky_nightshade.moddedenchants;

import java.util.List;

final class EpicMod extends ModDropTier {
    EpicMod() {
        super(0.05F, List.of(
                mob("piglin_brute", "sharpness", 0.25F),
                loot("trial_chambers", "breach"),
                mob("ravager", "efficiency", 0.50F),
                mob("phantom", "feather_falling"),
                mob("blaze", "fire_aspect"),
                mob("ghast", "flame", 0.15F),
                loot("gameplay/fishing", "luck_of_the_sea"),
                mob("wither", "infinity"),
                mob("stray", "power"),
                bossMob("elder_guardian", "respiration"),
                lootMod("end_city_treasure", "moddedenchants:ender_eyes"),
                mobMod("cat", "moddedenchants:cat_aura"),
                mobMod("ocelot", "moddedenchants:cat_aura"),
                mobMod("fox", "moddedenchants:animal_husbandry"),
                mobMod("wandering_trader", "moddedenchants:animal_husbandry"),
                mobMod("vex", "moddedenchants:spectral_slash"),
                mobMod("shulker", "moddedenchants:homing"),
                mobMod("pillager", "moddedenchants:swift_reload"),
                mobMod("witch", "moddedenchants:imbibition"),
                mobMod("iron_golem", "moddedenchants:reconstruction"),
                mobMod("zombie", "moddedenchants:infecting_aspect")
        ));
    }
}
