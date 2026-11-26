package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Axe mod. Chopping a log of a tree fells everything above the cut: every log joined to it at or above the cut's
 * height, and the leaves that grow from them, each dropping its drops where it stood. Logs below the cut are left
 * standing.
 * <p>
 * It only fells trees: the logs must have natural leaves (not ones a player placed) touching them, or for a huge
 * crimson or warped fungus, wart blocks (felled along with the shroomlights among them). A tree with a
 * wider trunk, like a dark oak's 2x2, stands on the rest of its trunk until every log at the cut's height is chopped,
 * so only the last of those chops fells it. Each log felled costs durability, as if chopped by hand (the leaves cost
 * nothing); with too little durability left for the whole tree, or while sneaking, only the one log is chopped.
 * <p>
 * Works with other mods' trees: logs are anything in {@code #minecraft:logs}, leaves anything in
 * {@code #minecraft:leaves}, and {@code #moddedenchants:tree_canopy} adds other blocks that count as a tree's leaves.
 * Every block is broken as the player would break it by hand, so claim and protection mods can stop it block by
 * block, and other mods' drop and break changes still apply.
 */
public final class TreeFellerEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "tree_feller")
    );
    /** Blocks besides leaves that make up a tree's canopy, like a huge fungus's wart blocks and shroomlights. */
    static final TagKey<Block> TREE_CANOPY = BlockTags.create(
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "tree_canopy"));
    /** The most logs a tree can have; anything bigger is more likely a log building than a tree. */
    private static final int MAX_LOGS = 512;
    /** How far from its logs a tree's leaves can be: as far as leaves stay alive without decaying. */
    private static final int MAX_LEAF_DISTANCE = LeavesBlock.DECAY_DISTANCE - 1;

    /** Set while a tree is coming down, so the breaks of its own logs don't each try to fell it again. */
    private static boolean felling;

    TreeFellerEffect() {}

    // Last, so a break another mod cancels doesn't fell the tree
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBreak(BlockEvent.BreakEvent event) {
        if (felling || event.isCanceled() || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getPlayer() instanceof ServerPlayer player)) return;
        // Sneaking chops just the one log
        if (player.isShiftKeyDown()) return;
        BlockPos cut = event.getPos();
        if (!event.getState().is(BlockTags.LOGS)) return;
        ItemStack axe = player.getMainHandItem();
        if (ModdedGear.netLevel(axe, KEY) <= 0) return;

        Set<BlockPos> logs = logsAbove(level, cut);
        if (logs == null || logs.isEmpty()) return;
        // Still standing on the rest of a wide trunk, which has to be chopped through first
        if (logs.stream().anyMatch(pos -> pos.getY() == cut.getY())) return;
        Set<BlockPos> tree = new HashSet<>(logs);
        tree.add(cut);
        if (!touchesNaturalLeaves(level, tree)) return;
        // Enough durability for every log, the cut one included
        if (axe.isDamageableItem() && axe.getMaxDamage() - axe.getDamageValue() < logs.size() + 1) return;

        Set<BlockPos> leaves = leaves(level, tree);
        // Top down, so nothing above a log is left hanging on it as it goes
        List<BlockPos> order = new ArrayList<>(logs);
        order.sort(Comparator.comparingInt((BlockPos pos) -> pos.getY()).reversed());
        felling = true;
        try {
            for (BlockPos pos : order) {
                // The axe broke, or something swapped it out
                if (axe.isEmpty() || player.getMainHandItem() != axe) return;
                BlockState state = level.getBlockState(pos);
                // As if chopped by hand: break events, the axe's own durability use, drops, stats and all
                if (player.gameMode.destroyBlock(pos)) showBreak(player, pos, state);
            }
            for (BlockPos pos : leaves) fellLeaves(level, pos, player, axe);
        } finally {
            felling = false;
        }
    }

    /**
     * Every log joined to the cut (including diagonally, as branches are) that is at or above its height, not
     * counting the cut itself; null if there are more than a tree could have.
     */
    private static Set<BlockPos> logsAbove(ServerLevel level, BlockPos cut) {
        Set<BlockPos> found = new LinkedHashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(cut);
        Set<BlockPos> seen = new HashSet<>();
        seen.add(cut);
        while (!queue.isEmpty()) {
            BlockPos pos = queue.poll();
            for (BlockPos next : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
                if (next.getY() < cut.getY() || !seen.add(next.immutable())) continue;
                if (!level.getBlockState(next).is(BlockTags.LOGS)) continue;
                BlockPos log = next.immutable();
                found.add(log);
                if (found.size() > MAX_LOGS) return null;
                queue.add(log);
            }
        }
        return found;
    }

    /** Whether natural leaves touch any of these logs: what tells a tree from a pile or building of logs. */
    private static boolean touchesNaturalLeaves(ServerLevel level, Set<BlockPos> logs) {
        for (BlockPos log : logs) {
            for (Direction direction : Direction.values()) {
                if (isNaturalLeaves(level.getBlockState(log.relative(direction)))) return true;
            }
        }
        return false;
    }

    /**
     * Natural leaves, or another block of a tree's canopy, like a huge fungus's wart blocks. Those can't tell whether
     * a player placed them, so any count, as do leaves from other mods that don't keep track.
     */
    private static boolean isNaturalLeaves(BlockState state) {
        if (state.is(TREE_CANOPY)) return true;
        return state.is(BlockTags.LEAVES)
                && !(state.hasProperty(LeavesBlock.PERSISTENT) && state.getValue(LeavesBlock.PERSISTENT));
    }

    /**
     * The leaves that grow from these logs: natural leaves joined to them through other leaves, no further than
     * leaves can be from a log, and no nearer to some other log (another tree's, or the stump's below the cut) than
     * to these.
     */
    private static Set<BlockPos> leaves(ServerLevel level, Set<BlockPos> logs) {
        Map<BlockPos, Integer> distance = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        for (BlockPos log : logs) {
            for (Direction direction : Direction.values()) {
                BlockPos next = log.relative(direction);
                if (!distance.containsKey(next) && ownLeaves(level.getBlockState(next), 1)) {
                    distance.put(next, 1);
                    queue.add(next);
                }
            }
        }
        while (!queue.isEmpty()) {
            BlockPos pos = queue.poll();
            int steps = distance.get(pos) + 1;
            if (steps > MAX_LEAF_DISTANCE) continue;
            for (Direction direction : Direction.values()) {
                BlockPos next = pos.relative(direction);
                if (distance.containsKey(next) || !ownLeaves(level.getBlockState(next), steps)) continue;
                distance.put(next, steps);
                queue.add(next);
            }
        }
        return distance.keySet();
    }

    /**
     * Whether these are natural leaves fed by the tree being felled, reached {@code steps} leaves out from its logs:
     * a leaf's own distance is how far it is from the nearest log of any tree, so a smaller one means it's nearer
     * some other log. Leaves without a distance (wart blocks, some other mods' leaves) are taken as the tree's own.
     */
    private static boolean ownLeaves(BlockState state, int steps) {
        if (!isNaturalLeaves(state)) return false;
        return !state.hasProperty(LeavesBlock.DISTANCE) || state.getValue(LeavesBlock.DISTANCE) >= steps;
    }

    /**
     * Breaks a block of the tree's canopy as the player would by hand, short of wearing down the axe: a break event
     * other mods can cancel, then the block's own break handling, and drops as the axe would get them there.
     */
    private static void fellLeaves(ServerLevel level, BlockPos pos, ServerPlayer player, ItemStack axe) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return;
        GameType mode = player.gameMode.getGameModeForPlayer();
        if (player.blockActionRestricted(level, pos, mode)
                || CommonHooks.fireBlockBreak(level, mode, player, pos, state).isCanceled()) return;
        BlockEntity blockEntity = level.getBlockEntity(pos);
        BlockState broken = state.getBlock().playerWillDestroy(level, pos, state, player);
        boolean harvest = !player.isCreative() && broken.canHarvestBlock(level, pos, player);
        if (!broken.onDestroyedByPlayer(level, pos, player, harvest, level.getFluidState(pos))) return;
        broken.getBlock().destroy(level, pos, broken);
        if (harvest) Block.dropResources(broken, level, pos, blockEntity, player, axe);
        showBreak(player, pos, state);
    }

    /**
     * The break particles and sound, for the player felling: everyone else gets them from the break itself, but the
     * player's own client only makes them for blocks it broke itself.
     */
    private static void showBreak(ServerPlayer player, BlockPos pos, BlockState state) {
        player.connection.send(new ClientboundLevelEventPacket(2001, pos, Block.getId(state), false));
    }
}
