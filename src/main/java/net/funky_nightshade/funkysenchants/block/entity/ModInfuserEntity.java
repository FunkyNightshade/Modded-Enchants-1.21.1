package net.funky_nightshade.funkysenchants.block.entity;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A mod infuser an allay can be tethered to. Empty, it works as the plain infuser, and pulls in any allay that comes
 * within {@link #TETHER_RANGE} blocks along a tether; breaking it sets the allay free again. With its allay, the allay
 * hovers over the infuser, bobbing gently, and faces anyone within {@link #WATCH_RANGE} blocks. A mod handed to it (right-clicking the infuser) or dropped within
 * {@link #FETCH_RANGE} blocks, the same reach as the tainted transmuter's, is fetched and held; holding one, the
 * allay comes to the middle right above the infuser and watches the nearest player, the runes orbiting it. Infusing
 * works as the plain infuser's, with the allay's voice over the charge.
 */
public class ModInfuserEntity extends InfuserBaseEntity {
    /** Where the allay holds a mod, and the middle of where it drifts: its feet this far above the block. */
    public static final double HOME_HEIGHT = 1.0;
    public static final double FETCH_RANGE = 3.0;
    /** While infusing, the mod floats this far above where the allay holds it (over its head). */
    public static final double OVER_HEAD = 1.0;
    /** Where the allay's raised hands are, from its feet: out to each side, up, and back as it leans. */
    private static final double HAND_OUT = 0.25, HAND_UP = 0.5, HAND_BACK = 0.1;
    /** An allay this close to an empty one is pulled in and tethered. */
    public static final double TETHER_RANGE = 3.0;
    /** Idle, the allay turns to face a player this close. */
    private static final double WATCH_RANGE = 3.0;
    private static final String ALLAY_TAG = "Allay";
    private static final String VEX_TAG = "Vex", VEX_WEAKENED_TAG = "VexWeakened", CONVERT_START_TAG = "ConvertStart";
    /** How long a weakened vex, given an amethyst shard, takes to become an allay: 1 to 2 minutes, picked at random. */
    public static final int MIN_CONVERT_TICKS = 20 * 60, MAX_CONVERT_TICKS = 20 * 120;
    private static final String CONVERT_TICKS_TAG = "ConvertTicks";
    private static final String PULLING_TAG = "Pulling";
    private static final String GATHER_START_TAG = "GatherStart", GATHER_PLAYER_TAG = "GatherPlayer",
            GATHER_TOTAL_TAG = "GatherTotal", GATHER_DRAINED_TAG = "GatherDrained";
    /**
     * The first stage of an infusion: the allay, mod in hand, draws the player's experience into itself down a bolt
     * of lightning for this long. Then the infusion proper starts: the mod rises over its head and the experience
     * runs on up into it.
     */
    public static final int GATHER_TICKS = 40;
    /** A player collects an experience orb at most this often (Player#takeXpDelay). */
    public static final int ORB_PICKUP_TICKS = 2;
    /**
     * The conduit's zap through the first stage: once every ZAP_EVERY ticks, its volume swelling from ZAP_QUIET to
     * ZAP_LOUD and back once every ZAP_WAVE_TICKS.
     */
    private static final int ZAP_EVERY = 3, ZAP_WAVE_TICKS = 20;
    private static final float ZAP_QUIET = 0.05F, ZAP_LOUD = 0.6F;
    /** The zaps' pitch, climbing from low to high over the stage. */
    private static final float ZAP_PITCH_LOW = 1.4F, ZAP_PITCH_HIGH = 1.8F;
    /** How long the zaps die away for once the first stage ends, the same as the laser's fade. */
    private static final int ZAP_FADE_TICKS = 15;
    /** The zaps fade in over this long at the start of the first stage. */
    private static final int ZAP_FADE_IN_TICKS = 10;
    /**
     * The second stage, from its start: the mod rises over the allay's head and settles by SETTLE_TICKS, when the
     * allay yearns; a second and a half after the yearn ends, with the beacon's charge rising into it, the runes burst
     * out of the middle of the mod (with the power-select and chime), hang a moment drifting outward and rush back in
     * as the plain infuser's do, striking the mod as the enchanting sound plays. Then the mod drops.
     */
    public static final int SETTLE_TICKS = 12;
    /** The allay's yearn is heard for 2.2 to 2.4 seconds (each file trails off into silence): its middle. */
    private static final int YEARN_TICKS = 47;
    /** A second and a half of quiet after the yearn before the runes burst out. */
    private static final int AFTER_YEARN_TICKS = 30;
    public static final int BURST_AT = SETTLE_TICKS + YEARN_TICKS + AFTER_YEARN_TICKS;
    /** The beacon's power-up is 2.27 seconds of sound at normal pitch: this stretches it over the stage to the burst. */
    private static final float STAGE_BEACON_PITCH = 2.27F * 20.0F / BURST_AT;
    private static final String CHARGE_START_TAG = "ChargeStart";
    /**
     * Fetching, it flies as the tainted transmuter's skull does: speeding up to FLY_SPEED blocks a tick, slowing as
     * it closes in. The server works out from the same rule when it gets there.
     */
    private static final double FLY_SPEED = 0.15, FLY_ACCEL = 0.015;
    /** Idle, it hovers this far above where it holds a mod (level with it). */
    private static final double IDLE_RAISE = 0.0;
    private static final String FETCH_TAG = "FetchTarget";
    private static final String TREASURE_TAG = "Treasure";
    /**
     * The shiny things an allay picks up and keeps hold of, from least to most valuable: it only ever trades up, so
     * with gold in hand it will still go for a diamond, but not for more gold or for coal.
     */
    private static final java.util.Map<net.minecraft.world.item.Item, Integer> TREASURE_VALUE = treasureValues();

    private static java.util.Map<net.minecraft.world.item.Item, Integer> treasureValues() {
        java.util.Map<net.minecraft.world.item.Item, Integer> values = new java.util.HashMap<>();
        net.minecraft.world.item.Item[][] tiers = {
                {net.minecraft.world.item.Items.COAL, net.minecraft.world.item.Items.CHARCOAL,
                        net.minecraft.world.item.Items.REDSTONE, net.minecraft.world.item.Items.GLOWSTONE_DUST,
                        net.minecraft.world.item.Items.IRON_NUGGET, net.minecraft.world.item.Items.RAW_COPPER},
                {net.minecraft.world.item.Items.LAPIS_LAZULI, net.minecraft.world.item.Items.QUARTZ,
                        net.minecraft.world.item.Items.AMETHYST_SHARD, net.minecraft.world.item.Items.GOLD_NUGGET,
                        net.minecraft.world.item.Items.COPPER_INGOT},
                {net.minecraft.world.item.Items.RAW_IRON, net.minecraft.world.item.Items.RAW_GOLD},
                {net.minecraft.world.item.Items.IRON_INGOT},
                {net.minecraft.world.item.Items.GOLD_INGOT},
                {net.minecraft.world.item.Items.EMERALD},
                {net.minecraft.world.item.Items.DIAMOND},
                {net.minecraft.world.item.Items.NETHERITE_SCRAP},
                {net.minecraft.world.item.Items.NETHERITE_INGOT}};
        for (int value = 0; value < tiers.length; value++) {
            for (net.minecraft.world.item.Item item : tiers[value]) values.put(item, value + 1);
        }
        return values;
    }

    /** How valuable a treasure is (0 for anything that isn't one). */
    public static int treasureValue(ItemStack stack) {
        return stack.isEmpty() ? 0 : TREASURE_VALUE.getOrDefault(stack.getItem(), 0);
    }
    private static final String FETCH_DUE_TAG = "FetchDue";
    private static final String REFUSE_TAG = "RefuseStart";
    /** How long the allay shakes its head at a mod it won't infuse, before dropping it. */
    public static final int SHAKE_TICKS = 24;
    /** How long the allay holds the infused mod before handing it over. */
    private static final int GIVE_TICKS = 20;
    private static final String GIVE_TAG = "GiveStart";
    /** Idle, it hovers, bobbing this far up and down, once every BOB_TICKS; it eases back there after fetching. */
    private static final double BOB_HEIGHT = 0.12;
    private static final float BOB_TICKS = 60.0F;
    private static final double HOVER_PULL = 0.03, HOVER_DRAG = 0.8;
    /** Mods the infuser pops out once infused: never fetched straight back. */
    public static final String POPPED_TAG = FunkysEnchants.MODID + ":allay_infused";

    // The tethered allay, as saved by the entity, so it comes back as it was when the infuser is broken; empty when
    // there's none. The client only needs to know whether there is one.
    private CompoundTag allay = new CompoundTag();
    private boolean hasAllay;
    // A vex caught on the tether instead, as saved by the entity: it won't infuse, but a Potion of Weakness and then an
    // amethyst shard purify it into an allay, as a zombie villager is cured. Weakened and converting are synced
    private CompoundTag vex = new CompoundTag();
    private boolean hasVex, vexWeakened;
    private long convertStart;
    // How long this purification takes (picked when it starts)
    private int convertTicks = MIN_CONVERT_TICKS;
    // An allay being pulled in (its entity id, -1 for none), and how fast; the id is synced for the tether
    private int pulling = -1;
    private double pullSpeed;
    // The first stage: when it started (0 when it isn't under way) and whose experience it's drawing, both synced for
    // the lightning; and how many points it's to take and has taken (server)
    private long gatherStart;
    @javax.annotation.Nullable
    private java.util.UUID gatherPlayer;
    private long gatherTotal, gatherDrained;
    // When the second stage actually began (its timeline starts part way through); synced for the animations
    private long chargeStart;
    // The item the allay is flying to, and the game time it gets there; synced so the client flies it the same way
    private int fetchTarget = -1;
    // The shiny thing the allay has picked up and is keeping hold of (one), or empty; synced so it's drawn in its hands
    private ItemStack treasure = ItemStack.EMPTY;
    private long fetchDue;
    // The game time the allay started shaking its head, or 0; synced so the client can draw it
    private long refuseStart;
    // Who asked, to throw the mod back to (server only)
    @javax.annotation.Nullable
    private java.util.UUID refusedPlayer;
    // When it got the infused mod back, to hand over, and who to (server only; the time is saved)
    private long giveStart;
    @javax.annotation.Nullable
    private java.util.UUID givePlayer;

    // ---- client-side flight ----
    public Vec3 allayPos = new Vec3(0.5, HOME_HEIGHT, 0.5);
    public Vec3 oAllayPos = allayPos;
    private Vec3 allayVelocity = Vec3.ZERO;
    private double flySpeed;
    /** How it looks about when it has nothing to do. */
    private final IdleGaze gaze = new IdleGaze();
    public float allayYaw, oAllayYaw, allayPitch, oAllayPitch;

    public ModInfuserEntity(BlockPos pos, BlockState blockState) {
        super(FunkysEnchants.MOD_INFUSER_BE.get(), pos, blockState);
    }

    /** The game time the allay got the infused mod back, to hand over shortly, or 0. */
    public long getGiveStart() {
        return giveStart;
    }

    /** The game time the allay started drawing a player's experience, before infusing, or 0. */
    public long getGatherStart() {
        return gatherStart;
    }

    /** The player whose experience the allay is drawing, if they're in this level. */
    @javax.annotation.Nullable
    public Player getGatherPlayer() {
        return level != null && gatherPlayer != null ? level.getPlayerByUUID(gatherPlayer) : null;
    }

    /** The game time the second stage began (the mod starting to rise over its head). */
    public long getChargeStart() {
        return chargeStart;
    }

    /** Whether an allay is tethered to it. */
    public boolean hasAllay() {
        return hasAllay;
    }

    /** Whether a vex is caught on the tether. */
    public boolean hasVex() {
        return hasVex;
    }

    /** An allay or a vex: something hovering over it on the tether. */
    public boolean hasCreature() {
        return hasAllay || hasVex;
    }

    /** Whether its vex has been given a Potion of Weakness, ready for an amethyst shard. */
    public boolean isVexWeakened() {
        return vexWeakened;
    }

    /** The game time its weakened vex started turning into an allay, or 0. */
    public long getConvertStart() {
        return convertStart;
    }

    /** An amethyst shard, once its vex is weakened and not yet converting: anything else is used as usual. */
    public boolean vexUses(ItemStack stack) {
        return hasVex && vexWeakened && convertStart <= 0 && stack.is(net.minecraft.world.item.Items.AMETHYST_SHARD);
    }

    /** Whether a potion carries Weakness. */
    public static boolean hasWeakness(net.minecraft.world.item.alchemy.PotionContents contents) {
        for (net.minecraft.world.effect.MobEffectInstance effect : contents.getAllEffects()) {
            if (effect.getEffect().value() == net.minecraft.world.effect.MobEffects.WEAKNESS.value()) return true;
        }
        return false;
    }

    /** Where the vex hovers, in the world. */
    public Vec3 vexPosition() {
        return Vec3.atLowerCornerOf(worldPosition).add(home()).add(0.0, 0.4, 0.0);
    }

    /**
     * Struck by a splash Potion of Weakness, or standing in a lingering one's cloud (see VexPurification): the vex is
     * weakened, ready for an amethyst shard. Returns whether it was.
     */
    public boolean weakenVex() {
        if (level == null || !hasVex || vexWeakened || convertStart > 0) return false;
        vexWeakened = true;
        level.playSound(null, worldPosition, SoundEvents.VEX_HURT, SoundSource.BLOCKS, 1.0F, 0.8F);
        vexParticles(net.minecraft.core.particles.ParticleTypes.WITCH, 15);
        sync();
        return true;
    }

    /** A lingering Potion of Weakness's cloud over the vex or the infuser weakens the vex. */
    private void tickWeakeningClouds(Level level) {
        if (!hasVex || vexWeakened || convertStart > 0 || level.getGameTime() % 5 != 0) return;
        Vec3 base = Vec3.atCenterOf(worldPosition);
        for (net.minecraft.world.entity.AreaEffectCloud cloud : level.getEntitiesOfClass(
                net.minecraft.world.entity.AreaEffectCloud.class, new AABB(worldPosition).inflate(8.0))) {
            if (cloud.isWaiting() || !hasWeakness(cloud.potionContents)) continue;
            if (VexPurification.cloudTouches(cloud, base, 0.5) || VexPurification.cloudTouches(cloud, vexPosition(), 0.4)) {
                weakenVex();
                return;
            }
        }
    }

    /** An amethyst shard on its weakened vex starts turning it into an allay (server side; see {@link #vexUses}). */
    public void useOnVex(Player player, net.minecraft.world.InteractionHand hand, ItemStack stack) {
        if (level == null || !vexUses(stack)) return;
        stack.consume(1, player);
        convertStart = level.getGameTime();
        convertTicks = Mth.randomBetweenInclusive(level.getRandom(), MIN_CONVERT_TICKS, MAX_CONVERT_TICKS);
        level.playSound(null, worldPosition, SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.BLOCKS, 1.0F, 1.4F);
        level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.0F, 1.0F);
        sync();
    }

    // ---- naming the allay or vex with a name tag ----

    // The keys a mob saves its name, and its staying put, under: the creature is kept as it saved itself, so its name
    // goes with it when it's freed (and from a vex to the allay it's purified into, see tickConvert)
    private static final String CUSTOM_NAME_TAG = "CustomName", PERSISTENCE_TAG = "PersistenceRequired";
    // The name last read from the creature's saved data, so it isn't parsed again every frame
    @javax.annotation.Nullable
    private String creatureNameJson;
    @javax.annotation.Nullable
    private net.minecraft.network.chat.Component creatureName;

    /** Whether a name tag with a name on it can name the allay or vex on it. */
    public boolean nameTagUses(ItemStack stack) {
        return hasCreature() && stack.is(net.minecraft.world.item.Items.NAME_TAG)
                && stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
    }

    /**
     * Names the allay or vex after the name tag, as a name tag names a mob (it won't despawn once it's freed either),
     * using up the tag unless in creative (server side; see {@link #nameTagUses}).
     */
    public void applyNameTag(Player player, ItemStack tag) {
        net.minecraft.network.chat.Component name = tag.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
        if (level == null || name == null || !hasCreature()) return;
        CompoundTag creature = hasAllay ? allay : vex;
        creature.putString(CUSTOM_NAME_TAG,
                net.minecraft.network.chat.Component.Serializer.toJson(name, level.registryAccess()));
        creature.putBoolean(PERSISTENCE_TAG, true);
        tag.consume(1, player);
        sync();
    }

    /** The allay's or vex's name, if it has one, for showing over it. */
    @javax.annotation.Nullable
    public net.minecraft.network.chat.Component getCreatureName() {
        if (!hasCreature() || level == null) return null;
        String json = (hasAllay ? allay : vex).getString(CUSTOM_NAME_TAG);
        if (json.isEmpty()) return null;
        if (!json.equals(creatureNameJson)) {
            creatureNameJson = json;
            try {
                creatureName = net.minecraft.network.chat.Component.Serializer.fromJson(json, level.registryAccess());
            } catch (Exception e) {
                creatureName = null;
            }
        }
        return creatureName;
    }

    /** Particles round where the vex hovers (server side, seen by everyone nearby). */
    private void vexParticles(net.minecraft.core.particles.ParticleOptions particle, int count) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) return;
        Vec3 at = Vec3.atLowerCornerOf(worldPosition).add(home()).add(0.0, 0.4, 0.0);
        serverLevel.sendParticles(particle, at.x, at.y, at.z, count, 0.25, 0.3, 0.25, 0.02);
    }

    /** Turning a vex into an allay: sparkles as it goes, then the vex is gone and an allay is tethered in its place. */
    private void tickConvert(Level level) {
        if (convertStart <= 0) return;
        long t = level.getGameTime() - convertStart;
        if (t % 4 == 0) vexParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, 3);
        if (t < convertTicks) return;
        Allay made = EntityType.ALLAY.create(level);
        if (made == null) return;
        // It keeps the vex's name, if it had one
        Vex old = EntityType.VEX.create(level);
        if (old != null) {
            old.load(vex);
            if (old.hasCustomName()) made.setCustomName(old.getCustomName());
            old.discard();
        }
        allay = made.saveWithoutId(new CompoundTag());
        made.discard();
        hasAllay = true;
        hasVex = vexWeakened = false;
        vex = new CompoundTag();
        convertStart = 0;
        vexParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, 20);
        level.playSound(null, worldPosition, SoundEvents.ALLAY_AMBIENT_WITH_ITEM, SoundSource.BLOCKS, 1.0F, 1.0F);
        level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 1.0F);
        sync();
    }

    /** The allay or vex being pulled in, or -1. */
    public int getPulling() {
        return pulling;
    }

    /** The game time the allay started shaking its head at a mod it won't infuse, or 0. */
    public long getRefuseStart() {
        return refuseStart;
    }

    /** The shiny thing the allay is keeping hold of, or empty. */
    public ItemStack getTreasure() {
        return treasure;
    }

    /** Its mod, or the treasure it keeps hold of. */
    @Override
    public boolean hasContents() {
        return super.hasContents() || !treasure.isEmpty();
    }

    /** Given a mod, the allay swaps it for the treasure in its hands: the treasure goes back to the player. */
    @Override
    public ItemStack takeOther() {
        ItemStack given = treasure;
        treasure = ItemStack.EMPTY;
        return given;
    }

    /** With no mod in it, a sneak-click with an empty hand takes back the treasure the allay is holding. */
    @Override
    public void remove(Player player) {
        if (!getMod().isEmpty() || treasure.isEmpty() || level == null) {
            super.remove(player);
            return;
        }
        ItemStack given = treasure;
        treasure = ItemStack.EMPTY;
        if (!player.getInventory().add(given)) player.drop(given, false);
        playRemoveSound();
        sync();
    }

    /** The item entity the allay is flying to, or -1. */
    public int getFetchTarget() {
        return fetchTarget;
    }

    /** Where the allay holds a mod, right above the infuser, relative to the block. */
    public static Vec3 home() {
        return new Vec3(0.5, HOME_HEIGHT, 0.5);
    }

    /** Where the allay hovers when it has nothing to do. */
    private static Vec3 idleCenter() {
        return home().add(0.0, IDLE_RAISE, 0.0);
    }

    /** The next tick's speed, flying as the transmuter's skull does, {@code distance} blocks from where it's going. */
    private static double nextSpeed(double speed, double distance) {
        return Math.min(Math.min(speed + FLY_ACCEL, FLY_SPEED), Math.sqrt(2.0 * FLY_ACCEL * distance) + 0.02);
    }

    /** How many ticks it takes to fly this far from a standstill. */
    private static int ticksToFly(double distance) {
        double speed = 0.0;
        int ticks = 0;
        while (distance > 0.05 && ticks < 200) {
            speed = nextSpeed(speed, distance);
            distance -= Math.min(speed, distance);
            ticks++;
        }
        return ticks;
    }

    /** Infusing counts from the allay drawing the experience in, its first stage. */
    @Override
    public int comparatorSignal() {
        return gatherStart > 0 ? ACTIVE_SIGNAL : super.comparatorSignal();
    }

    // ---- fetching (server side) ----

    public static void serverTickAllay(Level level, BlockPos pos, BlockState state, ModInfuserEntity infuser) {
        // Switched off: its allay does nothing and nothing infuses
        if (!net.funky_nightshade.funkysenchants.FunkysConfig.INFUSER_ENABLED.get()) return;
        infuser.tickTether(level, pos);
        infuser.tickWeakeningClouds(level);
        infuser.tickStruggle(level);
        infuser.tickVexAttack(level);
        infuser.tickConvert(level);
        infuser.tickGather(level, pos);
        infuser.tickRefuse(level);
        infuser.tickGive(level);
        infuser.tickFetch(level, pos);
        InfuserBaseEntity.serverTick(level, pos, state, infuser);
    }

    // ---- tethering (server side) ----

    /** Something the tether reels in: an allay, or a vex. */
    public static boolean isTetherable(net.minecraft.world.entity.Entity entity) {
        return entity instanceof Allay || entity instanceof Vex;
    }

    /**
     * Empty, it reels in an allay or vex that strays close enough, along the tether, and keeps it. Not while it's
     * displaying a mod: one put on display mid-pull lets go of what it was reeling in.
     */
    private void tickTether(Level level, BlockPos pos) {
        if (hasCreature()) return;
        if (!getMod().isEmpty()) {
            if (pulling >= 0) {
                pulling = -1;
                sync();
            }
            return;
        }
        if (onCatchCooldown(level)) return;
        Vec3 home = Vec3.atLowerCornerOf(pos).add(home());
        if (pulling >= 0) {
            if (!(level.getEntity(pulling) instanceof net.minecraft.world.entity.Mob caught) || !isTetherable(caught)
                    || !caught.isAlive()) {
                pulling = -1;
                sync();
                return;
            }
            // Drawn in at the transmuter skull's pace, its own flight overruled
            Vec3 to = home.subtract(caught.position());
            double distance = to.length();
            pullSpeed = nextSpeed(pullSpeed, distance);
            Vec3 step = distance < 1.0E-4 ? Vec3.ZERO : to.scale(Math.min(pullSpeed, distance) / distance);
            caught.setDeltaMovement(Vec3.ZERO);
            caught.setPos(caught.position().add(step));
            if (distance - step.length() < 0.1) {
                if (caught instanceof Vex caughtVex) tetherVex(level, caughtVex);
                else if (caught instanceof Allay caughtAllay) tether(level, caughtAllay);
            }
            return;
        }
        if (level.getGameTime() % 10 != 0) return;
        for (net.minecraft.world.entity.Mob near : level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                new AABB(home, home).inflate(TETHER_RANGE), ModInfuserEntity::isTetherable)) {
            if (near.isAlive() && !near.isPassenger() && near.position().distanceTo(home) <= TETHER_RANGE) {
                pulling = near.getId();
                pullSpeed = 0.0;
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.0F, 1.2F);
                sync();
                return;
            }
        }
    }

    /** Takes the allay in: it's kept (as saved) and drawn as part of the infuser from now on. */
    private void tether(Level level, Allay caught) {
        // It lets go of whatever it was carrying for someone
        ItemStack held = caught.getMainHandItem();
        if (!held.isEmpty()) {
            caught.spawnAtLocation(held.copy());
            caught.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        for (ItemStack stored : caught.getInventory().removeAllItems()) {
            if (!stored.isEmpty()) caught.spawnAtLocation(stored);
        }
        allay = caught.saveWithoutId(new CompoundTag());
        hasAllay = true;
        pulling = -1;
        caught.discard();
        level.playSound(null, worldPosition, SoundEvents.ALLAY_ITEM_TAKEN, SoundSource.BLOCKS, 1.0F, 1.0F);
        level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 1.0F);
        sync();
    }

    /** Takes a vex in: kept (as saved, sword and all), hovering over the infuser, until it's purified or set free. */
    private void tetherVex(Level level, Vex caught) {
        vex = caught.saveWithoutId(new CompoundTag());
        hasVex = true;
        vexWeakened = false;
        convertStart = 0;
        pulling = -1;
        caught.discard();
        level.playSound(null, worldPosition, SoundEvents.VEX_CHARGE, SoundSource.BLOCKS, 1.0F, 1.0F);
        level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 0.8F);
        sync();
    }

    /** Broken with a vex on it: the vex goes free, as it was (a purification under way is lost). */
    private void freeVex(net.minecraft.server.level.ServerLevel serverLevel) {
        freeVex(serverLevel, Vec3.atLowerCornerOf(worldPosition).add(home()), Vec3.ZERO, null);
    }

    /** Lets the vex go at {@code at}, flying off with {@code motion}, and going for {@code target} if there is one. */
    @javax.annotation.Nullable
    private Vex freeVex(net.minecraft.server.level.ServerLevel serverLevel, Vec3 at, Vec3 motion,
                        @javax.annotation.Nullable Player target) {
        Vex freed = EntityType.VEX.create(serverLevel);
        if (freed != null) {
            freed.load(vex);
            freed.moveTo(at.x, at.y, at.z, freed.getYRot(), freed.getXRot());
            freed.setDeltaMovement(motion);
            if (target != null && !target.getAbilities().invulnerable) freed.setTarget(target);
            serverLevel.addFreshEntity(freed);
        }
        hasVex = vexWeakened = false;
        vex = new CompoundTag();
        convertStart = 0;
        struggleStart = nextStruggle = 0;
        struggleTarget = null;
        return freed;
    }

    // ---- a caught vex struggling to get free (server side; the lunge is drawn by fly) ----

    /**
     * A caught vex that hasn't been weakened strains at the tether every 10 to 20 seconds: lunging at a player
     * nearby, or pulling away from the infuser. At the full stretch of each it has a 30% chance of breaking free;
     * the infuser then can't catch anything for 10 seconds.
     */
    private static final int STRUGGLE_MIN_TICKS = 200, STRUGGLE_MAX_TICKS = 400;
    /**
     * One struggle: it pushes out for STRUGGLE_OUT_TICKS, slowing hard as the tether goes taut; strains there,
     * trembling, until STRUGGLE_PEAK (when it breaks free, or doesn't); then is drawn back in by STRUGGLE_TICKS.
     */
    private static final int STRUGGLE_OUT_TICKS = 30, STRUGGLE_PEAK = 42;
    public static final int STRUGGLE_TICKS = 60;
    /** How far it gets along the tether at full stretch. */
    private static final double STRUGGLE_REACH = 2.5;
    /** A lunge goes for a player this close, if there is one (half the time). */
    private static final double STRUGGLE_ATTACK_RANGE = 6.0;
    /** A player this close to the tip of a lunge at full stretch is hit, as the vex would hit them. */
    private static final double STRUGGLE_HIT_RANGE = 1.2;
    private static final float ESCAPE_CHANCE = 0.3F;
    /** After a vex breaks free, the infuser can't catch anything for this long. */
    private static final int RECAPTURE_COOLDOWN_TICKS = 200;
    private static final String NEXT_STRUGGLE_TAG = "NextStruggle", STRUGGLE_START_TAG = "StruggleStart",
            STRUGGLE_DIR_TAG = "StruggleDir", CATCH_COOLDOWN_TAG = "CatchCooldownUntil";

    // When it next struggles (server), and the lunge under way: when it started (0 for none) and which way it goes,
    // both synced to draw it; and who it's going for, if anyone (server)
    private long nextStruggle, struggleStart;
    private Vec3 struggleDir = Vec3.ZERO;
    @javax.annotation.Nullable
    private java.util.UUID struggleTarget;
    // The game time it can catch something again, after a vex broke free
    private long catchCooldownUntil;

    /**
     * How far along the tether it is, from 0 to 1 (full stretch), {@code t} ticks into a struggle: pushing out and
     * slowing to a crawl as it nears the limit (cubic ease-out), straining against it, then eased back in.
     */
    public static float struggleReach(float t) {
        if (t <= 0.0F) return 0.0F;
        if (t < STRUGGLE_OUT_TICKS) {
            float left = 1.0F - t / STRUGGLE_OUT_TICKS;
            return 1.0F - left * left * left;
        }
        // Straining at the limit: tugging a little out and back as it fights the tether
        if (t < STRUGGLE_PEAK) return 1.0F - 0.04F * (0.5F - 0.5F * Mth.cos((t - STRUGGLE_OUT_TICKS) * 1.6F));
        float back = Math.min(1.0F, (t - STRUGGLE_PEAK) / (STRUGGLE_TICKS - STRUGGLE_PEAK));
        return 1.0F - back * back * (3.0F - 2.0F * back);
    }

    /** How hard it trembles, from 0 to 1: building as the tether goes taut, worst while it strains, easing going back. */
    public static float struggleTremble(float t) {
        if (t < STRUGGLE_OUT_TICKS) return struggleReach(t) * struggleReach(t);
        if (t < STRUGGLE_PEAK) return 1.0F;
        return struggleReach(t);
    }

    private void tickStruggle(Level level) {
        if (!hasVex || vexWeakened || convertStart > 0
                || !(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            struggleStart = nextStruggle = 0;
            return;
        }
        long now = level.getGameTime();
        if (nextStruggle <= 0) {
            nextStruggle = now + Mth.randomBetweenInclusive(level.random, STRUGGLE_MIN_TICKS, STRUGGLE_MAX_TICKS);
            setChanged();
        }
        if (struggleStart > 0) {
            long t = now - struggleStart;
            if (t == STRUGGLE_PEAK) atFullStretch(serverLevel);
            else if (t >= STRUGGLE_TICKS) {
                struggleStart = 0;
                struggleTarget = null;
                sync();
            }
            return;
        }
        if (now < nextStruggle) return;
        nextStruggle = now + Mth.randomBetweenInclusive(level.random, STRUGGLE_MIN_TICKS, STRUGGLE_MAX_TICKS);
        Vec3 home = Vec3.atLowerCornerOf(worldPosition).add(home());
        // Half the time it goes for a player close by; otherwise it pulls away from the infuser, any way but down
        Player near = level.getNearestPlayer(home.x, home.y, home.z, STRUGGLE_ATTACK_RANGE,
                net.minecraft.world.entity.EntitySelector.NO_CREATIVE_OR_SPECTATOR);
        if (near != null && level.random.nextBoolean()) {
            struggleDir = near.getEyePosition().subtract(home.add(0.0, 0.4, 0.0)).normalize();
            struggleTarget = near.getUUID();
        } else {
            float angle = level.random.nextFloat() * Mth.TWO_PI;
            struggleDir = new Vec3(Mth.cos(angle), 0.2 + level.random.nextDouble() * 0.5, Mth.sin(angle)).normalize();
            struggleTarget = null;
        }
        struggleStart = now;
        level.playSound(null, worldPosition, SoundEvents.VEX_CHARGE, SoundSource.HOSTILE, 1.0F, 1.0F);
        sync();
    }

    /** Full stretch: it breaks free (three times in ten), or strikes at whoever it went for and is yanked back. */
    private void atFullStretch(net.minecraft.server.level.ServerLevel level) {
        Vec3 tip = Vec3.atLowerCornerOf(worldPosition).add(home()).add(struggleDir.scale(STRUGGLE_REACH));
        Player target = struggleTarget == null ? null : level.getPlayerByUUID(struggleTarget);
        if (level.random.nextFloat() < ESCAPE_CHANCE) {
            freeVex(level, tip, struggleDir.scale(0.5), target);
            catchCooldownUntil = level.getGameTime() + RECAPTURE_COOLDOWN_TICKS;
            level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 1.0F, 0.8F);
            level.playSound(null, tip.x, tip.y, tip.z, SoundEvents.VEX_AMBIENT, SoundSource.HOSTILE, 1.0F, 1.0F);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, tip.x, tip.y + 0.4, tip.z,
                    12, 0.2, 0.2, 0.2, 0.1);
            sync();
            return;
        }
        if (target != null && target.isAlive()
                && target.getBoundingBox().inflate(STRUGGLE_HIT_RANGE).contains(tip.add(0.0, 0.4, 0.0))) {
            vexStrikes(level, tip, target);
            if (!hasVex) return;
        }
        // Yanked back by the tether
        level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.BLOCKS, 1.0F, 0.7F);
    }

    // ---- fighting the caught vex (server side) ----

    /** A caught vex strikes at a player in reach at most this often, as a vex does. */
    private static final int VEX_ATTACK_TICKS = 20;
    /** After a hit, it can't be hurt again for this long (a mob's invulnerability after a hit). */
    private static final int VEX_HURT_TICKS = 10;
    private static final String VEX_HURT_TAG = "VexHurtAt", VEX_ATTACK_TAG = "VexAttackAt";
    // When it was last hurt and last struck (synced, to flash it red and draw it charging); when it can strike next
    private long vexHurtAt, vexAttackAt, nextVexAttack;

    public long getVexHurtAt() {
        return vexHurtAt;
    }

    public long getVexAttackAt() {
        return vexAttackAt;
    }

    /**
     * The caught vex as a real vex, made from what's saved, standing at {@code at}: never added to the level, just
     * used for a moment to fight with, then saved back with {@link #storeVex}. So its health is its own, and goes with
     * it when it's caught and when it's freed.
     */
    @javax.annotation.Nullable
    private Vex loadVex(net.minecraft.server.level.ServerLevel level, Vec3 at) {
        if (!hasVex) return null;
        Vex loaded = EntityType.VEX.create(level);
        if (loaded == null) return null;
        loaded.load(vex);
        loaded.moveTo(at.x, at.y, at.z, loaded.getYRot(), loaded.getXRot());
        return loaded;
    }

    /** Saves the vex back after a fight, or, if it died, it's gone: its experience and loot drop where it was. */
    private void storeVex(net.minecraft.server.level.ServerLevel level, Vex fought,
                          @javax.annotation.Nullable Player killer) {
        if (!fought.isDeadOrDying()) {
            vex = fought.saveWithoutId(new CompoundTag());
            fought.discard();
            setChanged();
            return;
        }
        Vec3 at = fought.position();
        if (killer != null) {
            net.minecraft.world.entity.ExperienceOrb.award(level, at, fought.getExperienceReward(level, killer));
        }
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, at.x, at.y + 0.4, at.z, 10,
                0.2, 0.2, 0.2, 0.02);
        fought.discard();
        hasVex = vexWeakened = false;
        vex = new CompoundTag();
        convertStart = 0;
        struggleStart = nextStruggle = 0;
        struggleTarget = null;
        sync();
    }

    /** The vex, at {@code at}, hits {@code target} as a vex does (its own damage, sword and all). */
    private void vexStrikes(net.minecraft.server.level.ServerLevel level, Vec3 at, Player target) {
        Vex striking = loadVex(level, at);
        if (striking == null) return;
        striking.doHurtTarget(target);
        // It was only here for a moment: nothing should go after it, or remember it
        if (target.getLastHurtByMob() == striking) target.setLastHurtByMob(null);
        vexAttackAt = level.getGameTime();
        // (thorns can hurt it back)
        storeVex(level, striking, target);
        sync();
    }

    /** Hovering in place, it strikes at any player in its reach, once a second, until it's weakened. */
    private void tickVexAttack(Level level) {
        if (!hasVex || vexWeakened || convertStart > 0 || struggleStart > 0
                || !(level instanceof net.minecraft.server.level.ServerLevel serverLevel)
                || level.getGameTime() < nextVexAttack) return;
        Vec3 at = Vec3.atLowerCornerOf(worldPosition).add(home());
        Vex reaching = loadVex(serverLevel, at);
        if (reaching == null) return;
        Player target = null;
        for (Player player : level.getEntitiesOfClass(Player.class, new AABB(at, at).inflate(3.0),
                net.minecraft.world.entity.EntitySelector.NO_CREATIVE_OR_SPECTATOR)) {
            if (player.isAlive() && reaching.isWithinMeleeAttackRange(player)) {
                target = player;
                break;
            }
        }
        reaching.discard();
        if (target == null) return;
        nextVexAttack = level.getGameTime() + VEX_ATTACK_TICKS;
        vexStrikes(serverLevel, at, target);
    }

    /** A player hitting the caught vex: their attack lands on it as on any mob, and it keeps what it's left with. */
    public void attackVex(net.minecraft.server.level.ServerPlayer player) {
        if (!hasVex || !(level instanceof net.minecraft.server.level.ServerLevel serverLevel)
                || serverLevel.getGameTime() - vexHurtAt < VEX_HURT_TICKS) return;
        Vex hit = loadVex(serverLevel, Vec3.atLowerCornerOf(worldPosition).add(allayPosForServer()));
        if (hit == null) return;
        float before = hit.getHealth();
        player.attack(hit);
        // Nothing should go after it once it's back on the tether (the player's wolves, say)
        if (player.getLastHurtMob() == hit) player.setLastHurtMob(null);
        if (hit.getHealth() < before) vexHurtAt = serverLevel.getGameTime();
        storeVex(serverLevel, hit, player);
        sync();
    }

    /** Where the vex is, relative to the block, as far as the server knows: home, or out along a lunge. */
    private Vec3 allayPosForServer() {
        if (struggleStart > 0 && level != null) {
            float t = level.getGameTime() - struggleStart;
            if (t < STRUGGLE_TICKS) return home().add(struggleDir.scale(STRUGGLE_REACH * struggleReach(t)));
        }
        return home();
    }

    /** Whether its vex is lunging at the tether right now. */
    public boolean isStruggling() {
        return hasVex && struggleStart > 0 && level != null && level.getGameTime() - struggleStart < STRUGGLE_TICKS;
    }

    /** Whether it's still getting over a vex breaking free, and can't catch anything yet. */
    private boolean onCatchCooldown(Level level) {
        return level.getGameTime() < catchCooldownUntil;
    }

    /** Broken: the mod drops as usual, and the allay goes free, as it was. */
    @Override
    public void dropContents() {
        // The freed allay keeps hold of whatever was in its hands: the mod if it had one, otherwise its treasure (the
        // other drops as usual)
        ItemStack inHand = ItemStack.EMPTY;
        if (hasAllay && level != null && !level.isClientSide) {
            if (!getMod().isEmpty()) {
                inHand = getMod();
                clearMod();
            } else {
                inHand = treasure;
                treasure = ItemStack.EMPTY;
            }
        }
        super.dropContents();
        if (level != null && !level.isClientSide) dropTreasure(level);
        if (gatherStart > 0) interruptGather(null);
        if (hasVex && level instanceof net.minecraft.server.level.ServerLevel vexLevel) freeVex(vexLevel);
        if (!hasAllay || !(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) return;
        Allay freed = EntityType.ALLAY.create(serverLevel);
        if (freed != null) {
            freed.load(allay);
            Vec3 at = Vec3.atLowerCornerOf(worldPosition).add(home());
            freed.moveTo(at.x, at.y, at.z, freed.getYRot(), freed.getXRot());
            freed.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, inHand);
            serverLevel.addFreshEntity(freed);
        } else if (!inHand.isEmpty()) {
            net.minecraft.world.Containers.dropItemStack(serverLevel, worldPosition.getX() + 0.5,
                    worldPosition.getY() + 1.0, worldPosition.getZ() + 0.5, inHand);
        }
        hasAllay = false;
        allay = new CompoundTag();
    }

    // ---- the first stage: drawing the experience (server side) ----

    /** With an allay, an infusion starts with the allay drawing the experience in, the mod still in its hands. */
    @Override
    protected void beginInfusion(Player player, long points) {
        if (!hasAllay || level == null) {
            super.beginInfusion(player, points);
            return;
        }
        gatherStart = level.getGameTime();
        gatherPlayer = player.getUUID();
        gatherTotal = points;
        gatherDrained = 0;
        sync();
    }

    /**
     * With an allay it infuses; with nothing tethered it's a display stand, holding a mod over the shaft with the
     * runes orbiting it (as the old plain infuser did) but never infusing it. A caught vex won't let it be used.
     */
    @Override
    public boolean canUse(Player player) {
        return !hasVex;
    }

    /** Displaying a mod: nothing tethered to it, holding one. */
    public boolean isDisplaying() {
        return !hasCreature() && !getMod().isEmpty();
    }

    /** Its upgrade cost only means anything with an allay to infuse it. */
    @Override
    public void writeStatus(CompoundTag tag) {
        if (hasAllay) super.writeStatus(tag);
    }

    /** Calls off either stage: the experience drawn so far comes back, and the allay keeps the mod. */
    @Override
    public void cancel(Player player) {
        if (gatherStart > 0) {
            refundGather();
            sync();
            return;
        }
        super.cancel(player);
    }

    /** Busy from the moment it starts drawing experience. */
    @Override
    protected boolean isLocked() {
        return super.isLocked() || gatherStart > 0;
    }

    private void tickGather(Level level, BlockPos pos) {
        if (gatherStart <= 0) return;
        long t = level.getGameTime() - gatherStart;
        Player player = getGatherPlayer();
        if (player == null || !player.isAlive()
                || player.distanceToSqr(Vec3.atCenterOf(pos)) > MAX_GATHER_DISTANCE * MAX_GATHER_DISTANCE) {
            interruptGather(player);
            return;
        }
        // Takes their experience steadily over the stage
        long target = t >= GATHER_TICKS ? gatherTotal : gatherTotal * Math.max(t, 0) / GATHER_TICKS;
        long amount = target - gatherDrained;
        if (amount > 0) {
            if (pointsFor(player.experienceLevel, player.experienceProgress) < amount) {
                interruptGather(player);
                return;
            }
            player.giveExperiencePoints((int) -amount);
            gatherDrained += amount;
            setChanged();
        }
        // Under the guardian's laser (played on the client: see AllayBeamSound), the conduit's zap repeating, its
        // volume rising and falling in waves so it fades in and out as the experience is harvested
        // As if the player were standing in a pool of experience orbs: one picked up every two ticks, sounding just as
        // vanilla's do (its volume and its pitch spread), at the player
        if (t < GATHER_TICKS && t % ORB_PICKUP_TICKS == 0) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP,
                    SoundSource.PLAYERS, 0.1F, (level.random.nextFloat() - level.random.nextFloat()) * 0.35F + 0.9F);
        }
        // The conduit's zaps: off for now (the guardian's laser plays instead)
        // if (t < GATHER_TICKS) playZap(level, pos, t, 1.0F);
        // All in: on to the infusion proper
        if (t >= GATHER_TICKS) {
            long paid = gatherDrained;
            gatherStart = 0;
            gatherPlayer = null;
            gatherTotal = gatherDrained = 0;
            chargeStart = level.getGameTime();
            // Its timeline starts part way through, so the runes burst out at BURST_AT
            // (it can start before its own zero, when BURST_AT is later than the plain infuser's charge)
            beginPaidInfusion(player, paid, RUNES_START - BURST_AT);
        }
    }

    /**
     * The conduit's zap, {@code t} ticks into the first stage (or past its end, fading), if one is due: every
     * ZAP_EVERY ticks, its volume swelling and falling in waves, scaled by {@code fade}.
     */
    private static void playZap(Level level, BlockPos pos, long t, float fade) {
        if (t % ZAP_EVERY != 0 || fade <= 0.0F) return;
        // The waves are lined up so the stage ends on a peak: the fade out then starts from full, not from a lull
        float wave = 0.5F - 0.5F * Mth.cos(Mth.TWO_PI * (t - GATHER_TICKS) / ZAP_WAVE_TICKS + Mth.PI);
        float fadeIn = Math.min(1.0F, t / (float) ZAP_FADE_IN_TICKS);
        level.playSound(null, pos, SoundEvents.CONDUIT_ATTACK_TARGET, SoundSource.BLOCKS,
                (ZAP_QUIET + (ZAP_LOUD - ZAP_QUIET) * wave) * fade * fadeIn,
                ZAP_PITCH_LOW + (ZAP_PITCH_HIGH - ZAP_PITCH_LOW) * Math.min(1.0F, t / (float) GATHER_TICKS));
    }

    /** The allay's own infusion sounds, to be cut off too. */
    @Override
    protected java.util.List<net.minecraft.sounds.SoundEvent> infusionSounds() {
        java.util.List<net.minecraft.sounds.SoundEvent> sounds = new java.util.ArrayList<>(super.infusionSounds());
        sounds.add(SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM);
        sounds.add(SoundEvents.ALLAY_ITEM_GIVEN);
        sounds.add(SoundEvents.CONDUIT_ATTACK_TARGET);
        sounds.add(SoundEvents.GUARDIAN_ATTACK);
        return sounds;
    }

    /** Gives back the experience drawn so far in the first stage, and ends it (cutting its sounds off). */
    private void refundGather() {
        if (gatherStart > 0) stopInfusionSounds();
        if (gatherDrained > 0 && level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            net.minecraft.world.entity.ExperienceOrb.award(serverLevel, Vec3.atCenterOf(worldPosition).add(0.0, 0.5, 0.0),
                    (int) Math.min(gatherDrained, Integer.MAX_VALUE));
        }
        gatherStart = 0;
        gatherPlayer = null;
        gatherTotal = gatherDrained = 0;
    }

    /** The player wandered off, or spent their levels: they get back what was taken, and the mod stays put. */
    private void interruptGather(@javax.annotation.Nullable Player player) {
        refundGather();
        sync();
    }

    // ---- refusing (server side) ----

    /**
     * Not while it's shaking its head; it won't take a request until it's dropped the mod. Only an allay infuses: a
     * mod on display just sits there.
     */
    @Override
    public void tryStart(Player player) {
        if (!hasAllay || refuseStart > 0 || giveStart > 0) return;
        super.tryStart(player);
    }

    /** Shakes its head at a mod that's maxed or a player who can't pay, then drops the mod. */
    @Override
    protected void onRefused(Player player) {
        if (level == null || refuseStart > 0 || !hasAllay) return;
        refuseStart = level.getGameTime();
        refusedPlayer = player.getUUID();
        level.playSound(null, worldPosition, SoundEvents.ALLAY_THROW, SoundSource.BLOCKS, 1.0F, 1.0F);
        sync();
    }

    private void tickRefuse(Level level) {
        if (refuseStart <= 0 || level.getGameTime() - refuseStart < SHAKE_TICKS) return;
        refuseStart = 0;
        ItemStack mod = getMod();
        java.util.UUID askerId = refusedPlayer;
        refusedPlayer = null;
        if (!mod.isEmpty() && !isInfusing()) throwTo(level, askerId);
        sync();
    }

    /** Holding the infused mod a moment before handing it over. */
    private void tickGive(Level level) {
        if (giveStart <= 0 || level.getGameTime() - giveStart < GIVE_TICKS) return;
        giveStart = 0;
        java.util.UUID to = givePlayer;
        givePlayer = null;
        if (!getMod().isEmpty() && !isInfusing()) throwTo(level, to);
        sync();
    }

    /**
     * Tosses the mod it holds over to a player, landing at their feet, or just drops it if they've gone. It's marked
     * so it isn't fetched straight back.
     */
    private void throwTo(Level level, @javax.annotation.Nullable java.util.UUID playerId) {
        throwFrom(level, popPosition(), playerId, true);
    }

    /** How long a dropped item takes to fall this far (as ItemEntity falls), or a short throw if it can't. */
    private static int fallTicks(double height) {
        if (height <= 0.2) return 8;
        double y = 0.0, motion = 0.0;
        int ticks = 0;
        while (y < height && ticks < 100) {
            motion = (motion + 0.04) * 0.98;
            y += motion;
            ticks++;
        }
        return Math.max(ticks, 4);
    }

    /**
     * As {@link #throwTo}, from {@code at}: lobbed up and over ({@code lob}, as when it refuses a mod), or launched
     * straight out with no lift (the infused mod, dropping from over its head).
     */
    private void throwFrom(Level level, Vec3 at, @javax.annotation.Nullable java.util.UUID playerId, boolean lob) {
        ItemEntity drop = new ItemEntity(level, at.x, at.y, at.z, getMod().copy());
        Player player = playerId == null ? null : level.getPlayerByUUID(playerId);
        if (player != null && player.distanceToSqr(at) < 16.0 * 16.0) {
            Vec3 to = player.position().subtract(at);
            if (lob) {
                drop.setDeltaMovement(to.x * 0.075, Mth.clamp(0.3 + to.y * 0.04, 0.15, 0.6), to.z * 0.075);
            } else {
                // Launched straight out with no lift, just fast enough sideways to fall at their feet
                int ticks = fallTicks(-to.y);
                double reach = (1.0 - Math.pow(0.98, ticks)) / 0.02; // how far one unit of speed carries, with drag
                drop.setDeltaMovement(to.x / reach, 0.0, to.z / reach);
            }
        } else {
            drop.setDeltaMovement(0.0, 0.05, 0.0);
        }
        onPopped(drop);
        level.addFreshEntity(drop);
        clearMod();
    }

    /** Infused: straight from over the allay's head, down to the player who paid. */
    @Override
    protected void release(@javax.annotation.Nullable Player player) {
        if (!hasAllay) {
            super.release(player);
            return;
        }
        if (level == null) return;
        throwFrom(level, Vec3.atLowerCornerOf(worldPosition).add(home()).add(0.0, OVER_HEAD, 0.0),
                player == null ? null : player.getUUID(), false);
    }

    private void tickFetch(Level level, BlockPos pos) {
        if (fetchTarget >= 0) {
            if (level.getGameTime() < fetchDue) return;
            // There: takes one if it's still where it was
            if (level.getEntity(fetchTarget) instanceof ItemEntity item && item.isAlive()) {
                if (wantsMod(item) && getMod().isEmpty()) {
                    // Swaps it for the treasure in its hands, leaving that where the mod lay
                    Vec3 lay = item.position();
                    ItemStack taken = item.getItem().split(1);
                    if (item.getItem().isEmpty()) item.discard();
                    if (!treasure.isEmpty()) {
                        ItemEntity left = new ItemEntity(level, lay.x, lay.y, lay.z, treasure, 0.0, 0.0, 0.0);
                        left.setDefaultPickUpDelay();
                        level.addFreshEntity(left);
                        treasure = ItemStack.EMPTY;
                    }
                    insert(taken);
                } else if (wantsTreasure(item)) {
                    // Trades up: leaves what it had right where this one lay, in its place
                    Vec3 lay = item.position();
                    ItemStack old = treasure;
                    treasure = item.getItem().split(1);
                    if (!old.isEmpty()) {
                        ItemEntity left = new ItemEntity(level, lay.x, lay.y, lay.z, old, 0.0, 0.0, 0.0);
                        left.setDefaultPickUpDelay();
                        level.addFreshEntity(left);
                    }
                    if (item.getItem().isEmpty()) item.discard();
                    level.playSound(null, worldPosition, SoundEvents.ALLAY_ITEM_TAKEN, SoundSource.BLOCKS, 1.0F, 1.0F);
                }
            }
            fetchTarget = -1;
            sync();
            return;
        }
        if (!hasAllay || !getMod().isEmpty() || isLocked() || level.getGameTime() % 5 != 0) return;
        // The nearest mod lying within reach; failing that, the most valuable treasure worth more than what it holds
        // (the nearest of those)
        Vec3 home = Vec3.atLowerCornerOf(pos).add(home());
        ItemEntity nearest = null;
        double best = Double.MAX_VALUE;
        int bestValue = 0;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(home, home).inflate(FETCH_RANGE))) {
            double distance = item.position().distanceToSqr(home);
            if (distance > FETCH_RANGE * FETCH_RANGE) continue;
            int value = wantsMod(item) ? Integer.MAX_VALUE : wantsTreasure(item) ? treasureValue(item.getItem()) : 0;
            if (value == 0) continue;
            if (value > bestValue || value == bestValue && distance < best) {
                best = distance;
                bestValue = value;
                nearest = item;
            }
        }
        if (nearest == null) return;
        fetchTarget = nearest.getId();
        fetchDue = level.getGameTime() + 2 + ticksToFly(Math.sqrt(best));
        level.playSound(null, pos, SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM, SoundSource.BLOCKS, 0.8F, 1.0F);
        sync();
    }

    /** A mod lying about that it would fetch: not one it just threw out, and never a tainted or cursed one (those it
     * only takes when handed them). */
    private static boolean wantsMod(ItemEntity item) {
        return accepts(item.getItem()) && !item.getPersistentData().getBoolean(POPPED_TAG)
                && !isCosmeticOnly(item.getItem(), item.level());
    }

    /** A treasure worth more than the one it's holding (any, if it holds none). */
    private boolean wantsTreasure(ItemEntity item) {
        return treasureValue(item.getItem()) > treasureValue(treasure);
    }

    /** Lets go of its treasure, dropping it where the allay is. */
    private void dropTreasure(Level level) {
        if (treasure.isEmpty()) return;
        Vec3 at = Vec3.atLowerCornerOf(worldPosition).add(home()).add(0.0, 0.3, 0.0);
        ItemEntity drop = new ItemEntity(level, at.x, at.y, at.z, treasure);
        drop.setDefaultPickUpDelay();
        level.addFreshEntity(drop);
        treasure = ItemStack.EMPTY;
    }

    // ---- the allay's sounds ----

    @Override
    protected void playInsertSound() {
        if (!hasAllay) {
            super.playInsertSound();
        } else if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.ALLAY_ITEM_TAKEN, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
    }

    /** The allay handing the mod back. */
    @Override
    protected void playRemoveSound() {
        if (!hasAllay) {
            super.playRemoveSound();
        } else if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.ALLAY_ITEM_GIVEN, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
    }

    @Override
    protected void playStartSounds() {
        if (!hasAllay) {
            super.playStartSounds();
        } else if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.ALLAY_ITEM_GIVEN, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
    }

    /** The first stage gives up if the player gets further away than this. */
    /**
     * The player has to stay this close while their experience is drawn: wander further and what's been taken so far
     * drops as orbs at the infuser. Once it's all been taken the infusion carries on wherever they are.
     */
    private static final double MAX_GATHER_DISTANCE = 8.0;

    /** The allay casting as it enchants the mod over its head. */
    @Override
    protected void playChargeSounds(Level level, BlockPos pos, long t) {
        if (!hasAllay) {
            super.playChargeSounds(level, pos, t);
            return;
        }
        // The conduit's zaps carry on a moment into this stage, dying away with the laser rather than cutting off
        long sinceCharge = level.getGameTime() - chargeStart;
        // (off for now, with the zaps)
        // if (sinceCharge < ZAP_FADE_TICKS) {
        //     playZap(level, pos, GATHER_TICKS + sinceCharge, 1.0F - sinceCharge / (float) ZAP_FADE_TICKS);
        // }
        // The allay yearns once the mod has settled over its head
        if (level.getGameTime() - chargeStart == SETTLE_TICKS) {
            level.playSound(null, pos, SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        // The beacon powering up from the very start of the stage, pitched so its hum rises over the whole of it and
        // peaks as the runes burst out
        if (level.getGameTime() == chargeStart) {
            level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.0F, STAGE_BEACON_PITCH);
        }
    }

    @Override
    protected Vec3 popPosition() {
        if (!hasAllay) return super.popPosition();
        return Vec3.atLowerCornerOf(worldPosition).add(home()).add(0.0, 0.2, 0.0);
    }

    @Override
    protected void onPopped(ItemEntity drop) {
        drop.getPersistentData().putBoolean(POPPED_TAG, true);
    }

    // ---- the allay's flight (client side) ----

    public static void animationTickAllay(Level level, BlockPos pos, BlockState state, ModInfuserEntity infuser) {
        InfuserBaseEntity.animationTick(level, pos, state, infuser);
        if (infuser.hasCreature()) {
            infuser.fly(level, pos);
            if (infuser.hasVex && infuser.vexWeakened) infuser.weaknessParticles(level, pos);
            // The soul fire flames in its hands while it infuses: off for now
            // infuser.handParticles(level, pos);
        }
    }

    /** A vex's size, for its effect swirls. */
    private static final double VEX_WIDTH = 0.4, VEX_HEIGHT = 0.8;

    /**
     * A weakened vex gives off Weakness's swirls, just as a mob under the effect does (LivingEntity#tickEffects: one
     * in four ticks, somewhere about its body).
     */
    private void weaknessParticles(Level level, BlockPos pos) {
        RandomSource random = level.getRandom();
        if (random.nextInt(4) != 0) return;
        Vec3 feet = Vec3.atLowerCornerOf(pos).add(allayPos);
        net.minecraft.core.particles.ParticleOptions swirl = net.minecraft.world.effect.MobEffects.WEAKNESS.value()
                .createParticleOptions(new net.minecraft.world.effect.MobEffectInstance(
                        net.minecraft.world.effect.MobEffects.WEAKNESS));
        level.addParticle(swirl, feet.x + VEX_WIDTH * (2.0 * random.nextDouble() - 1.0) * 0.5,
                feet.y + VEX_HEIGHT * random.nextDouble(),
                feet.z + VEX_WIDTH * (2.0 * random.nextDouble() - 1.0) * 0.5, 1.0, 1.0, 1.0);
    }

    /** For Jade: what its caught vex is up to, if it has one. */
    public void writeVexStatus(CompoundTag data) {
        if (!hasVex || level == null) return;
        if (convertStart > 0) {
            data.putString("Vex", "purifying");
            data.putInt("VexProgress", (int) Math.min(100, (level.getGameTime() - convertStart) * 100 / convertTicks));
        } else {
            data.putString("Vex", vexWeakened ? "weakened" : "caught");
        }
        // Its health, as saved: the same it'll have when it's freed
        if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            Vex read = loadVex(serverLevel, Vec3.atLowerCornerOf(worldPosition).add(home()));
            if (read != null) {
                data.putFloat("VexHealth", read.getHealth());
                data.putFloat("VexMaxHealth", read.getMaxHealth());
                read.discard();
            }
        }
    }

    /** While it infuses: a soul fire flame burning in each of the allay's raised hands. */
    private void handParticles(Level level, BlockPos pos) {
        if (!isInfusing() || level.getGameTime() - getInfuseStart() >= infuseTicks()) return;
        double yaw = allayYaw * Mth.DEG_TO_RAD;
        // Its right and the way it faces; its hands are up and out to each side, a little back as it leans
        double rightX = -Math.cos(yaw), rightZ = -Math.sin(yaw);
        double forwardX = -Math.sin(yaw), forwardZ = Math.cos(yaw);
        Vec3 feet = Vec3.atLowerCornerOf(pos).add(allayPos);
        RandomSource random = level.getRandom();
        // (asked of a client-only class, so this one never touches the client's)
        BlockPos viewer = net.funky_nightshade.funkysenchants.AllayClickClient.viewerBlockPos();
        if (viewer == null) return;
        for (int side = -1; side <= 1; side += 2) {
            Vec3 hand = feet.add(rightX * side * HAND_OUT - forwardX * HAND_BACK, HAND_UP,
                    rightZ * side * HAND_OUT - forwardZ * HAND_BACK);
            // As often as a soul torch in the same spot would make one, and made the same way: still, left to rise
            if (random.nextFloat() < torchFlameChance(viewer, BlockPos.containing(hand))) {
                level.addParticle(net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME, hand.x, hand.y, hand.z,
                        0.0, 0.0, 0.0);
            }
        }
    }

    /**
     * The chance a torch at {@code torch} makes a flame on a given tick, as the game decides it: each tick it tries
     * 667 spots within 16 blocks of the player and 667 within 32 (ClientLevel#animateTick), each offset along each axis
     * by one random number less another, so spots close to the player come up far more often than ones further off.
     */
    private static float torchFlameChance(BlockPos viewer, BlockPos torch) {
        int dx = torch.getX() - viewer.getX(), dy = torch.getY() - viewer.getY(), dz = torch.getZ() - viewer.getZ();
        double near = axisChance(dx, 16) * axisChance(dy, 16) * axisChance(dz, 16);
        double far = axisChance(dx, 32) * axisChance(dy, 32) * axisChance(dz, 32);
        return (float) Math.min(1.0, 667.0 * (near + far));
    }

    /** The chance nextInt(range) - nextInt(range) comes to {@code offset}. */
    private static double axisChance(int offset, int range) {
        int ways = range - Math.abs(offset);
        return ways <= 0 ? 0.0 : ways / (double) (range * range);
    }

    private void fly(Level level, BlockPos pos) {
        oAllayPos = allayPos;
        oAllayYaw = allayYaw;
        oAllayPitch = allayPitch;
        Vec3 origin = Vec3.atLowerCornerOf(pos);
        // A caught vex straining at the tether: out along it and snapped back, facing the way it lunges
        if (hasVex && struggleStart > 0) {
            float t = level.getGameTime() - struggleStart;
            if (t < STRUGGLE_TICKS) {
                double tremble = 0.08 * struggleTremble(t);
                allayPos = home().add(struggleDir.scale(STRUGGLE_REACH * struggleReach(t)))
                        .add((level.random.nextDouble() - 0.5) * tremble, (level.random.nextDouble() - 0.5) * tremble,
                                (level.random.nextDouble() - 0.5) * tremble);
                allayVelocity = Vec3.ZERO;
                float yaw = (float) (Mth.atan2(struggleDir.z, struggleDir.x) * Mth.RAD_TO_DEG) - 90.0F;
                allayYaw = allayYaw + Mth.wrapDegrees(yaw - allayYaw) * 0.5F;
                allayPitch = Mth.lerp(0.5F, allayPitch,
                        (float) -(Mth.atan2(struggleDir.y, struggleDir.horizontalDistance()) * Mth.RAD_TO_DEG));
                gaze.takeOver((180.0F - allayYaw) * Mth.DEG_TO_RAD, -allayPitch * Mth.DEG_TO_RAD);
                return;
            }
        }
        Vec3 target = null;
        double pull = 0.0, drag = 0.0;
        Player watched = null;
        boolean idle = false;
        if (fetchTarget >= 0 && level.getEntity(fetchTarget) instanceof ItemEntity item) {
            // Off to the mod
            flyTo(item.position().subtract(origin).add(0.0, 0.1, 0.0));
        } else if (!getMod().isEmpty()) {
            // Holding one: right above the middle of the infuser, watching whoever's near
            flyTo(home());
            watched = level.getNearestPlayer(origin.x + 0.5, origin.y + HOME_HEIGHT, origin.z + 0.5, 8.0, false);
        } else {
            flySpeed = 0.0;
            // Idle: hovering over the infuser, bobbing gently up and down, facing anyone close
            target = idleCenter().add(0.0, BOB_HEIGHT * Mth.sin(time * Mth.TWO_PI / BOB_TICKS), 0.0);
            pull = HOVER_PULL;
            drag = HOVER_DRAG;
            idle = true;
        }
        if (target != null) {
            allayVelocity = allayVelocity.add(target.subtract(allayPos).scale(pull)).scale(drag);
            allayPos = allayPos.add(allayVelocity);
        }

        // Idle, it looks about as the tainted transmuter's skull does (watching anyone close, glancing round at mobs,
        // workstations and long views); otherwise it faces whoever it watches, or the way it's flying
        if (idle) {
            gaze.tick(level, origin.add(allayPos).add(0.0, 0.4, 0.0), pos);
            // The gaze faces -Z at a yaw of 0 with pitch up positive; the allay +Z, with pitch down positive
            float yaw = 180.0F - gaze.yaw * Mth.RAD_TO_DEG;
            allayYaw = allayYaw + Mth.wrapDegrees(yaw - allayYaw);
            allayPitch = -gaze.pitch * Mth.RAD_TO_DEG;
            return;
        }
        gaze.takeOver((180.0F - allayYaw) * Mth.DEG_TO_RAD, -allayPitch * Mth.DEG_TO_RAD);
        Vec3 look = null;
        if (watched != null) {
            look = watched.getEyePosition().subtract(origin.add(allayPos).add(0.0, 0.4, 0.0));
        } else if (allayVelocity.horizontalDistanceSqr() > 1.0E-3) {
            look = allayVelocity;
        }
        if (look != null) {
            float yaw = (float) (Mth.atan2(look.z, look.x) * Mth.RAD_TO_DEG) - 90.0F;
            allayYaw = allayYaw + Mth.wrapDegrees(yaw - allayYaw) * 0.3F;
            float pitch = watched != null ? (float) -(Mth.atan2(look.y, look.horizontalDistance()) * Mth.RAD_TO_DEG) : 0.0F;
            allayPitch = Mth.lerp(0.3F, allayPitch, pitch);
        }
    }

    /** One tick's flight straight toward {@code target}, at the transmuter skull's pace. */
    private void flyTo(Vec3 target) {
        Vec3 to = target.subtract(allayPos);
        double distance = to.length();
        if (distance < 1.0E-4) {
            allayVelocity = Vec3.ZERO;
            flySpeed = 0.0;
            return;
        }
        flySpeed = nextSpeed(flySpeed, distance);
        allayVelocity = to.scale(Math.min(flySpeed, distance) / distance);
        allayPos = allayPos.add(allayVelocity);
    }

    // ---- saving and syncing ----

    private static net.minecraft.nbt.ListTag newDoubleList(double... values) {
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (double value : values) list.add(net.minecraft.nbt.DoubleTag.valueOf(value));
        return list;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(FETCH_TAG, fetchTarget);
        if (!treasure.isEmpty()) tag.put(TREASURE_TAG, treasure.save(registries));
        tag.putLong(FETCH_DUE_TAG, fetchDue);
        tag.putLong(REFUSE_TAG, refuseStart);
        tag.putLong(GIVE_TAG, giveStart);
        tag.putInt(PULLING_TAG, pulling);
        tag.putLong(GATHER_START_TAG, gatherStart);
        tag.putLong(CHARGE_START_TAG, chargeStart);
        if (gatherPlayer != null) tag.putUUID(GATHER_PLAYER_TAG, gatherPlayer);
        tag.putLong(GATHER_TOTAL_TAG, gatherTotal);
        tag.putLong(GATHER_DRAINED_TAG, gatherDrained);
        if (hasAllay) tag.put(ALLAY_TAG, allay);
        if (hasVex) tag.put(VEX_TAG, vex);
        tag.putBoolean(VEX_WEAKENED_TAG, vexWeakened);
        tag.putLong(CONVERT_START_TAG, convertStart);
        tag.putInt(CONVERT_TICKS_TAG, convertTicks);
        tag.putLong(NEXT_STRUGGLE_TAG, nextStruggle);
        tag.putLong(STRUGGLE_START_TAG, struggleStart);
        tag.put(STRUGGLE_DIR_TAG, newDoubleList(struggleDir.x, struggleDir.y, struggleDir.z));
        tag.putLong(CATCH_COOLDOWN_TAG, catchCooldownUntil);
        tag.putLong(VEX_HURT_TAG, vexHurtAt);
        tag.putLong(VEX_ATTACK_TAG, vexAttackAt);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        fetchTarget = tag.contains(FETCH_TAG) ? tag.getInt(FETCH_TAG) : -1;
        treasure = tag.contains(TREASURE_TAG) ? ItemStack.parseOptional(registries, tag.getCompound(TREASURE_TAG))
                : ItemStack.EMPTY;
        fetchDue = tag.getLong(FETCH_DUE_TAG);
        refuseStart = tag.getLong(REFUSE_TAG);
        giveStart = tag.getLong(GIVE_TAG);
        pulling = tag.contains(PULLING_TAG) ? tag.getInt(PULLING_TAG) : -1;
        gatherStart = tag.getLong(GATHER_START_TAG);
        chargeStart = tag.getLong(CHARGE_START_TAG);
        gatherPlayer = tag.hasUUID(GATHER_PLAYER_TAG) ? tag.getUUID(GATHER_PLAYER_TAG) : null;
        gatherTotal = tag.getLong(GATHER_TOTAL_TAG);
        gatherDrained = tag.getLong(GATHER_DRAINED_TAG);
        boolean had = hasCreature();
        hasAllay = tag.contains(ALLAY_TAG);
        allay = hasAllay ? tag.getCompound(ALLAY_TAG) : new CompoundTag();
        hasVex = tag.contains(VEX_TAG);
        vex = hasVex ? tag.getCompound(VEX_TAG) : new CompoundTag();
        vexWeakened = tag.getBoolean(VEX_WEAKENED_TAG);
        convertStart = tag.getLong(CONVERT_START_TAG);
        convertTicks = tag.contains(CONVERT_TICKS_TAG) ? tag.getInt(CONVERT_TICKS_TAG) : MIN_CONVERT_TICKS;
        nextStruggle = tag.getLong(NEXT_STRUGGLE_TAG);
        struggleStart = tag.getLong(STRUGGLE_START_TAG);
        net.minecraft.nbt.ListTag dir = tag.getList(STRUGGLE_DIR_TAG, net.minecraft.nbt.Tag.TAG_DOUBLE);
        struggleDir = dir.size() == 3 ? new Vec3(dir.getDouble(0), dir.getDouble(1), dir.getDouble(2)) : Vec3.ZERO;
        catchCooldownUntil = tag.getLong(CATCH_COOLDOWN_TAG);
        vexHurtAt = tag.getLong(VEX_HURT_TAG);
        vexAttackAt = tag.getLong(VEX_ATTACK_TAG);
        // Just tethered: it starts where it was reeled in to (a vex turned allay stays where it was)
        if (hasCreature() && !had) {
            allayPos = oAllayPos = home();
            allayVelocity = Vec3.ZERO;
        }
    }
}
