package net.funky_nightshade.moddedenchants;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The timing and motion of a remnant being caught in a Transmuter Cage, shared by the server (which hands over the
 * Tainted Transmuter when it ends), the client's particles (see Remnant#tickCaptureParticles) and its renderer (see
 * RemnantRenderer#renderCapture).
 * <p>
 * The remnant rises up as its bones drift apart and shake harder and harder, until at {@link #BURST_TICK} the body,
 * arms and legs shoot off in every direction and vanish into smoke, while the head is pulled into the cage in the
 * captor's hand as if by a strong pull, arriving at {@link #HEAD_ARRIVE_TICK}; it's all over once the last bone is
 * gone, at {@link #END_TICK}.
 * <p>
 * Positions on the body are in the skeleton model's space: pixels, y pointing down, from the neck, with the face
 * toward -z (see {@link #toWorld}).
 */
public final class RemnantCapture {
    /** When the bones fly apart, after rising and shaking. */
    public static final int BURST_TICK = 48;
    /** How soon after the burst the first of the body, arms and legs vanishes, in ticks. */
    private static final int VANISH_FIRST = 6;
    /** Over how many ticks after that the rest vanish, one after another (see {@link #vanishTick}). */
    private static final int VANISH_SPREAD = 10;
    /** When the last of the body, arms and legs vanishes. */
    public static final int LAST_VANISH_TICK = BURST_TICK + VANISH_FIRST + (VANISH_SPREAD * 5) / 6;
    /** How big the body, arms and legs still are when they vanish. */
    private static final float VANISH_SCALE = 0.75F;
    /** How long the head takes to be pulled into the cage: snatched in fast, as if by a strong pull. */
    public static final int PULL_TICKS = 7;
    /** When the head lands in the cage, and the transmuter is handed over. */
    public static final int HEAD_ARRIVE_TICK = BURST_TICK + PULL_TICKS;
    /** When it's all over: the head is in the cage and the last bone has gone up in smoke. */
    public static final int END_TICK = Math.max(HEAD_ARRIVE_TICK, LAST_VANISH_TICK);

    /** How high the remnant rises, in blocks. */
    private static final float RISE = 0.9F;
    /** How far apart the bones have drifted by the time they burst, in pixels. */
    private static final float SEPARATION = 2.5F;
    /** How hard the bones shake just before they burst, in pixels and radians. */
    private static final float SHAKE = 0.9F;
    private static final float SHAKE_TURN = 0.15F;
    /** How fast the body, arms and legs fly off at first, in pixels a tick; they slow as they go. */
    private static final float FLY_SPEED = 4.5F;
    private static final float FLY_DRAG = 0.15F;
    private static final float FLY_SPIN = 0.4F;
    /** How small the head is once it's in the cage. */
    private static final float HEAD_END_SCALE = 0.35F;
    /** The skeleton model's neck, above the feet, in blocks. */
    private static final double NECK_HEIGHT = 1.501;

    // The middle of each part, by Remnant.PART_* index
    private static final Vector3f[] CENTERS = {
            new Vector3f(0.0F, -4.0F, 0.0F),  // head
            new Vector3f(0.0F, 6.0F, 0.0F),   // body
            new Vector3f(-5.0F, 8.0F, 0.0F),  // right arm
            new Vector3f(5.0F, 8.0F, 0.0F),   // left arm
            new Vector3f(-2.0F, 18.0F, 0.0F), // right leg
            new Vector3f(2.0F, 18.0F, 0.0F),  // left leg
    };
    // Which way each part drifts and then flies: the head up, the body back, the arms and legs out to their sides
    private static final Vector3f[] DIRECTIONS = {
            new Vector3f(0.0F, -1.0F, 0.0F),
            new Vector3f(0.0F, -0.6F, 1.0F),
            new Vector3f(-1.0F, -0.6F, 0.3F),
            new Vector3f(1.0F, -0.6F, -0.3F),
            new Vector3f(-0.7F, -0.2F, -0.7F),
            new Vector3f(0.7F, -0.2F, 0.7F),
    };

    private RemnantCapture() {
    }

    /** How far the whole remnant has risen, in blocks; it slows to a stop as it reaches the top. */
    public static float rise(float time) {
        float progress = 1.0F - Mth.clamp(time / BURST_TICK, 0.0F, 1.0F);
        return RISE * (1.0F - progress * progress);
    }

    /** How much of its full shaking the remnant is doing, from 0 to 1: building up until the bones burst. */
    private static float shaking(float time) {
        return time < BURST_TICK ? Mth.clamp(time / BURST_TICK, 0.0F, 1.0F) : 0.0F;
    }

    /** The way a part drifts and flies, varied a little from remnant to remnant. */
    private static Vector3f direction(int part, int seed) {
        RandomSource random = RandomSource.create(seed * 31L + part);
        return new Vector3f(DIRECTIONS[part]).add(
                (random.nextFloat() - 0.5F) * 0.6F, (random.nextFloat() - 0.5F) * 0.4F,
                (random.nextFloat() - 0.5F) * 0.6F).normalize();
    }

    /** How far a part has moved from its place on the body, in pixels. */
    public static Vector3f partOffset(int part, float time, int seed) {
        float progress = Mth.clamp(time / BURST_TICK, 0.0F, 1.0F);
        float distance = progress * progress * SEPARATION;
        float falling = 0.0F;
        if (part != Remnant.PART_HEAD && time > BURST_TICK) {
            float flying = Math.min(time - BURST_TICK, LAST_VANISH_TICK - BURST_TICK);
            distance += flying * FLY_SPEED - flying * flying * FLY_DRAG;
            falling = flying * flying * 0.08F;
        }
        Vector3f offset = direction(part, seed).mul(distance).add(0.0F, falling, 0.0F);
        float shake = shaking(time) * SHAKE;
        if (shake > 0.0F) {
            offset.add(Mth.sin(time * 4.1F + part * 1.3F) * shake, Mth.sin(time * 4.7F + part * 2.1F) * shake,
                    Mth.sin(time * 3.9F + part * 0.7F) * shake);
        }
        return offset;
    }

    /** How far a part has turned from its pose, in radians about x, y and z: rattling, then tumbling as it flies. */
    public static Vector3f partSpin(int part, float time, int seed) {
        float rattle = shaking(time) * SHAKE_TURN;
        Vector3f spin = new Vector3f(Mth.sin(time * 3.7F + part) * rattle, Mth.sin(time * 4.3F + part * 1.7F) * rattle,
                Mth.sin(time * 3.3F + part * 2.9F) * rattle);
        if (part == Remnant.PART_HEAD) return spin.add(struggle(time, seed));
        if (time > BURST_TICK) {
            RandomSource random = RandomSource.create(seed * 17L + part);
            float tumble = (time - BURST_TICK) * FLY_SPIN;
            spin.add((random.nextFloat() - 0.5F) * 2.0F * tumble, (random.nextFloat() - 0.5F) * 2.0F * tumble,
                    (random.nextFloat() - 0.5F) * 2.0F * tumble);
        }
        return spin;
    }

    /**
     * The head fighting to get free, in radians about x, y and z: twisting from side to side and jerking up and down
     * more and more desperately as the remnant comes apart, then thrashing wildly as it's dragged into the cage.
     */
    private static Vector3f struggle(float time, int seed) {
        float phase = (seed & 15) * 0.7F;
        if (time <= BURST_TICK) {
            float effort = shaking(time);
            effort *= effort;
            // Uneven twists (two waves out of step), so it never settles into a steady swing
            float turn = Mth.sin(time * 0.45F + phase) + 0.5F * Mth.sin(time * 1.1F + phase * 2.0F);
            float nod = Mth.sin(time * 0.7F + phase) + 0.4F * Mth.sin(time * 1.9F);
            return new Vector3f(nod * 0.25F * effort, turn * 0.55F * effort, Mth.sin(time * 0.9F + phase) * 0.15F * effort);
        }
        float thrash = 1.0F - pullProgress(time) * 0.5F;
        return new Vector3f(Mth.sin(time * 2.9F + phase) * 0.45F * thrash,
                (Mth.sin(time * 2.2F + phase) + 0.5F * Mth.sin(time * 4.1F)) * 0.6F * thrash,
                Mth.sin(time * 2.5F + phase) * 0.35F * thrash);
    }

    /** The head jerking about as it tries to pull away from the cage, in blocks, easing off as it's drawn in. */
    private static Vec3 thrashOffset(float time, int seed) {
        float phase = (seed & 15) * 0.7F;
        float thrash = 1.0F - pullProgress(time);
        return new Vec3(Mth.sin(time * 3.1F + phase), Mth.sin(time * 3.7F + phase * 2.0F), Mth.sin(time * 2.9F))
                .scale(0.07 * thrash);
    }

    /**
     * When one of the body, arms or legs vanishes in a puff of smoke: each at its own tick, {@link #VANISH_FIRST} to
     * {@link #VANISH_FIRST} + {@link #VANISH_SPREAD} - 1 ticks after the burst, shuffled from remnant to remnant so no
     * two go together.
     */
    public static int vanishTick(int part, int seed) {
        int[] order = {0, 1, 2, 3, 4, 5};
        RandomSource random = RandomSource.create(seed * 53L);
        for (int i = order.length - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int swap = order[i];
            order[i] = order[j];
            order[j] = swap;
        }
        return BURST_TICK + VANISH_FIRST + order[part] * VANISH_SPREAD / order.length;
    }

    /**
     * How big a part is drawn: the body, arms and legs shrink a little as they fly, then are suddenly gone in a puff
     * of smoke while still a good size (see {@link #vanishTick}); the head shrinks as it's pulled into the cage.
     */
    public static float partScale(int part, float time, int seed) {
        if (time <= BURST_TICK) return 1.0F;
        if (part == Remnant.PART_HEAD) return Mth.lerp(pullProgress(time), 1.0F, HEAD_END_SCALE);
        int vanish = vanishTick(part, seed);
        if (time >= vanish) return 0.0F;
        return Mth.lerp((time - BURST_TICK) / (vanish - BURST_TICK), 1.0F, VANISH_SCALE);
    }

    /** Whether any of the body, arms and legs are still to be seen. */
    public static boolean bonesShown(float time) {
        return time < LAST_VANISH_TICK;
    }

    /**
     * How far along its pull into the cage the head is, from 0 to 1: barely moving as it tears loose, then
     * accelerating hard, like something drawn in by a strong force that grows as it gets closer.
     */
    private static float pullProgress(float time) {
        float progress = Mth.clamp((time - BURST_TICK) / PULL_TICKS, 0.0F, 1.0F);
        return progress * progress * progress;
    }

    /** The middle of a part, in the model's space, now. */
    public static Vector3f partCenter(int part, float time, int seed) {
        return new Vector3f(CENTERS[part]).add(partOffset(part, time, seed));
    }

    /**
     * A point in the model's space as an offset in the world from the remnant's feet, the same way the renderer
     * places the model: turned to face the way the body does, and raised by however far it has risen.
     */
    public static Vec3 toWorld(Vector3f point, float bodyYaw, float time) {
        return new Vec3(-point.x / 16.0, NECK_HEIGHT - point.y / 16.0 + rise(time), point.z / 16.0)
                .yRot((180.0F - bodyYaw) * Mth.DEG_TO_RAD);
    }

    /**
     * Where the middle of the head is, as an offset in the world from the remnant's feet: with the rest of the body
     * until the bones burst, then pulled toward the cage in the captor's hand ({@code hand}, also an offset from the
     * feet; null if the captor can't be seen, so the head stays put).
     */
    public static Vec3 headPosition(float time, int seed, float bodyYaw, Vec3 hand) {
        float settled = Math.min(time, BURST_TICK);
        Vec3 start = toWorld(partCenter(Remnant.PART_HEAD, settled, seed), bodyYaw, settled);
        if (time <= BURST_TICK) return start;
        if (hand == null) return start.add(thrashOffset(time, seed));
        return start.lerp(hand, pullProgress(time)).add(thrashOffset(time, seed));
    }

    /**
     * Roughly where the cage a player is holding up is, in the world: out in front of their eyes, a little below and
     * to that hand's side, as it's drawn in first person (see ModdedEnchantsClient's cage hand transform).
     */
    public static Vec3 handPosition(Player player, InteractionHand hand, float partialTick) {
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 look = player.getViewVector(partialTick);
        float yaw = Mth.lerp(partialTick, player.yRotO, player.getYRot()) * Mth.DEG_TO_RAD;
        Vec3 right = new Vec3(-Mth.cos(yaw), 0.0, -Mth.sin(yaw));
        Vec3 up = right.cross(look);
        boolean rightHand = (player.getMainArm() == HumanoidArm.RIGHT) == (hand == InteractionHand.MAIN_HAND);
        return eye.add(look.scale(HELD_FORWARD)).add(right.scale(rightHand ? HELD_SIDE : -HELD_SIDE))
                .add(up.scale(-HELD_DOWN));
    }

    // Where a held-up cage is, relative to the eyes, in blocks; shared with the first-person hand transform
    public static final float HELD_FORWARD = 0.75F;
    public static final float HELD_SIDE = 0.25F;
    public static final float HELD_DOWN = 0.3F;
}
