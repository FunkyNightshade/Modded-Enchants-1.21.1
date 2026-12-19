package net.funky_nightshade.funkysenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.funky_nightshade.funkysenchants.block.entity.InfuserBaseEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static net.funky_nightshade.funkysenchants.block.entity.InfuserBaseEntity.*;

/**
 * Floats the infuser's mod above it, bobbing and turning like the enchanting table's book, with a ring of runes
 * orbiting it in the mod's rarity color. While infusing, experience orbs fly from the player into the spinning mod,
 * then the runes explode out of their ring and rush back into the mod as it finishes.
 */
public class InfuserBaseRenderer implements BlockEntityRenderer<InfuserBaseEntity> {
    // High enough above the prongs (13/16) that the rune ring clears them even when it rolls upright
    private static final float MOD_HEIGHT = 0.8125F + 0.375F;

    // The enchanting table's Standard Galactic Alphabet
    private static final Style RUNE_STYLE = Style.EMPTY.withFont(ResourceLocation.withDefaultNamespace("alt"));
    // Any extra rings are the same size, each tumbling and orbiting the opposite way to the one before
    private static final int RING_COUNT = 1;
    private static final float RING_RADIUS = 0.39F;
    protected static final float ORBIT_SPEED = 0.04F;
    private static final float RUNE_SCALE = 0.015F;
    // How often (in ticks) each rune changes to a different glyph
    private static final int RUNE_CHANGE_TICKS = 40;
    // Each ring rocks back and forth up to MAX_TILT from level, once every 10 seconds...
    private static final float MAX_TILT = 30.0F * Mth.DEG_TO_RAD;
    private static final float TUMBLE_SPEED = Mth.TWO_PI / 200.0F;
    // ...while the axis it rocks around turns once every 20 seconds, so it never repeats the same path
    private static final float SWEEP_SPEED = Mth.TWO_PI / 400.0F;
    // At the peak of a lock-on burst the ring is this many times its normal size, growing in step with its speed
    private static final float BURST_EXPANSION = 1.5F;

    // ---- infusion ----
    // The mod spins up to this fast (radians per tick) over SPIN_RAMP_TICKS
    protected static final float MAX_SPIN = 0.6F;
    private static final float SPIN_RAMP_TICKS = 40.0F;
    // The runes burst out between these distances from the mod, each its own way, and drift out to BURST_DRIFT times
    // that while they hang there
    private static final float BURST_MIN_DISTANCE = 0.825F;
    private static final float BURST_MAX_DISTANCE = 1.2F;
    private static final float BURST_DRIFT = 1.1F;
    // None bursts further downward than this (as a share of its distance), so they stay clear of the floor
    private static final float BURST_MIN_Y = -0.15F;
    // They grow to this many times their size as they burst out, then shrink to nothing as they strike the mod
    private static final float BURST_GROWTH = 1.6F;

    private static final ResourceLocation XP_ORB_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/entity/experience_orb.png");
    protected static final RenderType XP_ORB_RENDER_TYPE = RenderType.itemEntityTranslucentCull(XP_ORB_TEXTURE);
    private static final float ORB_SIZE = 0.3F;
    // Orbs sag this far below a straight line at the middle of their flight, plus up to ORB_SAG_RANGE more
    private static final float ORB_SAG_MIN = 0.3F;
    private static final float ORB_SAG_RANGE = 0.4F;

    private static final int COMMON_COLOR = 0xFFFFFF;
    private static final int EPIC_COLOR = 0xA020F0;
    private static final int LEGENDARY_COLOR = 0x17DD62;
    private static final int CURSE_COLOR = 0x800000;
    private static final int TAINTED_COLOR = 0x258474;

    protected final ItemRenderer itemRenderer;
    protected final Font font;
    protected final BlockEntityRenderDispatcher dispatcher;

    public InfuserBaseRenderer(BlockEntityRendererProvider.Context context) {
        this.itemRenderer = context.getItemRenderer();
        this.font = context.getFont();
        this.dispatcher = context.getBlockEntityRenderDispatcher();
    }

    @Override
    public void render(InfuserBaseEntity bench, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        ItemStack mod = bench.getMod();
        if (mod.isEmpty() && !runesWithoutMod(bench)) return;
        Level level = bench.getLevel();

        float time = bench.time + partialTick;
        float rot = bench.oRot + Mth.wrapDegrees((bench.rot - bench.oRot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * partialTick;
        float modY = MOD_HEIGHT + Mth.sin(time * 0.1F) * 0.03F;
        // Ticks since the infusion started, or -1 when there isn't one
        float elapsed = bench.isInfusing() && level != null
                ? Math.max(0.0F, level.getGameTime() - bench.getInfuseStart() + partialTick)
                : -1.0F;

        // Where the mod is, relative to the block: the runes orbit it and the orbs fly into it
        Vector3f center = center(bench, partialTick, modY);
        if (!mod.isEmpty() && drawsModItem(bench)) {
            poseStack.pushPose();
            poseStack.translate(center.x, center.y, center.z);
            // Turns the face of the mod toward the angle the bench is tracking, spinning on top of that while infusing
            poseStack.mulPose(Axis.YP.rotation(Mth.HALF_PI - rot + modSpin(bench, elapsed, partialTick)));
            poseStack.scale(0.6F, 0.6F, 0.6F);
            // With mods as books, the book is what floats there
            ItemStack shown = level == null ? mod : ModBooks.asBook(mod, level.registryAccess());
            itemRenderer.renderStatic(shown, ItemDisplayContext.FIXED, packedLight, OverlayTexture.NO_OVERLAY,
                    poseStack, buffer, level, (int) bench.getBlockPos().asLong());
            poseStack.popPose();
        }

        // The runes run on their own clock, which races ahead for a moment whenever the mod locks on to a player
        // (the bob keeps to the runes' own clock, whatever drives the orbit)
        float bobTime = Mth.lerp(partialTick, bench.oRuneTime, bench.runeTime);
        float runeTime = runeOrbitTime(bench, bobTime, elapsed, partialTick);
        float ringTime = Mth.lerp(partialTick, bench.oRingTime, bench.ringTime);
        // Grows with the burst's speed and shrinks back as it winds down
        float burst = Mth.lerp(partialTick, bench.oBurst, bench.burst);
        // How far out of the mod the runes have come (the allay infuser's only appear once it's infusing)
        float emerge = runeEmergence(bench, partialTick);
        float radius = RING_RADIUS * (1.0F + (BURST_EXPANSION - 1.0F) * burst) * emerge;
        int color = 0xFF000000 | (mod.isEmpty() ? emptyRuneColor() : runeColor(mod, level));

        // (With no ring, they still burst out at the end, from the middle of the mod)
        for (int ring = 0; ring < RING_COUNT && (emerge > 0.0F || elapsed >= RUNES_START); ring++) {
            // Every ring rocks and orbits the opposite way to the one before it
            long seed = bench.getBlockPos().asLong() + ring * 0x5DEECE66DL;
            float direction = ring % 2 == 0 ? 1.0F : -1.0F;
            Quaternionf tilt = rockingTilt(seed, direction, ringTime);
            for (int i = 0; i < RUNE_COUNT; i++) {
                Vector3f ringPos = ringPosition(i, direction, tilt, radius, runeTime, bobTime);
                char glyph = glyph(seed, i, bench.time);
                if (elapsed >= RUNES_START) {
                    renderBurstRune(bench, seed, i, ringPos, elapsed - RUNES_START, glyph, color, center, poseStack,
                            buffer);
                } else {
                    drawRune(center.x + ringPos.x, center.y + ringPos.y, center.z + ringPos.z, RUNE_SCALE * emerge, glyph,
                            color, poseStack, buffer);
                }
            }
        }

        if (elapsed >= 0 && elapsed < RUNES_START && drawsOrbs(bench)) {
            renderOrbs(bench, elapsed, partialTick, center, poseStack, buffer);
        }
    }

    /** Where the mod sits, relative to the block: floating over the middle, bobbing. */
    protected Vector3f center(InfuserBaseEntity bench, float partialTick, float modY) {
        return new Vector3f(0.5F, modY, 0.5F);
    }

    /** Whether experience orbs fly from the player into the mod while infusing. */
    protected boolean drawsOrbs(InfuserBaseEntity bench) {
        return true;
    }

    /** How far the runes have come out of the mod, from 0 (not at all) to 1 (in their ring). */
    protected float runeEmergence(InfuserBaseEntity bench, float partialTick) {
        return 1.0F;
    }

    /** Whether the runes show with no mod in it (the allay infuser's, round its allay). */
    protected boolean runesWithoutMod(InfuserBaseEntity bench) {
        return false;
    }

    /** The runes' color with no mod to take it from. */
    protected int emptyRuneColor() {
        return COMMON_COLOR;
    }

    /** Whether to draw the mod itself (the allay infuser's allay holds it instead). */
    protected boolean drawsModItem(InfuserBaseEntity bench) {
        return true;
    }

    /** The clock the rune ring orbits by: its own, normally ({@code runeTime}). */
    protected float runeOrbitTime(InfuserBaseEntity bench, float runeTime, float elapsed, float partialTick) {
        return runeTime;
    }

    /** How far the mod has spun on top of facing the player: while infusing, {@link #spinAngle}; otherwise not. */
    protected float modSpin(InfuserBaseEntity bench, float elapsed, float partialTick) {
        return elapsed >= 0 ? spinAngle(elapsed) : 0.0F;
    }

    /** How far the mod has spun, speeding up smoothly from still to {@link #MAX_SPIN}. */
    private static float spinAngle(float elapsed) {
        if (elapsed < SPIN_RAMP_TICKS) return MAX_SPIN * elapsed * elapsed / (2.0F * SPIN_RAMP_TICKS);
        return MAX_SPIN * SPIN_RAMP_TICKS / 2.0F + MAX_SPIN * (elapsed - SPIN_RAMP_TICKS);
    }

    /** Where rune {@code i} sits in the ring, relative to the mod. */
    private static Vector3f ringPosition(int i, float direction, Quaternionf tilt, float radius, float time,
                                         float bobTime) {
        float angle = orbitAngle(i, direction, time);
        // Each rune rises and falls a little out of step with its neighbours
        float bob = Mth.sin(bobTime * 0.08F + i * 1.7F) * 0.06F;
        return new Vector3f(Mth.cos(angle) * radius, bob, Mth.sin(angle) * radius).rotate(tilt);
    }

    private static float orbitAngle(int i, float direction, float time) {
        return direction * time * ORBIT_SPEED + i * Mth.TWO_PI / RUNE_COUNT;
    }

    /**
     * The end of an infusion, {@code t} ticks after the last orb landed. The runes explode out of their ring, each its
     * own way, fast at first then slowing; hang there a moment, drifting outward; then rush back in, faster and
     * faster, all striking the mod at once just as it finishes.
     */
    private void renderBurstRune(InfuserBaseEntity bench, long seed, int i, Vector3f ringPos, float t, char glyph,
                                 int color, Vector3f center, PoseStack poseStack, MultiBufferSource buffer) {
        float burstTicks = bench.runeBurstTicks(), hangTicks = bench.runeHangTicks();
        float rushStart = burstTicks + hangTicks;
        float rush = (t - rushStart) / bench.runeRushTicks();
        if (rush >= 1.0F) return;

        Vector3f out = burstPoint(seed, i);
        if (strugglesAtPeak(bench)) {
            float reach;
            float scale = RUNE_SCALE * BURST_GROWTH;
            if (t < burstTicks) {
                // Snapping out of the mod, flung hard then slowing
                float left = 1.0F - t / burstTicks;
                reach = 1.0F - left * left * left;
                scale = RUNE_SCALE * Mth.lerp(reach, 1.0F, BURST_GROWTH);
            } else {
                // Held at its peak...
                if (rush <= 0.0F) {
                    reach = 1.0F;
                } else {
                    // ...then snapped back in, faster and faster
                    float pull = rush * rush;
                    reach = 1.0F - pull;
                    scale *= 1.0F - pull;
                }
            }
            Vector3f at = new Vector3f(out).mul(reach);
            drawRune(center.x + at.x, center.y + at.y, center.z + at.z, scale, glyph, color, poseStack, buffer);
            return;
        }
        Vector3f pos;
        float scale;
        if (t < burstTicks) {
            // Bursting out of the ring, flung hard then slowing
            float burst = 1.0F - t / burstTicks;
            burst = 1.0F - burst * burst * burst;
            pos = new Vector3f(ringPos).lerp(out, burst);
            scale = RUNE_SCALE * Mth.lerp(burst, 1.0F, BURST_GROWTH);
        } else {
            // Drifting a little further out while it hangs, then pulled back in from wherever it got to
            float drift = Math.min((t - burstTicks) / hangTicks, 1.0F);
            Vector3f hung = new Vector3f(out).mul(Mth.lerp(InfuserBaseEntity.ease(drift), 1.0F, BURST_DRIFT));
            if (rush <= 0.0F) {
                pos = hung;
                scale = RUNE_SCALE * BURST_GROWTH;
            } else {
                float pull = rush * rush;
                pos = hung.lerp(new Vector3f(), pull);
                scale = RUNE_SCALE * BURST_GROWTH * (1.0F - pull);
            }
        }
        drawRune(center.x + pos.x, center.y + pos.y, center.z + pos.z, scale, glyph, color, poseStack, buffer);
    }

    /**
     * Whether the runes, having snapped out, hold still at their peak while they hang before they're snapped back in,
     * rather than drifting outward.
     */
    protected boolean strugglesAtPeak(InfuserBaseEntity bench) {
        return false;
    }

    /** Where rune {@code i} bursts out to, relative to the mod: its own direction and distance, never far below. */
    private static Vector3f burstPoint(long seed, int i) {
        RandomSource random = RandomSource.create(seed * 31L + i * 0x9E3779B97F4A7C15L);
        // Spread evenly round the mod, give or take, at a random height
        float angle = (i + random.nextFloat() * 0.6F) * Mth.TWO_PI / RUNE_COUNT;
        float y = Mth.lerp(random.nextFloat(), BURST_MIN_Y, 0.85F);
        float flat = Mth.sqrt(1.0F - y * y);
        float distance = Mth.lerp(random.nextFloat(), BURST_MIN_DISTANCE, BURST_MAX_DISTANCE);
        return new Vector3f(Mth.cos(angle) * flat, y, Mth.sin(angle) * flat).mul(distance);
    }

    /** Draws a rune at a spot relative to the block, facing the viewer. */
    private void drawRune(float x, float y, float z, float scale, char glyph, int color, PoseStack poseStack,
                          MultiBufferSource buffer) {
        Camera camera = dispatcher.camera;
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        // Always faces the viewer, like a name tag
        if (camera != null) poseStack.mulPose(camera.rotation());
        poseStack.scale(scale, -scale, scale);

        Component rune = Component.literal(String.valueOf(glyph)).withStyle(RUNE_STYLE);
        font.drawInBatch(rune, -font.width(rune) / 2.0F, -font.lineHeight / 2.0F, color, false,
                poseStack.last().pose(), buffer, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }

    /** Experience orbs leaving the player every {@link InfuserBaseEntity#ORB_INTERVAL} ticks and arcing into the mod. */
    private void renderOrbs(InfuserBaseEntity bench, float elapsed, float partialTick, Vector3f center,
                            PoseStack poseStack, MultiBufferSource buffer) {
        Player player = bench.getInfusingPlayer();
        if (player == null) return;
        BlockPos blockPos = bench.getBlockPos();
        Vec3 playerPos = player.getPosition(partialTick);
        Vector3f from = new Vector3f((float) (playerPos.x - blockPos.getX()),
                (float) (playerPos.y - blockPos.getY() + player.getBbHeight() * 0.55F),
                (float) (playerPos.z - blockPos.getZ()));
        Vector3f to = new Vector3f(center);
        // Sideways, for the orbs to swing out along
        Vector3f side = new Vector3f(to).sub(from).cross(0.0F, 1.0F, 0.0F);
        if (side.lengthSquared() > 1.0E-4F) side.normalize();

        VertexConsumer consumer = buffer.getBuffer(XP_ORB_RENDER_TYPE);
        Camera camera = dispatcher.camera;
        int orbs = DRAIN_TICKS / ORB_INTERVAL;
        for (int k = 0; k < orbs; k++) {
            float flight = (elapsed - k * ORB_INTERVAL) / ORB_FLIGHT_TICKS;
            if (flight < 0.0F || flight >= 1.0F) continue;

            RandomSource random = RandomSource.create(blockPos.asLong() * 31L + k);
            float arc = Mth.sin(Mth.PI * flight);
            // Slow to leave the player, then pulled into the mod, sagging down on the way rather than rising, so it
            // stays out of the player's face
            Vector3f pos = new Vector3f(from).lerp(to, flight * flight)
                    .add(0.0F, -arc * (ORB_SAG_MIN + random.nextFloat() * ORB_SAG_RANGE), 0.0F)
                    .add(new Vector3f(side).mul(arc * (random.nextFloat() - 0.5F) * 1.2F));

            poseStack.pushPose();
            poseStack.translate(pos.x, pos.y, pos.z);
            if (camera != null) poseStack.mulPose(camera.rotation());
            float size = ORB_SIZE * (1.0F - 0.6F * flight);
            poseStack.scale(size, size, size);
            renderOrb(poseStack.last(), consumer, random.nextInt(4), bench.time + partialTick + k * 5);
            poseStack.popPose();
        }
    }

    /** One orb, drawn like vanilla's: a camera-facing sprite that shimmers between green and yellow. */
    protected static void renderOrb(PoseStack.Pose pose, VertexConsumer consumer, int icon, float time) {
        float u0 = (icon % 4 * 16) / 64.0F;
        float u1 = (icon % 4 * 16 + 16) / 64.0F;
        float v0 = (icon / 4 * 16) / 64.0F;
        float v1 = (icon / 4 * 16 + 16) / 64.0F;
        float shimmer = time / 2.0F;
        int r = (int) ((Mth.sin(shimmer) + 1.0F) * 0.5F * 255.0F);
        int b = (int) ((Mth.sin(shimmer + 4.1887903F) + 1.0F) * 0.1F * 255.0F);
        orbVertex(consumer, pose, -0.5F, -0.25F, r, b, u0, v1);
        orbVertex(consumer, pose, 0.5F, -0.25F, r, b, u1, v1);
        orbVertex(consumer, pose, 0.5F, 0.75F, r, b, u1, v0);
        orbVertex(consumer, pose, -0.5F, 0.75F, r, b, u0, v0);
    }

    private static void orbVertex(VertexConsumer consumer, PoseStack.Pose pose, float x, float y, int r, int b,
                                  float u, float v) {
        consumer.addVertex(pose, x, y, 0.0F)
                .setColor(r, 255, b, 128)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    /**
     * Rocks the ring smoothly between leaning {@link #MAX_TILT} one way and the other around a level axis, while that
     * axis slowly turns so the ring leans a different way over time. A negative direction runs it all backwards.
     */
    private static Quaternionf rockingTilt(long seed, float direction, float time) {
        // Each bench and ring starts at a different point in its rocking
        RandomSource random = RandomSource.create(seed);
        float axis = random.nextFloat() * Mth.TWO_PI + direction * time * SWEEP_SPEED;
        float angle = MAX_TILT * Mth.sin(random.nextFloat() * Mth.TWO_PI + direction * time * TUMBLE_SPEED);
        return new Quaternionf().rotationAxis(angle, Mth.cos(axis), 0.0F, Mth.sin(axis));
    }

    /** A letter for rune {@code index}, changing every {@link #RUNE_CHANGE_TICKS} at a different moment per rune. */
    private static char glyph(long seed, int index, int ticks) {
        long step = (ticks + index * 7L) / RUNE_CHANGE_TICKS;
        long hash = seed * 31L + index * 0x9E3779B97F4A7C15L + step * 0xC2B2AE3D27D4EB4FL;
        hash ^= hash >>> 29;
        return (char) ('a' + Math.floorMod(hash, 26));
    }

    protected static int runeColor(ItemStack mod, Level level) {
        if (mod.is(FunkysEnchants.TAINTED_MOD_ITEM.get())) return TAINTED_COLOR;
        return switch (ModRarity.of(mod, level != null ? level.registryAccess() : null)) {
            case COMMON -> COMMON_COLOR;
            case EPIC -> EPIC_COLOR;
            case LEGENDARY -> LEGENDARY_COLOR;
            case CURSE -> CURSE_COLOR;
        };
    }

    @Override
    public AABB getRenderBoundingBox(InfuserBaseEntity bench) {
        // While infusing, the orbs start at the player and the runes climb well above the block
        if (bench.isInfusing()) return new AABB(bench.getBlockPos()).inflate(34.0);
        return new AABB(bench.getBlockPos()).expandTowards(0, 1.0, 0).inflate(0.25, 0, 0.25);
    }
}
