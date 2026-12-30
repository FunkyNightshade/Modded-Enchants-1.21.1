package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Scaling Efficiency (mining tools), levels I to V: starts with no Efficiency, and like Berserker's Edge each block
 * broken adds a stack of Efficiency I, up to level + 1 stacks (Efficiency II at level I, up to Efficiency VI at V).
 * Each new stack sets the timer to 15 seconds; each time it runs out one stack goes (streak stacks first) and it starts
 * over.
 * <ul>
 *     <li>Breaking a different block from the last one loses the stacks from the streak.</li>
 *     <li>Stacks from ores survive that.</li>
 * </ul>
 * The stacks are the player's, and work like real Efficiency (the same mining efficiency bonus, only on blocks the
 * tool is right for) while a tool with the mod is in the main hand. The tool itself never changes, so mining doesn't
 * keep re-equipping it.
 */
public final class ScalingEfficiencyEffect {
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "scaling_efficiency"));
    private static final ResourceLocation MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "scaling_efficiency");
    static final int MAX_LEVEL = 5;
    /** How long until a stack goes, in ticks (config; at least a tick). */
    static int stackTicks() {
        return Math.max(1, FunkysConfig.TUNING_SCALING_EFFICIENCY_STACK_DURATION.get());
    }

    /** One player's stacks: the block the streak is on, how many streak and ore stacks, and when the next one goes. */
    static final class Stacks {
        Block block;
        int streak;
        int ores;
        long nextDrop;

        /** Takes off one stack for every time the timer has run out, streak stacks first. */
        void expire(long now) {
            while (count() > 0 && nextDrop <= now) {
                if (streak > 0) streak--;
                else ores--;
                nextDrop += stackTicks();
            }
        }

        int count() {
            return streak + ores;
        }

        /** When the last stack runs out, if no more are added. */
        long lastEnds() {
            return count() == 0 ? 0 : nextDrop + (long) (count() - 1) * stackTicks();
        }
    }

    private static final Map<Player, Stacks> stacks = new WeakHashMap<>();

    ScalingEfficiencyEffect() {}

    /** A player's stacks, or null if they've never had any (for StackStatus). */
    static Stacks stacks(Player player) {
        return stacks.get(player);
    }

    /** The level of Scaling Efficiency on the tool in the main hand, 0 without it. */
    static int heldLevel(Player player) {
        if (!FunkysConfig.isModEnabled(KEY)) return 0;
        return Math.min(MAX_LEVEL, ModdedGear.netLevel(player.getMainHandItem(), KEY));
    }

    /** How many stacks a level holds: one more than the level. */
    static int cap(int level) {
        return level <= 0 ? 0 : level + 1;
    }

    @SubscribeEvent
    public void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) return;
        int level = heldLevel(player);
        if (level <= 0) return;
        BlockState state = event.getState();
        long now = player.level().getGameTime();
        Stacks mine = stacks.computeIfAbsent(player, p -> new Stacks());
        mine.expire(now);
        // A different block breaks the streak (ore stacks stay)
        if (state.getBlock() != mine.block) {
            mine.block = state.getBlock();
            mine.streak = 0;
        }
        boolean ore = state.is(Tags.Blocks.ORES);
        if (mine.count() < cap(level)) {
            if (ore) mine.ores++;
            else mine.streak++;
        } else if (ore && mine.streak > 0) {
            // At the cap an ore stack takes a streak stack's place, so ores build up to the cap
            mine.streak--;
            mine.ores++;
        }
        // A tool whose level went down holds fewer
        while (mine.count() > cap(level)) {
            if (mine.streak > 0) mine.streak--;
            else mine.ores--;
        }
        mine.nextDrop = now + stackTicks();
        update(player);
    }

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) update(player);
    }

    /** Puts the bonus on while a tool with the mod is held, at the stacks built up; takes it off otherwise. */
    private static void update(ServerPlayer player) {
        AttributeInstance efficiency = player.getAttribute(Attributes.MINING_EFFICIENCY);
        if (efficiency == null) return;
        Stacks mine = stacks.get(player);
        if (mine != null) {
            mine.expire(player.level().getGameTime());
            if (mine.count() == 0) stacks.remove(player);
        }
        int level = mine == null ? 0 : Math.min(cap(heldLevel(player)), mine.count());
        // Vanilla Efficiency's bonus: level squared plus one
        double bonus = level > 0 ? level * level + 1 : 0;
        AttributeModifier current = efficiency.getModifier(MODIFIER_ID);
        if (current != null && current.amount() == bonus) return;
        efficiency.removeModifier(MODIFIER_ID);
        if (bonus > 0) {
            efficiency.addTransientModifier(new AttributeModifier(MODIFIER_ID, bonus,
                    AttributeModifier.Operation.ADD_VALUE));
        }
    }
}
