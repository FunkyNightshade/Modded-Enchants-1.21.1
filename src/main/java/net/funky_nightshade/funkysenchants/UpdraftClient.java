package net.funky_nightshade.funkysenchants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Updraft on the client: a double jump (a jump off the ground, then a fresh press of jump within
 * {@link #DOUBLE_TAP_TICKS} while still in the air) launches the player straight up, if they can (see
 * {@link UpdraftEffect}). Vanilla opens the wings on that second press, so they're shut again: it's a climb, not a
 * glide (jump again at the top to glide).
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class UpdraftClient {
    /** How soon after the jump off the ground the second press has to come. */
    private static final int DOUBLE_TAP_TICKS = 7;

    private static boolean jumpWasDown;
    private static boolean wasOnGround;
    /** The tick count the player last jumped off the ground at. */
    private static int groundJumpTick = Integer.MIN_VALUE / 2;
    /** The tick count the player last launched at, for the cooldown. */
    private static int lastLaunch = Integer.MIN_VALUE / 2;

    private UpdraftClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            jumpWasDown = false;
            return;
        }
        boolean jumpDown = minecraft.options.keyJump.isDown();
        boolean pressed = jumpDown && !jumpWasDown && minecraft.screen == null;
        jumpWasDown = jumpDown;
        // A new player entity (respawn, dimension change) starts over
        if (player.tickCount < lastLaunch || player.tickCount < groundJumpTick) {
            lastLaunch = groundJumpTick = Integer.MIN_VALUE / 2;
        }
        if (pressed) {
            if (wasOnGround) {
                groundJumpTick = player.tickCount;
            } else if (player.tickCount - groundJumpTick <= DOUBLE_TAP_TICKS
                    && player.tickCount - lastLaunch >= UpdraftEffect.COOLDOWN_TICKS
                    && UpdraftEffect.canLaunch(player)) {
                lastLaunch = player.tickCount;
                groundJumpTick = Integer.MIN_VALUE / 2;
                if (player.isFallFlying()) player.stopFallFlying();
                Vec3 motion = player.getDeltaMovement();
                player.setDeltaMovement(motion.x, UpdraftEffect.LAUNCH_SPEED, motion.z);
                player.fallDistance = 0.0F;
                PacketDistributor.sendToServer(new UpdraftEffect.UpdraftPayload());
            }
        }
        wasOnGround = player.onGround();
    }
}