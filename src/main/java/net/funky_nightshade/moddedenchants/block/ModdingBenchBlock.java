package net.funky_nightshade.moddedenchants.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class ModdingBenchBlock extends BaseEntityBlock {
    public ModdingBenchBlock(Properties properties) {
        super(properties);
    }
    //public static final MapCodec<ModdingBenchBlock> CODEC = simpleCodec(ModdingBenchBlock::new);

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return null;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos blockPos, BlockState blockState) {
        return null;
    }

    

}
