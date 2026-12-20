package net.funky_nightshade.funkysenchants.block;

import com.mojang.serialization.MapCodec;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.block.entity.TaintedTransmuterEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;

/**
 * A remnant caught in a Transmuter Cage. Throw lapis and tainted mods near it and its skull fetches and
 * rolls them (see {@link TaintedTransmuterEntity}). Sneak and right-click with an empty hand to take the stored lapis
 * back (or, mid-roll, to call the roll off), or right-click with a dye to recolour the cage's cushion.
 */
public class TaintedTransmuterBlock extends BaseEntityBlock {
    public static final MapCodec<TaintedTransmuterBlock> CODEC = simpleCodec(TaintedTransmuterBlock::new);

    public TaintedTransmuterBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(CageDye.COLOR, CageDye.DEFAULT));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    // A comparator reads a full signal while it's transmuting
    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof TaintedTransmuterEntity transmuter ? transmuter.comparatorSignal() : 0;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CageDye.COLOR);
    }

    // Just a box around the wool cushion, from the floor to its top; the bars and the floating skull have no hitbox
    private static final VoxelShape SHAPE = TransmuterCageBlock.SHAPE;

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

    // Solid to walk on, like an empty cage
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return TransmuterCageBlock.COLLISION_SHAPE;
    }

    // BaseEntityBlock hides the block model by default; the cage is a normal model, only the head is rendered
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    // Picking a transmuter gives one with the same cushion colour, helmet trim and skull
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        ItemStack stack = super.getCloneItemStack(level, pos, state);
        CageDye.setColor(stack, state.getValue(CageDye.COLOR));
        if (level.getBlockEntity(pos) instanceof TaintedTransmuterEntity transmuter) {
            stack.applyComponents(transmuter.collectComponents());
        }
        return stack;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TaintedTransmuterEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return createTickerHelper(type, FunkysEnchants.TAINTED_TRANSMUTER_BE.get(), TaintedTransmuterEntity::clientTick);
        }
        return createTickerHelper(type, FunkysEnchants.TAINTED_TRANSMUTER_BE.get(), TaintedTransmuterEntity::serverTick);
    }

    // A dye recolours the cage's cushion; lapis or a tainted mod in hand is handed straight to the skull; anything
    // else does nothing (taking the lapis back is a sneak and an empty hand, in useWithoutItem)
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        // Splash and lingering potions, and bottles o' enchanting, are thrown as usual, to reach the skull by breaking
        // nearby, rather than handed over (or taking the lapis back)
        if (TaintedTransmuterEntity.isThrowable(stack)) {
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        ItemInteractionResult dyed = CageDye.tryDye(stack, state, level, pos, player);
        if (dyed != null) return dyed;
        // A named name tag names the skull, like a mob; an unnamed one does nothing special
        if (stack.is(Items.NAME_TAG) && stack.has(DataComponents.CUSTOM_NAME)
                && level.getBlockEntity(pos) instanceof TaintedTransmuterEntity transmuter) {
            if (!level.isClientSide) transmuter.applyNameTag(player, stack);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // Sugar sets off a sugar rush; ignored (rather than handing back the lapis) while the skull is busy
        if (stack.is(Items.SUGAR) && level.getBlockEntity(pos) instanceof TaintedTransmuterEntity transmuter) {
            if (!level.isClientSide) transmuter.feedSugar(player, stack);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // Likewise a potion of swiftness or slowness, which it drinks to speed up or slow down its rerolls, or milk to
        // clear them; any other drinkable potion it takes only to shake its head and spit back out
        if (TaintedTransmuterEntity.isGivable(stack)
                && level.getBlockEntity(pos) instanceof TaintedTransmuterEntity transmuter) {
            if (!level.isClientSide) transmuter.feedDrink(player, stack);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!TaintedTransmuterEntity.accepts(stack)
                || !(level.getBlockEntity(pos) instanceof TaintedTransmuterEntity transmuter)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        return transmuter.insert(player, stack)
                ? ItemInteractionResult.CONSUME
                : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        // Holding a mod handed over to grind: right-clicking again grinds it, sneaking takes it back
        if (level.getBlockEntity(pos) instanceof TaintedTransmuterEntity offering && offering.isOffering()) {
            if (!level.isClientSide) {
                if (player.isSecondaryUseActive()) offering.returnOffered(player);
                else offering.startGrind();
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        // Sneaking calls off a roll under way, handing the mod back as it was
        if (player.isSecondaryUseActive() && level.getBlockEntity(pos) instanceof TaintedTransmuterEntity rolling
                && rolling.isRolling()) {
            if (!level.isClientSide) rolling.cancelRoll(player);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        // Otherwise sneaking takes the stored lapis back; a plain right-click leaves it be
        if (!player.isSecondaryUseActive()
                || !(level.getBlockEntity(pos) instanceof TaintedTransmuterEntity transmuter) || !transmuter.hasLapis()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) transmuter.returnLapis(player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof TaintedTransmuterEntity transmuter) {
            transmuter.dropContents(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
