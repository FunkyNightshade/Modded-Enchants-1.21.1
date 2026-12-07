package net.funky_nightshade.funkysenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Client side of Dismemberment: a severed mob's body stops being drawn and its own model comes apart into its top-level parts
 * (a zombie's head, body, arms and legs; a spider's body and eight legs; a creeper's head, body and feet), each
 * starting exactly where and how it was the moment the mob died. They burst away from whoever made the kill, tumbling,
 * landing with the step sound of the block they hit (and a clack of bone for skeletons),
 * lie there a moment and then vanish (the severed ones into their loot, which the server drops nearby).
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class DismembermentClient {
    private static final double GRAVITY = 0.07, DRAG = 0.98;
    private static final int HIDE_TICKS = 40;
    /** A little extra spread on top of the server's blast, so no two pieces fly quite alike. */
    private static final double JITTER = 0.04;
    /** How fast a piece tumbles while it flies, in degrees a tick. */
    private static final float TUMBLE = 14.0F;
    /** How loud a piece landing is, against the full sound of its block. */
    private static final float LAND_VOLUME = 0.5F;

    private static final class Gib {
        final ClientLevel level;
        final ResourceLocation texture;
        final Vec3 base;            // the mob's feet
        final float bodyYaw, scale;
        final Matrix4f rendererScale; // the renderer's own scaling (a swelling creeper, a giant...)
        final ModelPart root;       // a hierarchical model's root, whose pose the part sits under, or null
        final PartPose rootPose;
        final ModelPart part;
        final Map<ModelPart, PartPose> poses; // the part and everything under it, as they were
        final Vector3f toppleAxis;
        final Vector3f pivot;       // where its pivot was in the world when the mob died
        Vec3 offset = Vec3.ZERO, prevOffset = Vec3.ZERO, motion;
        float topple, prevTopple;
        int lying = -1;
        float settleTo;             // the turn it eases into once down, so it lies flat
        double groundY;
        boolean bony;               // a skeleton's, which clatters as it lands

        Gib(ClientLevel level, ResourceLocation texture, Vec3 base, float bodyYaw, float scale, Matrix4f rendererScale,
            ModelPart root, ModelPart part, Vector3f toppleAxis, Vector3f pivot, Vec3 motion) {
            this.level = level;
            this.texture = texture;
            this.base = base;
            this.bodyYaw = bodyYaw;
            this.scale = scale;
            this.rendererScale = rendererScale;
            this.root = root;
            this.rootPose = root == null ? null : root.storePose();
            this.part = part;
            this.poses = snapshot(part);
            this.toppleAxis = toppleAxis;
            this.pivot = pivot;
            this.motion = motion;
        }
    }

    private static final List<Gib> gibs = new ArrayList<>();
    /** Severed mobs not to draw, with the game time to stop hiding them by. */
    private static final Map<Integer, Long> hidden = new HashMap<>();

    private DismembermentClient() {}

    static void dismember(DismembermentPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) return;
        hidden.put(payload.entityId(), level.getGameTime() + HIDE_TICKS);
        Entity entity = level.getEntity(payload.entityId());
        // A baby bursts (the server's blood) and leaves its loot, but doesn't come apart
        if (!(entity instanceof LivingEntity living) || living.isBaby()) return;
        EntityRenderer<? super LivingEntity> renderer = minecraft.getEntityRenderDispatcher().getRenderer(living);
        if (!(renderer instanceof LivingEntityRenderer<?, ?> livingRenderer)) return;
        @SuppressWarnings("unchecked")
        LivingEntityRenderer<LivingEntity, EntityModel<LivingEntity>> typed =
                (LivingEntityRenderer<LivingEntity, EntityModel<LivingEntity>>) livingRenderer;
        EntityModel<LivingEntity> model = typed.getModel();
        ResourceLocation texture = typed.getTextureLocation(living);

        // Its parts, and for a hierarchical model the root they hang from
        ModelPart root = null;
        List<ModelPart> parts = new ArrayList<>();
        if (model instanceof HierarchicalModel<?> hierarchical) {
            root = hierarchical.root();
            parts.addAll(childrenOf(root));
        } else if (model instanceof AgeableListModel<?> listModel) {
            parts.addAll(listParts(listModel, "headParts"));
            parts.addAll(listParts(listModel, "bodyParts"));
        }
        if (parts.isEmpty()) return; // a model this can't take apart: it just bursts (the server's particles)

        float partialTick = minecraft.getTimer().getGameTimeDeltaPartialTick(false);
        Vec3 base = living.getPosition(partialTick);
        float bodyYaw = Mth.rotLerp(partialTick, living.yBodyRotO, living.yBodyRot);
        float scale = living.getScale();
        Matrix4f rendererScale = rendererScale(typed, living, partialTick);
        var random = level.getRandom();
        for (ModelPart part : parts) {
            if (!part.visible) continue;
            // Where its pivot is in the world now, and so how far it has to drop
            PoseStack where = new PoseStack();
            applyBody(where, base, Vec3.ZERO, bodyYaw, scale, rendererScale);
            if (root != null) root.translateAndRotate(where);
            Vector3f pivot = where.last().pose().transformPosition(part.x / 16.0F, part.y / 16.0F, part.z / 16.0F,
                    new Vector3f());
            // Tumbles end over end about a level axis, so a quarter turn lays it down on a side
            Vector3f axis = new Vector3f(random.nextFloat() - 0.5F, 0.0F, random.nextFloat() - 0.5F);
            if (axis.lengthSquared() < 1.0E-4F) axis.set(1, 0, 0);
            // Blown away from whoever made the kill (the server's velocities), each piece a little differently
            Vec3 blast = payload.velocities().isEmpty() ? Vec3.ZERO
                    : new Vec3(payload.velocities().get(parts.indexOf(part) % payload.velocities().size()));
            Vec3 motion = blast.add((random.nextDouble() - 0.5) * JITTER, (random.nextDouble() - 0.5) * JITTER,
                    (random.nextDouble() - 0.5) * JITTER);
            Gib gib = new Gib(level, texture, base, bodyYaw, scale, rendererScale, root, part, axis.normalize(), pivot,
                    motion);
            gib.bony = !payload.bloody();
            gibs.add(gib);
        }
    }

    // ---- taking a model apart ----

    @SuppressWarnings("unchecked")
    private static List<ModelPart> childrenOf(ModelPart part) {
        Map<String, ModelPart> children = ObfuscationReflectionHelper.getPrivateValue(ModelPart.class, part, "children");
        return children == null ? List.of() : new ArrayList<>(children.values());
    }

    @SuppressWarnings("unchecked")
    private static List<ModelPart> listParts(AgeableListModel<?> model, String method) {
        try {
            Method found = ObfuscationReflectionHelper.findMethod(AgeableListModel.class, method);
            List<ModelPart> parts = new ArrayList<>();
            ((Iterable<ModelPart>) found.invoke(model)).forEach(parts::add);
            return parts;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return List.of();
        }
    }

    /** The renderer's own extra scaling for this mob (LivingEntityRenderer#scale), as a matrix. */
    private static Matrix4f rendererScale(LivingEntityRenderer<LivingEntity, ?> renderer, LivingEntity entity,
                                          float partialTick) {
        PoseStack stack = new PoseStack();
        try {
            Method scale = ObfuscationReflectionHelper.findMethod(LivingEntityRenderer.class, "scale",
                    LivingEntity.class, PoseStack.class, float.class);
            scale.invoke(renderer, entity, stack, partialTick);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // no extra scaling then
        }
        return new Matrix4f(stack.last().pose());
    }

    /** Every part from this one down, with its pose now. */
    private static Map<ModelPart, PartPose> snapshot(ModelPart part) {
        Map<ModelPart, PartPose> poses = new IdentityHashMap<>();
        part.getAllParts().forEach(each -> poses.put(each, each.storePose()));
        return poses;
    }

    /** The transforms LivingEntityRenderer puts a model through, from the mob's feet. */
    private static void applyBody(PoseStack pose, Vec3 base, Vec3 offset, float bodyYaw, float scale,
                                  Matrix4f rendererScale) {
        pose.translate(base.x + offset.x, base.y + offset.y, base.z + offset.z);
        pose.scale(scale, scale, scale);
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
        pose.scale(-1.0F, -1.0F, 1.0F);
        pose.last().pose().mul(rendererScale);
        pose.translate(0.0F, -1.501F, 0.0F);
    }

    /**
     * The light where the piece actually is (its pivot, moved as far as it's flown), taken from the block it sits in,
     * or the one above if that's solid (a piece lying on the ground can dip into the top of the block under it).
     */
    private static int lightAt(Gib gib, Vec3 offset) {
        BlockPos pos = BlockPos.containing(gib.pivot.x + offset.x, gib.pivot.y + offset.y + 0.1, gib.pivot.z + offset.z);
        if (gib.level.getBlockState(pos).isSolidRender(gib.level, pos)) pos = pos.above();
        return LevelRenderer.getLightColor(gib.level, pos);
    }

    private static double groundBelow(ClientLevel level, Vector3f from) {
        BlockPos.MutableBlockPos pos = BlockPos.containing(from.x, from.y, from.z).mutable();
        for (int i = 0; i < 16 && pos.getY() > level.getMinBuildHeight(); i++) {
            var shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (!shape.isEmpty()) return pos.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
            pos.move(0, -1, 0);
        }
        return from.y - 1.0;
    }

    // ---- hiding the body, and the parts falling ----

    @SubscribeEvent
    static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
        if (hidden.containsKey(event.getEntity().getId())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            gibs.clear();
            hidden.clear();
            return;
        }
        hidden.values().removeIf(until -> level.getGameTime() > until);
        Iterator<Gib> iterator = gibs.iterator();
        while (iterator.hasNext()) {
            Gib gib = iterator.next();
            if (gib.level != level) {
                iterator.remove();
                continue;
            }
            gib.prevOffset = gib.offset;
            gib.prevTopple = gib.topple;
            if (gib.lying >= 0) {
                // Settles flat over its first few ticks down, resting on its lowest point
                if (gib.topple != gib.settleTo) {
                    float left = gib.settleTo - gib.topple;
                    gib.topple = Math.abs(left) < 2.0F ? gib.settleTo : gib.topple + left * 0.5F;
                    rest(gib);
                }
                // Lies where it fell, then goes in a puff (the severed ones into their loot)
                if (++gib.lying >= DismembermentEffect.LIE_TICKS) {
                    Vec3 at = gib.base.add(gib.offset);
                    level.addParticle(ParticleTypes.POOF, at.x, at.y + 0.2, at.z, 0, 0.02, 0);
                    iterator.remove();
                }
                continue;
            }
            gib.motion = new Vec3(gib.motion.x * DRAG, (gib.motion.y - GRAVITY) * DRAG, gib.motion.z * DRAG);
            gib.offset = gib.offset.add(gib.motion);
            gib.topple += TUMBLE;
            // Down once its lowest point reaches the ground under wherever it's got to
            Vector3f at = new Vector3f(gib.pivot).add((float) gib.offset.x, (float) gib.offset.y, (float) gib.offset.z);
            double ground = groundBelow(level, at);
            float[] extent = extent(gib, gib.offset, gib.topple);
            if (gib.motion.y < 0 && extent[0] <= ground + 0.01) {
                gib.groundY = ground;
                gib.settleTo = flattest(gib);
                gib.lying = 0;
                rest(gib);
                landSound(level, gib, at);
            }
        }
    }

    /**
     * A piece hitting the ground: the step sound of the block it lands on, and for a skeleton a bone clack too.
     * Each piece makes its own, so a mob coming apart lands as a patter of thuds.
     */
    private static void landSound(ClientLevel level, Gib gib, Vector3f at) {
        BlockPos pos = BlockPos.containing(at.x, gib.groundY - 0.01, at.z);
        BlockState state = level.getBlockState(pos);
        var random = level.getRandom();
        float pitch = 0.9F + random.nextFloat() * 0.2F;
        if (!state.isAir()) {
            SoundType sound = state.getSoundType(level, pos, null);
            level.playLocalSound(at.x, gib.groundY, at.z, sound.getStepSound(), SoundSource.NEUTRAL,
                    sound.getVolume() * LAND_VOLUME, sound.getPitch() * pitch, false);
        }
        if (gib.bony) {
            level.playLocalSound(at.x, gib.groundY, at.z, SoundEvents.BONE_BLOCK_HIT, SoundSource.HOSTILE,
                    LAND_VOLUME, pitch * 1.2F, false);
        }
    }

    // ---- lying flat ----

    /** Of the quarter turns either side of how it's turned now, the one that leaves it lowest: lying on a side. */
    private static float flattest(Gib gib) {
        float base = (float) Math.floor(gib.topple / 90.0F) * 90.0F;
        float best = base, bestHeight = Float.MAX_VALUE;
        for (int i = -1; i <= 2; i++) {
            float angle = base + i * 90.0F;
            float[] e = extent(gib, gib.offset, angle);
            float height = e[1] - e[0];
            // Nearer turns win ties, so it doesn't spin round further than it needs to
            if (height < bestHeight - 0.01F
                    || Math.abs(height - bestHeight) <= 0.01F && Math.abs(angle - gib.topple) < Math.abs(best - gib.topple)) {
                best = angle;
                bestHeight = height;
            }
        }
        return best;
    }

    /** Sits it on the ground: its lowest point just on top. */
    private static void rest(Gib gib) {
        float[] e = extent(gib, gib.offset, gib.topple);
        gib.offset = new Vec3(gib.offset.x, gib.offset.y + (gib.groundY + 0.01 - e[0]), gib.offset.z);
    }

    /** The lowest and highest world heights of the piece's boxes, posed and turned as it would be drawn. */
    private static float[] extent(Gib gib, Vec3 offset, float topple) {
        PoseStack stack = new PoseStack();
        applyBody(stack, gib.base, offset, gib.bodyYaw, gib.scale, gib.rendererScale);
        if (gib.rootPose != null) applyPose(stack, gib.rootPose);
        float pivotX = gib.part.x / 16.0F, pivotY = gib.part.y / 16.0F, pivotZ = gib.part.z / 16.0F;
        PartPose own = gib.poses.get(gib.part);
        if (own != null) { pivotX = own.x / 16.0F; pivotY = own.y / 16.0F; pivotZ = own.z / 16.0F; }
        stack.translate(pivotX, pivotY, pivotZ);
        stack.mulPose(Axis.of(gib.toppleAxis).rotationDegrees(topple));
        stack.translate(-pivotX, -pivotY, -pivotZ);
        float[] out = {Float.MAX_VALUE, -Float.MAX_VALUE};
        corners(gib, gib.part, stack, out);
        if (out[0] > out[1]) {
            // No boxes at all: just its pivot
            float y = stack.last().pose().transformPosition(pivotX, pivotY, pivotZ, new Vector3f()).y;
            out[0] = out[1] = y;
        }
        return out;
    }

    private static void corners(Gib gib, ModelPart part, PoseStack stack, float[] out) {
        stack.pushPose();
        PartPose pose = gib.poses.get(part);
        if (pose != null) applyPose(stack, pose); else part.translateAndRotate(stack);
        Matrix4f matrix = stack.last().pose();
        Vector3f corner = new Vector3f();
        for (ModelPart.Cube cube : cubesOf(part)) {
            for (int i = 0; i < 8; i++) {
                matrix.transformPosition(((i & 1) == 0 ? cube.minX : cube.maxX) / 16.0F,
                        ((i & 2) == 0 ? cube.minY : cube.maxY) / 16.0F,
                        ((i & 4) == 0 ? cube.minZ : cube.maxZ) / 16.0F, corner);
                out[0] = Math.min(out[0], corner.y);
                out[1] = Math.max(out[1], corner.y);
            }
        }
        for (ModelPart child : childrenOf(part)) corners(gib, child, stack, out);
        stack.popPose();
    }

    /** The same move and turn ModelPart#translateAndRotate makes, from a stored pose. */
    private static void applyPose(PoseStack stack, PartPose pose) {
        stack.translate(pose.x / 16.0F, pose.y / 16.0F, pose.z / 16.0F);
        if (pose.xRot != 0.0F || pose.yRot != 0.0F || pose.zRot != 0.0F) {
            stack.mulPose(new org.joml.Quaternionf().rotationZYX(pose.zRot, pose.yRot, pose.xRot));
        }
    }

    @SuppressWarnings("unchecked")
    private static List<ModelPart.Cube> cubesOf(ModelPart part) {
        List<ModelPart.Cube> cubes = ObfuscationReflectionHelper.getPrivateValue(ModelPart.class, part, "cubes");
        return cubes == null ? List.of() : cubes;
    }

    @SubscribeEvent
    static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || gibs.isEmpty()) return;
        Minecraft minecraft = Minecraft.getInstance();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        PoseStack poseStack = event.getPoseStack();
        for (Gib gib : gibs) {
            Vec3 offset = gib.prevOffset.lerp(gib.offset, partialTick);
            poseStack.pushPose();
            poseStack.translate(-camera.x, -camera.y, -camera.z);
            applyBody(poseStack, gib.base, offset, gib.bodyYaw, gib.scale, gib.rendererScale);
            // Its root's pose as it was (and the part's own, and all under it), put back afterwards
            PartPose rootNow = gib.root == null ? null : gib.root.storePose();
            if (gib.root != null) {
                gib.root.loadPose(gib.rootPose);
                gib.root.translateAndRotate(poseStack);
            }
            Map<ModelPart, PartPose> now = new IdentityHashMap<>();
            gib.poses.forEach((part, pose) -> {
                now.put(part, part.storePose());
                part.loadPose(pose);
            });
            // Toppling about its own pivot
            float pivotX = gib.part.x / 16.0F, pivotY = gib.part.y / 16.0F, pivotZ = gib.part.z / 16.0F;
            poseStack.translate(pivotX, pivotY, pivotZ);
            poseStack.mulPose(Axis.of(gib.toppleAxis).rotationDegrees(Mth.lerp(partialTick, gib.prevTopple, gib.topple)));
            poseStack.translate(-pivotX, -pivotY, -pivotZ);

            int light = lightAt(gib, offset);
            VertexConsumer consumer = buffers.getBuffer(RenderType.entityCutoutNoCull(gib.texture));
            boolean visible = gib.part.visible;
            gib.part.visible = true;
            gib.part.render(poseStack, consumer, light, OverlayTexture.NO_OVERLAY);
            gib.part.visible = visible;

            now.forEach(ModelPart::loadPose);
            if (gib.root != null) gib.root.loadPose(rootNow);
            poseStack.popPose();
        }
        buffers.endBatch();
    }
}
