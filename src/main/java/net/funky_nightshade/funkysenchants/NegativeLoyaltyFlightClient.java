package net.funky_nightshade.funkysenchants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * Negative Loyalty's flight on the thrower's own client: hops, works out and applies the launch, then watches for a
 * wall hit and reports the damage it does, worked out like an elytra's (ten times the speed lost, less 3). The flight is over once they
 * land, swim, glide, fly, ride or after a few seconds.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class NegativeLoyaltyFlightClient {
    /** Longer than any pull's flight, so a stuck one still ends. */
    private static final int MAX_FLIGHT_TICKS = 80;
    /** A player's air drag each tick, applied after they move. */
    private static final double AIR_DRAG = 0.91;

    // A pull waiting for its hop to leave the ground: where to, how fast, and how long it's waited
    @Nullable
    private static Vec3 pendingTarget;
    private static double pendingSpeed;
    private static int hopTicks;

    private static boolean flying;
    private static int flightTicks;
    private static double speedBefore;

    private NegativeLoyaltyFlightClient() {}

    /** A pull to {@code target}: on the ground, a hop first (so the push isn't lost to ground friction). */
    static void start(Vec3 target, double speed) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        if (player.onGround()) {
            player.setDeltaMovement(0.0, TaintedNegativeEffects.PULL_HOP_SPEED, 0.0);
            pendingTarget = target;
            pendingSpeed = speed;
            hopTicks = 0;
        } else {
            launch(player, target, speed);
        }
    }

    /** The push, worked out from where the player is right now and whether they're on the ground. */
    private static void launch(LocalPlayer player, Vec3 target, double speed) {
        pendingTarget = null;
        player.setDeltaMovement(TaintedNegativeEffects.pullVelocity(player, target, speed, true));
        flying = true;
        flightTicks = 0;
    }

    @SubscribeEvent
    static void onTickPre(PlayerTickEvent.Pre event) {
        if (flying && event.getEntity() == Minecraft.getInstance().player) {
            speedBefore = event.getEntity().getDeltaMovement().horizontalDistance();
        }
    }

    @SubscribeEvent
    static void onTickPost(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof LocalPlayer player) || player != Minecraft.getInstance().player) return;
        // Launched once the hop is off the ground (or it's taking too long); this tick's move is done, so the push
        // starts next tick from exactly here
        if (pendingTarget != null) {
            if (!player.isAlive()) pendingTarget = null;
            else if (!player.onGround() || ++hopTicks >= TaintedNegativeEffects.PULL_HOP_WAIT_TICKS) {
                launch(player, pendingTarget, pendingSpeed);
            }
            return;
        }
        if (!flying) return;
        if (player.horizontalCollision) {
            // The speed the wall took: what's left, before this tick's drag, against what there was
            double lost = speedBefore - player.getDeltaMovement().horizontalDistance() / AIR_DRAG;
            float damage = (float) (lost * 10.0 - 3.0);
            if (damage > 0) PacketDistributor.sendToServer(new NegativeLoyaltyFlight.ImpactPayload(damage));
        }
        if (++flightTicks > MAX_FLIGHT_TICKS || !player.isAlive() || player.onGround() || player.isInWater()
                || player.isInLava() || player.isFallFlying() || player.getAbilities().flying || player.isPassenger()) {
            flying = false;
        }
    }
}
