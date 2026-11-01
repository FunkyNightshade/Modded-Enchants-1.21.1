package net.funky_nightshade.moddedenchants;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;

import java.util.List;

public final class ModDropsLootModifier extends LootModifier {
    public static final MapCodec<ModDropsLootModifier> CODEC =
            RecordCodecBuilder.mapCodec(instance ->
                    codecStart(instance).apply(instance, ModDropsLootModifier::new));

    private static final float CURSING_POTION_CHANCE = 0.10F;

    private static final List<ModDropTier> TIERS = List.of(
            new CommonMod(),
            new EpicMod(),
            new LegendaryMod()
    );

    public ModDropsLootModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
        for (ModDropTier tier : TIERS) {
            generatedLoot.addAll(tier.roll(context));
        }
        generatedLoot.addAll(TaintedModDrops.roll(context));
        if (context.getQueriedLootTableId().getPath().equals("entities/witch")
                && context.getRandom().nextFloat() < CURSING_POTION_CHANCE) {
            generatedLoot.add(new ItemStack(ModdedEnchants.CURSING_POTION_ITEM.get()));
        }
        return generatedLoot;
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
