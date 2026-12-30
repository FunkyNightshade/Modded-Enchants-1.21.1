package net.funky_nightshade.funkysenchants.block.entity;

import net.funky_nightshade.funkysenchants.EnchantMod;
import net.minecraft.resources.ResourceLocation;
import net.funky_nightshade.funkysenchants.ModAdvancements;
import net.funky_nightshade.funkysenchants.FunkysConfig;
import net.funky_nightshade.funkysenchants.ModRarity;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.RemnantSkin;
import net.funky_nightshade.funkysenchants.TaintedMod;
import net.funky_nightshade.funkysenchants.TaintedModSettingsManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Nameable;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.entity.projectile.ThrownExperienceBottle;
import net.minecraft.world.entity.projectile.ThrownPotion;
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
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The Tainted Transmuter: a remnant caught in a cage, which rerolls tainted mods without a menu. Its skull flies out to snatch lapis and tainted mods thrown
 * within {@link #FETCH_RANGE} blocks, then rerolls a mod by spinning forward, one revolution per click of the reroll
 * curve, before spitting the result back out. Without enough lapis it shakes its head and spits the mod back unrolled.
 * Right-clicking it hands back the stored lapis.
 * <p>
 * The server runs the state machine; the client is told each state change and animates it, flying its own copy of
 * the head toward the same item.
 */
public class TaintedTransmuterEntity extends RemnantHeadEntity implements Nameable {
    public static final double FETCH_RANGE = 3.0;
    /** The most lapis it holds: three stacks. */
    public static final int MAX_LAPIS = 3 * 64;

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
    private static final String DONE_TAG = FunkysEnchants.MODID + ":transmuted";
    private static final String NEEDS_LAPIS_TAG = FunkysEnchants.MODID + ":transmuter_needs_lapis";

    // (new states go on the end: the state is saved by its position)
    private enum State { IDLE, FETCH, RETURN, ROLL, SHAKE, RUSH, DRINK, REFUSE, CAKE, NIBBLE, OFFER, GRIND }

    // Grinding a mod handed to it (not a tainted one, which it rerolls): holds it in its mouth (OFFER) until it's
    // right-clicked again, then takes GRIND_SMALL_BITES small bites, each with a fox's bite, and one big one,
    // tipping its head up and chomping down: the mod is gone on the big chomp, and it shoots out XP by the mod's
    // rarity once it's done
    private static final int GRIND_SMALL_BITES = 3;
    private static final int GRIND_SMALL_BITE_TICKS = 6;
    private static final int GRIND_SMALL_CHOMP_TICK = 4;
    // How far a small bite tips and bobs, as a share of the big one
    private static final float GRIND_SMALL_BITE_SCALE = 0.35F;
    private static final int GRIND_BITES_END = GRIND_SMALL_BITES * GRIND_SMALL_BITE_TICKS;
    private static final int GRIND_MUNCH_TICKS = 10;
    // How far into the big bite it chomps down
    private static final int GRIND_CHOMP_TICK = 7;
    private static final int GRIND_VANISH_TICKS = GRIND_BITES_END + GRIND_CHOMP_TICK;
    private static final int GRIND_SETTLE_TICKS = 4;
    private static final int GRIND_TICKS = GRIND_BITES_END + GRIND_MUNCH_TICKS + GRIND_SETTLE_TICKS;
    private static final float GRIND_MUNCH_TIP = 25.0F * Mth.DEG_TO_RAD;
    private static final double GRIND_MUNCH_BOB = 0.08;

    // Potions: it drinks swiftness and slowness, which speed up and slow down its rerolls, and milk, which clears them.
    // Drinks for DRINK_TICKS with its head tipped back, gulping every DRINK_GULP_TICKS, then holds the empty bottle or
    // bucket a moment before spitting it back at the player.
    private static final int DRINK_TICKS = 32;
    private static final int DRINK_GULP_TICKS = 4;
    private static final int DRINK_BOTTLE_TICKS = 10;
    private static final int DRINK_TIP_TICKS = 6;
    private static final float DRINK_TIP_BACK = 35.0F * Mth.DEG_TO_RAD;
    private static final float DRINK_GULP_DEGREES = 3.0F;
    // Thrown potions: a splash reaches it from this many blocks away, as it would a mob, and a lingering cloud it
    // floats in reaches it again this often
    private static final double SPLASH_RANGE = 4.0;
    private static final int CLOUD_REAPPLY_TICKS = 20;
    private static final int CLOUD_CHECK_TICKS = 5;
    // Half the size of the head in its helmet (5 pixels), for whether it's in a lingering cloud
    public static final double HEAD_HALF_SIZE = 0.3125;
    // A reroll takes this share of its usual time with Speed I, and with Speed II or more...
    private static final float SPEED_1_ROLL_TIME = 0.75F;
    private static final float SPEED_2_ROLL_TIME = 0.5F;
    // ...and this much longer for each level of Slowness
    private static final float SLOWNESS_ROLL_TIME_PER_LEVEL = 0.1F;
    private static final ItemStack EMPTY_BOTTLE = new ItemStack(Items.GLASS_BOTTLE);
    private static final ItemStack EMPTY_BUCKET = new ItemStack(Items.BUCKET);

    // Sugar rush, timed from when it starts: holds the sugar in its mouth a moment and eats it, shakes as if trying to
    // contain itself, tumbles head over heels every which way where it floats, trailing white dust, drops onto its
    // cushion without spinning and rests there, still and tilted to one side, before lifting back to where it floats
    // Holds the sugar in its mouth this long before eating it
    private static final int RUSH_EAT_TICKS = 10;
    private static final ItemStack SUGAR = new ItemStack(Items.SUGAR);
    private static final ItemStack CAKE_SLICE = new ItemStack(Items.CAKE);
    // Nibbles at a cake a few times, a bite every NIBBLE_TICKS, before the slice comes away
    private static final int NIBBLES = 5;
    private static final int NIBBLE_TICKS = 7;
    private static final int NIBBLE_TOTAL_TICKS = NIBBLES * NIBBLE_TICKS;
    // How far its face dips into each nibble, and how far the head drops with it
    private static final float NIBBLE_DIP = 22.0F * Mth.DEG_TO_RAD;
    private static final double NIBBLE_DROP = -0.06;
    private static final int RUSH_SHAKE_TICKS = 40;
    private static final int RUSH_SPIN_START = RUSH_EAT_TICKS + RUSH_SHAKE_TICKS;
    private static final int RUSH_SPIN_TICKS = 60;
    // A quick, hard drop, as if whatever kept it floating gave out
    private static final int RUSH_FALL_TICKS = 4;
    private static final int RUSH_LANDED = RUSH_SPIN_START + RUSH_SPIN_TICKS + RUSH_FALL_TICKS;
    private static final int RUSH_REST_TICKS = 80;
    // Waking up: starts looking about again straight away, straightens out of its slump over the first part, lifts
    // off the cushion over the whole of it, and only starts bobbing and swaying again over the second half
    private static final int RUSH_LIFT_TICKS = 30;
    private static final float RUSH_STRAIGHTEN_SHARE = 0.65F;
    private static final float RUSH_REFLOAT_START = 0.5F;
    private static final int RUSH_TICKS = RUSH_LANDED + RUSH_REST_TICKS + RUSH_LIFT_TICKS;
    // Resting sunk into the cushion, a quarter of a block below where the head usually floats
    private static final double RUSH_REST_DROP = -0.25;
    // The tilt it slumps into the moment it lands, snapping over and settling, and comes back out of as it lifts
    private static final int RUSH_SLUMP_TICKS = 2;
    private static final float RUSH_MAX_PITCH_TILT = 12.0F * Mth.DEG_TO_RAD;
    private static final float RUSH_MIN_ROLL_TILT = 8.0F * Mth.DEG_TO_RAD;
    private static final float RUSH_MAX_ROLL_TILT = 18.0F * Mth.DEG_TO_RAD;
    private static final float RUSH_LOOK_STIFFNESS = 0.05F;
    // How long after a sugar rush ends before it will take sugar again (10 seconds)
    private static final int SUGAR_COOLDOWN_TICKS = 200;
    // The same twitch as when the block is being mined (see RemnantHeadRenderer)
    private static final float RUSH_SHAKE_PERIOD_TICKS = 2.0F;
    private static final float RUSH_SHAKE_DEGREES = 5.0F;
    // The tumble: spins round, head over heels and side over side all at once, each a different number of times so
    // it rolls every which way like a ball. Each winds up to full speed over the first RUSH_SPIN_UP_TICKS, and ends
    // on a whole number of turns, so the head stops facing exactly where it was, without a snap.
    private static final int RUSH_SPIN_UP_TICKS = 10;
    private static final int RUSH_YAW_TURNS = 12;
    private static final int RUSH_PITCH_TURNS = 7;
    private static final int RUSH_ROLL_TURNS = 4;
    // Dust comes off either side of the tumbling head, wrapping round it as it tumbles
    private static final double TRAIL_RADIUS = 0.35;
    private static final int TRAIL_STEPS_PER_TICK = 4;
    // Thunderstorms: while idle it cowers, sinking toward its cushion (not quite as far as it rests after a sugar
    // rush), bobbing less and trembling all over after each strike, easing into and out of it over FEAR_EASE_TICKS
    private static final double FEAR_DROP = -0.18;
    private static final float FEAR_STILLNESS = 0.7F;
    private static final int FEAR_EASE_TICKS = 30;
    // It trembles for 5 seconds after each lightning strike, dying away over the last second
    private static final int TREMBLE_TICKS = 100;
    private static final float TREMBLE_FADE_TICKS = 20.0F;
    private static final float FEAR_YAW_PERIOD = 2.0F;
    private static final float FEAR_YAW_DEGREES = 2.5F;
    private static final float FEAR_PITCH_PERIOD = 2.6F;
    private static final float FEAR_PITCH_DEGREES = 1.5F;
    private static final float FEAR_ROLL_PERIOD = 3.4F;
    private static final float FEAR_ROLL_DEGREES = 2.0F;
    private static final DustParticleOptions TRAIL = new DustParticleOptions(new Vector3f(1.0F, 1.0F, 1.0F), 0.8F);

    /**
     * Ticks between the revolutions of a reroll spin, in order: fast at first, easing from 1 to 2 ticks, then slowing
     * sharply before it lands. About 5.65 seconds in all.
     */
    private static final int[] SPIN_INTERVALS = {
            1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2,
            3, 3, 3, 4, 6, 7, 9, 12, 15, 18
    };
    /** Ticks the head rests on the last revolution before spitting the mod out. */
    private static final int SETTLE_TICKS = 10;
    /** Tick (from the start of the spin) at which each revolution comes round. */
    private static final int[] SPIN_SCHEDULE = buildSpinSchedule();

    private static int[] buildSpinSchedule() {
        int[] schedule = new int[SPIN_INTERVALS.length + 1];
        for (int k = 1; k < schedule.length; k++) {
            schedule[k] = schedule[k - 1] + SPIN_INTERVALS[k - 1];
        }
        return schedule;
    }

    private static final String TRIM_TAG = "Trim";
    private static final String CUSTOM_NAME_TAG = "CustomName";
    /** Given with a name tag, or carried over from a renamed item; shown over the head like a named mob's. */
    @Nullable
    private Component customName;
    private static final String SKULL_SKIN_TAG = "SkullSkin";
    // Saved before stray and bogged skulls: whether the skull is a wither skeleton's
    private static final String LEGACY_WITHER_SKULL_TAG = "WitherSkull";
    @Nullable
    private ArmorTrim trim;
    @Nullable
    private RemnantSkin skullSkin;
    private int lapis;
    private ItemStack heldMod = ItemStack.EMPTY;
    /** While rolling: the mod as it was handed over, and the lapis paid, both given back if the roll is called off. */
    private ItemStack beforeRoll = ItemStack.EMPTY;
    private int rollPaid;
    /** While grinding: the XP it'll shoot out, worked out when it starts. */
    private int grindXp;
    /** While grinding a crafted mod (Icarus, Phoenix, Resurrection): that mod, whose ingredients it spits back out. */
    @Nullable
    private ResourceLocation grindCrafted;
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
    // Picks the tilt it rests at, the same on the server and every client
    private int rushSeed;
    private float rushTiltPitch;
    private float rushTiltRoll;
    // Ate sugar while out fetching; starts its sugar rush once it's back on its cushion
    private boolean sugarRush;
    // Whether the sugar rush it's heading home for is from cake, already eaten where it stood (so the rush skips eating)
    private boolean cakeRush;
    // The cake it's flying over to take a slice of
    private BlockPos cakePos;
    // The game time from which it will take sugar again (server only)
    private long sugarReadyAt;
    // A potion it's carrying home to drink, and the one it's drinking, or refusing (sent to clients to show in its
    // mouth)
    private ItemStack pendingDrink = ItemStack.EMPTY;
    private ItemStack drinking = ItemStack.EMPTY;
    // Its own swiftness and slowness from potions it has drunk: the level (0 for none) and the ticks left of each
    private int speedLevel;
    private int speedTicks;
    private int slowLevel;
    private int slowTicks;
    // How long the current reroll takes, as a share of the usual time; fixed when it starts and sent to clients
    private float rollTimeScale = 1.0F;
    // Whether it has something to throw a refused potion at, as the client last saw (decides if it shakes its head)
    private boolean hasThrowTarget;
    // Which way it throws (and so faces) when there's nobody about to throw at: picked by the server whenever it
    // starts something that ends in a throw, and sent to clients so the head turns that way first
    private float aimYaw;
    // The game time from which a lingering cloud can reach it again (server only)
    private long cloudReadyAt;

    // How frightened it is of a thunderstorm, eased in and out (client only)
    private float fear;
    private float oFear;
    // Ticks left of trembling after the last lightning strike (client only)
    private int trembleTicks;

    private Vec3 offset = Vec3.ZERO;
    private Vec3 oOffset = Vec3.ZERO;
    private double flySpeed;

    public TaintedTransmuterEntity(BlockPos pos, BlockState state) {
        super(FunkysEnchants.TAINTED_TRANSMUTER_BE.get(), pos, state);
    }

    public static void clientTick(Level level, BlockPos pos, BlockState blockState, TaintedTransmuterEntity table) {
        table.stateTicks++;
        RemnantHeadEntity.animationTick(level, pos, blockState, table);
        table.moveHead(level);
        table.tickFear(level);
        if (table.state == State.RUSH) {
            if (table.stateTicks == RUSH_EAT_TICKS) table.spawnCrumbs(level);
            table.spawnTrail(level);
        }
        table.spawnEffectParticles(level);
    }

    // ---- comparator output ----

    /** A comparator reading it gets a full signal while it's rolling a mod, and none otherwise. */
    public static final int TRANSMUTING_SIGNAL = 15;
    // The signal comparators were last told about (not saved: it's worked out again on the first tick)
    private int lastSignal = -1;

    /** What a comparator reads from it: {@link #TRANSMUTING_SIGNAL} while transmuting, otherwise 0. */
    public int comparatorSignal() {
        return state == State.ROLL ? TRANSMUTING_SIGNAL : 0;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState blockState, TaintedTransmuterEntity table) {
        // Switched off: it sits still, reaching for nothing and working on nothing
        if (!net.funky_nightshade.funkysenchants.FunkysConfig.TRANSMUTER_ENABLED.get()) return;
        int signal = table.comparatorSignal();
        if (signal != table.lastSignal) {
            table.lastSignal = signal;
            level.updateNeighbourForOutputSignal(pos, blockState.getBlock());
        }
        table.stateTicks++;
        table.tickEffects();
        if ((level.getGameTime() + pos.asLong()) % CLOUD_CHECK_TICKS == 0) table.soakInClouds(level);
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
            case RUSH -> table.tickRush(level);
            case DRINK -> table.tickDrink(level);
            case REFUSE -> {
                if (table.stateTicks >= SHAKE_TICKS) table.spitRefused(level);
            }
            case CAKE -> table.tickCake(level);
            case NIBBLE -> table.tickNibble(level);
            case OFFER -> { }
            case GRIND -> table.tickGrind(level);
        }
    }

    // ---- Flying ----

    private void moveHead(Level level) {
        oOffset = offset;
        if (state == State.RUSH) {
            // Straight up and down over its cushion, on a timeline both sides can work out for themselves
            offset = new Vec3(0.0, rushRise(stateTicks), 0.0);
            flySpeed = 0.0;
            return;
        }
        Vec3 goal;
        if (state == State.FETCH) {
            // Hangs where it is if the client hasn't seen the item; the server will send it home
            if (!(level.getEntity(targetId) instanceof ItemEntity item)) return;
            goal = grabPoint(item).subtract(headHome());
        } else if (state == State.CAKE || state == State.NIBBLE) {
            Vec3 bite = cakePos == null ? null : biteSpot(level, cakePos);
            if (bite == null) return;
            goal = bite.subtract(headHome());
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
        } else {
            lookForCake(level);
        }
    }

    // ---- Cake ----

    /**
     * With nothing on the ground it wants, looks for a cake it can see within reach to take a slice of, for a sugar
     * rush: whenever it could take sugar.
     */
    private void lookForCake(Level level) {
        if (!heldMod.isEmpty() || sugarRush || !pendingDrink.isEmpty() || !sugarReady(level)) return;
        Vec3 home = headHome();
        BlockPos center = BlockPos.containing(home);
        int range = Mth.ceil(FETCH_RANGE);
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-range, -range, -range),
                center.offset(range, range, range))) {
            Vec3 bite = biteSpot(level, pos);
            if (bite == null) continue;
            double distance = bite.distanceToSqr(home);
            if (distance > FETCH_RANGE * FETCH_RANGE || distance >= bestDistance || !canSee(level, home, bite, pos)) continue;
            best = pos.immutable();
            bestDistance = distance;
        }
        if (best != null) {
            cakePos = best;
            setState(State.CAKE);
        }
    }

    /**
     * Where the head goes to bite the cake at {@code pos}: resting on top of what's left of it (it's eaten from the
     * west side), or null if there's no cake there.
     */
    @Nullable
    private static Vec3 biteSpot(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof CakeBlock)) return null;
        int bites = state.getValue(CakeBlock.BITES);
        // What's left runs from x 1 + 2 bites to 15 (in sixteenths), 8 high
        return new Vec3(pos.getX() + 0.5 + bites / 16.0, pos.getY() + 0.5 + 0.25, pos.getZ() + 0.5);
    }

    private void tickCake(Level level) {
        Vec3 bite = cakePos == null ? null : biteSpot(level, cakePos);
        if (bite == null || stateTicks > FETCH_TIMEOUT_TICKS || !heldMod.isEmpty() || !sugarReady(level)) {
            setState(State.RETURN);
            return;
        }
        if (headCenter().distanceTo(bite) <= GRAB_DISTANCE) setState(State.NIBBLE);
    }

    /**
     * Nibbles at the cake it's resting on: a bite every NIBBLE_TICKS, each with the sound of eating and crumbs, then
     * takes its slice. Gives up if the cake goes, or it's handed a mod meanwhile.
     */
    private void tickNibble(Level level) {
        if (cakePos == null || biteSpot(level, cakePos) == null || !heldMod.isEmpty()) {
            setState(State.RETURN);
            return;
        }
        // Each nibble lands halfway through, with the face at its lowest
        if (stateTicks % NIBBLE_TICKS == NIBBLE_TICKS / 2 && stateTicks < NIBBLE_TOTAL_TICKS) nibble(level);
        if (stateTicks >= NIBBLE_TOTAL_TICKS) biteCake(level, cakePos);
    }

    /** How far into a nibble's dip the face is, {@code ticks} into nibbling: 0 level, up to 1 at the bite. */
    private static float nibbleDip(float ticks) {
        if (ticks < 0.0F || ticks >= NIBBLE_TOTAL_TICKS) return 0.0F;
        return Mth.sin(Mth.PI * (ticks % NIBBLE_TICKS) / NIBBLE_TICKS);
    }

    /** One nibble's eating sound, and crumbs of cake from its mouth. */
    private void nibble(Level level) {
        Vec3 at = headCenter();
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EAT, SoundSource.BLOCKS, 0.5F,
                level.random.nextFloat() * 0.2F + 0.9F);
        if (level instanceof ServerLevel server) {
            server.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, CAKE_SLICE), at.x, at.y - 0.25, at.z,
                    5, 0.1, 0.05, 0.1, 0.05);
        }
    }

    /** Takes a slice of the cake, the way a player eats one, and carries it home for its sugar rush. */
    private void biteCake(Level level, BlockPos pos) {
        BlockState cake = level.getBlockState(pos);
        int bites = cake.getValue(CakeBlock.BITES);
        level.gameEvent(null, GameEvent.EAT, pos);
        if (bites < CakeBlock.MAX_BITES) {
            level.setBlock(pos, cake.setValue(CakeBlock.BITES, bites + 1), Block.UPDATE_ALL);
        } else {
            level.removeBlock(pos, false);
            level.gameEvent(null, GameEvent.BLOCK_DESTROY, pos);
        }
        sugarRush = true;
        cakeRush = true;
        carried = ItemStack.EMPTY;
        setState(State.RETURN);
    }

    private boolean wants(Level level, ItemEntity item) {
        if (!item.isAlive() || item.getItem().isEmpty()) return false;
        CompoundTag marks = item.getPersistentData();
        if (marks.getBoolean(DONE_TAG)) return false;
        ItemStack stack = item.getItem();
        if (stack.is(Items.LAPIS_LAZULI)) {
            if (lapis >= MAX_LAPIS) return false;
        } else if (isDrink(stack) || isPotion(stack)) {
            if (!heldMod.isEmpty() || sugarRush || !pendingDrink.isEmpty()) return false;
        } else if (stack.is(Items.SUGAR)) {
            if (!heldMod.isEmpty() || sugarRush || !pendingDrink.isEmpty() || !sugarReady(level)) return false;
        } else if (isRollableMod(stack)) {
            if (!heldMod.isEmpty()) return false;
            if (marks.contains(NEEDS_LAPIS_TAG) && lapis < marks.getInt(NEEDS_LAPIS_TAG)) return false;
        } else {
            return false;
        }
        return canReach(level, item);
    }

    private static boolean isRollableMod(ItemStack stack) {
        return stack.is(FunkysEnchants.TAINTED_MOD_ITEM.get()) && stack.has(FunkysEnchants.TAINTED_MOD.get());
    }

    /** Doesn't fly through walls for things it can't see. */
    private boolean canReach(Level level, ItemEntity item) {
        return canSee(level, headHome(), grabPoint(item));
    }

    private void tickFetch(Level level) {
        if (!(level.getEntity(targetId) instanceof ItemEntity item) || !item.isAlive()
                || item.getItem().isEmpty() || stateTicks > FETCH_TIMEOUT_TICKS
                || item.position().distanceTo(headHome()) > FETCH_RANGE + 1.5
                || (!item.getItem().is(Items.LAPIS_LAZULI) && !heldMod.isEmpty())
                || (item.getItem().is(Items.LAPIS_LAZULI) && lapis >= MAX_LAPIS)) {
            setState(State.RETURN);
            return;
        }
        if (headCenter().distanceTo(grabPoint(item)) <= GRAB_DISTANCE) grab(level, item);
    }

    private void grab(Level level, ItemEntity item) {
        ItemStack stack = item.getItem();
        if (stack.is(Items.LAPIS_LAZULI)) {
            // Takes only what fits, leaving the rest on the ground
            int taken = Math.min(stack.getCount(), MAX_LAPIS - lapis);
            lapis += taken;
            carried = stack.copyWithCount(1);
            stack.shrink(taken);
            if (stack.isEmpty()) item.discard();
            else item.setItem(stack);
        } else if (isDrink(stack) || isPotion(stack)) {
            // Takes it home in its mouth, to drink or, if it's no use to it, to refuse
            pendingDrink = stack.split(1);
            if (stack.isEmpty()) item.discard();
            else item.setItem(stack);
            carried = pendingDrink.copy();
            Vec3 at = headCenter();
            level.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3F,
                    ((level.random.nextFloat() - level.random.nextFloat()) * 0.7F + 1.0F) * 2.0F);
            setState(State.RETURN);
            return;
        } else if (stack.is(Items.SUGAR)) {
            // Takes one in its mouth and carries it home, where it eats it and has its sugar rush
            stack.shrink(1);
            if (stack.isEmpty()) item.discard();
            else item.setItem(stack);
            sugarRush = true;
            cakeRush = false;
            carried = new ItemStack(Items.SUGAR);
            Vec3 at = headCenter();
            level.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3F,
                    ((level.random.nextFloat() - level.random.nextFloat()) * 0.7F + 1.0F) * 2.0F);
            setState(State.RETURN);
            return;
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
        if (sugarRush) {
            sugarRush = false;
            startRush(level, cakeRush);
            cakeRush = false;
            return;
        }
        if (!pendingDrink.isEmpty()) {
            startDrink(pendingDrink);
            pendingDrink = ItemStack.EMPTY;
            return;
        }
        if (heldMod.isEmpty()) {
            setState(State.IDLE);
            return;
        }
        // A mod to grind: held until it's right-clicked again
        if (isGrindableMod(heldMod)) {
            setState(State.OFFER);
            return;
        }

        TaintedMod current = heldMod.get(FunkysEnchants.TAINTED_MOD.get());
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
            beforeRoll = heldMod.copy();
            rollPaid = cost;
            lapis -= cost;
            heldMod.set(FunkysEnchants.TAINTED_MOD.get(), replacement.get());
            heldMod.set(FunkysEnchants.TAINTED_MOD_REROLLS.get(),
                    Math.min(4, heldMod.getOrDefault(FunkysEnchants.TAINTED_MOD_REROLLS.get(), 0) + 1));
            rollTimeScale = currentRollTimeScale();
            setState(State.ROLL);
        }
    }

    /** Doubles with each reroll of the mod, from 1 up to 16 lapis. */
    private static int rerollCost(ItemStack mod) {
        return 1 << Math.min(mod.getOrDefault(FunkysEnchants.TAINTED_MOD_REROLLS.get(), 0), 4);
    }

    // ---- Potions ----

    /**
     * Whether the skull will drink {@code stack}: a potion of swiftness or slowness, or a bucket of milk to wash them
     * off.
     */
    public static boolean isDrink(ItemStack stack) {
        return isSpeedPotion(stack) || stack.is(Items.MILK_BUCKET);
    }

    /**
     * Whether {@code stack} is a potion the skull will drink: a drinkable one with swiftness or slowness in it. Splash
     * and lingering potions are thrown down by it instead (see {@link #splashedBy} and {@link #soakInClouds}).
     */
    private static boolean isSpeedPotion(ItemStack stack) {
        if (!stack.is(Items.POTION)) return false;
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return false;
        for (MobEffectInstance effect : contents.getAllEffects()) {
            if (isSpeedEffect(effect)) return true;
        }
        return false;
    }

    private static boolean isSpeedEffect(MobEffectInstance effect) {
        return effect.is(MobEffects.MOVEMENT_SPEED) || effect.is(MobEffects.MOVEMENT_SLOWDOWN);
    }

    /**
     * Gives the skull a potion of swiftness or slowness, or a bucket of milk, from {@code player}'s hand to drink.
     * Only while it's resting; returns false, taking nothing, when it's busy.
     */
    public boolean feedDrink(Player player, ItemStack stack) {
        if (!heldMod.isEmpty() || state != State.IDLE) return false;
        ItemStack potion = stack.copyWithCount(1);
        stack.consume(1, player);
        level.playSound(null, getBlockPos(), SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3F,
                ((level.random.nextFloat() - level.random.nextFloat()) * 0.7F + 1.0F) * 2.0F);
        startDrink(potion);
        return true;
    }

    /**
     * Whether the skull will take {@code stack} from a player's hand: anything it drinks, and any other drinkable
     * potion, which it takes only to refuse. Splash and lingering potions, and bottles o' enchanting, are thrown
     * instead.
     */
    public static boolean isGivable(ItemStack stack) {
        return isDrink(stack) || stack.is(Items.POTION);
    }

    /** Spits out a potion it refused, marked so it never goes after it again. */
    private void spitRefused(Level level) {
        // A splash or lingering potion, or a bottle o' enchanting, it throws, like a witch, at whatever's nearest, if
        // anything is
        LivingEntity target = isThrowable(drinking) ? throwTarget(level) : null;
        if (target != null) {
            throwPotion(level, drinking, target);
        } else {
            ItemEntity spat = spit(level, drinking);
            spat.getPersistentData().putBoolean(DONE_TAG, true);
        }
        drinking = ItemStack.EMPTY;
        finishBusy();
    }

    /** Whether {@code stack} is something the skull throws rather than drinks: a splash or lingering potion, or a bottle
     * o' enchanting. */
    public static boolean isThrowable(ItemStack stack) {
        return stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION) || stack.is(Items.EXPERIENCE_BOTTLE);
    }

    /**
     * The nearest living thing, player or mob, within {@link #SPIT_RANGE} blocks that the skull can see, to throw a
     * refused potion at. Worked out the same way on the client, so the head turns to face it first.
     */
    @Nullable
    private LivingEntity throwTarget(Level level) {
        Vec3 from = headCenter();
        LivingEntity nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, from).inflate(SPIT_RANGE),
                entity -> entity.isAlive() && !entity.isSpectator() && !(entity instanceof ArmorStand))) {
            double distance = entity.distanceToSqr(from);
            if (distance > SPIT_RANGE * SPIT_RANGE || distance >= nearestDistance) continue;
            if (!canSee(level, from, entity.getEyePosition())) continue;
            nearest = entity;
            nearestDistance = distance;
        }
        return nearest;
    }

    /**
     * Whether nothing blocks the way from {@code from} to {@code to}, looking through its own block (which it
     * floats over) but nothing else: past its own block, the rest of the way is checked too, so the floor under
     * it still blocks the view.
     */
    private boolean canSee(Level level, Vec3 from, Vec3 to) {
        return canSee(level, from, to, null);
    }

    /**
     * As {@link #canSee(Level, Vec3, Vec3)}, also looking through {@code target}'s block: what it's going for, which
     * can stand in its own way (the side of a cake above it, on the way to its top).
     */
    private boolean canSee(Level level, Vec3 from, Vec3 to, @Nullable BlockPos target) {
        Vec3 start = from;
        // Its own block and the target's are the only two it can look through
        for (int i = 0; i < 3; i++) {
            BlockHitResult hit = level.clip(new ClipContext(start, to, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.MISS) return true;
            BlockPos pos = hit.getBlockPos();
            if (!pos.equals(getBlockPos()) && !pos.equals(target)) return false;
            // Through it: go on from where the way leaves the block's space
            Optional<Vec3> exit = new AABB(pos).clip(to, start);
            if (exit.isEmpty()) return true;
            Vec3 past = exit.get().add(to.subtract(from).normalize().scale(1.0E-3));
            if (past.distanceToSqr(from) >= to.distanceToSqr(from)) return true;
            start = past;
        }
        return false;
    }

    /** Lobs {@code potion} at {@code target}, aiming a little high and ahead of it, the way a witch does. */
    private void throwPotion(Level level, ItemStack potion, LivingEntity target) {
        Vec3 from = headCenter();
        ThrowableItemProjectile thrown = potion.is(Items.EXPERIENCE_BOTTLE)
                ? new ThrownExperienceBottle(level, from.x, from.y, from.z)
                : new ThrownPotion(level, from.x, from.y, from.z);
        thrown.setItem(potion);
        Vec3 lead = target.getDeltaMovement();
        double dx = target.getX() + lead.x - from.x;
        double dy = target.getEyeY() - 1.1 - from.y;
        double dz = target.getZ() + lead.z - from.z;
        double flat = Math.sqrt(dx * dx + dz * dz);
        thrown.shoot(dx, dy + flat * 0.2, dz, 0.75F, 2.0F);
        level.addFreshEntity(thrown);
        level.playSound(null, from.x, from.y, from.z, SoundEvents.WITCH_THROW, SoundSource.BLOCKS, 1.0F,
                0.8F + level.random.nextFloat() * 0.4F);
    }

    /** What's left once {@code drink} is finished: an empty bucket after milk, otherwise an empty bottle. */
    private static ItemStack emptied(ItemStack drink) {
        return (drink.is(Items.MILK_BUCKET) ? EMPTY_BUCKET : EMPTY_BOTTLE).copy();
    }

    private void startDrink(ItemStack potion) {
        drinking = potion;
        // Anything but swiftness, slowness or milk it won't touch: it shakes its head and spits it back out
        setState(isDrink(potion) ? State.DRINK : State.REFUSE);
    }

    /** Whether {@code stack} is a potion of any kind, drinkable, splash or lingering, or a bottle o' enchanting, which it
     * treats like a splash potion. */
    private static boolean isPotion(ItemStack stack) {
        return stack.is(Items.POTION) || isThrowable(stack);
    }

    private void tickDrink(Level level) {
        Vec3 at = headCenter();
        if (stateTicks < DRINK_TICKS) {
            if (stateTicks % DRINK_GULP_TICKS == 0) {
                level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_DRINK, SoundSource.BLOCKS, 0.5F,
                        level.random.nextFloat() * 0.1F + 0.9F);
            }
        } else if (stateTicks == DRINK_TICKS) {
            drinkUp(drinking);
        } else if (stateTicks >= DRINK_TICKS + DRINK_BOTTLE_TICKS) {
            // Spits the empty bottle or bucket back at whoever's about, like a rerolled mod
            spit(level, emptied(drinking));
            level.playSound(null, at.x, at.y, at.z,
                    drinking.is(Items.MILK_BUCKET) ? SoundEvents.BUCKET_EMPTY : SoundEvents.BOTTLE_EMPTY,
                    SoundSource.BLOCKS, 0.6F, 1.0F);
            drinking = ItemStack.EMPTY;
            finishBusy();
        }
    }

    /**
     * Takes on the swiftness and slowness in {@code potion}, each replacing any it already had; milk clears them both
     * instead.
     */
    private void drinkUp(ItemStack potion) {
        if (potion.is(Items.MILK_BUCKET)) {
            speedLevel = slowLevel = 0;
            speedTicks = slowTicks = 0;
            sync();
            return;
        }
        PotionContents contents = potion.get(DataComponents.POTION_CONTENTS);
        if (contents != null) takeEffects(contents.getAllEffects());
    }

    /** Takes on any swiftness and slowness among {@code effects}, each replacing any it already had. */
    private void takeEffects(Iterable<MobEffectInstance> effects) {
        boolean changed = false;
        for (MobEffectInstance effect : effects) {
            int ticks = effect.isInfiniteDuration() ? Integer.MAX_VALUE : effect.getDuration();
            if (effect.is(MobEffects.MOVEMENT_SPEED)) {
                speedLevel = effect.getAmplifier() + 1;
                speedTicks = ticks;
                changed = true;
            } else if (effect.is(MobEffects.MOVEMENT_SLOWDOWN)) {
                slowLevel = effect.getAmplifier() + 1;
                slowTicks = ticks;
                changed = true;
            }
        }
        if (changed) sync();
    }

    /**
     * A splash potion smashing at {@code at}: the skull takes on its swiftness and slowness the way a mob would, for
     * less time the further away it broke, and not at all from 4 blocks off (see ThrownPotion#applySplash).
     */
    public void splashedBy(Iterable<MobEffectInstance> effects, Vec3 at) {
        double distanceSqr = headCenter().distanceToSqr(at);
        if (distanceSqr >= SPLASH_RANGE * SPLASH_RANGE) return;
        double strength = 1.0 - Math.sqrt(distanceSqr) / SPLASH_RANGE;
        List<MobEffectInstance> reached = new ArrayList<>();
        for (MobEffectInstance effect : effects) {
            if (!isSpeedEffect(effect)) continue;
            MobEffectInstance weakened = new MobEffectInstance(effect.getEffect(),
                    effect.mapDuration(ticks -> (int) (strength * ticks + 0.5)), effect.getAmplifier());
            // Like a mob, shrugs off anything that would be over within a second
            if (!weakened.endsWithin(20)) reached.add(weakened);
        }
        takeEffects(reached);
    }

    /**
     * Soaks up swiftness and slowness from a lingering potion's cloud it's floating in, the way a mob would: a quarter
     * of the potion's usual time, once a second for as long as it stays in, using up a little of the cloud each time
     * (see AreaEffectCloud#tick).
     */
    private void soakInClouds(Level level) {
        if (level.getGameTime() < cloudReadyAt) return;
        Vec3 head = headCenter();
        AABB headBox = new AABB(head, head).inflate(HEAD_HALF_SIZE);
        for (AreaEffectCloud cloud : level.getEntitiesOfClass(AreaEffectCloud.class, headBox)) {
            if (cloud.isWaiting() || !cloud.isAlive()) continue;
            double dx = head.x - cloud.getX();
            double dz = head.z - cloud.getZ();
            if (dx * dx + dz * dz > cloud.getRadius() * cloud.getRadius()) continue;

            List<MobEffectInstance> effects = new ArrayList<>();
            cloud.potionContents.potion().ifPresent(potion -> {
                for (MobEffectInstance effect : potion.value().getEffects()) {
                    effects.add(new MobEffectInstance(effect.getEffect(), effect.mapDuration(ticks -> ticks / 4),
                            effect.getAmplifier()));
                }
            });
            cloud.potionContents.customEffects().forEach(effects::add);
            if (effects.stream().noneMatch(TaintedTransmuterEntity::isSpeedEffect)) continue;

            takeEffects(effects);
            cloudReadyAt = level.getGameTime() + CLOUD_REAPPLY_TICKS;
            if (cloud.getRadiusOnUse() != 0.0F) {
                float radius = cloud.getRadius() + cloud.getRadiusOnUse();
                if (radius < 0.5F) {
                    cloud.discard();
                    break;
                }
                cloud.setRadius(radius);
            }
            if (cloud.getDurationOnUse() != 0) {
                cloud.setDuration(cloud.getDuration() + cloud.getDurationOnUse());
                if (cloud.getDuration() <= 0) cloud.discard();
            }
            break;
        }
    }

    /** Runs down its swiftness and slowness, wearing off when their time is up. */
    private void tickEffects() {
        boolean changed = false;
        if (speedTicks > 0 && speedTicks != Integer.MAX_VALUE && --speedTicks == 0) {
            speedLevel = 0;
            changed = true;
        }
        if (slowTicks > 0 && slowTicks != Integer.MAX_VALUE && --slowTicks == 0) {
            slowLevel = 0;
            changed = true;
        }
        if (changed) sync();
    }

    /**
     * How long a reroll takes now, as a share of the usual time: a quarter less with Speed I, half with Speed II or
     * more, and a tenth longer for each level of Slowness.
     */
    private float currentRollTimeScale() {
        float scale = speedLevel >= 2 ? SPEED_2_ROLL_TIME : speedLevel == 1 ? SPEED_1_ROLL_TIME : 1.0F;
        return scale * (1.0F + SLOWNESS_ROLL_TIME_PER_LEVEL * slowLevel);
    }

    /** The swirls a mob gives off under a potion effect, in the colour of its swiftness or slowness. */
    private void spawnEffectParticles(Level level) {
        if ((speedLevel == 0 && slowLevel == 0) || level.random.nextInt(4) != 0) return;
        boolean speed = speedLevel > 0 && (slowLevel == 0 || level.random.nextBoolean());
        int color = (speed ? MobEffects.MOVEMENT_SPEED : MobEffects.MOVEMENT_SLOWDOWN).value().getColor();
        Vec3 at = headCenter();
        level.addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, FastColor.ARGB32.opaque(color)),
                at.x + (level.random.nextDouble() - 0.5) * 0.6, at.y + (level.random.nextDouble() - 0.5) * 0.6,
                at.z + (level.random.nextDouble() - 0.5) * 0.6, 0.0, 0.0, 0.0);
    }

    /** Done with whatever kept it busy: back to resting, or straight on to rolling a mod handed over meanwhile. */
    private void finishBusy() {
        setState(heldMod.isEmpty() ? State.IDLE : State.RETURN);
    }

    // ---- Sugar rush ----

    /**
     * Feeds the skull one sugar from {@code player}'s hand, setting off a sugar rush. Only while it's resting; returns
     * false, taking nothing, when it's busy.
     */
    public boolean feedSugar(Player player, ItemStack stack) {
        if (!heldMod.isEmpty() || state != State.IDLE || !sugarReady(level)) return false;
        stack.consume(1, player);
        cakeRush = false;
        level.playSound(null, getBlockPos(), SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3F,
                ((level.random.nextFloat() - level.random.nextFloat()) * 0.7F + 1.0F) * 2.0F);
        startRush(level);
        return true;
    }

    /** Whether it's over its last sugar rush and will take sugar again. */
    private boolean sugarReady(Level level) {
        return level.getGameTime() >= sugarReadyAt;
    }

    private void startRush(Level level) {
        startRush(level, false);
    }

    /** Sets off a sugar rush; after cake, which it ate where it found it, past the eating, straight to the shakes. */
    private void startRush(Level level, boolean eaten) {
        setRushSeed(level.random.nextInt());
        setState(State.RUSH);
        if (eaten) {
            stateTicks = RUSH_EAT_TICKS;
            sync();
        }
    }

    /** Picks the tilt it will rest at from {@code seed}: tipped to one side, and a little forward or back. */
    private void setRushSeed(int seed) {
        rushSeed = seed;
        RandomSource random = RandomSource.create(seed);
        rushTiltPitch = Mth.nextFloat(random, -RUSH_MAX_PITCH_TILT, RUSH_MAX_PITCH_TILT);
        rushTiltRoll = Mth.nextFloat(random, RUSH_MIN_ROLL_TILT, RUSH_MAX_ROLL_TILT) * (random.nextBoolean() ? 1 : -1);
    }

    private void tickRush(Level level) {
        Vec3 at = headCenter();
        if (stateTicks == RUSH_EAT_TICKS) {
            level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EAT, SoundSource.BLOCKS, 0.6F, 1.4F);
        } else if (stateTicks == RUSH_SPIN_START) {
            // Can't hold it in any longer
            level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.BLOCKS, 0.5F, 1.6F);
        } else if (stateTicks == RUSH_LANDED) {
            level.playSound(null, at.x, at.y, at.z, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 1.0F, 1.0F);
        } else if (stateTicks >= RUSH_TICKS) {
            // Needs a while to get over it before it'll touch sugar again
            sugarReadyAt = level.getGameTime() + SUGAR_COOLDOWN_TICKS;
            finishBusy();
        }
    }

    /**
     * How high above where it usually floats the head is, {@code ticks} into a sugar rush: level while it tumbles,
     * then dropping onto the cushion, resting there, and lifting back up.
     */
    private double rushRise(float ticks) {
        float spin = ticks - RUSH_SPIN_START;
        // Tumbles where it is, without rising
        if (spin < RUSH_SPIN_TICKS) return 0.0;
        float fall = (spin - RUSH_SPIN_TICKS) / RUSH_FALL_TICKS;
        // Drops at once, already moving and still gathering speed, until it hits the cushion
        if (fall < 1.0F) return RUSH_REST_DROP * (fall + fall * fall) / 2.0F;
        float rest = ticks - RUSH_LANDED;
        if (rest < RUSH_REST_TICKS) return RUSH_REST_DROP;
        return RUSH_REST_DROP * (1.0F - smooth((rest - RUSH_REST_TICKS) / RUSH_LIFT_TICKS));
    }

    /**
     * How much of its resting tilt the head has, {@code ticks} into a sugar rush, from 0 (upright) to 1: snapping over
     * the moment it lands, fast at first then settling, and easing back upright as it lifts.
     */
    private static float rushSlump(float ticks) {
        float rest = ticks - RUSH_LANDED;
        if (rest <= 0.0F) return 0.0F;
        float landing = 1.0F - Math.min(rest / RUSH_SLUMP_TICKS, 1.0F);
        float slump = 1.0F - landing * landing;
        if (rest < RUSH_REST_TICKS) return slump;
        float lift = (rest - RUSH_REST_TICKS) / RUSH_LIFT_TICKS;
        return Math.min(slump, 1.0F - smooth(lift / RUSH_STRAIGHTEN_SHARE));
    }

    /**
     * How much of its usual bobbing and swaying the head has, {@code ticks} into a sugar rush: fading out as it drops,
     * none while it rests on the cushion, and fading back in as it lifts.
     */
    private static float rushFloat(float ticks) {
        float fall = (ticks - RUSH_SPIN_START - RUSH_SPIN_TICKS) / RUSH_FALL_TICKS;
        if (fall <= 0.0F) return 1.0F;
        // Cut off as it drops, quickly but without a jump
        if (fall < 1.0F) return 1.0F - fall;
        float rest = ticks - RUSH_LANDED;
        if (rest < RUSH_REST_TICKS) return 0.0F;
        float lift = (rest - RUSH_REST_TICKS) / RUSH_LIFT_TICKS;
        return smooth((lift - RUSH_REFLOAT_START) / (1.0F - RUSH_REFLOAT_START));
    }

    /** Eases from 0 to 1 as {@code t} does, starting and ending gently. */
    private static float smooth(float t) {
        return (1.0F - Mth.cos(Mth.PI * Mth.clamp(t, 0.0F, 1.0F))) * 0.5F;
    }

    /**
     * How far round the head has tumbled on one of its axes, in radians, {@code ticks} into a sugar rush, for an axis
     * it turns round {@code turns} times: speeding up evenly over the wind-up, holding full speed, and stopping on the
     * last whole turn.
     */
    private static float rushTumble(float ticks, int turns) {
        float spin = Mth.clamp(ticks - RUSH_SPIN_START, 0.0F, RUSH_SPIN_TICKS);
        float speed = turns * Mth.TWO_PI / (RUSH_SPIN_TICKS - RUSH_SPIN_UP_TICKS / 2.0F);
        if (spin < RUSH_SPIN_UP_TICKS) return speed * spin * spin / (2.0F * RUSH_SPIN_UP_TICKS);
        return speed * (spin - RUSH_SPIN_UP_TICKS / 2.0F);
    }

    /** Bits of sugar sprayed out of its mouth as it eats, the way eating food does for players. */
    private void spawnCrumbs(Level level) {
        Vec3 at = headCenter().add(0.0, -0.2, 0.0);
        ItemParticleOption crumb = new ItemParticleOption(ParticleTypes.ITEM, SUGAR);
        for (int i = 0; i < 8; i++) {
            level.addParticle(crumb, at.x, at.y, at.z, (level.random.nextDouble() - 0.5) * 0.15,
                    level.random.nextDouble() * 0.1 + 0.05, (level.random.nextDouble() - 0.5) * 0.15);
        }
    }

    /**
     * While tumbling, white dust flung off either side of the head, turned the way the head is turned, filled in
     * along the tumble it made this tick so it wraps round the head.
     */
    private void spawnTrail(Level level) {
        float spin = stateTicks - RUSH_SPIN_START;
        if (spin <= 0.0F || spin > RUSH_SPIN_TICKS) return;
        Vec3 home = headHome();
        for (int i = 0; i < TRAIL_STEPS_PER_TICK; i++) {
            float ticks = stateTicks - 1.0F + (i + 1.0F) / TRAIL_STEPS_PER_TICK;
            // The same turns the renderer gives the head: its heading plus the tumble on each axis
            Quaternionf turn = new Quaternionf()
                    .rotationY(yaw + rushTumble(ticks, RUSH_YAW_TURNS))
                    .rotateX(pitch + rushTumble(ticks, RUSH_PITCH_TURNS))
                    .rotateZ(rushTumble(ticks, RUSH_ROLL_TURNS));
            Vector3f side = turn.transform(new Vector3f((float) TRAIL_RADIUS, 0.0F, 0.0F));
            double y = home.y + rushRise(ticks);
            for (int s = -1; s <= 1; s += 2) {
                level.addParticle(TRAIL, home.x + side.x * s, y + side.y * s, home.z + side.z * s, 0.0, 0.0, 0.0);
            }
        }
    }

    // ---- Rolling ----

    private void tickRoll(Level level) {
        int[] schedule = SPIN_SCHEDULE;
        // How far through the spin it is, faster or slower than usual with a potion
        float time = stateTicks / rollTimeScale;
        float before = (stateTicks - 1) / rollTimeScale;
        // A rattle of bone as each revolution comes round, on the reroll curve
        for (int k = 1; k < schedule.length; k++) {
            if (before < schedule[k] && schedule[k] <= time) {
                Vec3 at = headCenter();
                level.playSound(null, at.x, at.y, at.z, SoundEvents.BONE_BLOCK_HIT, SoundSource.BLOCKS,
                        0.6F, 1.0F);
                break;
            }
        }
        if (time >= schedule[schedule.length - 1] + SETTLE_TICKS) {
            spitHeldMod(level, true);
        }
    }

    /** How far through its current revolution the head is, in radians, {@code ticks} into a roll. */
    private static float spinAngle(float ticks) {
        int[] schedule = SPIN_SCHEDULE;
        int[] intervals = SPIN_INTERVALS;
        if (ticks <= 0.0F || ticks >= schedule[schedule.length - 1]) return 0.0F;
        for (int k = 0; k < intervals.length; k++) {
            if (ticks < schedule[k + 1]) return Mth.TWO_PI * (ticks - schedule[k]) / intervals[k];
        }
        return 0.0F;
    }

    /** Spits the held mod at the nearest player; rolled ones with a hiss of smoke. */
    private void spitHeldMod(Level level, boolean rolled) {
        ItemEntity spat = spit(level, heldMod);
        Vec3 mouth = spat.position();
        if (rolled || shakeNeeds < 0) spat.getPersistentData().putBoolean(DONE_TAG, true);
        else spat.getPersistentData().putInt(NEEDS_LAPIS_TAG, shakeNeeds);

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

    /**
     * Spits {@code stack} out of its mouth toward the nearest player, or off in any direction with nobody about, and
     * returns the dropped item.
     */
    private ItemEntity spit(Level level, ItemStack stack) {
        Vec3 from = headCenter();
        Player target = level.getNearestPlayer(from.x, from.y, from.z, SPIT_RANGE, false);
        Vec3 dir = target == null ? Vec3.ZERO : new Vec3(target.getX() - from.x, 0.0, target.getZ() - from.z);
        // Nobody about (or right on top of it): straight ahead, the way it's facing
        if (dir.lengthSqr() < 1.0E-4) dir = facing(aimYaw);
        dir = dir.normalize();
        Vec3 mouth = from.add(dir.scale(0.3)).add(0.0, -0.1, 0.0);

        ItemEntity spat = new ItemEntity(level, mouth.x, mouth.y, mouth.z, stack, dir.x * 0.2, 0.2, dir.z * 0.2);
        spat.setPickUpDelay(10);
        level.addFreshEntity(spat);
        return spat;
    }

    // ---- Player interaction ----

    /** Whether {@code stack} is something that can be handed to the skull directly. */
    public static boolean accepts(ItemStack stack) {
        return stack.is(Items.LAPIS_LAZULI) || isRollableMod(stack) || isGrindableMod(stack);
    }

    /** A mod (curses included, but not a tainted one) it will grind down to XP; only ever handed over, never fetched. */
    private static boolean isGrindableMod(ItemStack stack) {
        return stack.is(FunkysEnchants.ENCHANT_MOD_ITEM.get()) && stack.has(FunkysEnchants.ENCHANT_MOD.get())
                && !stack.has(FunkysEnchants.TAINTED_MOD.get());
    }

    /** Whether it's holding a mod handed over to grind, waiting to be right-clicked again. */
    public boolean isOffering() {
        return state == State.OFFER;
    }

    /** Starts grinding the mod it's holding: a few bites and a big one, then XP by the mod's rarity. */
    public void startGrind() {
        if (state != State.OFFER || heldMod.isEmpty()) return;
        grindXp = grindExperience(heldMod, level.registryAccess(), level.random);
        EnchantMod ground = heldMod.get(FunkysEnchants.ENCHANT_MOD.get());
        grindCrafted = ground != null && !craftedFrom(ground.enchantment().location()).isEmpty()
                ? ground.enchantment().location() : null;
        setState(State.GRIND);
    }

    /**
     * What grinding a mod gives, by rarity, as configured (by default common 10-15, epic 20-30, legendary 40-50, and
     * a curse anywhere from 10 to 100).
     */
    private static int grindExperience(ItemStack mod, HolderLookup.Provider registries, RandomSource random) {
        return switch (ModRarity.of(mod, registries)) {
            case COMMON -> between(random, FunkysConfig.GRIND_XP_MIN_COMMON.get(), FunkysConfig.GRIND_XP_MAX_COMMON.get());
            case EPIC -> between(random, FunkysConfig.GRIND_XP_MIN_EPIC.get(), FunkysConfig.GRIND_XP_MAX_EPIC.get());
            case LEGENDARY -> between(random, FunkysConfig.GRIND_XP_MIN_LEGENDARY.get(), FunkysConfig.GRIND_XP_MAX_LEGENDARY.get());
            case CURSE -> between(random, FunkysConfig.GRIND_XP_MIN_CURSE.get(), FunkysConfig.GRIND_XP_MAX_CURSE.get());
        };
    }

    /** A random amount from {@code min} to {@code max}, either way round if they were set backwards. */
    private static int between(RandomSource random, int min, int max) {
        return random.nextIntBetweenInclusive(Math.min(min, max), Math.max(min, max));
    }

    /** Hands the mod it's holding to grind back to {@code player}, ungrinded. */
    public void returnOffered(Player player) {
        if (state != State.OFFER) return;
        player.getInventory().placeItemBackInInventory(heldMod);
        heldMod = ItemStack.EMPTY;
        roller = null;
        level.playSound(null, getBlockPos(), SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3F,
                ((level.random.nextFloat() - level.random.nextFloat()) * 0.7F + 1.0F) * 2.0F);
        setState(State.IDLE);
    }

    private void tickGrind(Level level) {
        Vec3 at = headCenter();
        // A bite, and a few crumbs of the mod, from each small bite
        if (stateTicks < GRIND_BITES_END && stateTicks % GRIND_SMALL_BITE_TICKS == GRIND_SMALL_CHOMP_TICK
                && !heldMod.isEmpty()) {
            level.playSound(null, at.x, at.y, at.z, SoundEvents.FOX_BITE, SoundSource.BLOCKS, 0.6F,
                    1.1F + level.random.nextFloat() * 0.2F);
            if (level instanceof ServerLevel server) {
                server.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, heldMod), at.x, at.y - 0.2, at.z,
                        3, 0.08, 0.04, 0.08, 0.03);
            }
        }
        // Chomps the mod down on the big bite: a burst of bits of it, and it's gone from its mouth
        if (stateTicks == GRIND_VANISH_TICKS && !heldMod.isEmpty()) {
            if (level instanceof ServerLevel server) {
                server.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, heldMod), at.x, at.y - 0.2, at.z,
                        12, 0.1, 0.05, 0.1, 0.05);
            }
            level.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_BREAK, SoundSource.BLOCKS, 0.8F,
                    0.8F + level.random.nextFloat() * 0.4F);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.FOX_BITE, SoundSource.BLOCKS, 1.0F,
                    0.8F + level.random.nextFloat() * 0.1F);
            heldMod = ItemStack.EMPTY;
            carried = ItemStack.EMPTY;
            setChanged();
        }
        if (stateTicks >= GRIND_TICKS) {
            shootXp(level, grindXp);
            grindXp = 0;
            for (ItemStack ingredient : craftedFrom(grindCrafted)) {
                spit(level, ingredient).getPersistentData().putBoolean(DONE_TAG, true);
            }
            grindCrafted = null;
            roller = null;
            finishBusy();
        }
    }

    /**
     * What a crafted mod was made from, handed back when it's ground (the mod that went into it is lost): an elytra
     * for Icarus, a totem for Phoenix, and for Resurrection its nether star shards and dragon's breath, plus the totem
     * from the Phoenix mod it was made with. Empty for any other mod.
     */
    private static List<ItemStack> craftedFrom(@Nullable ResourceLocation mod) {
        if (mod == null || !mod.getNamespace().equals(FunkysEnchants.MODID)) return List.of();
        return switch (mod.getPath()) {
            case "icarus" -> List.of(new ItemStack(Items.ELYTRA));
            case "phoenix" -> List.of(new ItemStack(Items.TOTEM_OF_UNDYING));
            case "resurrection" -> List.of(new ItemStack(FunkysEnchants.NETHER_STAR_SHARD_ITEM.get(), 4),
                    new ItemStack(Items.DRAGON_BREATH, 4), new ItemStack(Items.TOTEM_OF_UNDYING));
            default -> List.of();
        };
    }

    /** Shoots {@code xp} out of its mouth as a spray of orbs, toward the nearest player (or the way it faces). */
    private void shootXp(Level level, int xp) {
        if (xp <= 0) return;
        Vec3 from = headCenter();
        Player target = level.getNearestPlayer(from.x, from.y, from.z, SPIT_RANGE, false);
        Vec3 dir = target == null ? Vec3.ZERO : new Vec3(target.getX() - from.x, 0.0, target.getZ() - from.z);
        if (dir.lengthSqr() < 1.0E-4) dir = facing(aimYaw);
        dir = dir.normalize();
        Vec3 mouth = from.add(dir.scale(0.3)).add(0.0, -0.1, 0.0);
        RandomSource random = level.random;
        while (xp > 0) {
            int value = net.minecraft.world.entity.ExperienceOrb.getExperienceValue(xp);
            xp -= value;
            net.minecraft.world.entity.ExperienceOrb orb =
                    new net.minecraft.world.entity.ExperienceOrb(level, mouth.x, mouth.y, mouth.z, value);
            orb.setDeltaMovement(dir.x * 0.25 + random.triangle(0.0, 0.08), 0.2 + random.nextDouble() * 0.1,
                    dir.z * 0.25 + random.triangle(0.0, 0.08));
            level.addFreshEntity(orb);
        }
        level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.5F,
                0.6F + random.nextFloat() * 0.2F);
    }

    /**
     * Where the head is in its bites, {@code ticks} into grinding: the small bites, then the big one (see
     * {@link #bite}).
     */
    private static float munch(float ticks) {
        if (ticks <= 0.0F) return 0.0F;
        if (ticks < GRIND_BITES_END) {
            return GRIND_SMALL_BITE_SCALE * bite(ticks % GRIND_SMALL_BITE_TICKS, GRIND_SMALL_BITE_TICKS, GRIND_SMALL_CHOMP_TICK);
        }
        return bite(ticks - GRIND_BITES_END, GRIND_MUNCH_TICKS, GRIND_CHOMP_TICK);
    }

    /**
     * One bite, {@code p} ticks into one lasting {@code length}: rising from 0 to 1 as it tips up, snapping down past
     * level (to -0.4) in a tick on the chomp at {@code chomp}, then settling back to 0.
     */
    private static float bite(float p, int length, int chomp) {
        if (p <= 0.0F || p >= length) return 0.0F;
        if (p < chomp) return Mth.sin(Mth.HALF_PI * p / chomp);
        if (p < chomp + 1) return Mth.lerp(p - chomp, 1.0F, -0.4F);
        return Mth.lerp((p - chomp - 1) / (length - chomp - 1), -0.4F, 0.0F);
    }

    /**
     * Takes lapis or a tainted mod straight from {@code player}'s hand. A mod is rolled (or refused) as soon as the
     * skull is home. Returns false if it can't take it, e.g. while already holding a mod.
     */
    public boolean insert(Player player, ItemStack stack) {
        if (stack.is(Items.LAPIS_LAZULI) && lapis < MAX_LAPIS) {
            int taken = Math.min(stack.getCount(), MAX_LAPIS - lapis);
            lapis += taken;
            stack.consume(taken, player);
        } else if ((isRollableMod(stack) || isGrindableMod(stack)) && heldMod.isEmpty()) {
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

    /**
     * What it's up to, for an info overlay (Jade) to show: a status key, the lapis stored, and the mod it holds with
     * what its next reroll costs.
     */
    public void writeStatus(CompoundTag tag, HolderLookup.Provider registries) {
        String status = switch (state) {
            case IDLE -> "idle";
            case FETCH, CAKE -> "fetching";
            case NIBBLE -> "eating";
            case RETURN -> "returning";
            case ROLL -> "transmuting";
            case SHAKE -> shakeNeeds < 0 ? "cant_transmute" : "needs_lapis";
            case RUSH -> "sugar_rush";
            case DRINK -> "drinking";
            case REFUSE -> "refusing";
            case OFFER -> "awaiting_grind";
            case GRIND -> "grinding";
        };
        tag.putString("Status", status);
        if (state == State.SHAKE && shakeNeeds > 0) tag.putInt("Needs", shakeNeeds);
        tag.putInt("Lapis", lapis);
        tag.putInt("MaxLapis", MAX_LAPIS);
        if (!heldMod.isEmpty()) {
            tag.put("Mod", heldMod.save(registries));
            if (isRollableMod(heldMod)) tag.putInt("Cost", rerollCost(heldMod));
        }
        if ((state == State.DRINK || state == State.REFUSE) && !drinking.isEmpty()) {
            tag.put("Drinking", drinking.save(registries));
        }
    }

    /** Whether it's mid-roll, and can be called off. */
    public boolean isRolling() {
        return state == State.ROLL;
    }

    /**
     * Calls off a roll under way: the mod goes back to {@code player} as it was handed over, and the lapis paid for the
     * roll goes back into its store.
     */
    public void cancelRoll(Player player) {
        if (state != State.ROLL) return;
        ItemStack mod = beforeRoll.isEmpty() ? heldMod : beforeRoll;
        lapis = Math.min(MAX_LAPIS, lapis + rollPaid);
        player.getInventory().placeItemBackInInventory(mod);
        heldMod = ItemStack.EMPTY;
        beforeRoll = ItemStack.EMPTY;
        rollPaid = 0;
        roller = null;
        level.playSound(null, getBlockPos(), SoundEvents.SKELETON_HURT, SoundSource.BLOCKS, 0.6F, 1.4F);
        level.playSound(null, getBlockPos(), SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3F,
                ((level.random.nextFloat() - level.random.nextFloat()) * 0.7F + 1.0F) * 2.0F);
        setState(State.IDLE);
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
        } else if (state == State.GRIND && grindXp > 0 && level instanceof ServerLevel server) {
            // Already ground: the XP it was about to shoot out spills where it stood
            net.minecraft.world.entity.ExperienceOrb.award(server, Vec3.atCenterOf(pos), grindXp);
            for (ItemStack ingredient : craftedFrom(grindCrafted)) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), ingredient);
            }
        }
        grindXp = 0;
        grindCrafted = null;
        // A potion it hadn't started on, or hadn't finished
        ItemStack undrunk = !pendingDrink.isEmpty() ? pendingDrink
                : (state == State.DRINK && stateTicks < DRINK_TICKS) || state == State.REFUSE ? drinking
                : ItemStack.EMPTY;
        if (!undrunk.isEmpty()) Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), undrunk);
        pendingDrink = ItemStack.EMPTY;
        drinking = ItemStack.EMPTY;
    }

    // ---- State and syncing ----

    private void setState(State state) {
        this.state = state;
        stateTicks = 0;
        // Keeps the mod in its mouth while rolling or refusing it, until it's spat out
        if (state == State.ROLL || state == State.SHAKE || state == State.OFFER || state == State.GRIND) {
            carried = heldMod.copy();
        } else if (state == State.IDLE) {
            carried = ItemStack.EMPTY;
        }
        // Only a roll under way can be called off
        if (state != State.ROLL) {
            beforeRoll = ItemStack.EMPTY;
            rollPaid = 0;
        }
        if (state != State.FETCH) targetId = -1;
        if (state != State.CAKE && state != State.NIBBLE) cakePos = null;
        // Everything that ends in a throw picks where it'll throw if nobody's about, so it can face there meanwhile
        if ((state == State.ROLL || state == State.SHAKE || state == State.REFUSE || state == State.DRINK
                || state == State.OFFER) && level != null && !level.isClientSide) {
            aimYaw = pickAimYaw(level);
        }
        sync();
    }

    /** The way the head looks, flat, when turned to {@code yaw} (see RemnantHeadEntity#lookAt). */
    private static Vec3 facing(float yaw) {
        return new Vec3(-Mth.sin(yaw), 0.0, -Mth.cos(yaw));
    }

    /** A way to throw with room to do it: a few tries for one with no block within 2 blocks ahead. */
    private float pickAimYaw(Level level) {
        Vec3 from = headCenter();
        float yaw = 0.0F;
        for (int i = 0; i < 8; i++) {
            yaw = level.random.nextFloat() * Mth.TWO_PI - Mth.PI;
            BlockHitResult hit = level.clip(new ClipContext(from, from.add(facing(yaw).scale(2.0)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(getBlockPos())) break;
        }
        return yaw;
    }

    /**
     * Turns the head toward whoever it'll throw at next, as the server picks them, or with nobody about, the way the
     * server picked for it to throw.
     */
    private float faceThrowDirection(Level level, Vec3 eye) {
        Player player = level.getNearestPlayer(eye.x, eye.y, eye.z, SPIT_RANGE, false);
        if (player != null) lookAt(eye, player.getEyePosition(), Mth.HALF_PI);
        else lookToward(aimYaw);
        return SPIT_LOOK_STIFFNESS;
    }

    // ---- Name, from a name tag or an item renamed at an anvil ----

    @Override
    public Component getName() {
        return customName != null ? customName : getBlockState().getBlock().getName();
    }

    @Override
    @Nullable
    public Component getCustomName() {
        return customName;
    }

    /** Names it after a named name tag, using up the tag unless in creative; false for a tag with no name. */
    public boolean applyNameTag(Player player, ItemStack tag) {
        Component name = tag.get(DataComponents.CUSTOM_NAME);
        if (name == null) return false;
        customName = name;
        tag.consume(1, player);
        sync();
        return true;
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** The cage's wool cushion is 3 pixels up, and the head floats a little under half a block above it. */
    public static final float CAGE_HEAD_CENTER_Y = 3.0F / 16.0F + (HEAD_CENTER_Y - 0.5F);

    @Override
    public float headCenterY() {
        return CAGE_HEAD_CENTER_Y;
    }

    // ---- Skull, matching the Remnant that was caught; carried on the item ----

    @Override
    public RemnantSkin skullSkin() {
        // Transmuters placed before remnants could be caught keep the skull they always had
        return skullSkin != null ? skullSkin : super.skullSkin();
    }

    // ---- Helmet trim (applied to the item at a smithing table) and skull, carried over when placed or broken ----

    @Override
    @Nullable
    public ArmorTrim helmetTrim() {
        return trim;
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput componentInput) {
        super.applyImplicitComponents(componentInput);
        trim = componentInput.get(DataComponents.TRIM);
        skullSkin = componentInput.get(FunkysEnchants.SKULL_SKIN.get());
        customName = componentInput.get(DataComponents.CUSTOM_NAME);
        if (skullSkin == null) {
            // Items from before stray and bogged skulls
            Boolean wither = componentInput.get(FunkysEnchants.WITHER_SKULL.get());
            if (wither != null) skullSkin = wither ? RemnantSkin.WITHER : RemnantSkin.SKELETON;
        }
        // An item with no skull at all (from the creative tab, say) is drawn with a plain skeleton's, so it places
        // one, rather than whichever skull the spot it lands on would pick
        if (skullSkin == null) skullSkin = RemnantSkin.SKELETON;
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        components.set(DataComponents.TRIM, trim);
        // The skull it's showing, even one only picked by where it stands, so breaking or picking it keeps it
        components.set(FunkysEnchants.SKULL_SKIN.get(), skullSkin());
        components.set(DataComponents.CUSTOM_NAME, customName);
    }

    @Override
    public void removeComponentsFromTag(CompoundTag tag) {
        tag.remove(TRIM_TAG);
        tag.remove(SKULL_SKIN_TAG);
        tag.remove(LEGACY_WITHER_SKULL_TAG);
        tag.remove(CUSTOM_NAME_TAG);
    }

    private void saveHead(CompoundTag tag, HolderLookup.Provider registries) {
        if (skullSkin != null) tag.putString(SKULL_SKIN_TAG, skullSkin.getSerializedName());
        if (customName != null) tag.putString(CUSTOM_NAME_TAG, Component.Serializer.toJson(customName, registries));
        if (trim != null) {
            ArmorTrim.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), trim)
                    .ifSuccess(encoded -> tag.put(TRIM_TAG, encoded));
        }
    }

    private void loadHead(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag.contains(SKULL_SKIN_TAG)) {
            skullSkin = RemnantSkin.CODEC.byName(tag.getString(SKULL_SKIN_TAG));
        } else if (tag.contains(LEGACY_WITHER_SKULL_TAG)) {
            skullSkin = tag.getBoolean(LEGACY_WITHER_SKULL_TAG) ? RemnantSkin.WITHER : RemnantSkin.SKELETON;
        } else {
            skullSkin = null;
        }
        customName = tag.contains(CUSTOM_NAME_TAG)
                ? parseCustomNameSafe(tag.getString(CUSTOM_NAME_TAG), registries) : null;
        trim = tag.contains(TRIM_TAG)
                ? ArmorTrim.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get(TRIM_TAG))
                        .result().orElse(null)
                : null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveHead(tag, registries);
        tag.putInt("Lapis", lapis);
        if (!heldMod.isEmpty()) tag.put("Mod", heldMod.save(registries));
        if (roller != null) tag.putUUID("Roller", roller);
        if (state == State.ROLL && !beforeRoll.isEmpty()) {
            tag.put("BeforeRoll", beforeRoll.save(registries));
            tag.putInt("RollPaid", rollPaid);
        }
        if (state == State.GRIND && grindXp > 0) tag.putInt("GrindXp", grindXp);
        if (state == State.GRIND && grindCrafted != null) tag.putString("GrindCrafted", grindCrafted.toString());
        // The item it was after won't have the same id after a reload, so it heads home instead; a sugar rush is
        // over by the time anyone comes back
        State saved = state == State.FETCH || state == State.CAKE || state == State.NIBBLE ? State.RETURN : state == State.RUSH ? State.IDLE : state;
        tag.putInt("State", saved.ordinal());
        if (sugarRush) tag.putBoolean("SugarRush", true);
        if (sugarRush && cakeRush) tag.putBoolean("CakeRush", true);
        if (sugarReadyAt > 0) tag.putLong("SugarReadyAt", sugarReadyAt);
        tag.putInt("StateTicks", stateTicks);
        tag.putInt("ShakeNeeds", shakeNeeds);
        if (!pendingDrink.isEmpty()) tag.put("PendingDrink", pendingDrink.save(registries));
        if (!drinking.isEmpty()) tag.put("Drinking", drinking.save(registries));
        tag.putInt("SpeedLevel", speedLevel);
        tag.putInt("SpeedTicks", speedTicks);
        tag.putInt("SlowLevel", slowLevel);
        tag.putInt("SlowTicks", slowTicks);
        tag.putFloat("RollTimeScale", rollTimeScale);
        if (!carried.isEmpty()) tag.put("Carried", carried.save(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        loadHead(tag, registries);
        lapis = tag.getInt("Lapis");
        heldMod = tag.contains("Mod") ? ItemStack.parseOptional(registries, tag.getCompound("Mod")) : ItemStack.EMPTY;
        roller = tag.hasUUID("Roller") ? tag.getUUID("Roller") : null;
        beforeRoll = tag.contains("BeforeRoll")
                ? ItemStack.parseOptional(registries, tag.getCompound("BeforeRoll")) : ItemStack.EMPTY;
        rollPaid = tag.getInt("RollPaid");
        // Only in the saved data, never sent to clients
        if (tag.contains("GrindXp")) grindXp = tag.getInt("GrindXp");
        grindCrafted = tag.contains("GrindCrafted") ? ResourceLocation.tryParse(tag.getString("GrindCrafted")) : null;
        State[] states = State.values();
        state = states[Mth.clamp(tag.getInt("State"), 0, states.length - 1)];
        stateTicks = tag.getInt("StateTicks");
        shakeNeeds = tag.getInt("ShakeNeeds");
        pendingDrink = tag.contains("PendingDrink")
                ? ItemStack.parseOptional(registries, tag.getCompound("PendingDrink")) : ItemStack.EMPTY;
        drinking = tag.contains("Drinking")
                ? ItemStack.parseOptional(registries, tag.getCompound("Drinking")) : ItemStack.EMPTY;
        speedLevel = tag.getInt("SpeedLevel");
        speedTicks = tag.getInt("SpeedTicks");
        slowLevel = tag.getInt("SlowLevel");
        slowTicks = tag.getInt("SlowTicks");
        rollTimeScale = tag.contains("RollTimeScale") ? tag.getFloat("RollTimeScale") : 1.0F;
        if (tag.contains("AimYaw")) aimYaw = tag.getFloat("AimYaw");
        sugarRush = tag.getBoolean("SugarRush");
        cakeRush = tag.getBoolean("CakeRush");
        cakePos = tag.contains("Cake") ? BlockPos.of(tag.getLong("Cake")) : null;
        // Only in the saved data; left alone by the update packets the client gets, which don't carry it
        if (tag.contains("SugarReadyAt")) sugarReadyAt = tag.getLong("SugarReadyAt");
        // Only sent to clients
        if (tag.contains("RushSeed")) setRushSeed(tag.getInt("RushSeed"));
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
        if (state == State.RUSH) tag.putInt("RushSeed", rushSeed);
        if ((state == State.CAKE || state == State.NIBBLE) && cakePos != null) tag.putLong("Cake", cakePos.asLong());
        if ((state == State.DRINK || state == State.REFUSE) && !drinking.isEmpty()) {
            tag.put("Drinking", drinking.save(registries));
        }
        tag.putInt("SpeedLevel", speedLevel);
        tag.putInt("SlowLevel", slowLevel);
        tag.putFloat("RollTimeScale", rollTimeScale);
        tag.putFloat("AimYaw", aimYaw);
        if (!carried.isEmpty()) tag.put("Carried", carried.save(registries));
        saveHead(tag, registries);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // ---- Animation ----

    /** Eases its fear toward how frightened it should be now: as much as the storm is a thunderstorm, while idle. */
    private void tickFear(Level level) {
        oFear = fear;
        float target = state == State.IDLE ? level.getThunderLevel(1.0F) : 0.0F;
        fear += Mth.clamp(target - fear, -1.0F / FEAR_EASE_TICKS, 1.0F / FEAR_EASE_TICKS);
        // Each lightning strike (the sky flashing) sets it trembling for a while
        // (only the client's level keeps track of the flash; this only runs on the client, from clientTick)
        if (level instanceof net.minecraft.client.multiplayer.ClientLevel client && client.getSkyFlashTime() > 0) {
            trembleTicks = TREMBLE_TICKS;
        } else if (trembleTicks > 0) {
            trembleTicks--;
        }
    }

    /** How frightened it is, from 0 (not at all) to 1 (cowering in a thunderstorm). */
    private float fear(float partialTick) {
        return Mth.lerp(partialTick, oFear, fear);
    }

    /**
     * A shiver of fear about one axis, in radians, after a lightning strike: a fast back-and-forth every {@code period}
     * ticks, up to {@code degrees} either way, as frightened as it is, dying away over the last of TREMBLE_TICKS. The
     * axes shiver at different rates, so together it trembles all over.
     */
    private float fearTremble(float partialTick, float period, float degrees) {
        float shaken = Mth.clamp((trembleTicks - partialTick) / TREMBLE_FADE_TICKS, 0.0F, 1.0F) * fear(partialTick);
        if (shaken <= 0.0F) return 0.0F;
        return Mth.sin((time + partialTick) * Mth.TWO_PI / period) * degrees * Mth.DEG_TO_RAD * shaken;
    }


    @Override
    protected float directedLook(Level level, Vec3 eye) {
        if (state == State.FETCH && level.getEntity(targetId) instanceof ItemEntity item) {
            lookAt(eye, item.position(), Mth.HALF_PI);
            return FETCH_STIFFNESS;
        }
        if ((state == State.CAKE || state == State.NIBBLE) && cakePos != null) {
            Vec3 bite = biteSpot(level, cakePos);
            if (bite != null) {
                lookAt(eye, bite, Mth.HALF_PI);
                return FETCH_STIFFNESS;
            }
        }
        if (state == State.DRINK) {
            // Turns to where it'll spit the empty bottle or bucket as it drinks, its head tipped back (see
            // renderExtraPitch)
            return faceThrowDirection(level, eye);
        }
        if (state == State.RUSH && stateTicks < RUSH_LANDED + RUSH_REST_TICKS) {
            // Too caught up in itself to look about: holds its heading, level, until it starts to wake from its rest
            holdLook();
            return RUSH_LOOK_STIFFNESS;
        }
        if (state == State.REFUSE && isThrowable(drinking)) {
            // Glares at whatever it's about to throw the potion at
            LivingEntity target = throwTarget(level);
            hasThrowTarget = target != null;
            if (target != null) {
                lookAt(eye, target.getEyePosition(), Mth.HALF_PI);
                return SPIT_LOOK_STIFFNESS;
            }
        }
        if (state == State.ROLL || state == State.SHAKE || state == State.REFUSE || state == State.OFFER
                || state == State.GRIND) {
            // Faces whoever, or wherever, it will spit the mod, potion or XP at
            return faceThrowDirection(level, eye);
        }
        return 0.0F;
    }

    @Override
    public Vec3 renderOffset(float partialTick) {
        // Cowers down toward its cushion when frightened
        double nibble = state == State.NIBBLE ? NIBBLE_DROP * nibbleDip(stateTicks + partialTick)
                : state == State.GRIND ? GRIND_MUNCH_BOB * munch(stateTicks + partialTick) : 0.0;
        return oOffset.lerp(offset, partialTick).add(0.0, FEAR_DROP * fear(partialTick) + nibble, 0.0);
    }

    @Override
    public float renderExtraPitch(float partialTick) {
        return actionPitch(partialTick) + fearTremble(partialTick, FEAR_PITCH_PERIOD, FEAR_PITCH_DEGREES);
    }

    private float actionPitch(float partialTick) {
        // Spins forward: the face tips down and over
        if (state == State.ROLL) return -spinAngle((stateTicks + partialTick) / rollTimeScale);
        // Tips its head up to take a bite of the mod, then chomps down
        if (state == State.GRIND) return GRIND_MUNCH_TIP * munch(stateTicks + partialTick);
        if (state == State.DRINK) {
            // Tips its head back to drink, gulping, and brings it level again once the bottle is empty
            float t = stateTicks + partialTick;
            float tip = Math.min(smooth(t / DRINK_TIP_TICKS),
                    1.0F - smooth((t - DRINK_TICKS + DRINK_TIP_TICKS) / DRINK_TIP_TICKS));
            float gulp = t < DRINK_TICKS
                    ? Mth.sin(t * Mth.TWO_PI / DRINK_GULP_TICKS) * DRINK_GULP_DEGREES * Mth.DEG_TO_RAD : 0.0F;
            return (DRINK_TIP_BACK + gulp) * tip;
        }
        if (state == State.NIBBLE) {
            // Dips its face into the cake for each nibble
            return -NIBBLE_DIP * nibbleDip(stateTicks + partialTick);
        }
        if (state == State.RUSH) {
            // Tumbles head over heels during a sugar rush, then slumps a little forward or back as it rests
            float t = stateTicks - 1.0F + partialTick;
            return rushTumble(t, RUSH_PITCH_TURNS) + rushTiltPitch * rushSlump(t);
        }
        return 0.0F;
    }

    @Override
    public float renderFloat(float partialTick) {
        // Lies still while it rests on its cushion after a sugar rush; bobs less while it cowers
        float bob = state == State.RUSH ? rushFloat(stateTicks - 1.0F + partialTick) : 1.0F;
        return bob * (1.0F - FEAR_STILLNESS * fear(partialTick));
    }

    @Override
    public float renderExtraRoll(float partialTick) {
        return actionRoll(partialTick) + fearTremble(partialTick, FEAR_ROLL_PERIOD, FEAR_ROLL_DEGREES);
    }

    private float actionRoll(float partialTick) {
        if (state != State.RUSH) return 0.0F;
        // Tumbles side over side during a sugar rush, then lolls to one side as it rests
        float t = stateTicks - 1.0F + partialTick;
        return rushTumble(t, RUSH_ROLL_TURNS) + rushTiltRoll * rushSlump(t);
    }

    @Override
    public float renderExtraYaw(float partialTick) {
        return actionYaw(partialTick) + fearTremble(partialTick, FEAR_YAW_PERIOD, FEAR_YAW_DEGREES);
    }

    private float actionYaw(float partialTick) {
        if (state == State.RUSH) {
            // In step with the drop, which is drawn a tick behind (see renderOffset)
            float t = stateTicks - 1.0F + partialTick;
            // Holds still with the sugar in its mouth
            if (t < RUSH_EAT_TICKS) return 0.0F;
            if (t < RUSH_SPIN_START) {
                // Trying to contain itself: the same twitch as when the block is being mined
                return Mth.sin(t * Mth.TWO_PI / RUSH_SHAKE_PERIOD_TICKS) * RUSH_SHAKE_DEGREES * Mth.DEG_TO_RAD;
            }
            // Tumbles (round, here; head over heels and side over side below); holds still on a whole turn as it
            // drops
            return rushTumble(t, RUSH_YAW_TURNS);
        }
        if (state != State.SHAKE && state != State.REFUSE) return 0.0F;
        // No "no" for a potion it means to throw: it just takes aim, unless there's nothing about to throw it at
        if (state == State.REFUSE && isThrowable(drinking) && hasThrowTarget) return 0.0F;
        float t = Math.min(stateTicks + partialTick, SHAKE_TICKS);
        // A "no": shakes back and forth, easing in and out
        return Mth.sin(t * 0.9F) * 0.6F * Mth.sin(Mth.PI * t / SHAKE_TICKS);
    }

    @Override
    public ItemStack carriedItem() {
        // The potion or milk while it drinks, then the empty bottle or bucket until it spits it out
        if (state == State.DRINK) return stateTicks < DRINK_TICKS ? drinking : emptied(drinking);
        // A potion it won't drink, held while it shakes its head
        if (state == State.REFUSE) return drinking;
        // The sugar sits in its mouth for a moment before it's eaten
        if (state == State.RUSH) return stateTicks < RUSH_EAT_TICKS ? SUGAR : ItemStack.EMPTY;
        // The mod being ground is gone halfway through the second turn
        if (state == State.GRIND && stateTicks >= GRIND_VANISH_TICKS) return ItemStack.EMPTY;
        return state == State.IDLE || state == State.FETCH || state == State.CAKE || state == State.NIBBLE
                ? ItemStack.EMPTY : carried;
    }

    @Override
    public AABB renderBounds() {
        return new AABB(getBlockPos()).inflate(FETCH_RANGE + 1.0);
    }
}
