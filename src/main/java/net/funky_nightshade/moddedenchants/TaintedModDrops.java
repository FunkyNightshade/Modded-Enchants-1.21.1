package net.funky_nightshade.moddedenchants;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class TaintedModDrops {
    // Covers trial chamber chests, vault rewards and decorated pots (the pots are why this is kept low)
    static final float TRIAL_CHAMBER_CHANCE = 0.01F;
    static final float OMINOUS_VAULT_CHANCE = 0.05F;
    static final float END_CITY_CHANCE = 0.03F;
    static final float FORTRESS_CHANCE = 0.005F;

    private TaintedModDrops() {}

    static List<ItemStack> roll(LootContext context) {
        String path = context.getQueriedLootTableId().getPath();
        if (path.contains("trial_chambers")) return rollTrialChamber(context, path);
        if (path.equals("chests/end_city_treasure")) return rollChance(context, END_CITY_CHANCE);
        if (path.equals("chests/nether_bridge")) return rollChance(context, FORTRESS_CHANCE);

        var entity = context.getParamOrNull(LootContextParams.THIS_ENTITY);
        if (entity == null || entity.getType() != EntityType.ENDER_DRAGON || !path.equals("entities/ender_dragon")) {
            return List.of();
        }

        List<ItemStack> drops = new ArrayList<>(3);
        addTaintedMod(context, drops);
        if (context.getRandom().nextFloat() < 0.50F) addTaintedMod(context, drops);
        if (context.getRandom().nextFloat() < 0.05F) addTaintedMod(context, drops);
        return drops;
    }

    private static List<ItemStack> rollTrialChamber(LootContext context, String path) {
        return rollChance(context, path.contains("reward_ominous") ? OMINOUS_VAULT_CHANCE : TRIAL_CHAMBER_CHANCE);
    }

    private static List<ItemStack> rollChance(LootContext context, float chance) {
        if (context.getRandom().nextFloat() >= chance) return List.of();
        List<ItemStack> drops = new ArrayList<>(1);
        addTaintedMod(context, drops);
        return drops;
    }

    private static void addTaintedMod(LootContext context, List<ItemStack> drops) {
        Optional<TaintedMod> generated = ModdedEnchants.generateTaintedMod(context.getLevel().registryAccess());
        generated.ifPresent(taintedMod -> {
            ItemStack stack = new ItemStack(ModdedEnchants.TAINTED_MOD_ITEM.get());
            stack.set(ModdedEnchants.TAINTED_MOD.get(), taintedMod);
            drops.add(stack);
        });
    }
}
