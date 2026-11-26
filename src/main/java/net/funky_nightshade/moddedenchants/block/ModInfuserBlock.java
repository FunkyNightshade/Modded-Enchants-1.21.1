package net.funky_nightshade.moddedenchants.block;

import com.mojang.serialization.MapCodec;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.block.entity.ModInfuserEntity;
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
public class ModInfuserBlock extends BaseEntityBlock implements LargeHitbox {
    public static final MapCodec<ModInfuserBlock> CODEC = simpleCodec(ModInfuserBlock::new);
    // Like a brewing stand: the two tiers of the base and the thin central pillar; the flat panels around it are left out
    // This is what it collides with and what its outline shows
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(1.0, 0.0, 1.0, 15.0, 1.0, 15.0),
            Block.box(2.0, 1.0, 2.0, 14.0, 2.0, 14.0),
            Block.box(7.0, 2.0, 7.0, 9.0, 14.0, 9.0));
    // An invisible, larger box for aiming at it, so the thin pillar and the mod floating over it are easy to click
    private static final VoxelShape HIT_SHAPE = Block.box(1.0, 0.0, 1.0, 15.0, 16.0, 15.0);

    public ModInfuserBlock(Properties props) { super(props); }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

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

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ModInfuserEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, ModdedEnchants.MOD_INFUSER_BE.get(),
                level.isClientSide ? ModInfuserEntity::animationTick : ModInfuserEntity::serverTick);
    }

    // Holding a mod places it in an empty infuser or swaps it for the one already there; it never starts an infusion
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof ModInfuserEntity infuser)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (ModInfuserEntity.accepts(stack)) {
            if (!level.isClientSide) {
                if (infuser.getMod().isEmpty()) infuser.insert(stack.consumeAndReturn(1, player));
                else player.setItemInHand(hand, infuser.swap(player, stack));
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    // Anything else starts an infusion, or takes the mod out when sneaking
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof ModInfuserEntity infuser) || infuser.getMod().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            if (player.isSecondaryUseActive()) infuser.remove(player);
            else infuser.tryStart(player);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    // Breaking it mid-infusion gives back the mod and the experience paid in so far
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof ModInfuserEntity infuser) {
            infuser.dropContents();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
