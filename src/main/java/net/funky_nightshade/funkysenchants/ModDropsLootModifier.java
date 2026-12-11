package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;

import java.util.List;

public final class ModDropsLootModifier extends LootModifier {
    public static final MapCodec<ModDropsLootModifier> CODEC =
            RecordCodecBuilder.mapCodec(instance ->
                    codecStart(instance).apply(instance, ModDropsLootModifier::new));

    // The chests and bosses each special drop comes from are in the config (drops.special)
    static final ResourceKey<Enchantment> SPECTRAL_SLASH = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "spectral_slash"));

    public ModDropsLootModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
        int before = generatedLoot.size();
        for (ModDropTier tier : ModDropTiers.ALL) {
            generatedLoot.addAll(tier.roll(context));
        }
        ModDropTiers.rollFallback(context).ifPresent(generatedLoot::add);
        generatedLoot.addAll(TaintedModDrops.roll(context));
        // Lucky Lure: only fished up with a rod that has both Lure and Luck of the Sea at their max level
        if (context.getQueriedLootTableId().getPath().startsWith("gameplay/fishing")
                && context.getRandom().nextFloat() < FunkysConfig.DROPS_SPECIAL_LUCKY_LURE_CHANCE.get() && maxedFishingRod(context)
                && FunkysConfig.isModEnabled(net.minecraft.world.item.enchantment.Enchantments.LURE)) {
            ItemStack luckyLure = ModdedGear.modFor(net.minecraft.world.item.enchantment.Enchantments.LURE, 1);
            luckyLure.set(FunkysEnchants.SPECIAL_MOD.get(), SpecialModType.LUCKY_LURE);
            generatedLoot.add(luckyLure);
        }
        // A fished mod is the whole catch: it replaces the fish (or junk, or treasure) rather than coming with it
        if (generatedLoot.size() > before && context.getQueriedLootTableId().getPath().startsWith("gameplay/fishing")) {
            ItemStack mod = generatedLoot.get(before);
            generatedLoot.clear();
            generatedLoot.add(mod);
            return generatedLoot;
        }
        String path = context.getQueriedLootTableId().getPath();
        if (FunkysConfig.MOB_ESSENCE_CHESTS.get().stream().anyMatch(path::startsWith)
                && FunkysConfig.isModEnabled(MobEssence.ENCHANTMENT)
                && context.getRandom().nextFloat() < FunkysConfig.DROPS_SPECIAL_MOB_ESSENCE_CHANCE.get()) {
            generatedLoot.add(MobEssence.createBlank());
        }
        rollRelic(context, path).ifPresent(relic -> {
            // Brushing turns up a single item (the rest would be lost): a relic found there is the whole find
            if (path.startsWith("archaeology/")) generatedLoot.clear();
            generatedLoot.add(relic);
        });
        // End ship chests use the end city treasure table too
        if (FunkysConfig.SPECTRAL_SLASH_CHESTS.get().contains(path) && FunkysConfig.isModEnabled(SPECTRAL_SLASH)
                && context.getRandom().nextFloat() < FunkysConfig.DROPS_SPECIAL_SPECTRAL_SLASH_CHANCE.get()) {
            generatedLoot.add(ModdedGear.modFor(SPECTRAL_SLASH, 1));
        }
        if (context.getQueriedLootTableId().getPath().equals("entities/witch")
                && context.getRandom().nextFloat() < FunkysConfig.CURSING_WITCH_POTION_DROPS_CHANCE.get()) {
            generatedLoot.add(new ItemStack(FunkysEnchants.CURSING_POTION_ITEM.get()));
        }
        if (isBossKill(context) && context.getRandom().nextFloat() < FunkysConfig.DROPS_SPECIAL_MOD_CAPACITY_UPGRADE_CHANCE.get()) {
            generatedLoot.add(new ItemStack(FunkysEnchants.MOD_POINT_UPGRADE_ITEM.get()));
        }
        return generatedLoot;
    }

    /**
     * A relic in this chest, if it can hold one (any chest by default, otherwise a listed one) and the chance comes up:
     * common, epic or legendary by the configured weights (70, 20 and 10 by default).
     */
    private static java.util.Optional<ItemStack> rollRelic(LootContext context, String path) {
        float chance;
        // Trial chamber vaults: their rewards are loot tables too
        if (path.equals("chests/trial_chambers/reward")) {
            chance = FunkysConfig.RELIC_VAULT_CHANCE.get();
        } else if (path.equals("chests/trial_chambers/reward_ominous")) {
            chance = FunkysConfig.RELIC_OMINOUS_VAULT_CHANCE.get();
        } else if (path.startsWith("archaeology/")) {
            // Suspicious sand and gravel
            chance = FunkysConfig.RELIC_ARCHAEOLOGY_CHANCE.get();
        } else if (FunkysConfig.RELIC_RICH_CHESTS.get().stream().anyMatch(path::startsWith)) {
            // End cities, bastions, fortresses, strongholds and treasure chests: better odds
            chance = FunkysConfig.RELIC_RICH_CHEST_CHANCE.get();
        } else if (FunkysConfig.RELIC_EVERY_CHEST.get() ? path.startsWith("chests/")
                : FunkysConfig.RELIC_CHESTS.get().stream().anyMatch(path::startsWith)) {
            chance = FunkysConfig.RELIC_CHEST_CHANCE.get();
        } else {
            return java.util.Optional.empty();
        }
        if (context.getRandom().nextFloat() >= chance) return java.util.Optional.empty();
        float common = FunkysConfig.RELIC_CHEST_WEIGHT_COMMON.get();
        float epic = FunkysConfig.RELIC_CHEST_WEIGHT_EPIC.get();
        float legendary = FunkysConfig.RELIC_CHEST_WEIGHT_LEGENDARY.get();
        float total = common + epic + legendary;
        if (total <= 0) return java.util.Optional.empty();
        float pick = context.getRandom().nextFloat() * total;
        net.minecraft.world.item.Item relic = pick < common ? FunkysEnchants.COMMON_RELIC_ITEM.get()
                : pick < common + epic || legendary <= 0 ? FunkysEnchants.EPIC_RELIC_ITEM.get()
                : FunkysEnchants.LEGENDARY_RELIC_ITEM.get();
        return java.util.Optional.of(new ItemStack(relic));
    }

    /** Lure III and Luck of the Sea III on the rod that made this catch. */
    private static boolean maxedFishingRod(LootContext context) {
        ItemStack rod = context.getParamOrNull(LootContextParams.TOOL);
        if (rod == null || rod.isEmpty()) return false;
        return ModdedGear.netLevel(rod, net.minecraft.world.item.enchantment.Enchantments.LURE) >= 3
                && ModdedGear.netLevel(rod, net.minecraft.world.item.enchantment.Enchantments.LUCK_OF_THE_SEA) >= 3;
    }

    /** A boss's own death loot, not blocks or other tables it rolls with itself as the entity. */
    private static boolean isBossKill(LootContext context) {
        if (!(context.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof LivingEntity boss)
                || !boss.getLootTable().location().equals(context.getQueriedLootTableId())) return false;
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(boss.getType());
        return id.getNamespace().equals("minecraft") && FunkysConfig.CAPACITY_UPGRADE_BOSSES.get().contains(id.getPath());
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
