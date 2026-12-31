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
        // The ender dragon's mods roll once for each player at the fight
        int rolls = isDragonKill(context)
                ? Math.max(1, TaintedModDrops.playersAtFight(context, context.getParamOrNull(LootContextParams.THIS_ENTITY)))
                : 1;
        for (int roll = 0; roll < rolls; roll++) {
            for (ModDropTier tier : ModDropTiers.ALL) {
                generatedLoot.addAll(tier.roll(context));
            }
            ModDropTiers.rollFallback(context).ifPresent(generatedLoot::add);
        }
        generatedLoot.addAll(TaintedModDrops.roll(context));
        // Lucky Lure: only fished up with a rod that has both Lure and Luck of the Sea at their max level
        if (context.getQueriedLootTableId().getPath().startsWith("gameplay/fishing")
                && context.getRandom().nextFloat() < FunkysConfig.DROPS_SPECIAL_LUCKY_LURE_CHANCE.get() && maxedFishingRod(context)
                && FunkysConfig.isModEnabled(SpecialModType.LUCKY_LURE.enchantmentKey())) {
            // (a mod of the Lucky Lure enchantment comes marked as that special mod)
            generatedLoot.add(ModdedGear.modFor(SpecialModType.LUCKY_LURE.enchantmentKey(), 1));
        }
        // A Luck of the Sea III rod can also fish up the sea's own mods, each at its rarity's fishing chance, raised by luck
        if (context.getQueriedLootTableId().getPath().startsWith("gameplay/fishing") && maxedFishingRod(context)) {
            for (ResourceKey<Enchantment> key : FunkysConfig.DROPS_SPECIAL_LUCK_ROD_MODS.get()) {
                if (!FunkysConfig.isModEnabled(key)) continue;
                ItemStack mod = ModdedGear.modFor(key, 1);
                if (context.getRandom().nextFloat() < fishingRarityChance(mod, context.getLevel().registryAccess())
                        * ModDropTier.fishingLuckMultiplier(context.getLuck())) {
                    generatedLoot.add(mod);
                }
            }
        }
        // A fished mod is the whole catch: it replaces the fish (or junk, or treasure) rather than coming with it
        if (generatedLoot.size() > before && context.getQueriedLootTableId().getPath().startsWith("gameplay/fishing")) {
            ItemStack mod = generatedLoot.get(before);
            generatedLoot.clear();
            generatedLoot.add(mod);
            return generatedLoot;
        }
        String path = context.getQueriedLootTableId().getPath();
        // Buried treasure (by default) holds the Remnant's wares: a roll for one mod of each rarity
        if (FunkysConfig.REMNANT_POOL_CHESTS.get().contains(path)) {
            rollRemnantPool(ModRarity.COMMON, FunkysConfig.COMMON_CHEST_CHANCE.get(), context, generatedLoot);
            rollRemnantPool(ModRarity.EPIC, FunkysConfig.EPIC_CHEST_CHANCE.get(), context, generatedLoot);
            rollRemnantPool(ModRarity.LEGENDARY, FunkysConfig.LEGENDARY_CHEST_CHANCE.get(), context, generatedLoot);
        }
        if (FunkysConfig.MOB_ESSENCE_CHESTS.get().stream().anyMatch(path::startsWith)
                && FunkysConfig.isModEnabled(MobEssence.ENCHANTMENT)
                && context.getRandom().nextFloat() < FunkysConfig.DROPS_SPECIAL_MOB_ESSENCE_CHANCE.get()) {
            generatedLoot.add(MobEssence.createBlank());
        }
        // Relics switched off: none, not even the ones a loot table lists itself (the illager basement's)
        if (!FunkysConfig.RELICS_ENABLED.get()) {
            generatedLoot.removeIf(stack -> stack.getItem() instanceof net.funky_nightshade.funkysenchants.item.RelicItem);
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
        // Potions of Cursing and Cursing Arrows switched off: none, not even ones a loot table lists itself
        if (!FunkysConfig.CURSING_ITEMS_ENABLED.get()) {
            generatedLoot.removeIf(stack -> stack.is(FunkysEnchants.CURSING_POTION_ITEM.get())
                    || stack.is(FunkysEnchants.CURSING_SPLASH_POTION_ITEM.get()) || stack.is(FunkysEnchants.CURSING_ARROW_ITEM.get()));
        }
        if (context.getQueriedLootTableId().getPath().equals("entities/witch")
                && FunkysConfig.CURSING_ITEMS_ENABLED.get()
                && context.getRandom().nextFloat() < FunkysConfig.CURSING_WITCH_POTION_DROPS_CHANCE.get()) {
            generatedLoot.add(new ItemStack(FunkysEnchants.CURSING_POTION_ITEM.get()));
        }
        if (isBossKill(context) && context.getRandom().nextFloat() < FunkysConfig.DROPS_SPECIAL_MOD_CAPACITY_UPGRADE_CHANCE.get()) {
            generatedLoot.add(new ItemStack(FunkysEnchants.MOD_POINT_UPGRADE_ITEM.get()));
        }
        return generatedLoot;
    }

    /**
     * A relic in this chest (or brushed block, or vault), if it can hold one and the chance comes up: its loot table's
     * own chance when listed (the longest match), otherwise any chest's. Common, epic or legendary by the configured
     * weights (50, 30 and 20 by default).
     */
    private static java.util.Optional<ItemStack> rollRelic(LootContext context, String path) {
        if (!FunkysConfig.RELICS_ENABLED.get()) return java.util.Optional.empty();
        float chance;
        RelicChance listed = FunkysConfig.RELIC_LOOT_TABLES.get().stream()
                .filter(entry -> path.startsWith(entry.path()))
                .max(java.util.Comparator.comparingInt(entry -> entry.path().length()))
                .orElse(null);
        if (listed != null) {
            chance = listed.chance();
        } else if (FunkysConfig.RELIC_EVERY_CHEST.get() && path.startsWith("chests/")) {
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
        ItemStack stack = new ItemStack(relic);
        // Remembers where it was found, to hand out an item from there when cracked (see RelicMenu)
        stack.set(FunkysEnchants.RELIC_SOURCE.get(), context.getQueriedLootTableId());
        return java.util.Optional.of(stack);
    }

    private static void rollRemnantPool(ModRarity rarity, float chance, LootContext context, List<ItemStack> loot) {
        if (context.getRandom().nextFloat() >= chance) return;
        BarterRewards.rollOfRarity(rarity, context.getLevel().registryAccess(), context.getRandom()).ifPresent(loot::add);
    }

    /** The fishing chance of a mod's rarity tier with no luck: common, epic or legendary (a curse counts as common). */
    static float fishingRarityChance(ItemStack mod, @javax.annotation.Nullable net.minecraft.core.HolderLookup.Provider registries) {
        return switch (ModRarity.of(mod, registries)) {
            case EPIC -> FunkysConfig.FISHING_EPIC_CHANCE.get();
            case LEGENDARY -> FunkysConfig.FISHING_LEGENDARY_CHANCE.get();
            default -> FunkysConfig.FISHING_COMMON_CHANCE.get();
        };
    }

    /** Luck of the Sea III on the rod that made this catch. */
    private static boolean maxedFishingRod(LootContext context) {
        ItemStack rod = context.getParamOrNull(LootContextParams.TOOL);
        if (rod == null || rod.isEmpty()) return false;
        return ModdedGear.netLevel(rod, net.minecraft.world.item.enchantment.Enchantments.LUCK_OF_THE_SEA) >= 3;
    }

    /** The ender dragon's own death loot. */
    private static boolean isDragonKill(LootContext context) {
        return context.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof LivingEntity dragon
                && dragon.getType() == net.minecraft.world.entity.EntityType.ENDER_DRAGON
                && dragon.getLootTable().location().equals(context.getQueriedLootTableId());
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
