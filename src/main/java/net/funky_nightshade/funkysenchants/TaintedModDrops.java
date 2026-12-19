package net.funky_nightshade.funkysenchants;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class TaintedModDrops {

    private TaintedModDrops() {}

    static List<ItemStack> roll(LootContext context) {
        String path = context.getQueriedLootTableId().getPath();
        if (path.contains("trial_chambers")) return rollTrialChamber(context, path);
        if (path.equals("chests/end_city_treasure")) return rollChance(context, FunkysConfig.DROPS_TAINTED_END_CITIES_CHANCE.get());
        if (path.equals("chests/nether_bridge")) return rollChance(context, FunkysConfig.DROPS_TAINTED_NETHER_FORTRESSES_CHANCE.get());
        if (path.startsWith("chests/bastion_")) return rollChance(context, FunkysConfig.DROPS_TAINTED_BASTIONS_CHANCE.get());

        var entity = context.getParamOrNull(LootContextParams.THIS_ENTITY);
        if (entity == null || entity.getType() != EntityType.ENDER_DRAGON || !path.equals("entities/ender_dragon")) {
            return List.of();
        }

        // At least one roll, should it die with no one about
        int players = Math.max(1, playersAtFight(context, entity));
        List<ItemStack> drops = new ArrayList<>(players * 3);
        for (int i = 0; i < players; i++) {
            if (FunkysConfig.DRAGON_GUARANTEED_TAINTED.get()) addTaintedMod(context, drops);
            if (context.getRandom().nextFloat() < FunkysConfig.DROPS_TAINTED_ENDER_DRAGON_SECOND_CHANCE.get()) addTaintedMod(context, drops);
            if (context.getRandom().nextFloat() < FunkysConfig.DROPS_TAINTED_ENDER_DRAGON_THIRD_CHANCE.get()) addTaintedMod(context, drops);
        }
        return drops;
    }

    /** Living, non-spectator players near the dragon. */
    private static int playersAtFight(LootContext context, Entity dragon) {
        double rangeSqr = FunkysConfig.DROPS_TAINTED_ENDER_DRAGON_FIGHT_RANGE.get() * FunkysConfig.DROPS_TAINTED_ENDER_DRAGON_FIGHT_RANGE.get();
        int count = 0;
        for (Player player : context.getLevel().players()) {
            if (player.isAlive() && !player.isSpectator() && player.distanceToSqr(dragon) <= rangeSqr) count++;
        }
        return count;
    }

    private static List<ItemStack> rollTrialChamber(LootContext context, String path) {
        return rollChance(context, path.contains("reward_ominous") ? FunkysConfig.DROPS_TAINTED_OMINOUS_VAULTS_CHANCE.get() : FunkysConfig.DROPS_TAINTED_TRIAL_CHAMBERS_CHANCE.get());
    }

    private static List<ItemStack> rollChance(LootContext context, float chance) {
        if (context.getRandom().nextFloat() >= chance) return List.of();
        List<ItemStack> drops = new ArrayList<>(1);
        addTaintedMod(context, drops);
        return drops;
    }

    /**
     * Adds an unrolled tainted mod: its traits and name are rolled, with the reveal, the first time it's used. One is
     * generated first only to check one can be, so none drops that can't be revealed.
     */
    private static void addTaintedMod(LootContext context, List<ItemStack> drops) {
        Optional<TaintedMod> generated = FunkysEnchants.generateTaintedMod(context.getLevel().registryAccess());
        if (generated.isPresent()) drops.add(new ItemStack(FunkysEnchants.TAINTED_MOD_ITEM.get()));
    }
}
