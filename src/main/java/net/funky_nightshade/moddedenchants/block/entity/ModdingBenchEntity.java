package net.funky_nightshade.moddedenchants.block.entity;

import com.mojang.serialization.MapCodec;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.block.ModdingBenchBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemStackHandler;

import static net.minecraft.world.level.block.state.BlockBehaviour.simpleCodec;

public class ModdingBenchEntity extends BlockEntity {

    public ModdingBenchEntity(BlockPos pos, BlockState blockState) {
        super(ModdedEnchants.MODDINGBENCH_BE.get(), pos, blockState);
    }

}
