package net.funky_nightshade.moddedenchants;

import java.util.List;

final class LegendaryMod extends ModDropTier {
    LegendaryMod() {
        super(0.01F, List.of(
                bossMob("elder_guardian", "fortune"),
                bossMob("warden", "mending"),
                specialMob("warden", "sharpness", SpecialModType.COMBAT_SHARPENING, 0.20F),
                mob("iron_golem", "protection"),
                mob("enderman", "silk_touch"),
                loot("piglin_bartering", "looting"),
                lootMod("piglin_bartering", "moddedenchants:translation"),
                mobMod("wither", "moddedenchants:deteriorating_aspect", 0.30F)
        ));
    }
}
