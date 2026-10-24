package net.funky_nightshade.moddedenchants.block.entity;

import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class UpgradeBenchEntity extends BlockEntity {

    public UpgradeBenchEntity(BlockPos pos, BlockState blockState) {
        super(ModdedEnchants.UPGRADEBENCH_BE.get(), pos, blockState);
    }

}
