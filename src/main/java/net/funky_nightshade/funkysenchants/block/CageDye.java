package net.funky_nightshade.funkysenchants.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FastColor;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * The wool cushion shared by the Transmuter Cage and the Tainted Transmuter: white by default, dyed by right-clicking
 * with a dye or in a crafting table, and kept on the item (in its block state component) when the block is broken.
 */
public final class CageDye {
    public static final EnumProperty<DyeColor> COLOR = EnumProperty.create("color", DyeColor.class);
    public static final DyeColor DEFAULT = DyeColor.WHITE;

    private CageDye() {}

    /** Dyes the placed block if {@code stack} is a dye of a different colour; null when it isn't one. */
    @Nullable
    public static ItemInteractionResult tryDye(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player) {
        if (!(stack.getItem() instanceof DyeItem dye) || state.getValue(COLOR) == dye.getDyeColor()) return null;
        if (!level.isClientSide) {
            level.setBlock(pos, state.setValue(COLOR, dye.getDyeColor()), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.DYE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
            stack.consume(1, player);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** The cushion colour an item will place with. */
    public static DyeColor colorOf(ItemStack stack) {
        DyeColor color = stack.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY).get(COLOR);
        return color != null ? color : DEFAULT;
    }

    /**
     * Sets the colour {@code stack} will place with. White is left off the item entirely, so a white one stacks with
     * freshly crafted ones.
     */
    public static void setColor(ItemStack stack, DyeColor color) {
        Map<String, String> properties =
                new HashMap<>(stack.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY).properties());
        if (color == DEFAULT) properties.remove(COLOR.getName());
        else properties.put(COLOR.getName(), color.getSerializedName());
        if (properties.isEmpty()) stack.remove(DataComponents.BLOCK_STATE);
        else stack.set(DataComponents.BLOCK_STATE, new BlockItemStateProperties(properties));
    }

    /** The tint for the wool faces (tint index 0); white leaves the texture as drawn. */
    public static int tint(DyeColor color) {
        return color == DEFAULT ? -1 : FastColor.ARGB32.opaque(color.getTextureDiffuseColor());
    }
}
