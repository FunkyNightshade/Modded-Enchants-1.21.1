package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * What a placed shulker box's mods do while it sits there, run each server tick (one per box, held by the shulker box
 * mixin):
 * <ul>
 *     <li>Attraction: when a dropped item it has room for lies within 5 blocks a level, the box opens, draws in every
 *     such item, and closes once there are none left (or none it can reach).</li>
 *     <li>Curse of Eviction: every 5 to 15 seconds, a box holding anything opens, throws a random item out of its
 *     mouth, and closes.</li>
 * </ul>
 * The lid opens and closes as if a player opened the box, so a player using it at the same time keeps it open. An
 * Endbound box, open onto its opener's ender chest, gives off an ender chest's particles while its lid is up.
 */
public final class ShulkerBoxBehaviour {
    public static final ResourceKey<Enchantment> ATTRACTION = ResourceKey.create(
            Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "attraction"));
    public static final ResourceKey<Enchantment> EVICTION = ResourceKey.create(
            Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "curse_of_eviction"));

    /** How often an idle Attraction box looks around for items. */
    private static final int SCAN_TICKS = 10;
    /** An open box closes once it's found nothing to draw in for this long... */
    private static final int IDLE_TICKS = 20;
    /** ...or drawn nothing in for this long (items it can't reach, behind a wall), and then rests a while. */
    private static final int STALL_TICKS = 100;
    private static final int STALL_REST_TICKS = 200;
    /** Within this of the box's middle, an item goes in. */
    private static final double TAKE_DISTANCE = 1.5;
    /** An evicting box waits this long, at most, for its lid to open, and stays open this long after the throw. */
    private static final int EVICT_OPEN_TICKS = 20;
    private static final int EVICT_CLOSE_TICKS = 10;
    /** Ticks an Attraction mote takes to fly in (the client's particle lives exactly this long). */
    public static final int MOTE_TICKS = 10;
    /** How far from the box's middle the motes start, and how many start each tick. */
    private static final double MOTE_DISTANCE = 1.5;
    private static final int MOTES_PER_TICK = 2;
    /**
     * The block event that tells clients a box started (1) or stopped (0) drawing items in, for its sound, a breeze's
     * inhale looping for as long as it pulls (vanilla's own shulker box event, the lid, is 1).
     */
    public static final int VACUUM_EVENT = 2;

    /** The lid a box's behaviour opens and closes: the shulker box mixin, counting as one more opener. */
    public interface Lid {
        void funkysenchants$openLid();

        void funkysenchants$closeLid();

        /** Whether the box is drawing items in, as its last {@link #VACUUM_EVENT} said (on either side). */
        boolean funkysenchants$vacuuming();

        /** The box's behaviour (server side). */
        ShulkerBoxBehaviour funkysenchants$behaviour();

        /** Creatures a Containment box has freed, which it never takes again (saved with the box). */
        java.util.Set<java.util.UUID> funkysenchants$freed();

        /** The creature a Containment box's chains reach for (-1 for none), and when they set out, as clients see it. */
        int funkysenchants$chainTarget();

        long funkysenchants$chainStart();
    }

    // The box's mod levels, read from its components once (they're set as it's placed or loaded)
    private boolean known;
    private int attraction;
    private boolean eviction;
    private boolean endbound;
    private boolean containment;
    private final Containment.Capture capture = new Containment.Capture();

    private boolean vacuuming;
    private int idle;
    private int stalled;
    private int rest;

    private long nextEviction = -1;
    private int evictStage;
    private int evictTimer;

    /** The box's Containment capture, which its release goes through. */
    public Containment.Capture capture() {
        return capture;
    }

    /** The box's components changed (placed, or loaded): its mods are read again. */
    public void forget() {
        known = false;
    }

    public void tick(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box) {
        if (!known) {
            known = true;
            ItemStack probe = new ItemStack(Items.SHULKER_BOX);
            probe.applyComponents(box.components());
            attraction = ModdedGear.netLevel(probe, ATTRACTION);
            eviction = ModdedGear.netLevel(probe, EVICTION) > 0;
            endbound = ModdedGear.netLevel(probe, EndboundEffect.KEY) > 0;
            containment = ModdedGear.netLevel(probe, Containment.KEY) > 0;
        }
        Lid lid = (Lid) box;
        ejectOverflow(level, pos, state, box, lid);
        capture.tick(level, pos, state, box, lid, containment);
        // A box that had Containment taken off still holding a creature throws it out at once, lid snapping open
        if (!containment && Containment.held(box) != null && Containment.expel(level, pos, state, box) != null) {
            if (ejectClose < 0) lid.funkysenchants$openLid();
            ejectClose = EJECT_CLOSE_TICKS;
        }
        // A Containment box has no inventory for the others to use: Curse of Eviction throws out its creature instead
        if (containment) {
            if (eviction) evictCreature(level, pos, state, box);
            return;
        }
        attract(level, pos, state, box, lid);
        evict(level, pos, state, box, lid);
        if (endbound && box.getAnimationStatus() != ShulkerBoxBlockEntity.AnimationStatus.CLOSED) enderParticles(level, pos);
    }

    /** How long the lid stays up after throwing out what the box couldn't hold. */
    private static final int EJECT_CLOSE_TICKS = 10;
    private int ejectClose = -1;

    /**
     * A box placed holding more than its rows (its Capacity ground off, or lowered) throws the rest out of its mouth
     * the moment it's placed, all at once, its lid snapping open and shut. So does a Containment box, everything it
     * held, since it has no inventory to keep it in.
     */
    private void ejectOverflow(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box, Lid lid) {
        if (ejectClose >= 0 && ejectClose-- == 0) lid.funkysenchants$closeLid();
        java.util.List<ItemStack> overflow = ((CapacityShulker) box).funkysenchants$toEject();
        if (overflow.isEmpty()) return;
        if (ejectClose < 0) {
            lid.funkysenchants$openLid();
            ejectClose = EJECT_CLOSE_TICKS;
        }
        for (ItemStack stack : overflow) launch(level, pos, state, stack, 0.35, 0.2);
        overflow.clear();
        box.setChanged();
        level.playSound(null, pos, SoundEvents.SHULKER_SHOOT, SoundSource.BLOCKS, 1.0F, 0.8F + level.random.nextFloat() * 0.2F);
    }

    /** Throws a stack out of the box's mouth, the way it faces, this hard and with this much scatter. */
    private static void launch(ServerLevel level, BlockPos pos, BlockState state, ItemStack stack, double speed, double scatter) {
        Direction facing = state.getValue(ShulkerBoxBlock.FACING);
        Vec3 mouth = Vec3.atCenterOf(pos).add(facing.getStepX() * 0.75, facing.getStepY() * 0.75 - 0.125, facing.getStepZ() * 0.75);
        ItemEntity item = new ItemEntity(level, mouth.x, mouth.y, mouth.z, stack);
        item.setDeltaMovement(facing.getStepX() * speed + level.random.triangle(0, scatter),
                facing.getStepY() * speed + 0.2,
                facing.getStepZ() * speed + level.random.triangle(0, scatter));
        item.setDefaultPickUpDelay();
        level.addFreshEntity(item);
    }

    /** An open Endbound box sheds an ender chest's portal particles, as vanilla's ender chest does each tick. */
    private static void enderParticles(ServerLevel level, BlockPos pos) {
        var random = level.random;
        for (int i = 0; i < 3; i++) {
            int xSide = random.nextInt(2) * 2 - 1;
            int zSide = random.nextInt(2) * 2 - 1;
            // A count of 0 sends the offset as is: a portal particle drifts in from it to where it's spawned
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL,
                    pos.getX() + 0.5 + 0.25 * xSide, pos.getY() + random.nextFloat(), pos.getZ() + 0.5 + 0.25 * zSide, 0,
                    random.nextFloat() * xSide, (random.nextFloat() - 0.5) * 0.125, random.nextFloat() * zSide, 1.0);
        }
    }

    // ---------------------------------------------------------------- Attraction

    private void attract(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box, Lid lid) {
        // An Endbound box's own contents are shut away, so it has nowhere to put anything
        if (attraction <= 0 || endbound) {
            if (vacuuming) stopVacuuming(level, pos, state, lid);
            return;
        }
        double range = attraction * FunkysConfig.TUNING_ATTRACTION_RANGE.get();
        Vec3 middle = Vec3.atCenterOf(pos);
        if (!vacuuming) {
            if (rest > 0) {
                rest--;
                return;
            }
            if ((level.getGameTime() + pos.hashCode()) % SCAN_TICKS != 0) return;
            if (candidates(level, box, middle, range).isEmpty() || !lidCanOpen(level, pos, state, box)) return;
            vacuuming = true;
            idle = 0;
            stalled = 0;
            lid.funkysenchants$openLid();
            level.blockEvent(pos, state.getBlock(), VACUUM_EVENT, 1);
            return;
        }
        List<ItemEntity> items = candidates(level, box, middle, range);
        if (items.isEmpty()) {
            if (++idle >= IDLE_TICKS) stopVacuuming(level, pos, state, lid);
            return;
        }
        idle = 0;
        boolean open = box.getAnimationStatus() == ShulkerBoxBlockEntity.AnimationStatus.OPENED;
        // White motes streaming into its open mouth (its breeze sound loops on the clients: see VACUUM_EVENT)
        if (open) motes(level, middle);
        boolean took = false;
        for (ItemEntity item : items) {
            Vec3 toBox = middle.subtract(item.position().add(0, item.getBbHeight() / 2, 0));
            double distance = toBox.length();
            if (open && distance <= TAKE_DISTANCE) {
                ItemStack left = HopperBlockEntity.addItem(null, box, item.getItem().copy(), Direction.UP);
                if (left.getCount() != item.getItem().getCount()) {
                    took = true;
                    // Each item reaching the box goes in with a pickup's pop
                    level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3F,
                            (level.random.nextFloat() - level.random.nextFloat()) * 0.7F + 1.6F);
                }
                if (left.isEmpty()) item.discard();
                else item.setItem(left);
                continue;
            }
            // Drawn in, faster from further off
            double speed = Math.min(0.6, 0.15 + distance * 0.03);
            item.setDeltaMovement(toBox.normalize().scale(speed));
            item.hurtMarked = true;
        }
        if (took) {
            stalled = 0;
        } else if (++stalled >= STALL_TICKS) {
            // What's left can't be reached: give up on it for a while
            stopVacuuming(level, pos, state, lid);
            rest = STALL_REST_TICKS;
        }
    }

    /** Motes starting about {@link #MOTE_DISTANCE} out in random directions, each flying straight to the middle. */
    private static void motes(ServerLevel level, Vec3 middle) {
        for (int i = 0; i < MOTES_PER_TICK; i++) {
            Vec3 direction = new Vec3(level.random.nextGaussian(), level.random.nextGaussian(), level.random.nextGaussian());
            if (direction.lengthSqr() < 1.0E-4) continue;
            double distance = MOTE_DISTANCE + (level.random.nextDouble() - 0.5) * 0.3;
            Vec3 start = middle.add(direction.normalize().scale(distance));
            Vec3 velocity = middle.subtract(start).scale(1.0 / MOTE_TICKS);
            // A count of 0 sends the offset as the mote's exact velocity
            level.sendParticles(FunkysEnchants.ATTRACTION_MOTE.get(), start.x, start.y, start.z, 0,
                    velocity.x, velocity.y, velocity.z, 1.0);
        }
    }

    private void stopVacuuming(ServerLevel level, BlockPos pos, BlockState state, Lid lid) {
        vacuuming = false;
        lid.funkysenchants$closeLid();
        level.blockEvent(pos, state.getBlock(), VACUUM_EVENT, 0);
    }

    /** Dropped items in range the box has room for, ready to be picked up (not just thrown). */
    private static List<ItemEntity> candidates(ServerLevel level, ShulkerBoxBlockEntity box, Vec3 middle, double range) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(middle, middle).inflate(range),
                item -> item.isAlive() && !item.hasPickUpDelay() && item.distanceToSqr(middle) <= range * range
                        && hasRoomFor(box, item.getItem()));
    }

    /** Whether the box could take any of this stack, as a hopper above it would put it in. */
    private static boolean hasRoomFor(ShulkerBoxBlockEntity box, ItemStack stack) {
        for (int slot : box.getSlotsForFace(Direction.UP)) {
            if (!box.canPlaceItemThroughFace(slot, stack, Direction.UP)) continue;
            ItemStack inSlot = box.getItem(slot);
            if (inSlot.isEmpty()) return true;
            if (ItemStack.isSameItemSameComponents(inSlot, stack) && inSlot.getCount() < inSlot.getMaxStackSize()) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- Curse of Eviction

    private void evict(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box, Lid lid) {
        if (!eviction || endbound) {
            if (evictStage != 0) {
                evictStage = 0;
                lid.funkysenchants$closeLid();
            }
            return;
        }
        long now = level.getGameTime();
        switch (evictStage) {
            case 0 -> {
                if (nextEviction < 0) nextEviction = now + interval(level);
                if (now < nextEviction) return;
                nextEviction = now + interval(level);
                if (box.isEmpty() || !lidCanOpen(level, pos, state, box)) return;
                lid.funkysenchants$openLid();
                evictStage = 1;
                evictTimer = 0;
            }
            case 1 -> {
                // Thrown once the lid is up
                if (box.getAnimationStatus() != ShulkerBoxBlockEntity.AnimationStatus.OPENED && ++evictTimer < EVICT_OPEN_TICKS) return;
                throwOne(level, pos, state, box);
                evictStage = 2;
                evictTimer = 0;
            }
            default -> {
                if (++evictTimer < EVICT_CLOSE_TICKS) return;
                evictStage = 0;
                lid.funkysenchants$closeLid();
            }
        }
    }

    /** Curse of Eviction on a Containment box: every 5 to 15 seconds it frees whatever creature it holds. */
    private void evictCreature(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box) {
        long now = level.getGameTime();
        if (nextEviction < 0) nextEviction = now + interval(level);
        if (now < nextEviction) return;
        nextEviction = now + interval(level);
        // The creature blames whoever's nearest for it
        Containment.release(level, pos, state, box, Containment.nearestPlayer(level, Vec3.atCenterOf(pos)));
    }

    private static int interval(ServerLevel level) {
        int min = Math.max(1, FunkysConfig.TUNING_CURSE_OF_EVICTION_MIN.get());
        int max = Math.max(min, FunkysConfig.TUNING_CURSE_OF_EVICTION_MAX.get());
        return min + level.random.nextInt(max - min + 1);
    }

    /** One item of a random stack the box holds, thrown out of its mouth. */
    private static void throwOne(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box) {
        List<Integer> full = new ArrayList<>();
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            if (!box.getItem(slot).isEmpty()) full.add(slot);
        }
        if (full.isEmpty()) return;
        ItemStack thrown = box.removeItem(full.get(level.random.nextInt(full.size())), 1);
        if (thrown.isEmpty()) return;
        launch(level, pos, state, thrown, 0.3, 0.1);
        level.playSound(null, pos, SoundEvents.SHULKER_SHOOT, SoundSource.BLOCKS, 0.6F, 1.2F + level.random.nextFloat() * 0.2F);
    }

    // ---------------------------------------------------------------- the lid

    /** A shut box with something in the way of its lid can't open, as for a player. */
    static boolean lidCanOpen(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box) {
        if (box.getAnimationStatus() != ShulkerBoxBlockEntity.AnimationStatus.CLOSED) return true;
        AABB lid = Shulker.getProgressDeltaAabb(1.0F, state.getValue(ShulkerBoxBlock.FACING), 0.0F, 0.5F)
                .move(pos).deflate(1.0E-6);
        return level.noCollision(lid);
    }
}
