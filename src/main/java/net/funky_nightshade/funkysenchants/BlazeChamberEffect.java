package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * Blaze Chamber (crossbows): the crossbow loads fire charges held in either hand, the off hand first, as it does
 * fireworks (never from the inventory), and shoots them as small fireballs at a dispensed fire charge's speed, with a
 * fire charge's sound on top of the shot's (see {@code ProjectileWeaponItemMixin} and {@code CrossbowItemMixin}).
 */
public final class BlazeChamberEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "blaze_chamber"));

    private BlazeChamberEffect() {}

    public static boolean has(ItemStack crossbow) {
        return !crossbow.isEmpty() && ModdedGear.netLevel(crossbow, KEY) > 0;
    }

    public static boolean isAmmo(ItemStack stack) {
        return stack.is(Items.FIRE_CHARGE);
    }

    // A fireball or firework rocket doesn't keep the weapon it came from as an arrow does, so what its crossbow gives
    // it is saved on it
    /** Homing on the crossbow: 1 for Homing, -1 for negative Homing (see {@link HomingEffect}). */
    private static final String HOMING_TAG = FunkysEnchants.MODID + ":homing_mode";
    /** Spotter on the crossbow: it chases its shooter's mark (see {@link SpotterEffect}). */
    private static final String SPOTTER_TAG = FunkysEnchants.MODID + ":spotter_shot";

    /** Notes what the crossbow's Homing and Spotter give a fire charge or firework rocket it shoots. */
    public static void tagShot(net.minecraft.world.entity.projectile.Projectile fireball, ItemStack crossbow) {
        ModdedGear.HomingLevels homing = ModdedGear.homingLevels(crossbow);
        int mode = homing.positiveLevel() > 0 ? 1 : homing.negativeLevel() > 0 ? -1 : 0;
        if (mode != 0) fireball.getPersistentData().putInt(HOMING_TAG, mode);
        if (SpotterEffect.isSpotterBow(crossbow)) fireball.getPersistentData().putBoolean(SPOTTER_TAG, true);
        if (fireball instanceof net.minecraft.world.entity.projectile.SmallFireball) {
            int piercing = ModdedGear.netLevel(crossbow, net.minecraft.world.item.enchantment.Enchantments.PIERCING);
            if (piercing > 0) fireball.getPersistentData().putInt(PIERCE_TAG, piercing);
            int phase = ModdedGear.netLevel(crossbow, PhaseEffect.PHASE_KEY);
            if (phase > 0) fireball.getPersistentData().putInt(PHASE_TAG, phase);
        }
    }

    /** On a fire charge from a Phase crossbow: how many more blocks it can burn through. */
    private static final String PHASE_TAG = FunkysEnchants.MODID + ":fire_charge_phase";
    /** The blocks it has burned through already, which it keeps passing through. */
    private static final String PHASED_TAG = FunkysEnchants.MODID + ":fire_charge_phased";

    /**
     * Phase lets a fire charge burn through a block a level, through its sides or underside but never down through its
     * top (it lands on floors as usual), setting fire on the faces of each block it burns in and out through. Unbreakable blocks, and
     * the next block once Phase runs out, stop it as usual. Heard before anything else, so a pass-through isn't taken
     * for a landing.
     */
    public static void onPhase(net.neoforged.neoforge.event.entity.ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof net.minecraft.world.entity.projectile.SmallFireball fireball)
                || !(fireball.level() instanceof net.minecraft.server.level.ServerLevel level)
                || !(event.getRayTraceResult() instanceof net.minecraft.world.phys.BlockHitResult hit)
                || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) return;
        var data = fireball.getPersistentData();
        if (!data.contains(PHASE_TAG)) return;
        net.minecraft.core.BlockPos pos = hit.getBlockPos();
        long[] phased = data.getLongArray(PHASED_TAG);
        for (long done : phased) {
            if (done == pos.asLong()) {
                // Still inside a block it's already burning through
                event.setCanceled(true);
                return;
            }
        }
        int remaining = data.getInt(PHASE_TAG);
        net.minecraft.core.Direction face = hit.getDirection();
        if (remaining <= 0 || face == net.minecraft.core.Direction.UP
                || level.getBlockState(pos).getDestroySpeed(level, pos) < 0.0F) return;
        long[] grown = java.util.Arrays.copyOf(phased, phased.length + 1);
        grown[phased.length] = pos.asLong();
        data.putLongArray(PHASED_TAG, grown);
        data.putInt(PHASE_TAG, remaining - 1);
        // Alight on the face it burns in through, and the one it comes out of (a block right behind gets its own
        // as it's burned through)
        if (mayLight(fireball, level)) {
            boolean litIn = light(level, pos.relative(face), face);
            net.minecraft.core.Direction exit = exitFace(level, pos, hit.getLocation(), fireball.getDeltaMovement(), face);
            boolean litOut = light(level, pos.relative(exit), exit);
            // A face with something against it can't be lit: the block's top is instead
            if (!litIn || !litOut) light(level, pos.above(), net.minecraft.core.Direction.UP);
        }
        event.setCanceled(true);
    }

    /**
     * The face a fire charge going in at {@code entry}, heading along {@code motion}, comes out of: traced back from
     * past the block to where it went in. Straight through (the far face) if the block has no shape to trace.
     */
    private static net.minecraft.core.Direction exitFace(net.minecraft.server.level.ServerLevel level,
                                                         net.minecraft.core.BlockPos pos, net.minecraft.world.phys.Vec3 entry,
                                                         net.minecraft.world.phys.Vec3 motion, net.minecraft.core.Direction entered) {
        var shape = level.getBlockState(pos).getCollisionShape(level, pos);
        if (shape.isEmpty() || motion.lengthSqr() < 1.0E-6) return entered.getOpposite();
        net.minecraft.world.phys.Vec3 beyond = entry.add(motion.normalize().scale(3.0));
        net.minecraft.world.phys.BlockHitResult out = shape.clip(beyond, entry, pos);
        return out == null ? entered.getOpposite() : out.getDirection();
    }

    /** As a fire charge landing would: a mob's only if mob griefing allows it. */
    private static boolean mayLight(net.minecraft.world.entity.projectile.SmallFireball fireball,
                                    net.minecraft.server.level.ServerLevel level) {
        return !(fireball.getOwner() instanceof net.minecraft.world.entity.Mob)
                || net.neoforged.neoforge.event.EventHooks.canEntityGrief(level, fireball);
    }

    /**
     * Sets fire in the open space against a block's face, if fire can go there: clinging to that face rather than
     * sitting on the ground, where the block burns (fire can only cling to what burns; on stone it sits on the ground).
     * Whether it was lit.
     */
    private static boolean light(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos at,
                                 net.minecraft.core.Direction face) {
        if (!level.isEmptyBlock(at) || !net.minecraft.world.level.block.BaseFireBlock.canBePlacedAt(level, at, face)) return false;
        net.minecraft.world.level.block.state.BlockState fire = net.minecraft.world.level.block.BaseFireBlock.getState(level, at);
        // Which way the lit block is from the fire
        net.minecraft.core.Direction toward = face.getOpposite();
        net.minecraft.core.BlockPos litPos = at.relative(toward);
        if (fire.getBlock() instanceof net.minecraft.world.level.block.FireBlock && toward != net.minecraft.core.Direction.DOWN
                && level.getBlockState(litPos).isFlammable(level, litPos, face)) {
            fire = fire.getBlock().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(toward), true);
        }
        level.setBlockAndUpdate(at, fire);
        return true;
    }

    /** On a fire charge from a Piercing crossbow: how many more creatures it can burn through. */
    private static final String PIERCE_TAG = FunkysEnchants.MODID + ":fire_charge_pierce";
    /** The creatures it has burned through already, which it passes on through. */
    private static final String PIERCED_TAG = FunkysEnchants.MODID + ":fire_charge_pierced";

    /**
     * Piercing lets a fire charge burn through a creature per level: it sets it alight and hurts it as a fire charge
     * does, then flies on. Once it's out of Piercing, the next creature it hits stops it as usual.
     */
    public static void onImpact(net.neoforged.neoforge.event.entity.ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof net.minecraft.world.entity.projectile.SmallFireball fireball)
                || !(fireball.level() instanceof net.minecraft.server.level.ServerLevel level)
                || !(event.getRayTraceResult() instanceof net.minecraft.world.phys.EntityHitResult result)) return;
        var data = fireball.getPersistentData();
        if (!data.contains(PIERCE_TAG)) return;
        net.minecraft.world.entity.Entity entity = result.getEntity();
        int[] pierced = data.getIntArray(PIERCED_TAG);
        for (int id : pierced) {
            if (id == entity.getId()) {
                // Already burned through it: on through
                event.setCanceled(true);
                return;
            }
        }
        int remaining = data.getInt(PIERCE_TAG);
        if (remaining <= 0) return;
        // What a fire charge does to what it hits (SmallFireball.onHitEntity), without stopping
        int fireBefore = entity.getRemainingFireTicks();
        entity.igniteForSeconds(5.0F);
        net.minecraft.world.damagesource.DamageSource source = fireball.damageSources().fireball(fireball, fireball.getOwner());
        if (!entity.hurt(source, 5.0F)) entity.setRemainingFireTicks(fireBefore);
        else net.minecraft.world.item.enchantment.EnchantmentHelper.doPostAttackEffects(level, entity, source);
        int[] grown = java.util.Arrays.copyOf(pierced, pierced.length + 1);
        grown[pierced.length] = entity.getId();
        data.putIntArray(PIERCED_TAG, grown);
        data.putInt(PIERCE_TAG, remaining - 1);
        event.setCanceled(true);
    }

    static int homingMode(net.minecraft.world.entity.Entity fireball) {
        return fireball.getPersistentData().getInt(HOMING_TAG);
    }

    static boolean spotterShot(net.minecraft.world.entity.Entity fireball) {
        return fireball.getPersistentData().getBoolean(SPOTTER_TAG);
    }
}