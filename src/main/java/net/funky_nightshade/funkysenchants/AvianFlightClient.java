package net.funky_nightshade.funkysenchants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;

/**
 * Avian Flight on the client: a fresh press of jump while gliding flaps (see {@link AvianFlightEffect}), and the
 * wings of anyone flapping beat on screen (see ElytraModelMixin). The second press of a double jump opens the wings,
 * as vanilla does, and flaps in the same moment, so a double jump goes straight into a boost.
 * <p>
 * A flap is a full wingbeat, as a bird's: the wings sweep forward, turn their undersides back, then swing back in
 * the power stroke before settling. The thrust comes on the power stroke.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class AvianFlightClient {
    /** How long one wing beat lasts, in ticks. */
    public static final float BEAT_TICKS = 15.17F; // the return home takes 5.6 of them
    /**
     * Where in a beat (0 to 1) the wings start and finish swinging from front to back: the thrust lasts between the
     * two. Matches the keyframes in ElytraModelMixin.
     */
    private static final float THRUST_FROM = 0.316F;
    private static final float THRUST_TO = 0.686F;
    /** Extra flap power per level of Strength. */
    private static final double STRENGTH_BONUS = 0.25;

    /** Entity id to the tick count (its own) its wings started beating at. */
    private static final Map<Integer, Integer> BEATS = new HashMap<>();
    private static boolean jumpWasDown;
    /** Whether the player was gliding last tick, to tell the flap that opens the wings from the rest. */
    private static boolean wasFallFlying;
    /** Whether the current wing beat opened the wings (the double jump off the ground): it ignores where they look. */
    private static boolean openingBeat;
    /** The player's tick count from which they can flap again. */
    private static int nextFlap = Integer.MIN_VALUE / 2;
    /** The cooldown bar over the experience bar, in purple. */
    private static final int DARK_PURPLE = 0xFF4A1A75;
    private static final int LIGHT_PURPLE = 0xFFB26BFF;

    private AvianFlightClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            BEATS.clear();
            jumpWasDown = false;
            wasFallFlying = false;
            openingBeat = false;
            return;
        }
        thrust(player);
        boolean jumpDown = minecraft.options.keyJump.isDown();
        boolean pressed = jumpDown && !jumpWasDown && minecraft.screen == null;
        jumpWasDown = jumpDown;
        // A new player entity (respawn, dimension change) starts over
        if (nextFlap - player.tickCount > AvianFlightEffect.cooldownTicks()) nextFlap = Integer.MIN_VALUE / 2;
        // The press vanilla opens the wings with has run already this tick, so that press flaps too
        if (pressed && player.tickCount >= nextFlap && player.isFallFlying() && AvianFlightEffect.canFlap(player)) {
            nextFlap = player.tickCount + AvianFlightEffect.cooldownTicks();
            // Gliding only since this tick: the double jump that opened the wings
            openingBeat = !wasFallFlying;
            onWingBeat(player.getId());
            PacketDistributor.sendToServer(new AvianFlightEffect.FlapPayload());
        }
        wasFallFlying = player.isFallFlying();
        BEATS.entrySet().removeIf(entry -> {
            Entity entity = minecraft.level.getEntity(entry.getKey());
            return entity == null || entity.tickCount - entry.getValue() > BEAT_TICKS;
        });
    }

    /**
     * While the wings can't flap yet, the time left shows in place of the experience bar, in purple. Low priority, as
     * the other bars that take this spot: one already there keeps it.
     */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOW)
    public static void onRenderLayer(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Pre event) {
        boolean bar = event.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.EXPERIENCE_BAR);
        if (!bar && !event.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.EXPERIENCE_LEVEL)) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.gameMode == null || !minecraft.gameMode.hasExperience()
                || player.jumpableVehicle() != null || !AvianFlightEffect.hasAvianFlight(player)) return;
        int remaining = nextFlap - player.tickCount;
        if (remaining <= 0 || remaining > AvianFlightEffect.cooldownTicks()) return;
        event.setCanceled(true);
        if (bar) EnderTeleportBarClient.render(event.getGuiGraphics(), remaining, AvianFlightEffect.cooldownTicks(),
                DARK_PURPLE, LIGHT_PURPLE);
    }

    /**
     * While the player's own beat has its wings swinging from front to back, they're pulled along their look the way
     * a firework pulls them.
     */
    private static void thrust(LocalPlayer player) {
        Integer start = BEATS.get(player.getId());
        if (start == null || !player.isFallFlying()) return;
        float progress = (player.tickCount - start) / BEAT_TICKS;
        if (progress < THRUST_FROM || progress > THRUST_TO) return;
        // A firework pulls towards 1.5 blocks a tick; stronger wings pull harder and faster, and climbing is harder
        double power = strength(player) * (openingBeat ? 1.0 : angleStrength(player));
        Vec3 look = player.getLookAngle();
        Vec3 motion = player.getDeltaMovement();
        double pull = 0.1 * power, speed = 1.5 * power;
        player.setDeltaMovement(motion.add(
                look.x * pull + (look.x * speed - motion.x) * 0.5,
                look.y * pull + (look.y * speed - motion.y) * 0.5,
                look.z * pull + (look.z * speed - motion.z) * 0.5));
    }

    /**
     * How strong a flap is for where the player looks: full looking level (or down), easing to the configured share
     * looking straight up. Goes with the sine of the angle above level, so a shallow climb barely costs anything. The
     * flap that opens the wings off the ground always has full strength.
     */
    private static double angleStrength(LocalPlayer player) {
        double up = Math.max(0.0, player.getLookAngle().y);
        double weakest = FunkysConfig.TUNING_AVIAN_FLIGHT_UPWARD_STRENGTH.get();
        return 1.0 - (1.0 - weakest) * up;
    }

    /** How much stronger a flap is for the player's Strength effect: a quarter more per level (Strength II, half). */
    private static double strength(LocalPlayer player) {
        var effect = player.getEffect(net.minecraft.world.effect.MobEffects.DAMAGE_BOOST);
        return effect == null ? 1.0 : 1.0 + STRENGTH_BONUS * (effect.getAmplifier() + 1);
    }

    /** A beat the server reports: the flapping player's own client started theirs already, when they flapped. */
    static void onOthersWingBeat(int entityId) {
        LocalPlayer self = Minecraft.getInstance().player;
        if (self != null && self.getId() == entityId) return;
        onWingBeat(entityId);
    }

    static void onWingBeat(int entityId) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        Entity entity = minecraft.level.getEntity(entityId);
        if (entity != null) BEATS.put(entityId, entity.tickCount);
    }

    /**
     * How far through a wing beat this entity is, from 0 to 1, or -1 if its wings aren't beating. {@code ageInTicks}
     * is its tick count plus the partial tick, as the model gets it.
     */
    public static float beatProgress(Entity entity, float ageInTicks) {
        Integer start = BEATS.get(entity.getId());
        if (start == null) return -1.0F;
        float progress = (ageInTicks - start) / BEAT_TICKS;
        return progress < 0.0F || progress > 1.0F ? -1.0F : progress;
    }
}
