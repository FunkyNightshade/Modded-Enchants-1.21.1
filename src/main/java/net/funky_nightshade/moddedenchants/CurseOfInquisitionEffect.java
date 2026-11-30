package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.PatrollingMonster;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Armor with this curse sends parties hunting its wearer, every 7 to 20 minutes while it's worn:
 * <ul>
 *     <li>Overworld: an illager patrol of pillagers marching on the wearer, sometimes with vindicators and rarely an
 *     evoker.</li>
 *     <li>Nether: a party of piglins, hostile to the wearer whatever gold they wear.</li>
 *     <li>End: a group of endermen, hostile to the wearer without being looked at.</li>
 * </ul>
 * Party members remember who they came for (in their saved data) and keep after them while they're near, so they
 * don't calm down. Nothing comes on Peaceful.
 */
public final class CurseOfInquisitionEffect {
    static final ResourceKey<Enchantment> CURSE_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "curse_of_inquisition")
    );
    /** On a party member: the UUID of the player it was sent after. */
    private static final String HUNTING_TAG = ModdedEnchants.MODID + ":inquisition";

    private static final int MIN_INTERVAL_TICKS = 7 * 60 * 20;
    private static final int MAX_INTERVAL_TICKS = 20 * 60 * 20;
    private static final int MIN_DISTANCE = 24, MAX_DISTANCE = 40;
    private static final int PLACE_ATTEMPTS = 16;
    /** Members spawn within this many blocks of the party's spot. */
    private static final int SPREAD = 3;
    /** How far from their target members keep after them. */
    private static final double HUNT_RANGE = 64.0;
    private static final int REFRESH_INTERVAL_TICKS = 20;

    private static final float VINDICATOR_CHANCE = 0.40F;
    private static final float EVOKER_CHANCE = 0.05F;

    /** Ticks left until each cursed player's next party. */
    private final Map<ServerPlayer, Integer> untilParty = new WeakHashMap<>();

    CurseOfInquisitionEffect() {}

    public static boolean hasCurse(Player player) {
        for (ItemStack armor : player.getArmorSlots()) {
            if (ModdedGear.modKeys(armor).contains(CURSE_KEY)) return true;
        }
        return false;
    }

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()) return;
        if (!hasCurse(player)) {
            untilParty.remove(player);
            return;
        }
        int left = untilParty.computeIfAbsent(player, p -> nextInterval(p.getRandom())) - 1;
        if (left > 0) {
            untilParty.put(player, left);
            return;
        }
        untilParty.put(player, nextInterval(player.getRandom()));
        if (player.isCreative() || player.serverLevel().getDifficulty() == Difficulty.PEACEFUL) return;
        sendParty(player);
    }

    private static int nextInterval(RandomSource random) {
        return Mth.nextInt(random, MIN_INTERVAL_TICKS, MAX_INTERVAL_TICKS);
    }

    /** Keeps party members after the player they came for, so they never settle down. */
    @SubscribeEvent
    public void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide
                || mob.tickCount % REFRESH_INTERVAL_TICKS != 0) return;
        CompoundTag data = mob.getPersistentData();
        if (!data.hasUUID(HUNTING_TAG)) return;
        Player target = mob.level().getPlayerByUUID(data.getUUID(HUNTING_TAG));
        if (target == null || !target.isAlive() || target.isSpectator() || target.isCreative()
                || mob.distanceToSqr(target) > HUNT_RANGE * HUNT_RANGE) return;
        hunt(mob, target);
    }

    private static void hunt(Mob mob, Player target) {
        if (mob instanceof AbstractPiglin piglin) {
            // Anger outranks gold: an angry piglin attacks whatever its target wears
            piglin.getBrain().eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
            piglin.getBrain().setMemoryWithExpiry(MemoryModuleType.ANGRY_AT, target.getUUID(), 600L);
        } else if (mob instanceof EnderMan enderman) {
            enderman.setPersistentAngerTarget(target.getUUID());
            enderman.startPersistentAngerTimer();
            if (enderman.getTarget() != target) enderman.setTarget(target);
        } else if (mob instanceof PatrollingMonster patroller && mob.getTarget() == null) {
            // March on the player until they're in sight, then the illagers' own attack takes over
            patroller.setPatrolTarget(target.blockPosition());
        }
    }

    private static void sendParty(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        RandomSource random = player.getRandom();
        List<EntityType<? extends Mob>> members = new ArrayList<>();
        if (level.dimension() == Level.OVERWORLD) {
            int pillagers = 2 + random.nextInt(3);
            for (int i = 0; i < pillagers; i++) members.add(EntityType.PILLAGER);
            if (random.nextFloat() < VINDICATOR_CHANCE) {
                int vindicators = 1 + random.nextInt(2);
                for (int i = 0; i < vindicators; i++) members.add(EntityType.VINDICATOR);
            }
            if (random.nextFloat() < EVOKER_CHANCE) members.add(EntityType.EVOKER);
        } else if (level.dimension() == Level.NETHER) {
            int piglins = 3 + random.nextInt(3);
            for (int i = 0; i < piglins; i++) members.add(EntityType.PIGLIN);
        } else if (level.dimension() == Level.END) {
            int endermen = 3 + random.nextInt(3);
            for (int i = 0; i < endermen; i++) members.add(EntityType.ENDERMAN);
        } else {
            return;
        }

        BlockPos spot = findSpot(level, player.blockPosition(), random, members.getFirst());
        if (spot == null) return;
        boolean leader = true;
        for (EntityType<? extends Mob> type : members) {
            BlockPos at = near(level, spot, random, type);
            if (at == null) continue;
            Mob mob = type.create(level);
            if (mob == null) continue;
            if (mob instanceof PatrollingMonster patroller) {
                // The first pillager carries the banner, as a vanilla patrol's captain does
                if (leader && type == EntityType.PILLAGER) {
                    patroller.setPatrolLeader(true);
                    leader = false;
                }
                patroller.setPatrolTarget(player.blockPosition());
            }
            mob.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null);
            mob.setPersistenceRequired();
            mob.getPersistentData().putUUID(HUNTING_TAG, player.getUUID());
            level.addFreshEntityWithPassengers(mob);
            hunt(mob, player);
        }
    }

    /** Somewhere 24 to 40 blocks from the player that the party's first member can stand, or null. */
    @Nullable
    private static BlockPos findSpot(ServerLevel level, BlockPos center, RandomSource random, EntityType<?> type) {
        for (int attempt = 0; attempt < PLACE_ATTEMPTS; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            int distance = Mth.nextInt(random, MIN_DISTANCE, MAX_DISTANCE);
            int x = center.getX() + Mth.floor(Math.cos(angle) * distance);
            int z = center.getZ() + Mth.floor(Math.sin(angle) * distance);
            BlockPos pos = standable(level, x, center.getY(), z, type);
            if (pos != null) return pos;
        }
        return null;
    }

    @Nullable
    private static BlockPos near(ServerLevel level, BlockPos spot, RandomSource random, EntityType<?> type) {
        for (int attempt = 0; attempt < 6; attempt++) {
            int x = spot.getX() + Mth.nextInt(random, -SPREAD, SPREAD);
            int z = spot.getZ() + Mth.nextInt(random, -SPREAD, SPREAD);
            BlockPos pos = standable(level, x, spot.getY(), z, type);
            if (pos != null) return pos;
        }
        return null;
    }

    /**
     * A spot at this x and z where the mob fits, standing on something solid. Under a roof (the Nether) it looks up and
     * down from {@code nearY} rather than taking the top of the world.
     */
    @Nullable
    private static BlockPos standable(ServerLevel level, int x, int nearY, int z, EntityType<?> type) {
        if (!level.hasChunkAt(new BlockPos(x, nearY, z))) return null;
        if (!level.dimensionType().hasCeiling()) {
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
            return fits(level, top, type) ? top : null;
        }
        for (int dy = 0; dy <= 12; dy++) {
            for (int sign : new int[]{1, -1}) {
                BlockPos pos = new BlockPos(x, nearY + dy * sign, z);
                if (fits(level, pos, type)) return pos;
            }
        }
        return null;
    }

    private static boolean fits(ServerLevel level, BlockPos pos, EntityType<?> type) {
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, net.minecraft.core.Direction.UP)
                && level.getFluidState(pos).isEmpty()
                && level.noCollision(type.getSpawnAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5));
    }
}
