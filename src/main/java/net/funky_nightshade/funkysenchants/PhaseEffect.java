package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.mixin.AbstractArrowAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Arrows from a Phase bow or crossbow pass through up to their level in blocks. While inside blocks the arrow turns
 * no-physics (synced to the client, so it doesn't stick there visually) and creeps along at a fixed slow speed,
 * then leaves with most of its old speed. Each distinct block entered uses one level; going back into a block already
 * phased through is free. Unbreakable blocks like bedrock and barriers can't be phased, and no block can be phased
 * into through its top face.
 */
public final class PhaseEffect {
    public static final ResourceKey<Enchantment> PHASE_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "phase")
    );
    /** Fraction of its speed the arrow keeps for each block it phases through. */
    private static final double SPEED_KEPT_PER_BLOCK = 0.85;
    // How far past the block face the arrow is put on the tick it starts phasing, so the next tick sees it inside
    private static final double ENTRY_DEPTH = 0.05;

    private final Map<AbstractArrow, State> states = new WeakHashMap<>();

    PhaseEffect() {}

    @SubscribeEvent
    public void onArrowJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || !(event.getEntity() instanceof AbstractArrow arrow)
                || arrow instanceof ThrownTrident || states.containsKey(arrow)) return;
        // Dispensers fire arrows without a weapon
        ItemStack weapon = arrow.getWeaponItem();
        if (weapon == null || weapon.isEmpty()) return;
        int level = ModdedGear.netLevel(weapon, PHASE_KEY);
        if (level > 0) states.put(arrow, new State(level));
    }

    /** The first contact with a block. Later blocks are found ahead of time in {@link #onArrowTickPre}. */
    @SubscribeEvent
    public void onImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof AbstractArrow arrow) || arrow.level().isClientSide) return;
        if (!(event.getRayTraceResult() instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        State state = states.get(arrow);
        if (state == null) return;

        BlockPos pos = hit.getBlockPos();
        boolean newBlock = !state.phased.contains(pos);
        if (newBlock && (state.remaining <= 0 || !canPhase(arrow.level(), pos) || throughTop(hit))) return;

        Vec3 motion = arrow.getDeltaMovement();
        double speed = motion.length();
        if (speed < 1.0E-4) return;
        if (!state.phasing) {
            state.direction = motion.scale(1.0 / speed);
            state.exitSpeed = speed;
            state.phasing = true;
        }
        if (newBlock) state.count(pos);
        arrow.setNoPhysics(true);
        // The rest of this tick moves the arrow by its delta movement, which lands it just inside the block face
        Vec3 entry = hit.getLocation().add(state.direction.scale(ENTRY_DEPTH));
        arrow.setDeltaMovement(entry.subtract(arrow.position()));
        markForSync(arrow);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public void onArrowTickPre(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof AbstractArrow arrow)) return;
        if (arrow.level().isClientSide) {
            keepClientArrowFlying(arrow);
            return;
        }
        State state = states.get(arrow);
        if (state == null || !state.phasing) return;
        if (((AbstractArrowAccessor) arrow).funkysenchants$isInGround()) {
            stopPhasing(arrow, state, false);
            return;
        }

        Level level = arrow.level();
        Vec3 position = arrow.position();
        BlockPos inside = solidBlockAt(level, position);
        if (inside != null && !state.phased.contains(inside)) {
            // Only happens if a block was placed into the arrow's path while it was phasing
            if (state.remaining > 0 && canPhase(level, inside)) {
                state.count(inside);
            } else {
                stopPhasing(arrow, state, false);
                return;
            }
        }

        Vec3 motion = state.direction.scale(FunkysConfig.TUNING_PHASE_SPEED.get());
        Vec3 next = position.add(motion);
        BlockHitResult ahead = clipIgnoring(level, position, next, arrow, state.phased);
        if (ahead != null) {
            if (state.remaining > 0 && canPhase(level, ahead.getBlockPos()) && !throughTop(ahead)) {
                state.count(ahead.getBlockPos());
            } else if (inside != null) {
                // Out of phasing inside a block with another one right behind it: stick into that one like a normal hit
                stickInto(arrow, state, motion, ahead);
                return;
            } else {
                // In the open, so vanilla hits the block this tick at the restored speed
                stopPhasing(arrow, state, true);
                return;
            }
        } else if (inside == null && !entersPhasedBlock(level, position, next, arrow, state)) {
            stopPhasing(arrow, state, true);
            return;
        }

        arrow.setDeltaMovement(motion);
        markForSync(arrow);
    }

    @SubscribeEvent
    public void onArrowTickPost(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof AbstractArrow arrow) || arrow instanceof ThrownTrident
                || !arrow.isNoPhysics()) return;
        // No-physics arrows are drawn facing backwards (meant for returning Loyalty tridents), so face them forwards
        Vec3 motion = arrow.getDeltaMovement();
        if (motion.horizontalDistanceSqr() > 1.0E-7) {
            arrow.setYRot((float) (Mth.atan2(motion.x, motion.z) * Mth.RAD_TO_DEG));
        }
        if (!arrow.level().isClientSide) {
            State state = states.get(arrow);
            // The tick slowed it by drag, so put the phasing speed back before it's sent to the client
            if (state != null && state.phasing) arrow.setDeltaMovement(state.direction.scale(FunkysConfig.TUNING_PHASE_SPEED.get()));
        }
    }

    /**
     * The client hits the block on its own before it learns the arrow is phasing, which marks it in the ground.
     * No-physics ignores that while phasing, but it'd freeze the arrow once phasing ends.
     */
    private static void keepClientArrowFlying(AbstractArrow arrow) {
        if (arrow.isNoPhysics() && !(arrow instanceof ThrownTrident)) {
            ((AbstractArrowAccessor) arrow).funkysenchants$setInGround(false);
        }
    }

    private void stopPhasing(AbstractArrow arrow, State state, boolean restoreSpeed) {
        state.phasing = false;
        arrow.setNoPhysics(false);
        if (restoreSpeed) {
            arrow.setDeltaMovement(state.direction.scale(Math.max(state.exitSpeed, FunkysConfig.TUNING_PHASE_SPEED.get())));
        }
        markForSync(arrow);
    }

    private void stickInto(AbstractArrow arrow, State state, Vec3 motion, BlockHitResult hit) {
        stopPhasing(arrow, state, false);
        arrow.setDeltaMovement(motion);
        // onHitBlock aims the delta movement at the hit point and backs up slightly, then vanilla moves it there
        ((AbstractArrowAccessor) arrow).funkysenchants$onHitBlock(hit);
        Vec3 offset = arrow.getDeltaMovement();
        arrow.setPos(arrow.getX() + offset.x, arrow.getY() + offset.y, arrow.getZ() + offset.z);
        markForSync(arrow);
    }

    private static void markForSync(AbstractArrow arrow) {
        // Arrows normally only sync once a second; these send motion and position this tick
        arrow.hurtMarked = true;
        arrow.hasImpulse = true;
    }

    /** Arrows phase through a block's sides and bottom, but not its top: one coming down onto a block sticks in it. */
    private static boolean throughTop(BlockHitResult hit) {
        return hit.getDirection() == Direction.UP;
    }

    private static boolean canPhase(Level level, BlockPos pos) {
        return level.getBlockState(pos).getDestroySpeed(level, pos) >= 0.0F;
    }

    /** The block whose collision box holds the point, which is the same check vanilla uses to stick an arrow. */
    @Nullable
    private static BlockPos solidBlockAt(Level level, Vec3 point) {
        BlockPos pos = BlockPos.containing(point);
        BlockState blockState = level.getBlockState(pos);
        if (blockState.isAir()) return null;
        VoxelShape shape = blockState.getCollisionShape(level, pos);
        for (AABB box : shape.toAabbs()) {
            if (box.move(pos).contains(point)) return pos;
        }
        return null;
    }

    /** Like {@link Level#clip} but passes through blocks the arrow has already phased. */
    @Nullable
    private static BlockHitResult clipIgnoring(Level level, Vec3 from, Vec3 to, AbstractArrow arrow, Set<BlockPos> ignored) {
        ClipContext context = new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, arrow);
        BlockHitResult hit = BlockGetter.traverseBlocks(from, to, context, (ctx, pos) -> {
            if (ignored.contains(pos)) return null;
            BlockState blockState = level.getBlockState(pos);
            return level.clipWithInteractionOverride(from, to, pos, ctx.getBlockShape(blockState, level, pos), blockState);
        }, ctx -> null);
        // traverseBlocks hands out a mutable position
        return hit == null ? null : new BlockHitResult(
                hit.getLocation(), hit.getDirection(), hit.getBlockPos().immutable(), hit.isInside());
    }

    /** Whether the arrow, outside any block, is still on its way into one it already counted. */
    private static boolean entersPhasedBlock(Level level, Vec3 from, Vec3 to, AbstractArrow arrow, State state) {
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, arrow));
        return hit.getType() == HitResult.Type.BLOCK && state.phased.contains(hit.getBlockPos());
    }

    private static final class State {
        private int remaining;
        private final Set<BlockPos> phased = new HashSet<>();
        private boolean phasing;
        private Vec3 direction = Vec3.ZERO;
        private double exitSpeed;

        private State(int level) {
            this.remaining = level;
        }

        private void count(BlockPos pos) {
            remaining--;
            phased.add(pos.immutable());
            exitSpeed *= SPEED_KEPT_PER_BLOCK;
        }
    }
}
