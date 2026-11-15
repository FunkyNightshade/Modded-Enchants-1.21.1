package net.funky_nightshade.moddedenchants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.FireworkParticles;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * A fountain of gold firework sparks that shoots up and out from the resurrected player and arcs back down,
 * with no blast or twinkle sound.
 */
final class ResurrectionFireworkClient {
    private static final int GOLD = 0xFFD700;
    private static final int DEEP_GOLD = 0xFFAA00;
    private static final int PALE_GOLD = 0xFFF1A0;
    private static final int[] COLORS = {GOLD, DEEP_GOLD};

    private static final int SPARK_COUNT = 36;
    private static final double FEET_OFFSET = 0.1;
    private static final double MIN_UP_SPEED = 0.35;
    private static final double MAX_UP_SPEED = 0.55;
    private static final double MIN_OUT_SPEED = 0.175;
    private static final double MAX_OUT_SPEED = 0.365;
    /** Same pull as dropped items, so the sparks fall back down instead of drifting. */
    private static final float SPARK_GRAVITY = 1.0F;
    private static final float SPARK_FRICTION = 0.96F;

    private static final RandomSource RANDOM = RandomSource.create();

    private ResurrectionFireworkClient() {}

    static void spawn(ResurrectionPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) return;
        // Just above the feet so the sparks don't start inside the floor
        double y = payload.y() + FEET_OFFSET;

        for (int i = 0; i < SPARK_COUNT; i++) {
            // Evenly spread around the player, with a little jitter so it doesn't look like spokes
            double angle = (i + RANDOM.nextDouble() * 0.6) * Mth.TWO_PI / SPARK_COUNT;
            double out = Mth.nextDouble(RANDOM, MIN_OUT_SPEED, MAX_OUT_SPEED);
            double up = Mth.nextDouble(RANDOM, MIN_UP_SPEED, MAX_UP_SPEED);
            Particle particle = minecraft.particleEngine.createParticle(ParticleTypes.FIREWORK,
                    payload.x(), y, payload.z(),
                    Math.cos(angle) * out, up, Math.sin(angle) * out);
            if (!(particle instanceof FireworkParticles.SparkParticle spark)) continue;
            spark.gravity = SPARK_GRAVITY;
            spark.friction = SPARK_FRICTION;
            spark.setColor(COLORS[RANDOM.nextInt(COLORS.length)]);
            spark.setFadeColor(PALE_GOLD);
            spark.setTrail(true);
            spark.setTwinkle(true);
        }

        Particle flash = minecraft.particleEngine.createParticle(
                ParticleTypes.FLASH, payload.x(), y, payload.z(), 0.0, 0.0, 0.0);
        if (flash != null) {
            flash.setColor(FastColor.ARGB32.red(GOLD) / 255.0F,
                    FastColor.ARGB32.green(GOLD) / 255.0F,
                    FastColor.ARGB32.blue(GOLD) / 255.0F);
        }

        ResurrectionBeamClient.start(level, payload.x(), payload.y(), payload.z());
    }
}
