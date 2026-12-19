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
    public static final String FALLBACK_ANY_CHEST = "fallback_any_chest";

    /** Every drop, as JEI shows it: without the drops and mods the config switched off. */
    public static List<ModDropInfo> all(HolderLookup.Provider registries) {
        List<ModDropInfo> all = everyDrop(registries);
        all.removeIf(info -> info.chance() <= 0.0F || !enabled(info.result()));
        return all;
    }

    /** Every drop, switched off or not, for working out mods' rarities (which a switched-off drop shouldn't change). */
    static List<ModDropInfo> everyDrop(HolderLookup.Provider registries) {
        List<ModDropInfo> all = new ArrayList<>();
        for (ModDropTier tier : ModDropTiers.ALL) all.addAll(tier.describe());

        // Each fallback mod has an equal share of the chance a chest holds one
        var fallback = ModDropTiers.fallbackEnchantments(registries);
        for (var holder : fallback) {
            ModRarity rarity = ModRarity.configured(holder.key());
            all.add(new ModDropInfo(false, FunkysConfig.DROPS_FALLBACK_EVERY_CHEST.get() ? FALLBACK_ANY_CHEST : FALLBACK_STRUCTURES,
                    ModdedGear.modFor(holder.key(), 1), FunkysConfig.DROPS_FALLBACK_CHANCE.get() / fallback.size(),
                    rarity != null ? rarity.id() : "epic", FunkysConfig.DROPS_FALLBACK_EVERY_CHEST.get() ? null : "fallback"));
        }

        ItemStack tainted = new ItemStack(FunkysEnchants.TAINTED_MOD_ITEM.get());
        all.add(new ModDropInfo(false, "trial_chambers", tainted, FunkysConfig.DROPS_TAINTED_TRIAL_CHAMBERS_CHANCE.get(),
                "tainted", null));
        all.add(new ModDropInfo(false, "trial_chambers/reward_ominous", tainted, FunkysConfig.DROPS_TAINTED_OMINOUS_VAULTS_CHANCE.get(),
                "tainted", null));
        all.add(new ModDropInfo(false, "chests/end_city_treasure", tainted, FunkysConfig.DROPS_TAINTED_END_CITIES_CHANCE.get(),
                "tainted", null));
        all.add(new ModDropInfo(false, "chests/nether_bridge", tainted, FunkysConfig.DROPS_TAINTED_NETHER_FORTRESSES_CHANCE.get(),
                "tainted", null));
        all.add(new ModDropInfo(false, "chests/bastion_", tainted, FunkysConfig.DROPS_TAINTED_BASTIONS_CHANCE.get(),
                "tainted", null));
        all.add(new ModDropInfo(true, "ender_dragon", tainted, 1.0F, "tainted", "ender_dragon"));

        for (String chest : FunkysConfig.MOB_ESSENCE_CHESTS.get()) {
            all.add(new ModDropInfo(false, chest, MobEssence.createBlank(),
                    FunkysConfig.DROPS_SPECIAL_MOB_ESSENCE_CHANCE.get(), "essence", null));
        }
        for (String chest : FunkysConfig.SPECTRAL_SLASH_CHESTS.get()) {
            all.add(new ModDropInfo(false, chest, ModdedGear.modFor(ModDropsLootModifier.SPECTRAL_SLASH, 1),
                    FunkysConfig.DROPS_SPECIAL_SPECTRAL_SLASH_CHANCE.get(), "epic", "treasure"));
        }
        all.addAll(ConditionalModDrops.describe());
        all.add(new ModDropInfo(true, "witch", new ItemStack(FunkysEnchants.CURSING_POTION_ITEM.get()),
                FunkysConfig.CURSING_WITCH_POTION_DROPS_CHANCE.get(), "potion", null));
        all.add(new ModDropInfo(false, "breeding",
                ModdedGear.modFor(AnimalHusbandryEffect.KEY, 1),
                FunkysConfig.DROPS_CONDITIONAL_ANIMAL_HUSBANDRY_CHANCE.get(), "epic", null));
        for (String boss : FunkysConfig.CAPACITY_UPGRADE_BOSSES.get()) {
            all.add(new ModDropInfo(true, boss, new ItemStack(FunkysEnchants.MOD_POINT_UPGRADE_ITEM.get()),
                    FunkysConfig.DROPS_SPECIAL_MOD_CAPACITY_UPGRADE_CHANCE.get(), "upgrade", null));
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

    private static boolean enabled(ItemStack stack) {
        EnchantMod mod = stack.get(FunkysEnchants.ENCHANT_MOD.get());
        return mod == null || FunkysConfig.isModEnabled(mod.enchantment());
    }
}
