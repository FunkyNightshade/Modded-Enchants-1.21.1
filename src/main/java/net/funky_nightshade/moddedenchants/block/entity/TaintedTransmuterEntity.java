package net.funky_nightshade.moddedenchants.block.entity;

import net.funky_nightshade.moddedenchants.ModAdvancements;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.TaintedMod;
import net.funky_nightshade.moddedenchants.TaintedModSettingsManager;
import net.funky_nightshade.moddedenchants.gui.RerollTableMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * The Tainted Transmuter: a reroll table without a menu. Its skull flies out to snatch lapis and tainted mods thrown
 * within {@link #FETCH_RANGE} blocks, then rerolls a mod by spinning forward, one revolution per click of the reroll
 * curve, before spitting the result back out. Without enough lapis it shakes its head and spits the mod back unrolled.
 * Right-clicking it hands back the stored lapis.
 * <p>
 * The server runs the state machine; the client is told each state change and animates it, flying its own copy of
 * the head toward the same item.
 */
public class TaintedTransmuterEntity extends RerollTableEntity {
    public static final double FETCH_RANGE = 3.0;

    // Flight: speeds up to FLY_SPEED (blocks per tick), slowing as it closes in
    private static final double FLY_SPEED = 0.15;
    private static final double FLY_ACCEL = 0.015;
    private static final double GRAB_DISTANCE = 0.3;
    // Gives up on an item it can't catch after this long
    private static final int FETCH_TIMEOUT_TICKS = 100;
    private static final int SCAN_INTERVAL_TICKS = 4;
    private static final int SHAKE_TICKS = 30;
    // Spits rolled mods toward the nearest player this close
    private static final double SPIT_RANGE = 8.0;
    private static final float FETCH_STIFFNESS = 0.05F;
    private static final float SPIT_LOOK_STIFFNESS = 0.025F;

    // Marks on items it has spat out, so it doesn't snatch them straight back
    private static final String DONE_TAG = ModdedEnchants.MODID + ":transmuted";
    private static final String NEEDS_LAPIS_TAG = ModdedEnchants.MODID + ":transmuter_needs_lapis";

    private enum State { IDLE, FETCH, RETURN, ROLL, SHAKE }

    private int lapis;
    private ItemStack heldMod = ItemStack.EMPTY;
    // What the head shows in its mouth on the way back
    private ItemStack carried = ItemStack.EMPTY;
    // Who threw the mod being rolled, for the advancement
    @Nullable
    private UUID roller;
    private State state = State.IDLE;
    private int stateTicks;
    private int targetId = -1;
    // Lapis a shaken-off mod needs before it will be fetched again, or -1 if it never will
    private int shakeNeeds;

    private Vec3 offset = Vec3.ZERO;
    private Vec3 oOffset = Vec3.ZERO;
    private double flySpeed;

    public TaintedTransmuterEntity(BlockPos pos, BlockState state) {
        super(ModdedEnchants.TAINTED_TRANSMUTER_BE.get(), pos, state);
    }

    public static void clientTick(Level level, BlockPos pos, BlockState blockState, TaintedTransmuterEntity table) {
        table.stateTicks++;
        RerollTableEntity.animationTick(level, pos, blockState, table);
        table.moveHead(level);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState blockState, TaintedTransmuterEntity table) {
        table.stateTicks++;
        table.moveHead(level);
        switch (table.state) {
            case IDLE -> {
                if ((level.getGameTime() + pos.asLong()) % SCAN_INTERVAL_TICKS == 0) table.lookForItems(level);
            }
            case FETCH -> table.tickFetch(level);
            case RETURN -> {
                if (table.offset.lengthSqr() < 1.0E-6) table.arriveHome(level);
            }
            case ROLL -> table.tickRoll(level);
            case SHAKE -> {
                if (table.stateTicks >= SHAKE_TICKS) table.spitHeldMod(level, false);
            }
        }
    }

    // ---- Flying ----

    private void moveHead(Level level) {
        oOffset = offset;
        Vec3 goal;
        if (state == State.FETCH) {
            // Hangs where it is if the client hasn't seen the item; the server will send it home
            if (!(level.getEntity(targetId) instanceof ItemEntity item)) return;
            goal = grabPoint(item).subtract(headHome());
        } else {
            goal = Vec3.ZERO;
        }
        Vec3 delta = goal.subtract(offset);
        double distance = delta.length();
        if (distance < 1.0E-4) {
            offset = goal;
            flySpeed = 0.0;
            return;
        }
        // Accelerates up to speed, but no faster than it can brake to a stop in the distance left
        flySpeed = Math.min(Math.min(flySpeed + FLY_ACCEL, FLY_SPEED), Math.sqrt(2.0 * FLY_ACCEL * distance) + 0.02);
        offset = distance <= flySpeed ? goal : offset.add(delta.scale(flySpeed / distance));
    }

    /** Where the middle of the head goes to take an item in its mouth: resting on the ground right on top of it. */
    private static Vec3 grabPoint(ItemEntity item) {
        return item.position().add(0.0, 0.25, 0.0);
    }

    @Override
    public Vec3 headCenter() {
        return headHome().add(offset);
    }

    // ---- Fetching ----

    private void lookForItems(Level level) {
        Vec3 home = headHome();
        ItemEntity best = null;
        boolean bestIsLapis = false;
        double bestDistance = Double.MAX_VALUE;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(home, home).inflate(FETCH_RANGE),
                item -> wants(level, item))) {
            boolean isLapis = item.getItem().is(Items.LAPIS_LAZULI);
            double distance = item.distanceToSqr(home);
            // Lapis first, so a mod thrown in alongside its lapis gets paid for
            if (best == null || (isLapis && !bestIsLapis) || (isLapis == bestIsLapis && distance < bestDistance)) {
                best = item;
                bestIsLapis = isLapis;
                bestDistance = distance;
            }
        }
        if (best != null) {
            targetId = best.getId();
            setState(State.FETCH);
        }
    }

    private boolean wants(Level level, ItemEntity item) {
        if (!item.isAlive() || item.getItem().isEmpty()) return false;
        CompoundTag marks = item.getPersistentData();
        if (marks.getBoolean(DONE_TAG)) return false;
        ItemStack stack = item.getItem();
        if (stack.is(Items.LAPIS_LAZULI)) {
            // fall through to the sight check
        } else if (isRollableMod(stack)) {
            if (!heldMod.isEmpty()) return false;
            if (marks.contains(NEEDS_LAPIS_TAG) && lapis < marks.getInt(NEEDS_LAPIS_TAG)) return false;
        } else {
            return false;
        }
        return canReach(level, item);
    }

    private static boolean isRollableMod(ItemStack stack) {
        return stack.is(ModdedEnchants.TAINTED_MOD_ITEM.get()) && stack.has(ModdedEnchants.TAINTED_MOD.get());
    }

    /** Doesn't fly through walls for things it can't see. */
    private boolean canReach(Level level, ItemEntity item) {
        BlockHitResult hit = level.clip(new ClipContext(headHome(), grabPoint(item), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(getBlockPos());
    }

    private void tickFetch(Level level) {
        if (!(level.getEntity(targetId) instanceof ItemEntity item) || !item.isAlive()
                || item.getItem().isEmpty() || stateTicks > FETCH_TIMEOUT_TICKS
                || item.position().distanceTo(headHome()) > FETCH_RANGE + 1.5
                || (!item.getItem().is(Items.LAPIS_LAZULI) && !heldMod.isEmpty())) {
            setState(State.RETURN);
            return;
        }
        if (headCenter().distanceTo(grabPoint(item)) <= GRAB_DISTANCE) grab(level, item);
    }

    private void grab(Level level, ItemEntity item) {
        ItemStack stack = item.getItem();
        if (stack.is(Items.LAPIS_LAZULI)) {
            lapis += stack.getCount();
            carried = stack.copyWithCount(1);
            item.discard();
        } else {
            heldMod = stack.split(1);
            if (stack.isEmpty()) item.discard();
            else item.setItem(stack);
            carried = heldMod.copy();
            roller = item.getOwner() instanceof Player player ? player.getUUID() : null;
        }
        Vec3 at = headCenter();
        level.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3F,
                ((level.random.nextFloat() - level.random.nextFloat()) * 0.7F + 1.0F) * 2.0F);
        setState(State.RETURN);
    }

    private void arriveHome(Level level) {
        offset = Vec3.ZERO;
        carried = ItemStack.EMPTY;
        if (heldMod.isEmpty()) {
            setState(State.IDLE);
            return;
        }

        TaintedMod current = heldMod.get(ModdedEnchants.TAINTED_MOD.get());
        int cost = rerollCost(heldMod);
        Optional<TaintedMod> replacement = current == null ? Optional.empty()
                : TaintedModSettingsManager.generate(level.registryAccess(), current.targetTag());
        if (replacement.isEmpty()) {
            // Nothing it could roll this into: refuses it for good
            shakeNeeds = -1;
            setState(State.SHAKE);
        } else if (lapis < cost) {
            shakeNeeds = cost;
            setState(State.SHAKE);
        } else {
            // The result is decided now; the spin is just for show
            lapis -= cost;
            heldMod.set(ModdedEnchants.TAINTED_MOD.get(), replacement.get());
            heldMod.set(ModdedEnchants.TAINTED_MOD_REROLLS.get(),
                    Math.min(4, heldMod.getOrDefault(ModdedEnchants.TAINTED_MOD_REROLLS.get(), 0) + 1));
            setState(State.ROLL);
        }
    }

    /** Same as the reroll table: doubles with each reroll of the mod, from 1 up to 16 lapis. */
    private static int rerollCost(ItemStack mod) {
        return 1 << Math.min(mod.getOrDefault(ModdedEnchants.TAINTED_MOD_REROLLS.get(), 0), 4);
    }

    // ---- Rolling ----

    private void tickRoll(Level level) {
        int[] schedule = RerollTableMenu.SPIN_SCHEDULE;
        // A rattle of bone as each revolution comes round, on the same curve as the reroll table
        for (int k = 1; k < schedule.length; k++) {
            if (stateTicks == schedule[k]) {
                Vec3 at = headCenter();
                level.playSound(null, at.x, at.y, at.z, SoundEvents.BONE_BLOCK_HIT, SoundSource.BLOCKS,
                        0.6F, 1.0F);
                break;
            }
        }
        if (stateTicks >= schedule[schedule.length - 1] + RerollTableMenu.SETTLE_TICKS) {
            spitHeldMod(level, true);
        }
    }

    /** How far through its current revolution the head is, in radians, {@code ticks} into a roll. */
    private static float spinAngle(float ticks) {
        int[] schedule = RerollTableMenu.SPIN_SCHEDULE;
        int[] intervals = RerollTableMenu.SPIN_INTERVALS;
        if (ticks <= 0.0F || ticks >= schedule[schedule.length - 1]) return 0.0F;
        for (int k = 0; k < intervals.length; k++) {
            if (ticks < schedule[k + 1]) return Mth.TWO_PI * (ticks - schedule[k]) / intervals[k];
        }
        return 0.0F;
    }

    /** Spits the held mod at the nearest player; rolled ones with a hiss of smoke. */
    private void spitHeldMod(Level level, boolean rolled) {
        Vec3 from = headCenter();
        Player target = level.getNearestPlayer(from.x, from.y, from.z, SPIT_RANGE, false);
        Vec3 dir = target == null ? Vec3.ZERO : new Vec3(target.getX() - from.x, 0.0, target.getZ() - from.z);
        if (dir.lengthSqr() < 1.0E-4) {
            float angle = level.random.nextFloat() * Mth.TWO_PI;
            dir = new Vec3(Mth.sin(angle), 0.0, Mth.cos(angle));
        }
        dir = dir.normalize();
        Vec3 mouth = from.add(dir.scale(0.3)).add(0.0, -0.1, 0.0);

        ItemEntity spat = new ItemEntity(level, mouth.x, mouth.y, mouth.z, heldMod,
                dir.x * 0.2, 0.2, dir.z * 0.2);
        spat.setPickUpDelay(10);
        if (rolled || shakeNeeds < 0) spat.getPersistentData().putBoolean(DONE_TAG, true);
        else spat.getPersistentData().putInt(NEEDS_LAPIS_TAG, shakeNeeds);
        level.addFreshEntity(spat);

        if (rolled) {
            level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5F,
                    2.6F + (level.random.nextFloat() - level.random.nextFloat()) * 0.8F);
            if (level instanceof ServerLevel server) {
                server.sendParticles(ParticleTypes.SMOKE, mouth.x, mouth.y, mouth.z, 8, 0.05, 0.05, 0.05, 0.02);
            }
            Player player = roller == null ? null : level.getPlayerByUUID(roller);
            if (player != null) ModAdvancements.award(player, ModAdvancements.REROLL_TAINTED);
        }

        heldMod = ItemStack.EMPTY;
        roller = null;
        setState(State.IDLE);
    }

    // ---- Player interaction ----

    /** Whether {@code stack} is something that can be handed to the skull directly. */
    public static boolean accepts(ItemStack stack) {
        return stack.is(Items.LAPIS_LAZULI) || isRollableMod(stack);
    }

    /**
     * Takes lapis or a tainted mod straight from {@code player}'s hand. A mod is rolled (or refused) as soon as the
     * skull is home. Returns false if it can't take it, e.g. while already holding a mod.
     */
    public boolean insert(Player player, ItemStack stack) {
        if (stack.is(Items.LAPIS_LAZULI)) {
            lapis += stack.getCount();
            stack.consume(stack.getCount(), player);
        } else if (isRollableMod(stack) && heldMod.isEmpty()) {
            heldMod = stack.copyWithCount(1);
            stack.consume(1, player);
            roller = player.getUUID();
        } else {
            return false;
        }
        level.playSound(null, getBlockPos(), SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3F,
                ((level.random.nextFloat() - level.random.nextFloat()) * 0.7F + 1.0F) * 2.0F);
        // When idle, "returns" from where it already is, which starts the roll next tick; otherwise the mod is
        // rolled once it gets back from whatever it's fetching
        if (state == State.IDLE && !heldMod.isEmpty()) setState(State.RETURN);
        else sync();
        return true;
    }

    public boolean hasLapis() {
        return lapis > 0;
    }

    /** Hands all the stored lapis back to {@code player}. */
    public void returnLapis(Player player) {
        while (lapis > 0) {
            int count = Math.min(lapis, Items.LAPIS_LAZULI.getDefaultMaxStackSize());
            player.getInventory().placeItemBackInInventory(new ItemStack(Items.LAPIS_LAZULI, count));
            lapis -= count;
        }
        level.playSound(null, getBlockPos(), SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3F,
                ((level.random.nextFloat() - level.random.nextFloat()) * 0.7F + 1.0F) * 2.0F);
        sync();
    }

    /** Drops the lapis and any mod it's holding (already rolled, if mid-roll) when the block is broken. */
    public void dropContents(Level level, BlockPos pos) {
        while (lapis > 0) {
            int count = Math.min(lapis, Items.LAPIS_LAZULI.getDefaultMaxStackSize());
            Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), new ItemStack(Items.LAPIS_LAZULI, count));
            lapis -= count;
        }
        if (!heldMod.isEmpty()) {
            Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), heldMod);
            heldMod = ItemStack.EMPTY;
        }
    }

    // ---- State and syncing ----

    private void setState(State state) {
        this.state = state;
        stateTicks = 0;
        // Keeps the mod in its mouth while rolling or refusing it, until it's spat out
        if (state == State.ROLL || state == State.SHAKE) carried = heldMod.copy();
        else if (state == State.IDLE) carried = ItemStack.EMPTY;
        if (state != State.FETCH) targetId = -1;
        sync();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Lapis", lapis);
        if (!heldMod.isEmpty()) tag.put("Mod", heldMod.save(registries));
        if (roller != null) tag.putUUID("Roller", roller);
        // The item it was after won't have the same id after a reload, so it heads home instead
        tag.putInt("State", (state == State.FETCH ? State.RETURN : state).ordinal());
        tag.putInt("StateTicks", stateTicks);
        tag.putInt("ShakeNeeds", shakeNeeds);
        if (!carried.isEmpty()) tag.put("Carried", carried.save(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        lapis = tag.getInt("Lapis");
        heldMod = tag.contains("Mod") ? ItemStack.parseOptional(registries, tag.getCompound("Mod")) : ItemStack.EMPTY;
        roller = tag.hasUUID("Roller") ? tag.getUUID("Roller") : null;
        State[] states = State.values();
        state = states[Mth.clamp(tag.getInt("State"), 0, states.length - 1)];
        stateTicks = tag.getInt("StateTicks");
        shakeNeeds = tag.getInt("ShakeNeeds");
        // Only sent to clients
        targetId = tag.contains("Target") ? tag.getInt("Target") : -1;
        carried = tag.contains("Carried") ? ItemStack.parseOptional(registries, tag.getCompound("Carried")) : ItemStack.EMPTY;
    }

    // The client gets just what it needs to animate
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Lapis", lapis);
        tag.putInt("State", state.ordinal());
        tag.putInt("StateTicks", stateTicks);
        tag.putInt("Target", targetId);
        if (!carried.isEmpty()) tag.put("Carried", carried.save(registries));
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // ---- Animation ----

    @Override
    protected float directedLook(Level level, Vec3 eye) {
        if (state == State.FETCH && level.getEntity(targetId) instanceof ItemEntity item) {
            lookAt(eye, item.position(), Mth.HALF_PI);
            return FETCH_STIFFNESS;
        }
        if (state == State.ROLL || state == State.SHAKE) {
            // Faces whoever it will spit the mod at, as the server picks them
            Player player = level.getNearestPlayer(eye.x, eye.y, eye.z, SPIT_RANGE, false);
            if (player != null) {
                lookAt(eye, player.getEyePosition(), Mth.HALF_PI);
                return SPIT_LOOK_STIFFNESS;
            }
        }
        return 0.0F;
    }

    @Override
    public Vec3 renderOffset(float partialTick) {
        return oOffset.lerp(offset, partialTick);
    }

    @Override
    public float renderExtraPitch(float partialTick) {
        // Spins forward: the face tips down and over
        return state == State.ROLL ? -spinAngle(stateTicks + partialTick) : 0.0F;
    }

    @Override
    public float renderExtraYaw(float partialTick) {
        if (state != State.SHAKE) return 0.0F;
        float t = Math.min(stateTicks + partialTick, SHAKE_TICKS);
        // A "no": shakes back and forth, easing in and out
        return Mth.sin(t * 0.9F) * 0.6F * Mth.sin(Mth.PI * t / SHAKE_TICKS);
    }

    @Override
    public ItemStack carriedItem() {
        return state == State.IDLE || state == State.FETCH ? ItemStack.EMPTY : carried;
    }

    @Override
    public AABB renderBounds() {
        return new AABB(getBlockPos()).inflate(FETCH_RANGE + 1.0);
    }
}
