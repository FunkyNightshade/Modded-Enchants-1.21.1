package net.funky_nightshade.moddedenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.funky_nightshade.moddedenchants.block.entity.UpgradeBenchEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Floats the bench's mod above it, bobbing and turning like the enchanting table's book, with a ring of runes
 * orbiting it in the mod's rarity color.
 */
public class UpgradeBenchRenderer implements BlockEntityRenderer<UpgradeBenchEntity> {
    // High enough above the tabletop (0.75) that the rune ring clears it even when it rolls upright
    private static final float MOD_HEIGHT = 0.75F + 0.375F;

    // The enchanting table's Standard Galactic Alphabet
    private static final Style RUNE_STYLE = Style.EMPTY.withFont(ResourceLocation.withDefaultNamespace("alt"));
    // Any extra rings are the same size, each tumbling and orbiting the opposite way to the one before
    private static final int RING_COUNT = 1;
    private static final float RING_RADIUS = 0.39F;
    private static final float RUNES_PER_BLOCK = 16.0F / 0.45F;
    private static final float ORBIT_SPEED = 0.04F;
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

    private static final int COMMON_COLOR = 0xAAAAAA;
    private static final int EPIC_COLOR = 0xA020F0;
    private static final int LEGENDARY_COLOR = 0x17DD62;
    private static final int CURSE_COLOR = 0x800000;
    private static final int TAINTED_COLOR = 0x258474;

    private final ItemRenderer itemRenderer;
    private final Font font;
    private final BlockEntityRenderDispatcher dispatcher;

    public UpgradeBenchRenderer(BlockEntityRendererProvider.Context context) {
        this.itemRenderer = context.getItemRenderer();
        this.font = context.getFont();
        this.dispatcher = context.getBlockEntityRenderDispatcher();
    }

    @Override
    public void render(UpgradeBenchEntity bench, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        ItemStack mod = bench.getMod();
        // Benches placed before they remembered their mod show a plain one
        if (mod.isEmpty()) mod = new ItemStack(ModdedEnchants.ENCHANT_MOD_ITEM.get());

        float time = bench.time + partialTick;
        float rot = bench.oRot + Mth.wrapDegrees((bench.rot - bench.oRot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * partialTick;
        float modY = MOD_HEIGHT + Mth.sin(time * 0.1F) * 0.03F;

        poseStack.pushPose();
        poseStack.translate(0.5F, modY, 0.5F);
        // Turns the face of the mod toward the angle the bench is tracking
        poseStack.mulPose(Axis.YP.rotation(Mth.HALF_PI - rot));
        poseStack.scale(0.6F, 0.6F, 0.6F);
        itemRenderer.renderStatic(mod, ItemDisplayContext.FIXED, packedLight, OverlayTexture.NO_OVERLAY,
                poseStack, buffer, bench.getLevel(), (int) bench.getBlockPos().asLong());
        poseStack.popPose();

        // The runes run on their own clock, which races ahead for a moment whenever the mod locks on to a player
        float runeTime = Mth.lerp(partialTick, bench.oRuneTime, bench.runeTime);
        float ringTime = Mth.lerp(partialTick, bench.oRingTime, bench.ringTime);
        // Grows with the burst's speed and shrinks back as it winds down
        float burst = Mth.lerp(partialTick, bench.oBurst, bench.burst);
        float radius = RING_RADIUS * (1.0F + (BURST_EXPANSION - 1.0F) * burst);
        renderRunes(bench, mod, runeTime, ringTime, radius, modY, poseStack, buffer);
    }

    private void renderRunes(UpgradeBenchEntity bench, ItemStack mod, float time, float ringTime, float radius,
                             float modY, PoseStack poseStack, MultiBufferSource buffer) {
        int color = 0xFF000000 | runeColor(mod, bench.getLevel());
        for (int ring = 0; ring < RING_COUNT; ring++) {
            // Every ring rocks and orbits the opposite way to the one before it
            long seed = bench.getBlockPos().asLong() + ring * 0x5DEECE66DL;
            float direction = ring % 2 == 0 ? 1.0F : -1.0F;
            Quaternionf tilt = rockingTilt(seed, direction, ringTime);
            renderRing(seed, radius, direction, tilt, color, bench.time, time, modY, poseStack, buffer);
        }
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

    private void renderRing(long seed, float radius, float direction, Quaternionf tilt, int color, int ticks,
                            float time, float modY, PoseStack poseStack, MultiBufferSource buffer) {
        Camera camera = dispatcher.camera;
        // Counted from the ring's normal size, so the same runes just spread out as it expands
        int runeCount = Math.max(1, Math.round(RING_RADIUS * RUNES_PER_BLOCK));

        for (int i = 0; i < runeCount; i++) {
            float angle = direction * time * ORBIT_SPEED + i * Mth.TWO_PI / runeCount;
            // Each rune rises and falls a little out of step with its neighbours
            float bob = Mth.sin(time * 0.08F + i * 1.7F) * 0.06F;
            Vector3f offset = new Vector3f(Mth.cos(angle) * radius, bob, Mth.sin(angle) * radius).rotate(tilt);

            poseStack.pushPose();
            poseStack.translate(0.5F + offset.x, modY + offset.y, 0.5F + offset.z);
            // Always faces the viewer, like a name tag
            if (camera != null) poseStack.mulPose(camera.rotation());
            poseStack.scale(RUNE_SCALE, -RUNE_SCALE, RUNE_SCALE);

            Component rune = Component.literal(String.valueOf(glyph(seed, i, ticks))).withStyle(RUNE_STYLE);
            float x = -font.width(rune) / 2.0F;
            font.drawInBatch(rune, x, -font.lineHeight / 2.0F, color, false, poseStack.last().pose(), buffer,
                    Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            poseStack.popPose();
        }
    }

    /** A letter for rune {@code index}, changing every {@link #RUNE_CHANGE_TICKS} at a different moment per rune. */
    private static char glyph(long seed, int index, int ticks) {
        long step = (ticks + index * 7L) / RUNE_CHANGE_TICKS;
        long hash = seed * 31L + index * 0x9E3779B97F4A7C15L + step * 0xC2B2AE3D27D4EB4FL;
        hash ^= hash >>> 29;
        return (char) ('a' + Math.floorMod(hash, 26));
    }

    private static int runeColor(ItemStack mod, Level level) {
        if (mod.is(ModdedEnchants.TAINTED_MOD_ITEM.get())) return TAINTED_COLOR;
        return switch (ModRarity.of(mod, level != null ? level.registryAccess() : null)) {
            case COMMON -> COMMON_COLOR;
            case EPIC -> EPIC_COLOR;
            case LEGENDARY -> LEGENDARY_COLOR;
            case CURSE -> CURSE_COLOR;
        };
    }

    @Override
    public AABB getRenderBoundingBox(UpgradeBenchEntity bench) {
        return new AABB(bench.getBlockPos()).expandTowards(0, 1.0, 0).inflate(0.25, 0, 0.25);
    }
}
