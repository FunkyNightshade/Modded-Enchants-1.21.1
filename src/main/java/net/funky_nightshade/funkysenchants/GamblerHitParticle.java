package net.funky_nightshade.funkysenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/** Floats a Gambler hit's multiplier up from the target, colored by whether the roll helped or hurt. */
final class GamblerHitParticle extends Particle {
    private static final int LUCKY_COLOR = 0x55FF55;
    private static final int EVEN_COLOR = 0xFFFFFF;
    private static final int UNLUCKY_COLOR = 0xFF5555;
    // Same as vanilla's limit for particles spawned by the world
    private static final double MAX_DISTANCE = 32.0;
    // Short enough that a fully charged sword's next hit mostly misses the last one's numbers
    private static final int LIFETIME_TICKS = 20;
    private static final float FADE_TICKS = 8.0F;
    private static final float TEXT_SCALE = 0.025F;
    private static final double RISE_SPEED = 0.04;
    // Keeps numbers from rapid hits or a sweep on the same spot from landing right on top of each other
    private static final double SPREAD = 0.3;
    // The font treats an alpha below this as no alpha given at all and draws the text fully opaque
    private static final int MIN_ALPHA = 4;

    private final String multiplierText;
    private final int color;

    private GamblerHitParticle(ClientLevel level, GamblerHitPayload hit) {
        super(level,
                hit.x() + (level.random.nextDouble() - 0.5) * 2.0 * SPREAD,
                hit.y(),
                hit.z() + (level.random.nextDouble() - 0.5) * 2.0 * SPREAD);
        this.multiplierText = String.format(Locale.ROOT, "×%.2f", hit.multiplier());
        this.color = hit.multiplier() > 1.0F ? LUCKY_COLOR : hit.multiplier() < 1.0F ? UNLUCKY_COLOR : EVEN_COLOR;
        this.lifetime = LIFETIME_TICKS;
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.friction = 0.9F;
        this.xd = 0.0;
        this.yd = RISE_SPEED;
        this.zd = 0.0;
    }

    static void spawn(GamblerHitPayload hit) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        if (camera.distanceToSqr(hit.x(), hit.y(), hit.z()) > MAX_DISTANCE * MAX_DISTANCE) return;
        minecraft.particleEngine.add(new GamblerHitParticle(minecraft.level, hit));
    }

    // CUSTOM skips the shared particle buffer, which can't hold text, so this draws through its own like a name tag
    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.CUSTOM;
    }

    @Override
    public void render(VertexConsumer unused, Camera camera, float partialTick) {
        Vec3 cameraPos = camera.getPosition();
        PoseStack pose = new PoseStack();
        pose.translate(
                Mth.lerp(partialTick, xo, x) - cameraPos.x,
                Mth.lerp(partialTick, yo, y) - cameraPos.y,
                Mth.lerp(partialTick, zo, z) - cameraPos.z);
        pose.mulPose(camera.rotation());
        pose.scale(TEXT_SCALE, -TEXT_SCALE, TEXT_SCALE);

        float fade = Mth.clamp((lifetime - age - partialTick) / FADE_TICKS, 0.0F, 1.0F);
        int alpha = Math.max(MIN_ALPHA, Mth.floor(fade * 255.0F));
        int argb = alpha << 24 | color;

        Minecraft minecraft = Minecraft.getInstance();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        Font font = minecraft.font;
        font.drawInBatch(multiplierText, -font.width(multiplierText) / 2.0F, 0.0F, argb, true, pose.last().pose(), buffers,
                Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        buffers.endBatch();
    }
}
