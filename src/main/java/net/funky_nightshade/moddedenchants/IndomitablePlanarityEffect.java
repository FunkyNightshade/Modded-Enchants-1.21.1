package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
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

public final class IndomitablePlanarityEffect {
    private final Map<ServerPlayer, PlanarityState> activePlayers = new WeakHashMap<>();
    private final Map<ServerPlayer, Boolean> crouchingPlayers = new WeakHashMap<>();

    @SubscribeEvent
    public void onPlayerTickPre(PlayerTickEvent.Pre event) {
        Player entity = event.getEntity();
        if (entity instanceof ServerPlayer player) {
            boolean crouching = player.isCrouching();
            Boolean wasCrouching = crouchingPlayers.put(player, crouching);
            if (!crouching) {
                stop(player);
            } else if (wasCrouching != null && !wasCrouching && player.onGround()
                    && hasPlanarity(player.getItemBySlot(EquipmentSlot.LEGS))) {
                EnchantMod planarity = findPlanarity(player.getItemBySlot(EquipmentSlot.LEGS));
                if (planarity != null) {
                    PlanarityState state = new PlanarityState(
                            player.serverLevel(), player.getY(), planarity.level());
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

        ItemStack leggings = player.getItemBySlot(EquipmentSlot.LEGS);
        if (!hasPlanarity(leggings) || !player.isCrouching()) {
            stop(player);
            return;
        }

        PlanarityState state = activePlayers.get(player);
        if (state == null) return;
        if (state.level != player.serverLevel()) {
            stop(player);
            return;
        }

        if (!player.onGround() && state.supportPositions.isEmpty()) {
            stop(player);
            return;
        }

        BlockPos playerPos = BlockPos.containing(player.getX(), state.floorY + 1, player.getZ());
        List<BlockPos> terrain = findTerrainAtFloor(playerPos, state);
        if (distanceToTerrain(player, terrain) >= maximumGap(state)) {
            stop(player);
            return;
        }

        prepareSupports(player, state);
        BlockPos supportPos = new BlockPos(playerPos.getX(), state.floorY, playerPos.getZ());
        if (state.level.getBlockState(supportPos).is(ModdedEnchants.PLANARITY_SUPPORT_BLOCK.get())
                && player.getY() >= state.floorY + 0.9) {
            tickDurability(player, leggings, state);
        }
    }

    private void updateVirtualSupport(Player player) {
        BlockPos supportPos = BlockPos.containing(player.getX(), player.getY() - 0.05, player.getZ());
        if (!player.isCrouching() || !hasPlanarity(player.getItemBySlot(EquipmentSlot.LEGS))) return;

        for (int xOffset = -1; xOffset <= 1; xOffset++) {
            for (int zOffset = -1; zOffset <= 1; zOffset++) {
                BlockPos nearbySupport = supportPos.offset(xOffset, 0, zOffset);
                if (player.level().getBlockState(nearbySupport)
                        .is(ModdedEnchants.PLANARITY_SUPPORT_BLOCK.get())) {
                    player.setOnGround(false);
                    return;
                }
            }
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            stop(player);
            crouchingPlayers.remove(player);
        }
    }

    private void tickDurability(ServerPlayer player, ItemStack leggings, PlanarityState state) {
        state.floatingTicks++;
        if (state.floatingTicks >= 20) {
            state.floatingTicks = 0;
            ItemStack beforeDamage = leggings.copy();
            leggings.hurtAndBreak(1, player, EquipmentSlot.LEGS);
            if (leggings.isEmpty()) {
                ModdedGear.dropInstalledMods(beforeDamage, player);
            }
            if (leggings.isEmpty() || !hasPlanarity(leggings)) stop(player);
        }
    }

    private static boolean hasPlanarity(ItemStack leggings) {
        return findPlanarity(leggings) != null;
    }

    private static EnchantMod findPlanarity(ItemStack leggings) {
        for (ItemStack modStack : ModdedGear.installedMods(leggings)) {
            EnchantMod enchantMod = modStack.get(ModdedEnchants.ENCHANT_MOD.get());
            if (enchantMod != null
                    && enchantMod.enchantment().equals(SpecialModType.INDOMITABLE_PLANARITY.enchantmentKey())
                    && modStack.get(ModdedEnchants.SPECIAL_MOD.get()) == SpecialModType.INDOMITABLE_PLANARITY) {
                return enchantMod;
            }
        }
        return null;
    }

    private void stop(ServerPlayer player) {
        PlanarityState state = activePlayers.remove(player);
        if (state != null) removeSupport(state);
    }

    private static void removeSupport(PlanarityState state) {
        for (BlockPos supportPos : state.supportPositions) removeSupport(state, supportPos);
        state.supportPositions.clear();
    }

    private static void removeSupport(PlanarityState state, BlockPos supportPos) {
        if (state.level.getBlockState(supportPos).is(ModdedEnchants.PLANARITY_SUPPORT_BLOCK.get())) {
            state.level.setBlock(supportPos, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    private static void prepareSupports(ServerPlayer player, PlanarityState state) {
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
                            supportPos, ModdedEnchants.PLANARITY_SUPPORT_BLOCK.get().defaultBlockState(), 3);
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

    private static double maximumGap(PlanarityState state) {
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

    private static List<BlockPos> findTerrainAtFloor(BlockPos playerPos, PlanarityState state) {
        int scanRadius = state.maxDistance + 2;
        List<BlockPos> terrain = new ArrayList<>();
        for (int x = -scanRadius; x <= scanRadius; x++) {
            for (int z = -scanRadius; z <= scanRadius; z++) {
                BlockPos pos = new BlockPos(
                        playerPos.getX() + x, state.floorY, playerPos.getZ() + z);
                if (!state.level.hasChunkAt(pos)) continue;
                var blockState = state.level.getBlockState(pos);
                if (blockState.isAir() || blockState.is(ModdedEnchants.PLANARITY_SUPPORT_BLOCK.get())) continue;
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

    private static final class PlanarityState {
        private final ServerLevel level;
        private final int floorY;
        private final int maxDistance;
        private final Set<BlockPos> supportPositions = new HashSet<>();
        private int floatingTicks;

        private PlanarityState(ServerLevel level, double startY, int maxDistance) {
            this.level = level;
            this.floorY = BlockPos.containing(0, startY, 0).getY() - 1;
            this.maxDistance = maxDistance;
        }
    }
}
