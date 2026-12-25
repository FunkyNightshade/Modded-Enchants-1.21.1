package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.animal.Squid;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Live Reel: a fishing rod that reels in a living fish instead of its item, flung at the player the way a catch is. A
 * pufferfish may come up puffed. A fish may come up as a squid instead (a glow squid when fished from glow squid depths, Y 30 and below at the normal
 * sea level). A junk catch may come up as a drowned instead, flung the same way. Treasure and anything else is caught
 * as normal. Incompatible with Experience Distillation.
 * <p>
 * When nothing is swapped the catch is left to vanilla. Otherwise the catch is cancelled and done here instead: the
 * items that stayed items, the experience, the fish caught stat and the fishing advancement, as vanilla would.
 */
public final class LiveReelEffect {
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(
            Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "live_reel"));
    /** Fishing's junk: a catch of one of these, unenchanted, may be a drowned instead. */
    public static final TagKey<Item> FISHING_JUNK = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "fishing_junk"));

    private static final Map<Item, EntityType<? extends AbstractFish>> FISH = Map.of(
            Items.COD, EntityType.COD,
            Items.SALMON, EntityType.SALMON,
            Items.TROPICAL_FISH, EntityType.TROPICAL_FISH,
            Items.PUFFERFISH, EntityType.PUFFERFISH);

    /** How far below the sea level glow squids live, as vanilla spawns them. */
    private static final int GLOW_SQUID_DEPTH = 33;
    /** How long a reeled-in mob takes to reach the player, in ticks: more for a longer cast, within these. */
    private static final int MIN_FLIGHT_TICKS = 10, MAX_FLIGHT_TICKS = 25;

    LiveReelEffect() {}

    // Low, so other mods' handlers (Lucky Lure's stacks among them) see the catch first
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onItemFished(ItemFishedEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) return;
        if (!(player.level() instanceof ServerLevel level)) return;
        ItemStack rod = rod(player);
        if (rod.isEmpty() || ModdedGear.netLevel(rod, KEY) <= 0) return;
        FishingHook hook = event.getHookEntity();

        List<ItemStack> items = new ArrayList<>();
        List<Entity> mobs = new ArrayList<>();
        for (ItemStack stack : event.getDrops()) {
            if (FISH.containsKey(stack.getItem())) {
                for (int i = 0; i < stack.getCount(); i++) mobs.add(liveFish(level, hook, stack.getItem()));
            } else if (stack.is(FISHING_JUNK) && !stack.isEnchanted()
                    && level.random.nextDouble() < FunkysConfig.TUNING_LIVE_REEL_DROWNED_CHANCE.get()) {
                mobs.add(drowned(level, hook, player));
            } else {
                items.add(stack);
            }
        }
        mobs.removeIf(mob -> mob == null);
        if (mobs.isEmpty()) return; // nothing swapped: vanilla reels it in

        // Vanilla's catch, done here with the mobs in place of their items
        event.setCanceled(true);
        for (ItemStack stack : items) {
            ItemEntity item = new ItemEntity(level, hook.getX(), hook.getY(), hook.getZ(), stack);
            double dx = player.getX() - hook.getX(), dy = player.getY() - hook.getY(), dz = player.getZ() - hook.getZ();
            item.setDeltaMovement(dx * 0.1, dy * 0.1 + Math.sqrt(Math.sqrt(dx * dx + dy * dy + dz * dz)) * 0.08, dz * 0.1);
            level.addFreshEntity(item);
        }
        for (Entity mob : mobs) {
            fling(mob, hook, player);
            level.addFreshEntity(mob);
        }
        catchRewards(level, player, rod, hook, event.getDrops());
    }

    /**
     * What vanilla gives for a catch besides the items, for a cancelled one handled here or by Experience Distillation:
     * the fishing advancement, and for each item caught an orb of 1 to 6 experience and a fish caught for fish.
     */
    static void catchRewards(ServerLevel level, ServerPlayer player, ItemStack rod, FishingHook hook, List<ItemStack> caught) {
        CriteriaTriggers.FISHING_ROD_HOOKED.trigger(player, rod, hook, caught);
        for (ItemStack stack : caught) {
            level.addFreshEntity(new ExperienceOrb(level, player.getX(), player.getY() + 0.5, player.getZ() + 0.5,
                    level.random.nextInt(6) + 1));
            if (stack.is(ItemTags.FISHES)) player.awardStat(Stats.FISH_CAUGHT, 1);
        }
    }

    /** The fishing rod in the player's hand, main hand first, as vanilla takes it; empty when neither holds one. */
    static ItemStack rod(ServerPlayer player) {
        if (player.getMainHandItem().getItem() instanceof FishingRodItem) return player.getMainHandItem();
        if (player.getOffhandItem().getItem() instanceof FishingRodItem) return player.getOffhandItem();
        return ItemStack.EMPTY;
    }

    /** The fish an item is, or sometimes a squid (a glow squid at depth); null if it can't be made. */
    private static Entity liveFish(ServerLevel level, FishingHook hook, Item fish) {
        if (level.random.nextDouble() < FunkysConfig.TUNING_LIVE_REEL_SQUID_CHANCE.get()) {
            boolean deep = hook.getBlockY() <= level.getSeaLevel() - GLOW_SQUID_DEPTH;
            return spawn(level, hook, deep ? EntityType.GLOW_SQUID : EntityType.SQUID);
        }
        Entity entity = spawn(level, hook, FISH.get(fish));
        // Kept like a bucketed fish, so it doesn't despawn
        if (entity instanceof AbstractFish living) living.setFromBucket(true);
        // Sometimes a pufferfish comes up fully puffed
        if (entity instanceof Pufferfish puffer
                && level.random.nextDouble() < FunkysConfig.TUNING_LIVE_REEL_PUFFED_CHANCE.get()) {
            puffer.setPuffState(Pufferfish.STATE_FULL);
        }
        return entity;
    }

    /** A drowned with its usual gear, after the player. */
    private static Entity drowned(ServerLevel level, FishingHook hook, ServerPlayer player) {
        Entity entity = spawn(level, hook, EntityType.DROWNED);
        if (entity instanceof Mob mob) mob.setTarget(player);
        return entity;
    }

    /** A new mob of this type at the hook, just above the water so it leaves it at once, set up as a natural one. */
    private static Entity spawn(ServerLevel level, FishingHook hook, EntityType<?> type) {
        Entity entity = type.create(level);
        if (entity == null) return null;
        entity.moveTo(hook.getX(), hook.getY() + 0.6, hook.getZ(), level.random.nextFloat() * 360F, 0F);
        if (entity instanceof Mob mob) {
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.EVENT, null);
        }
        return entity;
    }

    /**
     * Throws a mob from the hook so it lands at the player: the speed that, with a mob's air drag (0.91 a tick across,
     * 0.98 up and down) and gravity (0.08), carries it there in a flight time that grows with the distance.
     */
    private static void fling(Entity mob, FishingHook hook, ServerPlayer player) {
        double dx = player.getX() - mob.getX(), dy = player.getY() - mob.getY(), dz = player.getZ() - mob.getZ();
        double across = Math.sqrt(dx * dx + dz * dz);
        int ticks = Mth.clamp((int) (across * 0.8) + MIN_FLIGHT_TICKS / 2, MIN_FLIGHT_TICKS, MAX_FLIGHT_TICKS);
        // Across: v (1 + 0.91 + ... + 0.91^(t-1)) = distance
        double acrossScale = (1 - 0.91) / (1 - Math.pow(0.91, ticks));
        // Up: the starting speed whose path, with drag and gravity, is dy higher after t ticks
        double vy = verticalSpeed(dy, ticks);
        mob.setDeltaMovement(new Vec3(dx * acrossScale, vy, dz * acrossScale));
        mob.hasImpulse = true;
        if (mob instanceof Squid squid) {
            FLYING_SQUID.put(squid, new Flight(dx * acrossScale, dz * acrossScale, MAX_FLIGHT_TICKS * 2));
        }
    }

    /** A flung squid's sideways speed, and the ticks it's kept up for at most. */
    private record Flight(double x, double z, int ticksLeft) {}

    /** Squids in the air from a catch (server side). */
    private static final Map<Squid, Flight> FLYING_SQUID = new WeakHashMap<>();

    /**
     * Out of water a squid stops moving sideways every tick, so a flung one would only rise and fall back. Until it
     * lands, hits water or its time runs out, its sideways speed is put back each tick, slowed as any mob's in the air.
     */
    @SubscribeEvent
    public void onSquidTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Squid squid) || squid.level().isClientSide) return;
        Flight flight = FLYING_SQUID.get(squid);
        if (flight == null) return;
        if (!squid.isAlive() || squid.onGround() || squid.isInWater() || flight.ticksLeft() <= 0) {
            FLYING_SQUID.remove(squid);
            return;
        }
        double x = flight.x() * 0.91, z = flight.z() * 0.91;
        squid.setDeltaMovement(x, squid.getDeltaMovement().y, z);
        FLYING_SQUID.put(squid, new Flight(x, z, flight.ticksLeft() - 1));
    }

    /** The upward speed that rises {@code dy} in {@code ticks} ticks, by a living entity's gravity and drag. */
    private static double verticalSpeed(double dy, int ticks) {
        double low = -2, high = 4;
        for (int i = 0; i < 40; i++) {
            double mid = (low + high) / 2;
            if (rise(mid, ticks) < dy) low = mid; else high = mid;
        }
        return (low + high) / 2;
    }

    /** How far a living entity rises in {@code ticks} ticks from upward speed {@code v}: it moves, then falls and slows. */
    private static double rise(double v, int ticks) {
        double y = 0;
        for (int i = 0; i < ticks; i++) {
            y += v;
            v = (v - 0.08) * 0.98;
        }
        return y;
    }
}
