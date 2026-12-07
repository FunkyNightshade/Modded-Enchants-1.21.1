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

    static final float CURSING_POTION_CHANCE = 0.10F;
    /**
     * Blank Mob Essence is a treasure mod: only these chests hold it, rarer than anything vanilla puts in them.
     * Each entry is the start of a loot table path, so "chests/bastion_" covers every bastion chest.
     */
    static final float MOB_ESSENCE_CHEST_CHANCE = 0.01F;
    static final List<String> MOB_ESSENCE_CHESTS = List.of(
            "chests/buried_treasure", "chests/end_city_treasure", "chests/bastion_", "chests/nether_bridge",
            "chests/stronghold_");
    /** Spectral Slash is a treasure mod too, at the same odds, from end city, end ship and nether fortress chests. */
    static final float SPECTRAL_SLASH_CHANCE = MOB_ESSENCE_CHEST_CHANCE;
    static final List<String> SPECTRAL_SLASH_CHESTS = List.of("chests/end_city_treasure", "chests/nether_bridge");
    static final ResourceKey<Enchantment> SPECTRAL_SLASH = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "spectral_slash"));
    /** Chance of a Mod Capacity Upgrade from each boss kill. Looting doesn't change it. */
    static final float CAPACITY_UPGRADE_BOSS_CHANCE = 0.333F;
    /** Per catch, on a rod with Lure III and Luck of the Sea III: Lucky Lure. */
    static final float LUCKY_LURE_CHANCE = 0.01F;
    static final List<String> BOSSES = List.of("ender_dragon", "wither", "elder_guardian", "warden");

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
                && context.getRandom().nextFloat() < LUCKY_LURE_CHANCE && maxedFishingRod(context)) {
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
        if (MOB_ESSENCE_CHESTS.stream().anyMatch(path::startsWith)
                && context.getRandom().nextFloat() < MOB_ESSENCE_CHEST_CHANCE) {
            generatedLoot.add(MobEssence.createBlank());
        }
        // End ship chests use the end city treasure table too
        if (SPECTRAL_SLASH_CHESTS.contains(path) && context.getRandom().nextFloat() < SPECTRAL_SLASH_CHANCE) {
            generatedLoot.add(ModdedGear.modFor(SPECTRAL_SLASH, 1));
        }
        if (context.getQueriedLootTableId().getPath().equals("entities/witch")
                && context.getRandom().nextFloat() < CURSING_POTION_CHANCE) {
            generatedLoot.add(new ItemStack(FunkysEnchants.CURSING_POTION_ITEM.get()));
        }
        if (isBossKill(context) && context.getRandom().nextFloat() < CAPACITY_UPGRADE_BOSS_CHANCE) {
            generatedLoot.add(new ItemStack(FunkysEnchants.MOD_POINT_UPGRADE_ITEM.get()));
        }
        return generatedLoot;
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
        return id.getNamespace().equals("minecraft") && BOSSES.contains(id.getPath());
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
