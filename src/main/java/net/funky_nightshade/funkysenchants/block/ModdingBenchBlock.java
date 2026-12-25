package net.funky_nightshade.funkysenchants.block;

import com.mojang.serialization.MapCodec;
import net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.LevelReader;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

import javax.annotation.Nullable;

/**
 * Right-click with a dye to recolour the bench's cloth (the top medallion, the drapes and the trim): red when undyed,
 * any other dye's colour otherwise, each colour with its own textures from its wool's colours. Shears cut the cloth off; the bench comes back
 * with it when it's broken and placed again.
 */
public class ModdingBenchBlock extends Block {
    public static final MapCodec<ModdingBenchBlock> CODEC = simpleCodec(ModdingBenchBlock::new);
    public static final EnumProperty<Color> COLOR = EnumProperty.create("color", Color.class);
    /** Whether the tablecloth is on: shears take it off, and a bench placed again always has it (it isn't dropped). */
    public static final BooleanProperty CLOTH = BooleanProperty.create("cloth");
    // Follows the model: the tabletop and the steps under it, the pillar, and the foot it stands on (the drapes are
    // left out, being flat)
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0.0, 13.0, 0.0, 16.0, 16.0, 16.0),
            Block.box(1.0, 12.0, 1.0, 15.0, 13.0, 15.0),
            Block.box(4.0, 11.0, 4.0, 12.0, 12.0, 12.0),
            Block.box(5.0, 2.0, 5.0, 11.0, 11.0, 11.0),
            Block.box(4.0, 1.0, 4.0, 12.0, 2.0, 12.0),
            Block.box(2.0, 0.0, 2.0, 14.0, 1.0, 14.0));

    public ModdingBenchBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(COLOR, Color.NONE).setValue(CLOTH, true));
    }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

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
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(COLOR, CLOTH);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.is(net.neoforged.neoforge.common.Tags.Items.TOOLS_SHEAR)) {
            // Shears cut the tablecloth off; with none left, they open the menu as anything else does
            if (!state.getValue(CLOTH)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide) {
                level.setBlock(pos, state.setValue(CLOTH, false), Block.UPDATE_ALL);
                level.playSound(null, pos, SoundEvents.SHEEP_SHEAR, SoundSource.BLOCKS, 1.0F, 1.0F);
                level.gameEvent(player, net.minecraft.world.level.gameevent.GameEvent.SHEAR, pos);
                stack.hurtAndBreak(1, player, net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!(stack.getItem() instanceof DyeItem dye)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        // No cloth to dye
        if (!state.getValue(CLOTH)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        Color color = Color.of(dye.getDyeColor());  // red dye gives NONE, the original red
        // Already this colour: open the menu as usual rather than wasting the dye
        if (state.getValue(COLOR) == color) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            level.setBlock(pos, state.setValue(COLOR, color), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.DYE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
            stack.consume(1, player);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    // Picking a dyed bench gives one of the same colour
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        ItemStack stack = super.getCloneItemStack(level, pos, state);
        if (state.getValue(COLOR) != Color.NONE) {
            stack.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(COLOR, state.getValue(COLOR)));
        }
        return stack;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            player.openMenu(new SimpleMenuProvider(
                    (id, inv, p) -> new ModdingBenchMenu(id, inv, ContainerLevelAccess.create(level, pos)),
                    getName()));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * The bench's cloth colour: its original red ({@link #NONE}), or any of the other 15 dyes. Red dye (and red wool)
     * gives the original red rather than a tinted one, so it also washes a dyed bench back to normal.
     */
    public enum Color implements StringRepresentable {
        NONE(null),
        WHITE(DyeColor.WHITE), ORANGE(DyeColor.ORANGE), MAGENTA(DyeColor.MAGENTA), LIGHT_BLUE(DyeColor.LIGHT_BLUE),
        YELLOW(DyeColor.YELLOW), LIME(DyeColor.LIME), PINK(DyeColor.PINK), GRAY(DyeColor.GRAY),
        LIGHT_GRAY(DyeColor.LIGHT_GRAY), CYAN(DyeColor.CYAN), PURPLE(DyeColor.PURPLE), BLUE(DyeColor.BLUE),
        BROWN(DyeColor.BROWN), GREEN(DyeColor.GREEN), BLACK(DyeColor.BLACK);

        @Nullable
        private final DyeColor dye;

        Color(@Nullable DyeColor dye) { this.dye = dye; }

        @Nullable
        public DyeColor dye() { return dye; }

        public static Color of(DyeColor dye) {
            for (Color color : values()) if (color.dye == dye) return color;
            return NONE;
        }

        @Override
        public String getSerializedName() {
            return dye == null ? "none" : dye.getSerializedName();
        }
    }
}
