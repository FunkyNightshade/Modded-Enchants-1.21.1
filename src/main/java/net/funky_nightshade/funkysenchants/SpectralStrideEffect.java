package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Spectral Stride (boots): sneaking at a ledge puts ghostly supports under the player, so they can walk out past it.
 * Standing on the supports drains a stamina bar that lasts {@link FunkysConfig#TUNING_SPECTRAL_STRIDE_STAMINA}; when
 * it runs dry the supports go. Once a stride ends with the bar not full, it has to recharge all the way (as long
 * as the time used up) before the supports come back. The bar is
 * shown in place of the experience bar (see {@link SpectralStrideBarClient}).
 */
public final class SpectralStrideEffect {
    private final Map<ServerPlayer, StrideState> activePlayers = new WeakHashMap<>();
    private final Map<ServerPlayer, Boolean> crouchingPlayers = new WeakHashMap<>();
    /** Stamina from 0 (empty) to 1 (full). Missing means full. */
    private final Map<ServerPlayer, Float> stamina = new WeakHashMap<>();
    /** Players whose bar has to fill all the way back up before the stride works again. */
    private final Set<ServerPlayer> recharging = java.util.Collections.newSetFromMap(new WeakHashMap<>());
    /** The stamina each player's client was last told. */
    private final Map<ServerPlayer, Float> lastSent = new WeakHashMap<>();

    @SubscribeEvent
    public void onPlayerTickPre(PlayerTickEvent.Pre event) {
        Player entity = event.getEntity();
        if (entity instanceof ServerPlayer player) {
            boolean crouching = player.isCrouching();
            crouchingPlayers.put(player, crouching);
            if (!crouching) {
                end(player);
            } else if (player.onGround() && !standingOnSupport(player) && !recharging.contains(player)) {
                // Sneaking on real ground: start, or start again from this floor if it's a different height (a step
                // down, a slab) or the stride had stopped (a moment in the air, sneak held since before landing).
                // Otherwise the supports stay at the old height and vanilla's sneak stops the player at the ledge.
                EnchantMod spectralStride = findSpectralStride(player.getItemBySlot(EquipmentSlot.FEET));
                StrideState current = activePlayers.get(player);
                if (spectralStride != null && (current == null || current.level != player.serverLevel()
                        || current.floorY != StrideState.floorBelow(player.getY())
                        || current.maxDistance != spectralStride.level())) {
                    stop(player);
                    StrideState state = new StrideState(
                            player.serverLevel(), player.getY(), spectralStride.level());
                    activePlayers.put(player, state);
                    prepareSupports(player, state);
                }
            }
        }
        updateVirtualSupport(entity);
    }

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        boolean drained = strideTick(player);
        // Recharges whenever no stride is running, at the rate it drains: the time used up takes as long to get back
        if (!drained && !activePlayers.containsKey(player)) {
            float left = staminaOf(player);
            if (left < 1.0F) {
                left = Math.min(1.0F, left
                        + 1.0F / Math.max(1, FunkysConfig.TUNING_SPECTRAL_STRIDE_STAMINA.get()));
                setStamina(player, left);
            }
            if (left >= 1.0F) recharging.remove(player);
        }
        // The client is told whenever it changes, for the bar
        float now = staminaOf(player);
        Float sent = lastSent.get(player);
        if (sent == null ? now < 1.0F : sent != now) {
            lastSent.put(player, now);
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new SpectralStridePayload(now));
        }
    }

    /** Keeps the stride going; whether it drained stamina this tick (standing on the supports). */
    private boolean strideTick(ServerPlayer player) {
        ItemStack boots = player.getItemBySlot(EquipmentSlot.FEET);
        if (!hasSpectralStride(boots) || !player.isCrouching()) {
            end(player);
            return false;
        }

        StrideState state = activePlayers.get(player);
        if (state == null) return false;
        if (state.level != player.serverLevel()) {
            end(player);
            return false;
        }

        if (!player.onGround() && state.supportPositions.isEmpty()) {
            end(player);
            return false;
        }

        BlockPos playerPos = BlockPos.containing(player.getX(), state.floorY + 1, player.getZ());
        List<BlockPos> terrain = findTerrainAtFloor(playerPos, state);
        if (distanceToTerrain(player, terrain) >= maximumGap(state)) {
            end(player);
            return false;
        }

        prepareSupports(player, state);
        BlockPos supportPos = new BlockPos(playerPos.getX(), state.floorY, playerPos.getZ());
        if (state.level.getBlockState(supportPos).is(FunkysEnchants.SPECTRAL_STRIDE_SUPPORT_BLOCK.get())
                && player.getY() >= state.floorY + 0.9) {
            tickDurability(player, boots, state);
            float left = Math.max(0.0F, staminaOf(player)
                    - 1.0F / Math.max(1, FunkysConfig.TUNING_SPECTRAL_STRIDE_STAMINA.get()));
            setStamina(player, left);
            // Out of stamina: the supports go, and the bar has to fill back up
            if (left <= 0.0F) end(player);
            return true;
        }
        return false;
    }

    /** Whether the player is standing on the stride's own supports rather than real ground. */
    private static boolean standingOnSupport(Player player) {
        BlockPos below = BlockPos.containing(player.getX(), player.getY() - 0.05, player.getZ());
        var box = player.getBoundingBox();
        for (int x = Mth.floor(box.minX); x <= Mth.floor(box.maxX - 1.0E-7); x++) {
            for (int z = Mth.floor(box.minZ); z <= Mth.floor(box.maxZ - 1.0E-7); z++) {
                BlockPos pos = new BlockPos(x, below.getY(), z);
                var state = player.level().getBlockState(pos);
                // Any real block under a corner means real ground
                if (!state.isAir() && !state.is(FunkysEnchants.SPECTRAL_STRIDE_SUPPORT_BLOCK.get())) return false;
            }
        }
        return true;
    }

    private void updateVirtualSupport(Player player) {
        BlockPos supportPos = BlockPos.containing(player.getX(), player.getY() - 0.05, player.getZ());
        if (!player.isCrouching() || !hasSpectralStride(player.getItemBySlot(EquipmentSlot.FEET))) return;

        for (int xOffset = -1; xOffset <= 1; xOffset++) {
            for (int zOffset = -1; zOffset <= 1; zOffset++) {
                BlockPos nearbySupport = supportPos.offset(xOffset, 0, zOffset);
                if (player.level().getBlockState(nearbySupport)
                        .is(FunkysEnchants.SPECTRAL_STRIDE_SUPPORT_BLOCK.get())) {
                    player.setOnGround(false);
                    return;
                }
            }
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            end(player);
            lastSent.remove(player);
            crouchingPlayers.remove(player);
        }
    }

    private void tickDurability(ServerPlayer player, ItemStack boots, StrideState state) {
        state.floatingTicks++;
        if (state.floatingTicks >= 20) {
            state.floatingTicks = 0;
            boots.hurtAndBreak(1, player, EquipmentSlot.FEET);
            if (boots.isEmpty() || !hasSpectralStride(boots)) end(player);
        }
    }

    static boolean hasSpectralStride(ItemStack boots) {
        return findSpectralStride(boots) != null;
    }

    private static EnchantMod findSpectralStride(ItemStack boots) {
        for (ItemStack modStack : ModdedGear.installedMods(boots)) {
            EnchantMod enchantMod = modStack.get(FunkysEnchants.ENCHANT_MOD.get());
            if (enchantMod != null
                    && enchantMod.enchantment().equals(SpecialModType.SPECTRAL_STRIDE.enchantmentKey())) {
                return enchantMod;
            }
        }
        return null;
    }

    private float staminaOf(ServerPlayer player) {
        return stamina.getOrDefault(player, 1.0F);
    }

    private void setStamina(ServerPlayer player, float value) {
        if (value >= 1.0F) stamina.remove(player);
        else stamina.put(player, value);
    }

    /** Ends the stride: if any stamina was used, the bar has to recharge fully before the next one. */
    private void end(ServerPlayer player) {
        stop(player);
        if (staminaOf(player) < 1.0F) recharging.add(player);
    }

    /** Takes the supports away. On its own that doesn't end the stride (it starts again from a new floor after). */
    private void stop(ServerPlayer player) {
        StrideState state = activePlayers.remove(player);
        if (state != null) removeSupport(state);
    }

    private static void removeSupport(StrideState state) {
        for (BlockPos supportPos : state.supportPositions) removeSupport(state, supportPos);
        state.supportPositions.clear();
    }

    private static void removeSupport(StrideState state, BlockPos supportPos) {
        if (state.level.getBlockState(supportPos).is(FunkysEnchants.SPECTRAL_STRIDE_SUPPORT_BLOCK.get())) {
            state.level.setBlock(supportPos, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    private static void prepareSupports(ServerPlayer player, StrideState state) {
        BlockPos playerPos = BlockPos.containing(player.getX(), player.getY(), player.getZ());
        List<BlockPos> terrain = findTerrainAtFloor(playerPos, state);
        double maximumGap = maximumGap(state);
        for (int xOffset = -1; xOffset <= 1; xOffset++) {
            for (int zOffset = -1; zOffset <= 1; zOffset++) {
                BlockPos supportPos = new BlockPos(
                        playerPos.getX() + xOffset, state.floorY, playerPos.getZ() + zOffset);
                if (!isWithinDistanceOfEdge(supportPos, terrain, maximumGap)) continue;
                if (state.level.getBlockState(supportPos).isAir()) {
                    state.level.setBlock(
                            supportPos, FunkysEnchants.SPECTRAL_STRIDE_SUPPORT_BLOCK.get().defaultBlockState(), 3);
                    state.supportPositions.add(supportPos.immutable());
                }
            }
        }

        Iterator<BlockPos> iterator = state.supportPositions.iterator();
        while (iterator.hasNext()) {
            BlockPos supportPos = iterator.next();
            double dx = supportPos.getX() + 0.5 - player.getX();
            double dz = supportPos.getZ() + 0.5 - player.getZ();
            if (dx * dx + dz * dz > 2.25) {
                removeSupport(state, supportPos);
                iterator.remove();
            }
        }
    }

    private static double maximumGap(StrideState state) {
        return Math.max(0, state.maxDistance - 0.25);
    }

    private static double distanceToTerrain(ServerPlayer player, List<BlockPos> terrain) {
        var bounds = player.getBoundingBox();
        double minimumDistance = Double.POSITIVE_INFINITY;
        for (BlockPos terrainPos : terrain) {
            double xGap = Math.max(0, Math.max(
                    terrainPos.getX() - bounds.maxX,
                    bounds.minX - terrainPos.getX() - 1));
            double zGap = Math.max(0, Math.max(
                    terrainPos.getZ() - bounds.maxZ,
                    bounds.minZ - terrainPos.getZ() - 1));
            minimumDistance = Math.min(minimumDistance, Math.sqrt(xGap * xGap + zGap * zGap));
        }
        return minimumDistance;
    }

    private static List<BlockPos> findTerrainAtFloor(BlockPos playerPos, StrideState state) {
        int scanRadius = state.maxDistance + 2;
        List<BlockPos> terrain = new ArrayList<>();
        for (int x = -scanRadius; x <= scanRadius; x++) {
            for (int z = -scanRadius; z <= scanRadius; z++) {
                BlockPos pos = new BlockPos(
                        playerPos.getX() + x, state.floorY, playerPos.getZ() + z);
                if (!state.level.hasChunkAt(pos)) continue;
                var blockState = state.level.getBlockState(pos);
                if (blockState.isAir() || blockState.is(FunkysEnchants.SPECTRAL_STRIDE_SUPPORT_BLOCK.get())) continue;
                var collision = blockState.getCollisionShape(state.level, pos);
                if (!collision.isEmpty() && collision.max(Direction.Axis.Y) >= 0.99) {
                    terrain.add(pos);
                }
            }
        }
        return terrain;
    }

    private static boolean isWithinDistanceOfEdge(
            BlockPos supportPos,
            List<BlockPos> terrain,
            double maximumGap
    ) {
        for (BlockPos terrainPos : terrain) {
            double xGap = Math.max(0, Math.abs(supportPos.getX() - terrainPos.getX()) - 1);
            double zGap = Math.max(0, Math.abs(supportPos.getZ() - terrainPos.getZ()) - 1);
            if (Math.sqrt(xGap * xGap + zGap * zGap) <= maximumGap) return true;
        }
        return false;
    }

    private static final class StrideState {
        private final ServerLevel level;
        private final int floorY;
        private final int maxDistance;
        private final Set<BlockPos> supportPositions = new HashSet<>();
        private int floatingTicks;

        private StrideState(ServerLevel level, double startY, int maxDistance) {
            this.level = level;
            this.floorY = floorBelow(startY);
            this.maxDistance = maxDistance;
        }

        /** The height supports go at for a player standing at this y: the block layer under their feet. */
        private static int floorBelow(double y) {
            return BlockPos.containing(0, y, 0).getY() - 1;
        }
    }
}
