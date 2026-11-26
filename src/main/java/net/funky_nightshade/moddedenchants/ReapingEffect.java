package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.List;
import java.util.function.Predicate;

/**
 * Hoe mod. Harvesting a grown crop replants it, and any seeds it drops (for crops whose seed isn't the crop itself,
 * like wheat and beetroot) are swapped for another roll of the harvest. Crops still growing are left alone unless
 * the player is sneaking.
 * <p>
 * Works with other mods' crops: any {@link CropBlock}, anything else in {@code #minecraft:crops} that grows through
 * an {@code age} (but not stems, which aren't harvested, or two-block crops), and anything added to
 * {@code #moddedenchants:reapable_crops} that grows through an {@code age}. Seeds are whatever is in
 * {@code #c:seeds}, or the item that plants the crop.
 */
public final class ReapingEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "reaping")
    );
    /** Crops Reaping works on that it wouldn't know for crops on its own. */
    static final TagKey<Block> REAPABLE_CROPS = BlockTags.create(
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "reapable_crops"));

    ReapingEffect() {}

    /**
     * Whether a Reaping hoe should leave this crop alone: it's still growing, and the player isn't sneaking. Saves
     * swinging through a field from breaking what was just replanted.
     */
    private static boolean sparesCrop(Player player, BlockState state) {
        return isCrop(state) && !isGrown(state) && !player.isShiftKeyDown()
                && ModdedGear.netLevel(player.getMainHandItem(), KEY) > 0;
    }

    // Stops the break before it starts, on the client too, so the crop doesn't vanish and pop back
    @SubscribeEvent
    public void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (sparesCrop(event.getEntity(), event.getLevel().getBlockState(event.getPos()))) event.setCanceled(true);
    }

    // In case a break gets through anyway
    @SubscribeEvent
    public void onBreak(BlockEvent.BreakEvent event) {
        if (sparesCrop(event.getPlayer(), event.getState())) event.setCanceled(true);
    }

    // Late, so it sees the drops other changes have settled on
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onBlockDrops(BlockDropsEvent event) {
        BlockState state = event.getState();
        if (event.isCanceled() || !isCrop(state) || !isGrown(state)
                || !(event.getBreaker() instanceof Player player)
                || ModdedGear.netLevel(event.getTool(), KEY) <= 0) return;
        ServerLevel level = event.getLevel();
        BlockPos pos = event.getPos();
        Predicate<ItemStack> isSeed = seeds(state, level, pos);
        List<ItemEntity> drops = event.getDrops();

        // Seeds become another roll of the harvest, unless the seed is the harvest (carrots, potatoes, which plant
        // themselves and are tagged crops)
        boolean seedIsHarvest = drops.stream()
                .anyMatch(drop -> isSeed.test(drop.getItem()) && drop.getItem().is(Tags.Items.CROPS));
        boolean hasHarvest = drops.stream().anyMatch(drop -> !isSeed.test(drop.getItem()));
        if (!seedIsHarvest && hasHarvest && drops.removeIf(drop -> isSeed.test(drop.getItem()))) {
            for (ItemStack stack : Block.getDrops(state, level, pos, event.getBlockEntity(), player, event.getTool())) {
                if (stack.isEmpty() || isSeed.test(stack)) continue;
                ItemEntity extra = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack);
                extra.setDefaultPickUpDelay();
                drops.add(extra);
            }
        }

        // Replanted where it stood, if the ground can still hold it (the crop is already gone by now)
        BlockState seedling = seedling(state);
        if (level.getBlockState(pos).isAir() && seedling.canSurvive(level, pos)) {
            level.setBlock(pos, seedling, Block.UPDATE_ALL);
        }
    }

    /** Whether Reaping knows this for a crop it can harvest and replant. */
    static boolean isCrop(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CropBlock) return true;
        if (age(state) == null) return false;
        if (state.is(REAPABLE_CROPS)) return true;
        return state.is(BlockTags.CROPS) && !(block instanceof StemBlock) && !(block instanceof DoublePlantBlock);
    }

    /** Whether the crop is done growing. */
    private static boolean isGrown(BlockState state) {
        if (state.getBlock() instanceof CropBlock crop) return crop.isMaxAge(state);
        IntegerProperty age = age(state);
        return state.getValue(age) >= age.getPossibleValues().stream().max(Integer::compare).orElse(0);
    }

    /** The crop as it's first planted. */
    private static BlockState seedling(BlockState state) {
        if (state.getBlock() instanceof CropBlock crop) return crop.getStateForAge(0);
        IntegerProperty age = age(state);
        return state.getBlock().defaultBlockState()
                .setValue(age, age.getPossibleValues().stream().min(Integer::compare).orElse(0));
    }

    /** The {@code age} a crop grows through, as vanilla and most mods name it; null if it has none. */
    private static IntegerProperty age(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if (property instanceof IntegerProperty age && age.getName().equals("age")) return age;
        }
        return null;
    }

    /**
     * What counts as this crop's seed: anything tagged a seed, the item that plants it, and the item picking the
     * crop gives (its seed, for vanilla crops and most others) unless that's tagged a harvest.
     */
    private static Predicate<ItemStack> seeds(BlockState state, ServerLevel level, BlockPos pos) {
        Block block = state.getBlock();
        ItemStack picked = block.getCloneItemStack(level, pos, state);
        Item pickedSeed = picked.isEmpty() || picked.is(Tags.Items.CROPS) ? null : picked.getItem();
        return stack -> stack.is(Tags.Items.SEEDS)
                || (stack.getItem() instanceof BlockItem item && item.getBlock() == block)
                || (pickedSeed != null && stack.is(pickedSeed));
    }
}
