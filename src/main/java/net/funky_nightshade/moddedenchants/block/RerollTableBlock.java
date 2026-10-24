package net.funky_nightshade.moddedenchants.block;

import com.mojang.serialization.MapCodec;
import net.funky_nightshade.moddedenchants.gui.RerollTableMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class RerollTableBlock extends Block {
    public static final MapCodec<RerollTableBlock> CODEC = simpleCodec(RerollTableBlock::new);

    public RerollTableBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            player.openMenu(new SimpleMenuProvider(
                    (id, inventory, user) -> new RerollTableMenu(id, inventory, ContainerLevelAccess.create(level, pos)),
                    getName()));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
