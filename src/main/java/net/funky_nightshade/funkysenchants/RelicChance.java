package net.funky_nightshade.funkysenchants;

/**
 * One entry in the relic loot table list (config: relics.chests.loot_table_chances): where, and the chance a relic turns up
 * there. Written "&lt;loot table path start&gt; &lt;chance&gt;", e.g. "chests/nether_bridge 0.3" or
 * "archaeology/trail_ruins_ 0.1" (every trail ruins table). Where several match, the longest wins, so
 * "chests/shipwreck_treasure" can have its own chance beside "chests/shipwreck_".
 */
public record RelicChance(String path, float chance) {
    public static RelicChance parse(String text) {
        String[] parts = text.trim().split("\\s+");
        if (parts.length != 2) throw new IllegalArgumentException("expected \"<loot table> <chance>\"");
        float chance = Float.parseFloat(parts[1]);
        if (chance < 0 || chance > 1) throw new IllegalArgumentException("chance must be 0 to 1");
        return new RelicChance(parts[0], chance);
    }
}
