package net.funky_nightshade.funkysenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.funky_nightshade.funkysenchants.block.entity.ModInfuserEntity;
import net.funky_nightshade.funkysenchants.block.entity.InfuserBaseEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The allay infuser: the infuser's runes and orbs, centred on the mod in the allay's hands rather than over the
 * stand, plus the allay itself and the purple tether crackling between it and the tip of the amethyst shaft.
 */
public class ModInfuserRenderer extends InfuserBaseRenderer {
    /** The tip of the amethyst shaft, relative to the block. */
    private static final Vector3f TETHER_START = new Vector3f(0.5F, 14.0F / 16.0F, 0.5F);
    /** Where the tether meets the allay, and the runes centre on its mod: this far above its feet. */
    private static final float ALLAY_MIDDLE = 0.3F;
    /** While infusing, the mod floats this far above the allay's feet: over its raised hands. */
    private static final float OVER_HEAD = 1.0F;
    /** How long the mod takes to rise from its hands to over its head, and to sink back. */
    private static final float LIFT_TICKS = 12.0F;
    /** The tether's kinks: one every this many blocks of its length, each up to TETHER_JITTER off the straight line. */
    private static final float TETHER_STEP = 0.18F;
    private static final float TETHER_JITTER = 0.07F;
    /** It re-forms (new kinks) this often, in ticks. */
    private static final int TETHER_FLICKER = 2;
    /** The glow around the core, widest last, with how see-through each layer is. */
    private static final float[] TETHER_WIDTHS = {0.012F, 0.03F, 0.055F};
    private static final float[] TETHER_ALPHAS = {0.9F, 0.4F, 0.18F};
    private static final float TETHER_RED = 0.62F, TETHER_GREEN = 0.25F, TETHER_BLUE = 0.95F;
    /** While infusing, the allay leans back this far (degrees) as it lifts the mod over its head, to keep clear of it. */
    private static final float LEAN_BACK = 30.0F;
    /** The experience orbs riding the first stage's lightning: how long each takes to reach the allay, and their size. */
    private static final float BOLT_ORB_TICKS = 10.0F, BOLT_ORB_SIZE = 0.22F;
    /** How far out from the lightning they ride, at most (blocks), and how many times each waves in and out on the way. */
    private static final float BOLT_ORB_SPREAD = 0.35F, BOLT_ORB_WAVES = 2.0F;
    /** How far each wave takes it in toward the lightning and back, as a share of how far out it rides. */
    private static final float BOLT_ORB_WAVE_DEPTH = 0.12F;
    /** The golden angle (radians): stepping round by it spreads things evenly with no two lining up. */
    private static final float GOLDEN_ANGLE = 2.3999632F;
    /** How far (radians, in all) each orb's angle is nudged at random from its even spot. */
    private static final float BOLT_ORB_ANGLE_JITTER = 1.4F;
    /** How fast the mod is already turning (radians a tick) as it rises over the allay's head. */
    private static final float START_SPIN = 0.05F;
    /** The rune ring turns at this share of the mod's spin (the other way). */
    private static final float RING_SPIN_SHARE = 0.5F;
    /** Half the height of the mod as it floats over the allay's head: its base is this far below its middle. */
    private static final float MOD_HALF_HEIGHT = 0.2F;
    /** Where the allay's raised hands are (out to each side, and up from its feet). */
    private static final float HAND_OUT = 0.25F, HAND_UP = 0.5F;
    /** The tendrils from its hands: half the bolts' thickness, finer kinks, running right into the mod. */
    private static final float[] TENDRIL_WIDTHS = {0.006F, 0.015F, 0.0275F};
    private static final float TENDRIL_STEP = 0.12F, TENDRIL_JITTER = 0.03F, MOD_CLEARANCE = 0.0F;
    /** The tendrils' colour for a common mod: the allay's pale sky blue. */
    private static final float TENDRIL_RED = 0.55F, TENDRIL_GREEN = 0.85F, TENDRIL_BLUE = 1.0F;
    /** The experience bolts: as thick as the tether, but kinked more. */
    private static final float BOLT_STEP = 0.3F, BOLT_JITTER = 0.06F;

    /** The allay drawn for each infuser: never in the world, just posed and drawn. */
    private final Map<ModInfuserEntity, Allay> allays = new WeakHashMap<>();
    /** The same for a caught vex. */
    private final Map<ModInfuserEntity, Vex> vexes = new WeakHashMap<>();
    /** Made on first use, once the game's entity models are loaded. */
    private InfuserAllayRenderer allayRenderer;

    public ModInfuserRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(InfuserBaseEntity bench, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        // While the block's being mined the game wraps this buffer to draw the cracks over everything at it; drawing
        // to the level's own buffer instead keeps them on the stand, off the allay, its tether and the runes (as the
        // tainted transmuter does for its skull). Away from mining it's the same buffer anyway.
        buffer = Minecraft.getInstance().renderBuffers().bufferSource();
        if (bench instanceof ModInfuserEntity infuser && bench.getLevel() != null) {
            if (infuser.hasAllay()) {
                Vec3 at = infuser.oAllayPos.lerp(infuser.allayPos, partialTick);
                renderAllay(infuser, at, partialTick, poseStack, buffer);
                renderName(infuser, at, EntityType.ALLAY.getHeight(), poseStack, buffer);
                renderTether(infuser, at, poseStack, buffer);
                renderExperienceBolts(infuser, at, partialTick, poseStack, buffer);
                // The guardian's laser whine under the first stage (kept, though only orbs fly from the player now)
                AllayBeamSound.keepPlaying(infuser);
            } else if (infuser.hasVex()) {
                Vec3 at = infuser.oAllayPos.lerp(infuser.allayPos, partialTick);
                renderVex(infuser, at, partialTick, poseStack, buffer);
                renderName(infuser, at, EntityType.VEX.getHeight(), poseStack, buffer);
                renderTether(infuser, at, poseStack, buffer);
            } else if (infuser.getPulling() >= 0
                    && bench.getLevel().getEntity(infuser.getPulling()) instanceof net.minecraft.world.entity.Mob caught
                    && ModInfuserEntity.isTetherable(caught)) {
                // Reeling one in: the tether reaches out to it
                Vec3 at = caught.getPosition(partialTick).subtract(Vec3.atLowerCornerOf(bench.getBlockPos()));
                renderTether(infuser, at, poseStack, buffer);
            }
        }
        super.render(bench, partialTick, poseStack, buffer, packedLight, packedOverlay);
    }

    /** The runes orbit the allay, round the mod it holds. */
    @Override
    protected Vector3f center(InfuserBaseEntity bench, float partialTick, float modY) {
        if (!(bench instanceof ModInfuserEntity infuser) || !infuser.hasAllay()) {
            return super.center(bench, partialTick, modY);
        }
        Vec3 at = infuser.oAllayPos.lerp(infuser.allayPos, partialTick);
        // Infusing, it floats over the allay's head (rising there from its hands, and sinking back after); otherwise
        // it's in its hands
        float lift = lift(infuser, partialTick);
        float overHead = OVER_HEAD + Mth.sin((infuser.time + partialTick) * 0.1F) * 0.03F;
        float height = Mth.lerp(lift, ALLAY_MIDDLE, overHead);
        return new Vector3f((float) at.x, (float) at.y + height, (float) at.z);
    }

    /**
     * How far the mod is from the allay's hands (0) to over its head (1): it rises over LIFT_TICKS as an infusion
     * starts, and sinks back the same way once it's done, while the allay holds it before handing it over.
     */
    private static float lift(ModInfuserEntity infuser, float partialTick) {
        Level level = infuser.getLevel();
        if (level == null || infuser.getMod().isEmpty()) return 0.0F;
        if (infuser.isInfusing()) {
            float t = (level.getGameTime() - infuser.getChargeStart() + partialTick) / LIFT_TICKS;
            return InfuserBaseEntity.ease(t);
        }
        if (infuser.getGiveStart() > 0) {
            float t = (level.getGameTime() - infuser.getGiveStart() + partialTick) / LIFT_TICKS;
            return 1.0F - InfuserBaseEntity.ease(t);
        }
        return 0.0F;
    }

    /**
     * With its allay, the runes only appear for an infusion: they come out of the mod and spread into their ring as it
     * rises over the allay's head, then carry on as the plain infuser's do.
     */
    @Override
    protected float runeEmergence(InfuserBaseEntity bench, float partialTick) {
        if (!(bench instanceof ModInfuserEntity infuser) || !infuser.hasAllay()) return 1.0F;
        if (!infuser.isInfusing() || infuser.getLevel() == null) return 0.0F;
        float t = infuser.getLevel().getGameTime() - infuser.getChargeStart() + partialTick;
        return InfuserBaseEntity.ease(t / LIFT_TICKS);
    }

    /**
     * With an allay, the mod is already turning slowly as it rises over the allay's head, and speeds up steadily from
     * there until the runes burst out, ending twice as fast as the plain infuser's.
     */
    @Override
    protected float modSpin(InfuserBaseEntity bench, float elapsed, float partialTick) {
        if (!(bench instanceof ModInfuserEntity infuser) || !infuser.hasAllay() || infuser.getLevel() == null) {
            return super.modSpin(bench, elapsed, partialTick);
        }
        if (!infuser.isInfusing()) return 0.0F;
        float t = Math.max(0.0F, infuser.getLevel().getGameTime() - infuser.getChargeStart() + partialTick);
        float ramp = ModInfuserEntity.BURST_AT;
        float top = MAX_SPIN * 2.0F;
        // Its speed climbs evenly from START_SPIN to top over the ramp, then holds: this is how far that turns it
        if (t < ramp) return START_SPIN * t + (top - START_SPIN) * t * t / (2.0F * ramp);
        return START_SPIN * ramp + (top - START_SPIN) * ramp / 2.0F + top * (t - ramp);
    }

    /**
     * With an allay, the ring turns with the mod's spin, at RING_SPIN_SHARE of its speed and speeding up the same way,
     * but the other way round
     * (a turn of the mod one way is a turn of the ring's angle the other, in how each is drawn).
     */
    @Override
    protected float runeOrbitTime(InfuserBaseEntity bench, float runeTime, float elapsed, float partialTick) {
        if (!(bench instanceof ModInfuserEntity infuser) || !infuser.hasAllay() || !infuser.isInfusing()) {
            return runeTime;
        }
        return modSpin(bench, elapsed, partialTick) * RING_SPIN_SHARE / ORBIT_SPEED;
    }

    /** With an allay, the experience comes as lightning through it instead of orbs. */
    @Override
    protected boolean drawsOrbs(InfuserBaseEntity bench) {
        return !(bench instanceof ModInfuserEntity infuser) || !infuser.hasAllay();
    }

    /** Only while infusing, floating over its head (the rest of the time the allay holds it), or with no allay. */
    @Override
    protected boolean drawsModItem(InfuserBaseEntity bench) {
        if (!(bench instanceof ModInfuserEntity infuser) || !infuser.hasAllay()) return true;
        return lift(infuser, net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false)) > 0.0F;
    }

    private void renderAllay(ModInfuserEntity infuser, Vec3 at, float partialTick, PoseStack poseStack,
                             MultiBufferSource buffer) {
        Level level = infuser.getLevel();
        Allay allay = allays.get(infuser);
        if (allay == null || allay.level() != level) {
            allay = EntityType.ALLAY.create(level);
            if (allay == null) return;
            allays.put(infuser, allay);
        }
        // Holding the mod, arms out, as an allay carrying an item; while infusing, hands up with it floating over them
        boolean floating = lift(infuser, partialTick) > 0.0F;
        ItemStack mod = floating ? ItemStack.EMPTY : infuser.getMod();
        // With no mod in its hands, the treasure it's keeping
        if (mod.isEmpty() && !floating) mod = infuser.getTreasure();
        // With mods as books, the allay holds the book
        mod = ModBooks.asBook(mod, level.registryAccess());
        if (!ItemStack.matches(allay.getMainHandItem(), mod)) allay.setItemInHand(InteractionHand.MAIN_HAND, mod.copy());
        float holding = mod.isEmpty() ? 0.0F : 5.0F;
        ObfuscationReflectionHelper.setPrivateValue(Allay.class, allay, holding, "holdingItemAnimationTicks");
        ObfuscationReflectionHelper.setPrivateValue(Allay.class, allay, holding, "holdingItemAnimationTicks0");
        allay.tickCount = infuser.time;
        allay.yBodyRotO = allay.yHeadRotO = allay.yRotO = infuser.oAllayYaw;
        allay.yBodyRot = allay.yHeadRot = infuser.allayYaw;
        // Shaking its head at a mod it won't infuse: quick side to side, settling as it goes
        if (infuser.getRefuseStart() > 0) {
            float t = level.getGameTime() - infuser.getRefuseStart() + partialTick;
            if (t < ModInfuserEntity.SHAKE_TICKS) {
                float shake = Mth.sin(t * 1.3F) * 40.0F * (1.0F - t / ModInfuserEntity.SHAKE_TICKS);
                float yaw = Mth.lerp(partialTick, infuser.oAllayYaw, infuser.allayYaw);
                allay.yBodyRotO = allay.yBodyRot = yaw;
                allay.yHeadRotO = allay.yHeadRot = yaw + shake;
            }
        }
        allay.setYRot(infuser.allayYaw);
        allay.xRotO = infuser.oAllayPitch;
        allay.setXRot(infuser.allayPitch);
        Vec3 world = Vec3.atLowerCornerOf(infuser.getBlockPos()).add(at);
        allay.setPos(world);
        allay.xo = allay.xOld = world.x;
        allay.yo = allay.yOld = world.y;
        allay.zo = allay.zOld = world.z;

        int light = LevelRenderer.getLightColor(level, BlockPos.containing(world.add(0.0, ALLAY_MIDDLE, 0.0)));
        if (allayRenderer == null) allayRenderer = InfuserAllayRenderer.create();
        allayRenderer.setArmsRaised(floating);
        poseStack.pushPose();
        poseStack.translate(at.x, at.y, at.z);
        // Leaning back about its middle as it lifts the mod, so the mod clears its head
        float lean = LEAN_BACK * lift(infuser, partialTick);
        if (lean > 0.0F) {
            float yawRadians = Mth.lerp(partialTick, infuser.oAllayYaw, infuser.allayYaw) * Mth.DEG_TO_RAD;
            // Its right-hand side: turning about it tips the head backward
            Vector3f right = new Vector3f(-Mth.cos(yawRadians), 0.0F, -Mth.sin(yawRadians));
            poseStack.translate(0.0F, ALLAY_MIDDLE, 0.0F);
            poseStack.mulPose(com.mojang.math.Axis.of(right).rotationDegrees(lean));
            poseStack.translate(0.0F, -ALLAY_MIDDLE, 0.0F);
        }
        allayRenderer.render(allay, Mth.lerp(partialTick, infuser.oAllayYaw, infuser.allayYaw), partialTick,
                poseStack, buffer, light);
        poseStack.popPose();
    }

    /**
     * A caught vex, drawn with the game's own vex renderer, sword in hand. Being purified, it shudders harder and
     * harder until it turns into an allay.
     */
    private void renderVex(ModInfuserEntity infuser, Vec3 at, float partialTick, PoseStack poseStack,
                           MultiBufferSource buffer) {
        Level level = infuser.getLevel();
        Vex vex = vexes.get(infuser);
        if (vex == null || vex.level() != level) {
            vex = EntityType.VEX.create(level);
            if (vex == null) return;
            vex.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            vexes.put(infuser, vex);
        }
        vex.tickCount = infuser.time;
        // Straining at the tether, or striking at a player: arms up and charging, as a vex attacking
        long sinceStrike = level.getGameTime() - infuser.getVexAttackAt();
        vex.setIsCharging(infuser.isStruggling() || sinceStrike >= 0 && sinceStrike < 10);
        // Just hurt: flashing red, as a mob does
        long sinceHurt = level.getGameTime() - infuser.getVexHurtAt();
        vex.hurtDuration = 10;
        vex.hurtTime = sinceHurt >= 0 && sinceHurt < 10 ? (int) (10 - sinceHurt) : 0;
        float yaw = Mth.lerp(partialTick, infuser.oAllayYaw, infuser.allayYaw);
        // Being purified, its whole body shakes, as small a twist as a piglin's turning into a zombified piglin
        // (LivingEntityRenderer#setupRotations), but steady: vanilla's cos(tick * 3.25) beats in and out in bursts,
        // so this swings fully one way then the other every tick instead
        if (infuser.getConvertStart() > 0) {
            yaw += (float) (Math.cos((infuser.time + partialTick) * Math.PI) * Math.PI * 0.4F);
        }
        vex.yBodyRotO = vex.yBodyRot = yaw;
        vex.yHeadRotO = vex.yHeadRot = yaw;
        vex.yRotO = yaw;
        vex.setYRot(yaw);
        vex.xRotO = infuser.oAllayPitch;
        vex.setXRot(infuser.allayPitch);
        Vec3 world = Vec3.atLowerCornerOf(infuser.getBlockPos()).add(at);
        vex.setPos(world);
        vex.xo = vex.xOld = world.x;
        vex.yo = vex.yOld = world.y;
        vex.zo = vex.zOld = world.z;

        int light = LevelRenderer.getLightColor(level, BlockPos.containing(world.add(0.0, ALLAY_MIDDLE, 0.0)));
        poseStack.pushPose();
        poseStack.translate(at.x, at.y, at.z);
        Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(vex)
                .render(vex, yaw, partialTick, poseStack, buffer, light);
        poseStack.popPose();
    }

    /**
     * A named allay's or vex's name over its head, as a named mob's shows (see EntityRenderer#renderNameTag): while the
     * player's aiming at it, or at the infuser, and not while it's infusing.
     */
    private void renderName(ModInfuserEntity infuser, Vec3 at, float height, PoseStack poseStack,
                            MultiBufferSource buffer) {
        Minecraft minecraft = Minecraft.getInstance();
        net.minecraft.network.chat.Component name = infuser.getCreatureName();
        // Hidden while it's infusing, from drawing the experience in to the end, so it doesn't get in the way
        if (name == null || minecraft.options.hideGui || infuser.isInfusing() || infuser.getGatherStart() > 0) return;
        BlockPos pos = infuser.getBlockPos();
        boolean lookedAt = pos.equals(AllayClickClient.aimedInfuser())
                || minecraft.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && hit.getBlockPos().equals(pos);
        if (!lookedAt || infuser.getLevel() == null) return;
        Vec3 world = Vec3.atLowerCornerOf(pos).add(at);
        int light = LevelRenderer.getLightColor(infuser.getLevel(), BlockPos.containing(world.add(0.0, height, 0.0)));
        poseStack.pushPose();
        poseStack.translate(at.x, at.y + height + 0.5, at.z);
        poseStack.mulPose(minecraft.getEntityRenderDispatcher().cameraOrientation());
        poseStack.scale(0.025F, -0.025F, 0.025F);
        Matrix4f pose = poseStack.last().pose();
        net.minecraft.client.gui.Font font = minecraft.font;
        int background = (int) (minecraft.options.getBackgroundOpacity(0.25F) * 255.0F) << 24;
        float left = -font.width(name) / 2.0F;
        font.drawInBatch(name, left, 0, 0x20FFFFFF, false, pose, buffer,
                net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH, background, light);
        font.drawInBatch(name, left, 0, 0xFFFFFFFF, false, pose, buffer,
                net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, light);
        poseStack.popPose();
    }

    /**
     * The tether: a crackling purple line, drawn like a lightning bolt (bright core, fading glow) but a single
     * unbroken strand from the shaft's tip to the allay, kinking anew every couple of ticks.
     */
    private void renderTether(ModInfuserEntity infuser, Vec3 at, PoseStack poseStack, MultiBufferSource buffer) {
        Vector3f end = new Vector3f((float) at.x, (float) at.y + ALLAY_MIDDLE, (float) at.z);
        renderBolt(infuser, TETHER_START, end, 0, TETHER_STEP, TETHER_JITTER, TETHER_WIDTHS,
                TETHER_RED, TETHER_GREEN, TETHER_BLUE, poseStack, buffer);
    }

    /**
     * An infusion's two stages: first a bolt of experience-coloured lightning from the paying player into the allay,
     * while it draws their experience in with the mod still in its hands; then a single column of it from the allay
     * up into the base of the mod over its head, until the runes strike it. It shimmers between
     * green and yellow like an experience orb.
     */
    private void renderExperienceBolts(ModInfuserEntity infuser, Vec3 at, float partialTick, PoseStack poseStack,
                                       MultiBufferSource buffer) {
        Level level = infuser.getLevel();
        if (level == null) return;
        // First the player's experience into the allay, then (infusing) on up from the allay into the mod
        boolean gathering = infuser.getGatherStart() > 0;
        if (!gathering) {
            if (!infuser.isInfusing()) return;
            float elapsed = level.getGameTime() - infuser.getInfuseStart() + partialTick;
            // Runs right up to the moment the runes strike the mod
            // (from the start of the stage, which begins a little before the infusion's own timeline)
            if (elapsed >= infuser.infuseTicks()) return;
        }
        float shimmer = (Mth.sin((infuser.time + partialTick) * 0.5F) + 1.0F) * 0.5F;
        float red = 0.45F + 0.55F * shimmer, green = 1.0F, blue = 0.1F + 0.15F * shimmer;
        Vector3f allayMiddle = new Vector3f((float) at.x, (float) at.y + ALLAY_MIDDLE, (float) at.z);
        Vector3f modAt = center(infuser, partialTick, 0.0F);
        Player player = gathering ? infuser.getGatherPlayer() : null;
        if (player != null) {
            Vec3 chest = player.getPosition(partialTick).add(0.0, player.getBbHeight() * 0.55, 0.0)
                    .subtract(Vec3.atLowerCornerOf(infuser.getBlockPos()));
            // The experience lightning: off for now, so only its orbs fly from the player into the allay (they still
            // follow its path, unseen)
            // renderBolt(infuser, chest.toVector3f(), allayMiddle, 1, BOLT_STEP, BOLT_JITTER, TETHER_WIDTHS,
            //         red, green, blue, poseStack, buffer);
            renderBoltOrbs(infuser, boltPoints(infuser, chest.toVector3f(), null, allayMiddle, 1, BOLT_STEP, BOLT_JITTER),
                    partialTick, poseStack, buffer);
        }
        if (!gathering) {
            // Two half-size tendrils, one from each raised hand, bowing out a little and stopping just short of the mod
            float yaw = Mth.lerp(partialTick, infuser.oAllayYaw, infuser.allayYaw) * Mth.DEG_TO_RAD;
            float lean = LEAN_BACK * lift(infuser, partialTick) * Mth.DEG_TO_RAD;
            // The allay's pale blue for a common mod; any other, the colour of its rarity, as its runes are
            float tendrilRed = TENDRIL_RED, tendrilGreen = TENDRIL_GREEN, tendrilBlue = TENDRIL_BLUE;
            ItemStack infusing = infuser.getMod();
            if (!infusing.is(FunkysEnchants.ENCHANT_MOD_ITEM.get())
                    || ModRarity.of(infusing, level.registryAccess()) != ModRarity.COMMON) {
                int rgb = runeColor(infusing, level);
                tendrilRed = (rgb >> 16 & 0xFF) / 255.0F;
                tendrilGreen = (rgb >> 8 & 0xFF) / 255.0F;
                tendrilBlue = (rgb & 0xFF) / 255.0F;
            }
            for (int side = -1; side <= 1; side += 2) {
                // The very end of the arm, wherever its sway has it
                Vector3f hand = armTip(infuser, at, partialTick, side > 0);
                Vector3f toHand = new Vector3f(hand).sub(modAt);
                if (toHand.lengthSquared() < 1.0E-6F) continue;
                // Runs right into the mod
                Vector3f end = MOD_CLEARANCE <= 0.0F ? new Vector3f(modAt)
                        : new Vector3f(modAt).add(new Vector3f(toHand).normalize(MOD_CLEARANCE));
                // Bowing outward on its way up
                Vector3f bend = new Vector3f(hand).lerp(end, 0.5F)
                        .add(new Vector3f(onAllay(at, yaw, lean, side * HAND_OUT * 2.0F, HAND_UP)).sub(hand).mul(0.6F));
                renderBolt(infuser, hand, bend, end, 2 + side, TENDRIL_STEP, TENDRIL_JITTER, TENDRIL_WIDTHS,
                        tendrilRed, tendrilGreen, tendrilBlue, poseStack, buffer);
            }
        }
    }

    /**
     * Where the tip of one of the allay's raised arms is, relative to the block: worked out from the allay model's own
     * measurements and the raised arms' pose (with its sway), put through the same turns the allay is drawn with
     * (its facing, then its lean back about its middle).
     */
    private static Vector3f armTip(ModInfuserEntity infuser, Vec3 feet, float partialTick, boolean right) {
        // In the model, in pixels: the arm hangs from its shoulder on the body (the body 4 up from the root, which is
        // 23.5 down from the model's origin), the tip 3.5 along it, in the middle of its width
        float shoulderX = right ? -1.75F : 1.75F;
        Vector3f tip = new Vector3f(right ? -0.25F : 0.25F, 3.5F, 0.0F);
        float age = infuser.time + partialTick;
        float sway = Mth.cos(age * 0.6662F) * 0.25F;
        float raise = right ? Mth.PI * 3.0F / 4.0F : -Mth.PI * 3.0F / 4.0F;
        new org.joml.Quaternionf().rotationZYX(raise, 0.0F, sway).transform(tip);
        tip.add(shoulderX, 23.5F - 4.0F + 0.5F, 0.0F);
        // Into blocks, as LivingEntityRenderer draws a model: flipped, lowered by 1.501, turned to face its way
        Vector3f point = new Vector3f(-tip.x / 16.0F, -(tip.y / 16.0F - 1.501F), tip.z / 16.0F);
        float yawDegrees = Mth.lerp(partialTick, infuser.oAllayYaw, infuser.allayYaw);
        point.rotateY((180.0F - yawDegrees) * Mth.DEG_TO_RAD);
        // Leaning back, about its middle, as it's drawn
        float lean = LEAN_BACK * lift(infuser, partialTick);
        if (lean > 0.0F) {
            float yawRadians = yawDegrees * Mth.DEG_TO_RAD;
            Vector3f axis = new Vector3f(-Mth.cos(yawRadians), 0.0F, -Mth.sin(yawRadians));
            point.sub(0.0F, ALLAY_MIDDLE, 0.0F)
                    .rotate(new org.joml.Quaternionf().rotationAxis(lean * Mth.DEG_TO_RAD, axis))
                    .add(0.0F, ALLAY_MIDDLE, 0.0F);
        }
        return point.add((float) feet.x, (float) feet.y, (float) feet.z);
    }

    /**
     * A point on the allay, given {@code across} (to its right) and {@code up} from its feet, as it stands: turned to
     * {@code yaw} and leaning back by {@code lean} (radians) about its middle. Relative to the block.
     */
    private static Vector3f onAllay(Vec3 feet, float yaw, float lean, float across, float up) {
        float height = up - ALLAY_MIDDLE;
        float forward = -height * Mth.sin(lean);
        float lifted = height * Mth.cos(lean) + ALLAY_MIDDLE;
        float rightX = -Mth.cos(yaw), rightZ = -Mth.sin(yaw);
        float forwardX = -Mth.sin(yaw), forwardZ = Mth.cos(yaw);
        return new Vector3f((float) feet.x + rightX * across + forwardX * forward, (float) feet.y + lifted,
                (float) feet.z + rightZ * across + forwardZ * forward);
    }


    /**
     * A single unbroken strand of lightning from {@code start} to {@code end} (relative to the block): a bright core
     * in a fading glow, kinked off the straight line, re-forming every couple of ticks.
     */
    private void renderBolt(ModInfuserEntity infuser, Vector3f start, Vector3f end, int salt, float step,
                            float jitter, float[] widths, float red, float green, float blue, PoseStack poseStack,
                            MultiBufferSource buffer) {
        renderBolt(infuser, start, null, end, salt, step, jitter, widths, red, green, blue, poseStack, buffer);
    }

    /**
     * The points a bolt runs through, from {@code start} to {@code end}: the ends fixed and the rest kinked off the line
     * (bowing toward {@code control} on the way, if there is one), re-formed every couple of ticks. Null if it's too
     * short to draw.
     */
    @javax.annotation.Nullable
    private static Vector3f[] boltPoints(ModInfuserEntity infuser, Vector3f start, @javax.annotation.Nullable Vector3f control,
                                         Vector3f end, int salt, float step, float jitter) {
        float length = new Vector3f(end).sub(start).length()
                + (control == null ? 0.0F : new Vector3f(control).sub(start).length() * 0.5F);
        if (length < 0.05F) return null;
        int segments = Math.max(2, Mth.ceil(length / step));
        RandomSource random = RandomSource.create(infuser.getBlockPos().asLong() * 31L + salt * 0x9E3779B97F4A7C15L
                + infuser.time / TETHER_FLICKER);
        Vector3f[] points = new Vector3f[segments + 1];
        for (int i = 0; i <= segments; i++) {
            float along = i / (float) segments;
            Vector3f point = control == null ? new Vector3f(start).lerp(end, along)
                    : new Vector3f(start).lerp(control, along).lerp(new Vector3f(control).lerp(end, along), along);
            if (i > 0 && i < segments) {
                point.add((random.nextFloat() - 0.5F) * 2 * jitter, (random.nextFloat() - 0.5F) * 2 * jitter,
                        (random.nextFloat() - 0.5F) * 2 * jitter);
            }
            points[i] = point;
        }
        return points;
    }

    /**
     * The experience the allay draws in, as orbs: one leaves the player with each pickup sound (every
     * ORB_PICKUP_TICKS, as the server plays them) and rides alongside the lightning into the allay.
     */
    /** Scrambles a seed (SplitMix64's finish), so seeds next to each other give unrelated random numbers. */
    private static long scramble(long seed) {
        long z = seed + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private void renderBoltOrbs(ModInfuserEntity infuser, Vector3f[] points, float partialTick, PoseStack poseStack,
                                MultiBufferSource buffer) {
        Level level = infuser.getLevel();
        if (level == null || points == null) return;
        float since = level.getGameTime() - infuser.getGatherStart() + partialTick;
        // Each orb rides the straight line from the lightning's start to its end (not its kinks), off to one side of it
        Vector3f start = points[0], end = points[points.length - 1];
        Vector3f line = new Vector3f(end).sub(start);
        if (line.lengthSquared() < 1.0E-6F) return;
        Vector3f dir = new Vector3f(line).normalize();
        Vector3f across = new Vector3f(dir).cross(Math.abs(dir.y) < 0.9F ? 0.0F : 1.0F,
                Math.abs(dir.y) < 0.9F ? 1.0F : 0.0F, 0.0F).normalize();
        Vector3f over = new Vector3f(dir).cross(across).normalize();
        VertexConsumer consumer = buffer.getBuffer(XP_ORB_RENDER_TYPE);
        Camera camera = dispatcher.camera;
        for (int sent = 0; sent < ModInfuserEntity.GATHER_TICKS; sent += ModInfuserEntity.ORB_PICKUP_TICKS) {
            float ride = (since - sent) / BOLT_ORB_TICKS;
            if (ride < 0.0F || ride >= 1.0F) continue;
            // Quick off the mark, slowing a little as it reaches the allay
            float along = 1.0F - (1.0F - ride) * (1.0F - ride);
            // Its own fixed side of the line (a random angle round it), never turning: a straight path, waving in
            // toward the lightning and back out as it goes, closing in at either end
            // Each a golden angle round from the one before, so however many are out they're spread all the way round
            // (near seeds would give near angles); the wave's timing likewise
            int index = sent / ModInfuserEntity.ORB_PICKUP_TICKS;
            // ...each nudged by its own random amount (the seed scrambled, so neighbouring orbs get unrelated numbers)
            RandomSource orb = RandomSource.create(scramble(
                    infuser.getBlockPos().asLong() * 31L + infuser.getGatherStart() * 1031L + index));
            float angle = index * GOLDEN_ANGLE + (orb.nextFloat() - 0.5F) * BOLT_ORB_ANGLE_JITTER;
            float phase = orb.nextFloat() * Mth.TWO_PI;
            float reachOut = Mth.lerp(orb.nextFloat(), 0.6F, 1.0F);
            float wave = 1.0F - BOLT_ORB_WAVE_DEPTH + BOLT_ORB_WAVE_DEPTH * Mth.sin(Mth.TWO_PI * BOLT_ORB_WAVES * ride + phase);
            float radius = BOLT_ORB_SPREAD * reachOut * wave * Mth.sin(Mth.PI * ride);
            Vector3f pos = new Vector3f(start).lerp(end, along)
                    .add(new Vector3f(across).mul(Mth.cos(angle) * radius))
                    .add(new Vector3f(over).mul(Mth.sin(angle) * radius));
            poseStack.pushPose();
            poseStack.translate(pos.x, pos.y, pos.z);
            if (camera != null) poseStack.mulPose(camera.rotation());
            float size = BOLT_ORB_SIZE * (1.0F - 0.5F * ride);
            poseStack.scale(size, size, size);
            renderOrb(poseStack.last(), consumer, (sent / ModInfuserEntity.ORB_PICKUP_TICKS) % 4,
                    infuser.time + partialTick + sent * 3);
            poseStack.popPose();
        }
    }

    /** As above, bowing out toward {@code control} on the way (a curve), when there is one. */
    private void renderBolt(ModInfuserEntity infuser, Vector3f start, @javax.annotation.Nullable Vector3f control,
                            Vector3f end, int salt, float step, float jitter, float[] widths, float red, float green,
                            float blue, PoseStack poseStack, MultiBufferSource buffer) {
        Vector3f[] points = boltPoints(infuser, start, control, end, salt, step, jitter);
        if (points == null) return;
        int segments = points.length - 1;

        // A flat strip facing the camera, its edges worked out at each point (not per segment) so neighbouring
        // segments share their corners and the strip never breaks apart where it kinks
        Camera camera = dispatcher.camera;
        Vector3f eye = camera == null ? new Vector3f(0.5F, 2.0F, 0.5F) : camera.getPosition()
                .subtract(Vec3.atLowerCornerOf(infuser.getBlockPos())).toVector3f();
        Vector3f[] sides = new Vector3f[segments + 1];
        for (int i = 0; i <= segments; i++) {
            // Along the strip here: the direction through this point, from the point before to the point after
            Vector3f along = new Vector3f(points[Math.min(i + 1, segments)]).sub(points[Math.max(i - 1, 0)]);
            Vector3f side = along.cross(new Vector3f(eye).sub(points[i]));
            sides[i] = side.lengthSquared() < 1.0E-8F ? null : side.normalize();
        }
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        Matrix4f pose = poseStack.last().pose();
        for (int layer = 0; layer < widths.length; layer++) {
            float width = widths[layer], alpha = TETHER_ALPHAS[Math.min(layer, TETHER_ALPHAS.length - 1)];
            for (int i = 0; i < segments; i++) {
                if (sides[i] == null || sides[i + 1] == null) continue;
                Vector3f a = points[i], b = points[i + 1];
                Vector3f sa = new Vector3f(sides[i]).mul(width), sb = new Vector3f(sides[i + 1]).mul(width);
                consumer.addVertex(pose, a.x - sa.x, a.y - sa.y, a.z - sa.z).setColor(red, green, blue, alpha);
                consumer.addVertex(pose, a.x + sa.x, a.y + sa.y, a.z + sa.z).setColor(red, green, blue, alpha);
                consumer.addVertex(pose, b.x + sb.x, b.y + sb.y, b.z + sb.z).setColor(red, green, blue, alpha);
                consumer.addVertex(pose, b.x - sb.x, b.y - sb.y, b.z - sb.z).setColor(red, green, blue, alpha);
            }
        }
    }

    @Override
    public AABB getRenderBoundingBox(InfuserBaseEntity bench) {
        // The allay can fly out a few blocks to fetch a mod; the lightning reaches out to the player
        if (bench.isInfusing() || bench instanceof ModInfuserEntity infuser && infuser.getGatherStart() > 0) {
            return new AABB(bench.getBlockPos()).inflate(34.0);
        }
        return new AABB(bench.getBlockPos()).inflate(ModInfuserEntity.FETCH_RANGE + 1.5);
    }
}
