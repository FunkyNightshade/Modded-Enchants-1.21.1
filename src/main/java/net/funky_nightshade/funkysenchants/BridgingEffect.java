package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Bridging boots place a block under the player when they sneak out over a drop, water or lava, taking it from the
 * offhand first and the main hand second. Each block costs the boots 1 durability. It only works while sneaking on the
 * ground: walking, jumping, flying and swimming don't place anything. A drop has to be at least two blocks deep, so
 * sneaking down a normal step doesn't fill it in. Incompatible with Spectral Stride, which also lives on boots.
 */
public final class BridgingEffect {
    public static final ResourceKey<Enchantment> BRIDGING_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "bridging")
    );
    private static final InteractionHand[] HAND_ORDER = {InteractionHand.OFF_HAND, InteractionHand.MAIN_HAND};

    /**
     * How far ahead of the player, in their direction of travel, blocks are placed. The server sees movement a tick or
     * more after the client, so placing only under the player's center lets them fall off when they turn: the client
     * has already walked off the edge by the time the block arrives.
     */
    private static final double[] LOOKAHEAD = {0.0, 0.35, 0.7};
    // Below this horizontal movement per tick the player is standing still, so only their own spot is covered
    private static final double MIN_MOVEMENT = 0.01;

    private final Map<ServerPlayer, Vec3> lastPositions = new WeakHashMap<>();

    BridgingEffect() {}

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        // ServerPlayer's delta movement isn't kept up to date, so the direction comes from how far they moved
        Vec3 position = player.position();
        Vec3 last = lastPositions.put(player, position);
        if (!canBridge(player)) return;
        ItemStack boots = player.getItemBySlot(EquipmentSlot.FEET);
        if (ModdedGear.netLevel(boots, BRIDGING_KEY) <= 0) return;

        Vec3 direction = Vec3.ZERO;
        if (last != null) {
            Vec3 moved = new Vec3(position.x - last.x, 0.0, position.z - last.z);
            if (moved.lengthSqr() > MIN_MOVEMENT * MIN_MOVEMENT) direction = moved.normalize();
        }

        ServerLevel level = player.serverLevel();
        // The row of blocks whose tops are at or just below the player's feet, so a placed block never overlaps them
        double targetY = position.y - 1.0 + 1.0E-4;
        Set<BlockPos> targets = new LinkedHashSet<>();
        for (double distance : LOOKAHEAD) {
            targets.add(BlockPos.containing(position.x + direction.x * distance, targetY, position.z + direction.z * distance));
        }

        for (BlockPos target : targets) {
            if (!needsBridge(level, target) || !level.mayInteract(player, target)) continue;
            if (!placeFromHands(player, level, target)) return;
            boots.hurtAndBreak(1, player, EquipmentSlot.FEET);
            if (boots.isEmpty()) return;
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) lastPositions.remove(player);
    }

    /** @return false if neither hand holds a block that could be placed there */
    private static boolean placeFromHands(ServerPlayer player, ServerLevel level, BlockPos target) {
        for (InteractionHand hand : HAND_ORDER) {
            ItemStack stack = player.getItemInHand(hand);
            if (isBridgeBlock(stack, level, target) && place(player, hand, stack, target)) return true;
        }
        return false;
    }

    private static boolean canBridge(ServerPlayer player) {
        return player.onGround() && player.isShiftKeyDown()
                && !player.isSpectator()
                && !player.getAbilities().flying && !player.isFallFlying() && !player.isPassenger()
                && !player.isInLiquid() && player.mayBuild();
    }

    /** Open air over a drop of two or more blocks, or the surface of water or lava. */
    private static boolean needsBridge(ServerLevel level, BlockPos target) {
        BlockState state = level.getBlockState(target);
        if (!state.canBeReplaced() || !state.getCollisionShape(level, target).isEmpty()) return false;
        // Waterlogged blocks have fluid too but can't be replaced, which the check above already covers
        if (!state.getFluidState().isEmpty()) return true;
        BlockPos below = target.below();
        return level.getBlockState(below).getCollisionShape(level, below).isEmpty();
    }

    /** A full, solid block that stays put: no sand or gravel, and nothing with contents like chests or shulker boxes. */
    private static boolean isBridgeBlock(ItemStack stack, ServerLevel level, BlockPos target) {
        if (!(stack.getItem() instanceof BlockItem blockItem)) return false;
        Block block = blockItem.getBlock();
        if (block instanceof FallingBlock || block instanceof EntityBlock) return false;
        return Block.isShapeFullBlock(block.defaultBlockState().getCollisionShape(level, target));
    }

    private static boolean place(ServerPlayer player, InteractionHand hand, ItemStack stack, BlockPos target) {
        BlockItem blockItem = (BlockItem) stack.getItem();
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(target), Direction.UP, target, false);
        // place() consumes the item (except in creative) and plays the sound for everyone but the player
        if (!blockItem.place(new BlockPlaceContext(player, hand, stack, hit)).consumesAction()) return false;
        BlockState placed = player.level().getBlockState(target);
        var sound = placed.getSoundType(player.level(), target, player);
        // The client didn't place it itself, so it has to be told to play the sound too
        player.playNotifySound(sound.getPlaceSound(), SoundSource.BLOCKS,
                (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
        return true;
    }
}
