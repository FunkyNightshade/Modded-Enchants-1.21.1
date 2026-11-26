package net.funky_nightshade.moddedenchants.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A block aimed at with a larger, invisible box (its {@code getShape}) than the outline it shows when looked at, so
 * small or thin parts of it are easy to click. The client draws {@link #outlineShape} in place of the hit box (see
 * ModdedEnchantsClient#onRenderHighlight).
 * <p>
 * The hit box has to stay within the block's own space: a ray only tests a block's shape while passing through it.
 */
public interface LargeHitbox {
    /** The shape outlined when the block is looked at. */
    VoxelShape outlineShape(BlockState state);
}
