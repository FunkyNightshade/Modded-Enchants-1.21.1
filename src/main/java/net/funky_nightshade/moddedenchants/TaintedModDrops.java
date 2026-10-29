package net.funky_nightshade.moddedenchants;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class TaintedModDrops {
    private TaintedModDrops() {}

    static List<ItemStack> roll(LootContext context) {
        var entity = context.getParamOrNull(LootContextParams.THIS_ENTITY);
        if (entity == null || entity.getType() != EntityType.ENDER_DRAGON
                || !context.getQueriedLootTableId().getPath().equals("entities/ender_dragon")) {
            return List.of();
        }

        List<ItemStack> drops = new ArrayList<>(3);
        addTaintedMod(context, drops);
        if (context.getRandom().nextFloat() < 0.50F) addTaintedMod(context, drops);
        if (context.getRandom().nextFloat() < 0.05F) addTaintedMod(context, drops);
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
