package net.funky_nightshade.moddedenchants.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * An empty cage with a wool cushion. Right-click a Remnant with one to trap it, turning the cage into a
 * Tainted Transmuter (see Remnant#mobInteract). The cushion can be dyed like a bed.
 */
public class TransmuterCageBlock extends Block {
    public static final MapCodec<TransmuterCageBlock> CODEC = simpleCodec(TransmuterCageBlock::new);
    /** Just a box around the wool cushion, from the floor to its top; a Tainted Transmuter has the same. */
    public static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 3.0, 14.0);
    /** Solid to walk on, so you stand on the cage rather than stepping down inside it. */
    public static final VoxelShape COLLISION_SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 5.0, 16.0);

    public TransmuterCageBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(CageDye.COLOR, CageDye.DEFAULT));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CageDye.COLOR);
    }

    // Not a full block, but mobs should treat it as solid: walk on it and around it, never into it (as vanilla does
    // for the enchanting table and anvil)
    @Override
    protected boolean isPathfindable(BlockState state, net.minecraft.world.level.pathfinder.PathComputationType type) {
        return false;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return COLLISION_SHAPE;
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    // Picking a dyed cage gives one of the same colour
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        ItemStack stack = super.getCloneItemStack(level, pos, state);
        CageDye.setColor(stack, state.getValue(CageDye.COLOR));
        return stack;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        ItemInteractionResult dyed = CageDye.tryDye(stack, state, level, pos, player);
        return dyed != null ? dyed : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }
}
