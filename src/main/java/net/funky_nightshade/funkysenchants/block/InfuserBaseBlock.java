package net.funky_nightshade.funkysenchants.block;

import com.mojang.serialization.MapCodec;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.block.entity.InfuserBaseEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * Right-click with a mod to place it, right-click again to infuse it one level higher for experience, and
 * shift-right-click to take it back out (not while it's being infused).
 */
public abstract class InfuserBaseBlock extends BaseEntityBlock implements LargeHitbox {
    // Like a brewing stand: the two tiers of the base and the thin central pillar; the flat panels around it are left out
    // This is what it collides with and what its outline shows
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(1.0, 0.0, 1.0, 15.0, 1.0, 15.0),
            Block.box(2.0, 1.0, 2.0, 14.0, 2.0, 14.0),
            Block.box(7.0, 2.0, 7.0, 9.0, 14.0, 9.0));
    // An invisible, larger box for aiming at it, so the thin pillar and the mod floating over it are easy to click
    private static final VoxelShape HIT_SHAPE = Block.box(1.0, 0.0, 1.0, 15.0, 16.0, 15.0);

    public InfuserBaseBlock(Properties props) { super(props); }

    @Override
    public VoxelShape outlineShape(BlockState state) {
        return SHAPE;
    }

    // Not a full block, but mobs should treat it as solid: walk on it and around it, never into it (as vanilla does
    // for the enchanting table and anvil)
    @Override
    protected boolean isPathfindable(BlockState state, net.minecraft.world.level.pathfinder.PathComputationType type) {
        return false;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return HIT_SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                           CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return SHAPE;
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    // BaseEntityBlock hides the block model by default; the table itself is a normal model, only the mod is rendered
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    // A comparator reads a full signal while it's infusing
    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof InfuserBaseEntity infuser ? infuser.comparatorSignal() : 0;
    }

    // Holding a mod places it in an empty infuser or swaps it for the one already there; it never starts an infusion
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof InfuserBaseEntity infuser)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        // A named name tag names the allay or vex on it, as it would a mob
        if (infuser instanceof net.funky_nightshade.funkysenchants.block.entity.ModInfuserEntity tethered
                && tethered.nameTagUses(stack)) {
            if (!level.isClientSide) tethered.applyNameTag(player, stack);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // A Potion of Weakness or amethyst shard for a caught vex, to purify it into an allay
        if (infuser instanceof net.funky_nightshade.funkysenchants.block.entity.ModInfuserEntity tethered
                && tethered.vexUses(stack)) {
            if (!level.isClientSide) tethered.useOnVex(player, hand, stack);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (InfuserBaseEntity.accepts(stack)) {
            if (!level.isClientSide) useMod(infuser, player, hand, stack);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /** Places the held mod in, or swaps it for the one there (server side). */
    public static void useMod(InfuserBaseEntity infuser, Player player, InteractionHand hand, ItemStack stack) {
        if (!infuser.canUse(player)) return;
        if (infuser.getMod().isEmpty()) {
            // Whatever else it was holding is handed back in exchange, into the same hand, as swapping mods does
            ItemStack other = infuser.takeOther();
            if (other.isEmpty()) {
                infuser.insert(stack.consumeAndReturn(1, player));
            } else {
                infuser.insert(stack.copyWithCount(1));
                player.setItemInHand(hand, net.minecraft.world.item.ItemUtils.createFilledResult(stack, player, other));
            }
        }
        else player.setItemInHand(hand, infuser.swap(player, stack));
    }

    /** Takes the mod out when sneaking, otherwise starts infusing it (server side). */
    public static void useEmpty(InfuserBaseEntity infuser, Player player) {
        if (!infuser.canUse(player)) return;
        if (!infuser.hasContents()) return;
        // Sneaking: calls off an infusion under way, or takes the mod out
        if (player.isSecondaryUseActive()) {
            if (infuser.isBusy()) infuser.cancel(player);
            else infuser.remove(player);
        } else {
            infuser.tryStart(player);
        }
    }

    // Anything else starts an infusion, or takes the mod out when sneaking
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof InfuserBaseEntity infuser) || !infuser.hasContents()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) useEmpty(infuser, player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    // Breaking it mid-infusion gives back the mod and the experience paid in so far
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof InfuserBaseEntity infuser) {
            infuser.dropContents();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
