package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * One way an item from this mod drops, described for recipe viewers like JEI. Built from the same tables and chances
 * the loot modifiers roll, so the two can't drift apart.
 *
 * @param fromMob whether {@code source} is an entity id path (killing it) rather than a loot table path fragment
 * @param source  the entity id path, or the part of a loot table path the drop matches
 * @param result  what drops
 * @param chance  the chance per kill or per loot table roll, 0 to 1
 * @param tier    what kind of drop this is, for the label: common, epic, legendary, tainted, essence, potion
 * @param note    an extra condition to show, or null
 */
public record ModDropInfo(boolean fromMob, String source, ItemStack result, float chance, String tier,
                          @Nullable String note) {
    /** The loot table fragment that stands for every chest. */
    public static final String ANY_CHEST = "chests/";

    /** The loot table fragment JEI shows for the fallback structure chests. */
    public static final String FALLBACK_STRUCTURES = "fallback_structures";

    public static List<ModDropInfo> all(HolderLookup.Provider registries) {
        List<ModDropInfo> all = new ArrayList<>();
        for (ModDropTier tier : ModDropTiers.ALL) all.addAll(tier.describe());

        // Each fallback mod has an even share of the chance a structure chest holds one
        var fallback = ModDropTiers.fallbackEnchantments(registries);
        for (var holder : fallback) {
            all.add(new ModDropInfo(false, FALLBACK_STRUCTURES, ModdedGear.modFor(holder.key(), 1),
                    ModDropTiers.FALLBACK_CHANCE / fallback.size(), "epic", "fallback"));
        }

        ItemStack tainted = new ItemStack(FunkysEnchants.TAINTED_MOD_ITEM.get());
        all.add(new ModDropInfo(false, "trial_chambers", tainted, TaintedModDrops.TRIAL_CHAMBER_CHANCE,
                "tainted", null));
        all.add(new ModDropInfo(false, "trial_chambers/reward_ominous", tainted, TaintedModDrops.OMINOUS_VAULT_CHANCE,
                "tainted", null));
        all.add(new ModDropInfo(false, "chests/end_city_treasure", tainted, TaintedModDrops.END_CITY_CHANCE,
                "tainted", null));
        all.add(new ModDropInfo(false, "chests/nether_bridge", tainted, TaintedModDrops.FORTRESS_CHANCE,
                "tainted", null));
        all.add(new ModDropInfo(true, "ender_dragon", tainted, 1.0F, "tainted", "ender_dragon"));

        for (String chest : ModDropsLootModifier.MOB_ESSENCE_CHESTS) {
            all.add(new ModDropInfo(false, chest, MobEssence.createBlank(),
                    ModDropsLootModifier.MOB_ESSENCE_CHEST_CHANCE, "essence", null));
        }
        for (String chest : ModDropsLootModifier.SPECTRAL_SLASH_CHESTS) {
            all.add(new ModDropInfo(false, chest, ModdedGear.modFor(ModDropsLootModifier.SPECTRAL_SLASH, 1),
                    ModDropsLootModifier.SPECTRAL_SLASH_CHANCE, "epic", "treasure"));
        }
        all.addAll(ConditionalModDrops.describe());
        all.add(new ModDropInfo(true, "witch", new ItemStack(FunkysEnchants.CURSING_POTION_ITEM.get()),
                ModDropsLootModifier.CURSING_POTION_CHANCE, "potion", null));
        all.add(new ModDropInfo(false, "breeding",
                ModdedGear.modFor(AnimalHusbandryEffect.KEY, 1),
                AnimalHusbandryEffect.BREEDING_DROP_CHANCE, "epic", null));
        for (String boss : ModDropsLootModifier.BOSSES) {
            all.add(new ModDropInfo(true, boss, new ItemStack(FunkysEnchants.MOD_POINT_UPGRADE_ITEM.get()),
                    ModDropsLootModifier.CAPACITY_UPGRADE_BOSS_CHANCE, "upgrade", null));
        }
        return all;
    }

    /** Each creature a blank Mob Essence can capture, with the essence it becomes. */
    public static List<ModDropInfo> essenceCaptures() {
        List<ModDropInfo> captures = new ArrayList<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            MobEssence essence = MobEssence.fromEntity(type);
            if (essence == null) continue;
            ItemStack stack = MobEssence.createBlank();
            stack.set(FunkysEnchants.MOB_ESSENCE.get(), essence);
            captures.add(new ModDropInfo(true, BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath(), stack, 1.0F,
                    "capture", "capture"));
        }
        return captures;
    }
}
