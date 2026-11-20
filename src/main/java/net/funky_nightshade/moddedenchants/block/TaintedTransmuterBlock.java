package net.funky_nightshade.moddedenchants.block;

import com.mojang.serialization.MapCodec;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.block.entity.TaintedTransmuterEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;

/**
 * The reroll table's menuless twin: throw lapis and tainted mods near it and its skull fetches and rolls them (see
 * {@link TaintedTransmuterEntity}). Right-click to take the stored lapis back.
 */
public class TaintedTransmuterBlock extends RerollTableBlock {
    public static final MapCodec<TaintedTransmuterBlock> CODEC = simpleCodec(TaintedTransmuterBlock::new);

    public TaintedTransmuterBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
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
            return createTickerHelper(type, ModdedEnchants.TAINTED_TRANSMUTER_BE.get(), TaintedTransmuterEntity::clientTick);
        }
        return createTickerHelper(type, ModdedEnchants.TAINTED_TRANSMUTER_BE.get(), TaintedTransmuterEntity::serverTick);
    }

    // Lapis or a tainted mod in hand is handed straight to the skull; anything else takes the lapis back
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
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
        if (!(level.getBlockEntity(pos) instanceof TaintedTransmuterEntity transmuter) || !transmuter.hasLapis()) {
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
