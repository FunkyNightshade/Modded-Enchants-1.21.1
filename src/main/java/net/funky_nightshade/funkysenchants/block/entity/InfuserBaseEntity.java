package net.funky_nightshade.funkysenchants.block.entity;

import net.funky_nightshade.funkysenchants.EnchantMod;
import net.funky_nightshade.funkysenchants.ModSettings;
import net.funky_nightshade.funkysenchants.ModSettingsManager;
import net.funky_nightshade.funkysenchants.ModRarity;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.FunkysConfig;
import net.funky_nightshade.funkysenchants.SpecialModType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Holds a mod placed into the infuser, floating above it the way the book floats above an enchanting table.
 * Right-clicking starts an infusion: the player's experience flies into the mod as orbs while their XP bar drains,
 * then the rune ring spirals up and back down into the mod, which pops out one level higher.
 */
public abstract class InfuserBaseEntity extends BlockEntity {
    private static final String MOD_TAG = "Mod";
    private static final String INFUSING_TAG = "Infusing";
    private static final String START_TAG = "InfuseStart";
    private static final String PLAYER_TAG = "InfusePlayer";
    private static final String TOTAL_XP_TAG = "InfuseTotalXp";
    private static final String DRAINED_XP_TAG = "InfuseDrainedXp";

    // ---- infusion timeline, in ticks from the start; shared with the renderer ----
    /**
     * The beacon's power-up, played from the right-click, slowed and deepened to this pitch; the infusion's charge
     * lasts as long as its audible part (2.27 seconds at normal pitch, before the silence at the end of the file), so
     * it runs straight into the runes breaking out.
     */
    protected static final float CHARGE_BEACON_PITCH = 0.75F;
    /** The runes break out of their ring once the beacon's hum has risen... */
    public static final int RUNES_START = Math.round(2.27F * 20.0F / CHARGE_BEACON_PITCH);
    /** ...just as the last orb lands: each takes this long to fly from the player into the mod... */
    public static final int ORB_FLIGHT_TICKS = 16;
    /** ...a new one leaving the player this often... */
    public static final int ORB_INTERVAL = 2;
    /** ...for this long, draining their XP bar in step with the orbs leaving. */
    public static final int DRAIN_TICKS = RUNES_START - ORB_FLIGHT_TICKS;
    /** Runes in the ring around the mod. */
    public static final int RUNE_COUNT = 14;
    /** How long the runes take to burst out of their ring... */
    public static final int RUNE_BURST_TICKS = 8;
    /** ...how long they hang there, drifting outward... */
    public static final int RUNE_HANG_TICKS = 6;
    /** ...and how long they take to rush back in, all striking the mod at once. */
    public static final int RUNE_RUSH_TICKS = 10;
    /** The whole infusion: the mod drops out, with the enchanting sound, the moment the runes strike it. */
    public static final int INFUSE_TICKS = RUNES_START + RUNE_BURST_TICKS + RUNE_HANG_TICKS + RUNE_RUSH_TICKS;

    /** By the time the runes burst out, they're orbiting this many times their usual speed. */
    private static final float CHARGE_SPIN = 6.0F;
    /** How many times the amethyst rings over it while charging... */
    protected static final int CHARGE_RINGS = 16;
    /** ...speeding up as it goes: the lower this (below 1), the slower it starts and the faster it ends. */
    private static final double CHARGE_BUILD_UP = 0.5;

    /**
     * The player stops paying if they wander further than this: what's been taken so far drops as orbs at the
     * infuser. Once it's all been taken the infusion finishes wherever they are.
     */
    private static final double MAX_PLAYER_DISTANCE = 8.0;

    private ItemStack mod = ItemStack.EMPTY;

    // Infusion state; synced to the client so it can draw the orbs, the spin and the runes
    private boolean infusing;
    private long infuseStart;
    @Nullable
    private UUID infusingPlayer;
    // Experience points to take from the player, and how many have been taken so far
    private long totalXp;
    private long drainedXp;

    // Client-side animation state, the same as the enchanting table's book
    public int time;
    public float rot;
    public float oRot;
    private float tRot;

    // How far the rune ring has turned, in ticks at normal speed; runs faster for a moment after a lock-on
    public float runeTime;
    public float oRuneTime;
    // The same for the ring rolling around the mod, which only gets half the extra speed
    public float ringTime;
    public float oRingTime;
    // How far into a lock-on burst the runes are, from 0 (normal speed) to 1 (full BURST_SPEED)
    public float burst;
    public float oBurst;
    private float burstStart;
    private boolean lockedOn;
    private int cooldownTicks;
    private int burstTicks = BURST_UP_TICKS + BURST_DOWN_TICKS;

    // A lock-on speeds the runes up to BURST_SPEED times normal over BURST_UP_TICKS, then lets them wind back down
    // over the longer BURST_DOWN_TICKS
    private static final int BURST_UP_TICKS = 15;
    private static final int BURST_DOWN_TICKS = 80;
    public static final float BURST_SPEED = 4.0F;
    // A new burst can't start until this long after the last one started
    private static final int BURST_COOLDOWN_TICKS = 60;

    /** For the infuser, with its block entity type. */
    protected InfuserBaseEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos,
                               BlockState blockState) {
        super(type, pos, blockState);
    }

    /** The mod in the infuser, or empty. */
    public ItemStack getMod() {
        return mod;
    }

    public boolean isInfusing() {
        return infusing;
    }

    /** The game time the current infusion started at. */
    public long getInfuseStart() {
        return infuseStart;
    }

    /** The player paying for the current infusion, if they're in this level. */
    @Nullable
    public Player getInfusingPlayer() {
        return level != null && infusingPlayer != null ? level.getPlayerByUUID(infusingPlayer) : null;
    }

    /** Any mod can sit in the infuser; tainted and cursed ones are only for show and can't be infused. */
    public static boolean accepts(ItemStack stack) {
        stack = net.funky_nightshade.funkysenchants.ModBooks.asMod(stack);
        if (stack.is(FunkysEnchants.TAINTED_MOD_ITEM.get())) return true;
        if (!stack.is(FunkysEnchants.ENCHANT_MOD_ITEM.get())) return false;
        // Mods switched off in the config can't be infused
        var mod = stack.get(FunkysEnchants.ENCHANT_MOD.get());
        return mod == null || net.funky_nightshade.funkysenchants.FunkysConfig.isModEnabled(mod.enchantment());
    }

    /** Tainted and cursed mods can be displayed but never levelled up. */
    protected static boolean isCosmeticOnly(ItemStack stack, Level level) {
        return stack.is(FunkysEnchants.TAINTED_MOD_ITEM.get())
                || ModRarity.of(stack, level.registryAccess()) == ModRarity.CURSE;
    }

    /**
     * Whether the mod in it can be infused, for an info overlay (Jade): "Upgrade" with the levels the next level
     * costs, "Maxed" at its max level, or "NotUpgradable" for a mod it can't infuse. Nothing with no mod in it.
     */
    public void writeStatus(CompoundTag tag) {
        if (mod.isEmpty() || level == null) return;
        EnchantMod enchantMod = mod.get(FunkysEnchants.ENCHANT_MOD.get());
        if (enchantMod == null || isCosmeticOnly(mod, level)) {
            tag.putString("Upgrade", "not_upgradable");
        } else if (enchantMod.level() >= maxModLevel(mod, level)) {
            tag.putString("Upgrade", "maxed");
        } else {
            tag.putString("Upgrade", "cost");
            tag.putLong("Cost", upgradeCost(enchantMod));
            tag.putBoolean("CostInPoints", costInPoints());
            tag.putInt("NextLevel", enchantMod.level() + 1);
        }
    }

    // ---- interaction (server side) ----

    /** Empties the infuser, without dropping or giving back the mod (the caller has done that). */
    protected void clearMod() {
        mod = ItemStack.EMPTY;
    }

    /** Places one of {@code stack} into the empty infuser. */
    public void insert(ItemStack stack) {
        // A book standing for a mod goes in as that mod (and comes back out a book: see ModBooks)
        mod = net.funky_nightshade.funkysenchants.ModBooks.asMod(stack.copyWithCount(1));
        if (level != null) playInsertSound();
        sync();
    }

    /** The mod being taken back out. */
    protected void playRemoveSound() {
        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
    }

    /** The mod being placed in (or swapped for another). */
    protected void playInsertSound() {
        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
    }

    /**
     * Swaps the held mod with the one in the infuser, unless it's being infused. Returns what the player's hand should
     * hold afterwards.
     */
    public ItemStack swap(Player player, ItemStack held) {
        if (isLocked()) {
            return held;
        }
        ItemStack old = net.funky_nightshade.funkysenchants.ModBooks.asBook(mod, player.level().registryAccess());
        mod = net.funky_nightshade.funkysenchants.ModBooks.asMod(held.copyWithCount(1));
        playInsertSound();
        sync();
        // Takes one from the hand and puts the old mod there, or in the inventory if the hand still holds more
        return ItemUtils.createFilledResult(held, player, old);
    }

    /** Gives the mod back to the player, unless it's being infused. */
    public void remove(Player player) {
        if (mod.isEmpty()) return;
        if (isLocked()) {
            return;
        }
        ItemStack stack = net.funky_nightshade.funkysenchants.ModBooks.asBook(mod, player.level().registryAccess());
        mod = ItemStack.EMPTY;
        if (!player.getInventory().add(stack)) player.drop(stack, false);
        playRemoveSound();
        sync();
    }

    /** Starts infusing the mod if it can go up a level and the player has the levels to pay for it. */
    public void tryStart(Player player) {
        if (mod.isEmpty() || isLocked() || level == null) return;

        EnchantMod enchantMod = mod.get(FunkysEnchants.ENCHANT_MOD.get());
        // A mod it can't infuse (tainted or cursed) is turned away just as a maxed one is, and so is a player who can't
        // pay: no message, the allay just shakes its head and hands it back
        if (enchantMod == null || isCosmeticOnly(mod, level) || enchantMod.level() >= maxModLevel(mod, level)) {
            onRefused(player);
            return;
        }
        long cost = upgradeCost(enchantMod);
        boolean free = player.hasInfiniteMaterials();
        long has = pointsFor(player.experienceLevel, player.experienceProgress);
        boolean inPoints = costInPoints();
        if (!free && (inPoints ? has < cost : player.experienceLevel < cost)) {
            onRefused(player);
            return;
        }

        // Creative players still get the show, but don't pay for it. Either way it's drawn as points
        long points = free ? 0 : inPoints ? cost
                : has - pointsFor(player.experienceLevel - (int) cost, player.experienceProgress);
        beginInfusion(player, points);
    }

    /** Starts the infusion proper, its {@code points} of experience drawn from the player as it goes. */
    protected void beginInfusion(Player player, long points) {
        if (level == null) return;
        infusing = true;
        infuseStart = level.getGameTime();
        infusingPlayer = player.getUUID();
        totalXp = points;
        drainedXp = 0;
        playStartSounds();
        sync();
    }

    /**
     * Starts the infusion proper with its experience already paid ({@code paid} points, given back if it's broken
     * part way), so nothing more is drawn from the player; {@code headStart} ticks into its timeline.
     */
    protected void beginPaidInfusion(Player player, long paid, long headStart) {
        if (level == null) return;
        infusing = true;
        // Starting part way through the timeline, if it's to skip ahead
        infuseStart = level.getGameTime() - headStart;
        infusingPlayer = player.getUUID();
        totalXp = paid;
        drainedXp = paid;
        sync();
    }

    /** Whether a player can use it at all (place, swap, take out or infuse a mod), telling them why not. */
    public boolean canUse(Player player) {
        return true;
    }

    /** Takes out whatever else it holds, to hand the player as a mod is given to it (nothing, here). */
    public ItemStack takeOther() {
        return ItemStack.EMPTY;
    }

    /** Whether it holds anything a player could take out (a mod, here). */
    public boolean hasContents() {
        return !mod.isEmpty();
    }

    /** Whether an infusion is under way (it can be called off). */
    public boolean isBusy() {
        return isLocked();
    }

    /** Calls off the infusion: whatever experience was paid comes back, and the mod stays put. */
    public void cancel(Player player) {
        if (!infusing) return;
        refundXp();
        clearInfusion();
        stopInfusionSounds();
        sync();
    }

    /** How far away players have the infusion's sounds stopped for them when it ends early. */
    private static final double SOUND_STOP_RANGE = 48.0;

    /**
     * The sounds an infusion plays that are still going when it ends early (cancelled, interrupted or broken), to be
     * cut off with it.
     */
    protected java.util.List<net.minecraft.sounds.SoundEvent> infusionSounds() {
        return java.util.List.of(SoundEvents.BEACON_ACTIVATE, SoundEvents.AMETHYST_BLOCK_RESONATE,
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundEvents.EXPERIENCE_ORB_PICKUP);
    }

    /** Stops the infusion's sounds for everyone near, as it ends early. */
    protected void stopInfusionSounds() {
        if (!(level instanceof ServerLevel serverLevel)) return;
        Vec3 at = Vec3.atCenterOf(worldPosition);
        for (net.minecraft.server.level.ServerPlayer near : serverLevel.players()) {
            if (near.distanceToSqr(at) > SOUND_STOP_RANGE * SOUND_STOP_RANGE) continue;
            for (net.minecraft.sounds.SoundEvent sound : infusionSounds()) {
                near.connection.send(new net.minecraft.network.protocol.game.ClientboundStopSoundPacket(
                        sound.getLocation(), SoundSource.BLOCKS));
            }
        }
    }

    /** Whether the mod can't be swapped or taken out just now. */
    protected boolean isLocked() {
        return infusing;
    }

    // ---- the runes' timeline, which a variant (the allay infuser) can stretch ----

    /** How long the runes take to burst out. */
    public int runeBurstTicks() {
        return RUNE_BURST_TICKS;
    }

    /** How long they hang there before rushing back in. */
    public int runeHangTicks() {
        return RUNE_HANG_TICKS;
    }

    /** How long they take to rush back in and strike the mod. */
    public int runeRushTicks() {
        return RUNE_RUSH_TICKS;
    }

    /** The whole infusion, to the runes striking the mod. */
    public int infuseTicks() {
        return RUNES_START + runeBurstTicks() + runeHangTicks() + runeRushTicks();
    }

    /** Asked to infuse a mod that's already maxed, or by a player without the levels for it. */
    protected void onRefused(Player player) {}

    /** An infusion starting. */
    protected void playStartSounds() {
        if (level == null) return;
        level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 2.0F, 1.0F);
        // The beacon powering up, its hum rising until the runes break out
        level.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.0F, CHARGE_BEACON_PITCH);
    }

    /** Called when the infuser is broken: drops the mod and whatever experience had been paid in. */
    public void dropContents() {
        if (level == null || level.isClientSide) return;
        if (!mod.isEmpty()) {
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0,
                    worldPosition.getZ() + 0.5, mod);
            mod = ItemStack.EMPTY;
        }
        if (infusing) stopInfusionSounds();
        refundXp();
        infusing = false;
    }

    // ---- ticking ----

    // ---- comparator output ----

    /** A comparator reading it gets a full signal while it's infusing, and none otherwise. */
    public static final int ACTIVE_SIGNAL = 15;
    // The signal comparators were last told about (not saved: it's worked out again on the first tick)
    private int lastSignal = -1;

    /** What a comparator reads from it: {@link #ACTIVE_SIGNAL} while infusing, otherwise 0. */
    public int comparatorSignal() {
        return infusing ? ACTIVE_SIGNAL : 0;
    }

    /** Lets comparators next to it know when the signal changes (server side, every tick). */
    protected void updateComparators(Level level, BlockPos pos, BlockState state) {
        int signal = comparatorSignal();
        if (signal == lastSignal) return;
        lastSignal = signal;
        level.updateNeighbourForOutputSignal(pos, state.getBlock());
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, InfuserBaseEntity infuser) {
        infuser.updateComparators(level, pos, state);
        if (!infuser.infusing || infuser.mod.isEmpty()) return;
        long t = level.getGameTime() - infuser.infuseStart;

        // Takes the player's experience in step with the orbs leaving them
        if (infuser.drainedXp < infuser.totalXp) {
            Player player = infuser.getInfusingPlayer();
            if (player == null || !player.isAlive()
                    || player.distanceToSqr(Vec3.atCenterOf(pos)) > MAX_PLAYER_DISTANCE * MAX_PLAYER_DISTANCE) {
                infuser.interrupt(player);
                return;
            }
            long target = t >= DRAIN_TICKS ? infuser.totalXp : infuser.totalXp * Math.max(t, 0) / DRAIN_TICKS;
            long amount = target - infuser.drainedXp;
            if (amount > 0) {
                // They spent their levels on something else partway through
                if (pointsFor(player.experienceLevel, player.experienceProgress) < amount) {
                    infuser.interrupt(player);
                    return;
                }
                player.giveExperiencePoints((int) -amount);
                infuser.drainedXp += amount;
                infuser.setChanged();
            }
        }

        infuser.playChargeSounds(level, pos, t);
        // ...and let go as the runes fly out
        if (t == RUNES_START) {
            level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1.0F, 1.2F);
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 2.0F, 1.5F);
        }
        if (t >= infuser.infuseTicks()) infuser.finish();
    }

    /**
     * The sounds while it charges, {@code t} ticks in: the orbs being soaked up by the mod, and the beacon's hum
     * rising underneath (started with the infusion), with amethyst ringing over it, faster, louder and higher as it
     * goes, until the runes break out.
     */
    protected void playChargeSounds(Level level, BlockPos pos, long t) {
        if (t >= ORB_FLIGHT_TICKS && t <= RUNES_START && t % 4 == 0) {
            level.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.3F,
                    0.6F + level.random.nextFloat() * 0.8F);
        }
        for (int ring = 0; ring < CHARGE_RINGS; ring++) {
            if (ringTick(ring) == t) {
                float progress = ring / (CHARGE_RINGS - 1.0F);
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS,
                        0.4F + 0.6F * progress, Mth.lerp(progress, 0.5F, 2.0F));
            }
        }
    }

    /**
     * The tick the amethyst rings for the {@code ring}th time while charging: the gaps shrink as it climbs, so it
     * rings faster and faster until the last lands on {@link #RUNES_START}.
     */
    protected static long ringTick(int ring) {
        return Math.round(RUNES_START * Math.pow((ring + 1.0) / CHARGE_RINGS, CHARGE_BUILD_UP));
    }

    /** Levels the mod up and pops it out of the infuser. */
    private void finish() {
        if (level == null) return;
        EnchantMod enchantMod = mod.get(FunkysEnchants.ENCHANT_MOD.get());
        if (enchantMod != null) {
            mod.set(FunkysEnchants.ENCHANT_MOD.get(), enchantMod.withLevel(enchantMod.level() + 1));
        }
        playFinishSound();
        release(getInfusingPlayer());
        clearInfusion();
        sync();
    }

    /** The infusion finishing: the enchanting table's sound, as the runes strike the mod. */
    protected void playFinishSound() {
        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
    }

    /** The infused mod, done: pops up out of the infuser. */
    protected void release(@Nullable Player player) {
        if (level == null) return;
        Vec3 at = popPosition();
        ItemEntity drop = new ItemEntity(level, at.x, at.y, at.z, mod);
        drop.setDeltaMovement(0.0, 0.2, 0.0);
        onPopped(drop);
        level.addFreshEntity(drop);
        mod = ItemStack.EMPTY;
    }

    /** Where the finished mod pops out from. */
    protected Vec3 popPosition() {
        return new Vec3(worldPosition.getX() + 0.5, worldPosition.getY() + 1.1, worldPosition.getZ() + 0.5);
    }

    /** The finished mod, just before it's put in the world. */
    protected void onPopped(ItemEntity drop) {}

    /** Stops the infusion part way, giving back what's been paid; the mod stays in the infuser. */
    private void interrupt(@Nullable Player player) {
        refundXp();
        clearInfusion();
        stopInfusionSounds();
        sync();
    }

    private void refundXp() {
        if (drainedXp > 0 && level instanceof ServerLevel serverLevel) {
            ExperienceOrb.award(serverLevel, Vec3.atCenterOf(worldPosition).add(0.0, 0.5, 0.0),
                    (int) Math.min(drainedXp, Integer.MAX_VALUE));
        }
        drainedXp = 0;
    }

    private void clearInfusion() {
        infusing = false;
        infusingPlayer = null;
        totalXp = 0;
        drainedXp = 0;
    }

    protected void sync() {
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** Turns the mod toward the nearest player, or lets it drift round slowly when there is none. */
    public static void animationTick(Level level, BlockPos pos, BlockState state, InfuserBaseEntity bench) {
        bench.oRot = bench.rot;
        Player player = level.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 3.0, false);
        if (player != null) {
            bench.tRot = (float) Mth.atan2(player.getZ() - (pos.getZ() + 0.5), player.getX() - (pos.getX() + 0.5));
        } else {
            bench.tRot += 0.02F;
        }
        bench.rot = Mth.wrapDegrees(bench.rot * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
        bench.tRot = Mth.wrapDegrees(bench.tRot * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
        bench.rot += Mth.wrapDegrees((bench.tRot - bench.rot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * 0.4F;
        bench.time++;

        // A player coming into range starts a fresh burst
        if (bench.cooldownTicks > 0) bench.cooldownTicks--;
        // ...unless one started too recently
        if (player != null && !bench.lockedOn && bench.cooldownTicks == 0) {
            bench.cooldownTicks = BURST_COOLDOWN_TICKS;
            bench.burstTicks = 0;
            // Picks up from wherever a previous burst had wound down to, rather than dropping back to normal first
            bench.burstStart = bench.burst;
        }
        bench.lockedOn = player != null;

        bench.oBurst = bench.burst;
        if (bench.burstTicks < BURST_UP_TICKS) {
            bench.burst = Mth.lerp(ease((bench.burstTicks + 1) / (float) BURST_UP_TICKS), bench.burstStart, 1.0F);
            bench.burstTicks++;
        } else if (bench.burstTicks < BURST_UP_TICKS + BURST_DOWN_TICKS) {
            bench.burst = 1.0F - ease((bench.burstTicks + 1 - BURST_UP_TICKS) / (float) BURST_DOWN_TICKS);
            bench.burstTicks++;
        } else {
            bench.burst = 0.0F;
        }
        float speed = 1.0F + (BURST_SPEED - 1.0F) * bench.burst;

        bench.oRuneTime = bench.runeTime;
        // While an infusion builds up, the runes whirl faster and faster until they burst out
        float charge = 1.0F;
        if (bench.infusing) {
            float buildUp = Mth.clamp((level.getGameTime() - bench.infuseStart) / (float) RUNES_START, 0.0F, 1.0F);
            charge += (CHARGE_SPIN - 1.0F) * buildUp * buildUp;
        }
        bench.runeTime += speed * charge;
        bench.oRingTime = bench.ringTime;
        bench.ringTime += 1.0F + (speed - 1.0F) * 0.5F;
    }

    /** Starts and ends gently, so the speed never changes with a jolt. */
    public static float ease(float t) {
        return (1.0F - Mth.cos(Mth.PI * Mth.clamp(t, 0.0F, 1.0F))) * 0.5F;
    }

    // ---- upgrade rules (the same as the old menu's) ----

    private static int maxModLevel(ItemStack stack, Level level) {
        SpecialModType special = stack.get(FunkysEnchants.SPECIAL_MOD.get());
        if (special != null) return special.maxLevel();
        EnchantMod mod = stack.get(FunkysEnchants.ENCHANT_MOD.get());
        if (mod == null) return 0;

        ModSettings settings = ModSettingsManager.get(mod.enchantment());
        if (settings.maxLevel() > 0) return settings.maxLevel();

        return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .get(mod.enchantment())
                .map(holder -> holder.value().getMaxLevel())
                .orElse(1);
    }

    /** Whether the infuser charges experience points rather than levels (config). */
    public static boolean costInPoints() {
        return FunkysConfig.INFUSER_COST_IN_POINTS.get();
    }

    /** What raising the mod in it a level costs, in levels or in points (see {@link #costInPoints}). */
    private long upgradeCost(EnchantMod mod) {
        return upgradeCost(this.mod, level, costInPoints());
    }

    /** The levels raising this mod one level costs (the anvil charges these, when it's allowed to upgrade mods). */
    public static long upgradeCost(ItemStack stack, Level level) {
        return upgradeCost(stack, level, false);
    }

    /**
     * Counted back from the top: the upgrade to the mod's max level costs the configured amount, and each one before
     * it half the one after (32, 16, 8, 4...), never less than 1. In points, or in levels.
     */
    public static long upgradeCost(ItemStack stack, @javax.annotation.Nullable Level level, boolean inPoints) {
        long max = inPoints ? FunkysConfig.INFUSER_MAX_UPGRADE_POINTS.get() : FunkysConfig.INFUSER_MAX_UPGRADE_LEVELS.get();
        EnchantMod mod = stack.get(FunkysEnchants.ENCHANT_MOD.get());
        if (mod == null || level == null) return max;
        int stepsBelowLast = Math.max(0, maxModLevel(stack, level) - 1 - mod.level());
        if (stepsBelowLast >= 62) return 1;
        return Math.max(1, max >> stepsBelowLast);
    }

    /** Whether this mod can go up a level: not tainted or a curse, and below its max level. */
    public static boolean canUpgrade(ItemStack stack, Level level) {
        EnchantMod mod = stack.get(FunkysEnchants.ENCHANT_MOD.get());
        return mod != null && !isCosmeticOnly(stack, level) && mod.level() < maxModLevel(stack, level);
    }

    /** Total experience points a player at this level and bar progress has, the way vanilla counts them. */
    protected static long pointsFor(int level, float progress) {
        long l = Math.max(level, 0);
        long atLevel;
        if (l <= 16) atLevel = l * l + 6 * l;
        else if (l <= 31) atLevel = (5 * l * l - 81 * l + 720) / 2;
        else atLevel = (9 * l * l - 325 * l + 4440) / 2;
        long needed = l >= 30 ? 112 + (l - 30) * 9 : l >= 15 ? 37 + (l - 15) * 5 : 7 + l * 2;
        return atLevel + Math.round(progress * needed);
    }

    // ---- saving and syncing ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!mod.isEmpty()) {
            tag.put(MOD_TAG, mod.save(registries));
        }
        // Always written, even when false: NeoForge ignores an empty update packet, so an emptied infuser would
        // otherwise never tell the client its mod is gone
        tag.putBoolean(INFUSING_TAG, infusing);
        if (infusing) {
            tag.putLong(START_TAG, infuseStart);
            if (infusingPlayer != null) tag.putUUID(PLAYER_TAG, infusingPlayer);
            tag.putLong(TOTAL_XP_TAG, totalXp);
            tag.putLong(DRAINED_XP_TAG, drainedXp);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        mod = tag.contains(MOD_TAG) ? ItemStack.parseOptional(registries, tag.getCompound(MOD_TAG)) : ItemStack.EMPTY;
        infusing = tag.getBoolean(INFUSING_TAG);
        infuseStart = tag.getLong(START_TAG);
        infusingPlayer = tag.hasUUID(PLAYER_TAG) ? tag.getUUID(PLAYER_TAG) : null;
        totalXp = tag.getLong(TOTAL_XP_TAG);
        drainedXp = tag.getLong(DRAINED_XP_TAG);
    }

    // The client needs the mod and the infusion state to draw them
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
