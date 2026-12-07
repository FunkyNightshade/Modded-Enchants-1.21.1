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
    // Covers trial chamber chests, vault rewards and decorated pots (the pots are why this is kept low)
    static final float TRIAL_CHAMBER_CHANCE = 0.01F;
    static final float OMINOUS_VAULT_CHANCE = 0.15F;
    static final float END_CITY_CHANCE = 0.10F;
    static final float FORTRESS_CHANCE = 0.05F;
    // The dragon's drops, rolled once for each player at the fight: one each, then a chance of a second and a third
    static final float DRAGON_SECOND_CHANCE = 0.50F, DRAGON_THIRD_CHANCE = 0.05F;
    /** How near the dragon a player must be when it dies to count as at the fight (as vanilla's own fight tracks). */
    static final double DRAGON_FIGHT_RANGE = 192.0;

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

        // At least one roll, should it die with no one about
        int players = Math.max(1, playersAtFight(context, entity));
        List<ItemStack> drops = new ArrayList<>(players * 3);
        for (int i = 0; i < players; i++) {
            addTaintedMod(context, drops);
            if (context.getRandom().nextFloat() < DRAGON_SECOND_CHANCE) addTaintedMod(context, drops);
            if (context.getRandom().nextFloat() < DRAGON_THIRD_CHANCE) addTaintedMod(context, drops);
        }
        return drops;
    }

    /** Living, non-spectator players near the dragon. */
    private static int playersAtFight(LootContext context, Entity dragon) {
        double rangeSqr = DRAGON_FIGHT_RANGE * DRAGON_FIGHT_RANGE;
        int count = 0;
        for (Player player : context.getLevel().players()) {
            if (player.isAlive() && !player.isSpectator() && player.distanceToSqr(dragon) <= rangeSqr) count++;
        }
        return count;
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

    /**
     * Adds an unrolled tainted mod: its traits and name are rolled, with the reveal, the first time it's used. One is
     * generated first only to check one can be, so none drops that can't be revealed.
     */
    private static void addTaintedMod(LootContext context, List<ItemStack> drops) {
        Optional<TaintedMod> generated = FunkysEnchants.generateTaintedMod(context.getLevel().registryAccess());
        if (generated.isPresent()) drops.add(new ItemStack(FunkysEnchants.TAINTED_MOD_ITEM.get()));
    }
}
