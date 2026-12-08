package net.funky_nightshade.funkysenchants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Spotter on the client: the lock-on bar shown while looking through the spyglass, drawn like the essence recharge
 * bars in spyglass copper, and the glow on the marked target, which only the player who marked it sees.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class SpotterClient {
    private static final int DARK_COPPER = 0xFF8A3A12;
    private static final int LIGHT_COPPER = 0xFFFFB347;

    // Lock-on dings speed up from one every SLOW_INTERVAL ticks to one every FAST_INTERVAL as the lock-on fills,
    // mostly early on: RAMP_CURVE above 1 front-loads the speed-up. The lock-on landing itself is silent.
    private static final int SLOW_INTERVAL = 20;
    private static final int FAST_INTERVAL = 2;
    private static final double RAMP_CURVE = 2.5;
    // Every lock-on sound is the experience orb pickup "ding". The build-up dings are all one pitch.
    private static final SoundEvent TONE = SoundEvents.EXPERIENCE_ORB_PICKUP;
    private static final float TONE_PITCH = 1.0F;
    // Success: three evenly spaced dings, higher than the build-up
    private static final float SUCCESS_PITCH = 1.3F;
    private static final int SUCCESS_DINGS = 3;
    private static final int SUCCESS_GAP_TICKS = 3;
    // Failure: the build-up's ding once, then after FAIL_GAP_TICKS one lower ding
    private static final float FAIL_PITCH = 0.5F;
    private static final int FAIL_GAP_TICKS = 5;

    // The success or failure dings still to play, in order, FAIL_GAP or SUCCESS_GAP ticks apart
    private static float[] pendingPitches = new float[0];
    private static int pendingIndex;
    private static int pendingGap;
    private static int nextDingIn;
    /** Which lock-on progress ticks ring a chime. Worked out backwards from the lock, so the end is exact. */
    /** The chimes' schedule, rebuilt whenever the configured lock-on time changes. */
    private static boolean[] chimeAt = new boolean[0];
    private static int chimeAtLock = -1;

    private static boolean[] chimeAt() {
        int lock = FunkysConfig.TUNING_SPOTTER_LOCK_ON_TIME.get();
        if (lock != chimeAtLock) {
            chimeAt = chimeSchedule();
            chimeAtLock = lock;
        }
        return chimeAt;
    }

    private static int progress;
    private static int markedId = -1;
    private static int markTicks;

    private SpotterClient() {}

    private static boolean[] chimeSchedule() {
        int lock = FunkysConfig.TUNING_SPOTTER_LOCK_ON_TIME.get();
        boolean[] at = new boolean[lock + 1];
        int tick = lock;
        while (true) {
            double remaining = 1.0 - (double) tick / lock;
            int gap = (int) Math.max(FAST_INTERVAL,
                    Math.round(FAST_INTERVAL + (SLOW_INTERVAL - FAST_INTERVAL) * Math.pow(remaining, RAMP_CURVE)));
            tick -= gap;
            if (tick < 1) break;
            at[tick] = true;
        }
        // One straight away, so a new lock-on is heard starting. If the schedule's own first chime would then come
        // sooner than the gap after it, it's dropped, so the chimes only ever speed up.
        int first = -1;
        int second = -1;
        for (int i = 2; i <= lock && second < 0; i++) {
            if (!at[i]) continue;
            if (first < 0) first = i;
            else second = i;
        }
        if (first > 0 && second > 0 && first - 1 < second - first) at[first] = false;
        at[1] = true;
        return at;
    }

    static void setProgress(int ticks) {
        if (ticks == SpotterEffect.LOCK_FAILED) {
            // Lost part way: the build-up's ding, then a lower one
            dings(FAIL_GAP_TICKS, TONE_PITCH, FAIL_PITCH);
            ticks = 0;
        } else if (ticks > 0 && ticks < chimeAt().length && chimeAt()[ticks]) {
            // A ding, quickening as the lock-on closes in
            play(TONE, TONE_PITCH);
        }
        progress = ticks;
    }

    static void mark(int entityId, int ticks) {
        markedId = entityId;
        markTicks = ticks;
        // Locked on: three higher dings
        float[] success = new float[SUCCESS_DINGS];
        java.util.Arrays.fill(success, SUCCESS_PITCH);
        dings(SUCCESS_GAP_TICKS, success);
    }

    /** Plays the first ding now and the rest {@code gap} ticks apart. Replaces any dings still to come. */
    private static void dings(int gap, float... pitches) {
        pendingPitches = pitches;
        pendingIndex = 0;
        pendingGap = gap;
        nextDingIn = 0;
        playNextDing();
    }

    private static void playNextDing() {
        if (pendingIndex >= pendingPitches.length || nextDingIn > 0) return;
        play(TONE, pendingPitches[pendingIndex++]);
        nextDingIn = pendingGap;
    }

    // A UI sound: full volume, not tied to a position, so it's always heard clearly
    private static void play(SoundEvent sound, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, 1.0F));
    }

    /** Whether this entity is the local player's Spotter mark, which glows for them. */
    public static boolean isMarked(Entity entity) {
        return markTicks > 0 && entity.getId() == markedId;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        progress = 0;
        markTicks = 0;
        markedId = -1;
        pendingIndex = pendingPitches.length;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().isPaused()) return;
        if (markTicks > 0) markTicks--;

        if (nextDingIn > 0) nextDingIn--;
        playNextDing();
    }

    // High priority: while scoping, the lock-on bar takes the spot from any recharge bar
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderLayer(RenderGuiLayerEvent.Pre event) {
        boolean bar = event.getName().equals(VanillaGuiLayers.EXPERIENCE_BAR);
        if (!bar && !event.getName().equals(VanillaGuiLayers.EXPERIENCE_LEVEL)) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (progress <= 0 || player == null || !player.isScoping() || minecraft.gameMode == null
                || !minecraft.gameMode.hasExperience()) return;

        event.setCanceled(true);
        if (bar) {
            EnderTeleportBarClient.render(event.getGuiGraphics(), FunkysConfig.TUNING_SPOTTER_LOCK_ON_TIME.get() - progress,
                    FunkysConfig.TUNING_SPOTTER_LOCK_ON_TIME.get(), DARK_COPPER, LIGHT_COPPER);
        }
    }
}
