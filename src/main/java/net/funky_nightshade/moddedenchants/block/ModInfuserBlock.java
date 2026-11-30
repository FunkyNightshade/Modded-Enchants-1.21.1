package net.funky_nightshade.moddedenchants.block;

import com.mojang.serialization.MapCodec;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.block.entity.ModInfuserEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/** The mod infuser with an allay tethered to it: used the same way, and the allay fetches mods dropped nearby. */
public class ModInfuserBlock extends InfuserBaseBlock {
    public static final MapCodec<ModInfuserBlock> CODEC = simpleCodec(ModInfuserBlock::new);

    public ModInfuserBlock(Properties props) {
        super(props);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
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
                level.isClientSide ? ModInfuserEntity::animationTickAllay : ModInfuserEntity::serverTickAllay);
    }
}
