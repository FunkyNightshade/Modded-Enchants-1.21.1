package net.funky_nightshade.funkysenchants;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Optional;

/**
 * One entry in a relic's loot list (config: relics.loot): an item and the chance the relic holds it instead of
 * experience, with how many. Written "&lt;item id&gt; &lt;chance&gt; [min] [max]", e.g. "minecraft:cobweb 0.05" or
 * "funkysenchants:drain_reducer 0.05 1 2"; or "mod &lt;chance&gt;" for a random mod of the relic's own rarity, and
 * "mod &lt;rarity&gt; &lt;chance&gt;" (common, epic or legendary) for one of another.
 *
 * @param item   the item, or null for a mod
 * @param rarity the mod's rarity, or null for the relic's own (unused for an item)
 */
public record RelicLoot(@Nullable ResourceLocation item, @Nullable ModRarity rarity, float chance, int min, int max) {
    public static RelicLoot parse(String text) {
        String[] parts = text.trim().split("\\s+");
        int at = 1;
        ResourceLocation item = null;
        ModRarity rarity = null;
        if (parts[0].equalsIgnoreCase("mod")) {
            if (parts.length > 2) {
                rarity = ModRarity.valueOf(parts[1].toUpperCase(Locale.ROOT));
                if (rarity == ModRarity.CURSE) throw new IllegalArgumentException("a relic can't hold a curse mod");
                at = 2;
            }
        } else {
            item = FunkysConfig.id(parts[0]);
        }
        if (parts.length <= at) throw new IllegalArgumentException("no chance given");
        float chance = Float.parseFloat(parts[at]);
        if (chance < 0 || chance > 1) throw new IllegalArgumentException("chance must be 0 to 1");
        int min = parts.length > at + 1 ? Integer.parseInt(parts[at + 1]) : 1;
        int max = parts.length > at + 2 ? Integer.parseInt(parts[at + 2]) : min;
        if (min < 1 || max < 1) throw new IllegalArgumentException("counts must be at least 1");
        return new RelicLoot(item, rarity, chance, Math.min(min, max), Math.max(min, max));
    }

    /** The item this entry names, if it's an item and it exists. */
    public Optional<Item> resolve() {
        return item == null ? Optional.empty() : BuiltInRegistries.ITEM.getOptional(item);
    }

    /** A stack of this entry's item, of this many (no more than a stack holds). */
    public ItemStack stack(Item item, int count) {
        ItemStack stack = new ItemStack(item);
        stack.setCount(Math.min(count, stack.getMaxStackSize()));
        return stack;
    }
}
