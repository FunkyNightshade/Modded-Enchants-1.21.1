package net.funky_nightshade.funkysenchants.mixin.client;

import net.funky_nightshade.funkysenchants.AvianFlightClient;
import net.minecraft.client.model.ElytraModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Avian Flight: a flap beats the wings, starting and ending in whatever pose vanilla has them in, so they settle back
 * where they were once the beat is over.
 * <p>
 * A gliding beat's poses say where the left wing's tip points and which way its underside faces, in the model's own
 * directions. While gliding the body lies flat, so in the model -y is forward (towards the head), +y back (towards
 * the feet), +z up (the back faces the sky), -z down, and +x out to the left.  The right wing mirrors the left, as vanilla mirrors them.
 */
@Mixin(ElytraModel.class)
public abstract class ElytraModelMixin {
    /**
     * A gliding beat, as two tracks that overlap: where the left wing's tip points, and which way its underside faces,
     * each a list of progress through the beat then a direction. Null is the glide pose vanilla gives. The tips sweep
     * forwards, and before they get there the wings start turning their undersides to face back, so the sweep curves
     * into the turn; then the power stroke swings them back past the sides (the thrust, in AvianFlightClient, runs
     * through it), and a long, gentle return home.
     */
    private static final float[][] funkysenchants$TIP_KEYS = {
            {0.00F},
            {0.295F, 0.55F, -0.8F, 0.1F},   // swept forward
            {0.633F, 0.9F, 0.3F, 0.1F},     // the power stroke's end: swung back past the sides
            {1.00F}};
    private static final float[][] funkysenchants$UNDER_KEYS = {
            {0.00F},
            {0.169F, 0.0F, 0.0F, -1.0F},    // still facing down
            {0.38F, 0.0F, 0.924F, -0.383F}, // turned 75% of the way to facing back (67.5 degrees)
            {0.633F, 0.0F, 0.924F, -0.383F},
            {1.00F}};

    @Shadow @Final private ModelPart leftWing;
    @Shadow @Final private ModelPart rightWing;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void funkysenchants$beatWings(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                                          float netHeadYaw, float headPitch, CallbackInfo callback) {
        float progress = AvianFlightClient.beatProgress(entity, ageInTicks);
        if (progress < 0.0F) return;
        funkysenchants$glide(progress);

        rightWing.zRot = -leftWing.zRot;
        rightWing.yRot = -leftWing.yRot;
        rightWing.xRot = leftWing.xRot;
    }

    /** Sets the left wing to its pose at this point of a gliding beat. */
    private void funkysenchants$glide(float progress) {
        Quaternionf base = new Quaternionf().rotationZYX(leftWing.zRot, leftWing.yRot, leftWing.xRot);
        Vector3f tip = funkysenchants$track(funkysenchants$TIP_KEYS, progress, base.transform(new Vector3f(0, 1, 0)));
        Vector3f under = funkysenchants$track(funkysenchants$UNDER_KEYS, progress, base.transform(new Vector3f(0, 0, -1)));
        // Square the underside to the tip, then turn the two into the wing's rotation
        under.sub(new Vector3f(tip).mul(under.dot(tip)));
        if (under.lengthSquared() < 1.0E-6F) return;
        under.normalize();
        Vector3f z = new Vector3f(under).negate();
        Vector3f x = new Vector3f(tip).cross(z);
        Vector3f angles = new Quaternionf().setFromNormalized(new Matrix3f(x, tip, z)).getEulerAnglesZYX(new Vector3f());
        leftWing.xRot = angles.x;
        leftWing.yRot = angles.y;
        leftWing.zRot = angles.z;
    }

    /**
     * A direction at this point of a track, blended between its keys; a key with no direction is the wing's own pose
     * (rest). Each move eases in and out; the last, the return home, eases more gently still.
     */
    private static Vector3f funkysenchants$track(float[][] keys, float progress, Vector3f rest) {
        int i = 1;
        while (i < keys.length - 1 && progress > keys[i][0]) i++;
        float t = Mth.clamp((progress - keys[i - 1][0]) / (keys[i][0] - keys[i - 1][0]), 0.0F, 1.0F);
        t = i == keys.length - 1
                ? t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F) // smootherstep, for the return
                : t * t * (3.0F - 2.0F * t);
        Vector3f from = funkysenchants$direction(keys[i - 1], rest), to = funkysenchants$direction(keys[i], rest);
        Vector3f blended = from.lerp(to, t);
        return blended.lengthSquared() < 1.0E-6F ? to : blended.normalize();
    }

    private static Vector3f funkysenchants$direction(float[] key, Vector3f rest) {
        return key.length < 4 ? new Vector3f(rest) : new Vector3f(key[1], key[2], key[3]).normalize();
    }
}
