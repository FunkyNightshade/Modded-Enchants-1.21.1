package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * The two horse armor mods, which make a tamed horse act like a tamed wolf:
 * <ul>
 *     <li><b>Equine Tether</b>: the horse follows its owner, keeping a few blocks away, and teleports next to them
 *     when it falls too far behind, the same distances a wolf uses. Sneak-right-clicking it with an empty hand cycles
 *     it between following, staying put (it holds the spot, walking back to it after a fight) and wandering (it's
 *     left to itself, as a horse without the mod). Sneaking with something in hand opens its inventory as usual.</li>
 *     <li><b>Protective Steed</b>: the horse attacks whatever hurts its owner and whatever its owner attacks, like a
 *     wolf, but leaves creepers alone and backs away from them. It attacks by rearing up and kicking. It stops
 *     panicking when hit, so it stands its ground. The bite mods on its armor (Backstabber, Duplication and the
 *     rest) apply to its kicks.</li>
 * </ul>
 * Neither works while the horse is being ridden or is on a lead.
 */
public final class HorseCompanionEffect {
    public static final ResourceKey<Enchantment> EQUINE_TETHER_KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "equine_tether"));
    public static final ResourceKey<Enchantment> PROTECTIVE_STEED_KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "protective_steed"));

    // A wolf's follow distances
    private static final double START_FOLLOW_DISTANCE = 10.0;
    private static final double STOP_FOLLOW_DISTANCE = 2.0;
    // A brisk trot, faster than a horse's usual amble, so it keeps up with a walking or sprinting owner
    private static final double FOLLOW_SPEED = 1.8;
    // Idle animations like grazing only happen this close to the owner
    private static final double IDLE_DISTANCE = 4.0;

    private static final double CHASE_SPEED = 1.2;
    private static final float KICK_KNOCKBACK = 0.8F;
    private static final float CREEPER_AVOID_DISTANCE = 6.0F;

    // An Equine Tether horse's orders: absent means following
    private static final String MODE_TAG = FunkysEnchants.MODID + ":tether_mode";
    private static final String STAY_POS_TAG = FunkysEnchants.MODID + ":tether_stay_pos";
    private static final String STAY = "stay", WANDER = "wander";
    // A staying horse walks back once it's this far from its spot
    private static final double STAY_RETURN_DISTANCE = 1.5;

    HorseCompanionEffect() {}

    @SubscribeEvent
    public void onHorseJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof AbstractHorse horse)) return;

        // A Protective Steed stands its ground instead of panicking when hit
        List<WrappedGoal> panics = new ArrayList<>();
        for (WrappedGoal wrapped : horse.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof PanicGoal) panics.add(wrapped);
        }
        for (WrappedGoal panic : panics) {
            horse.goalSelector.removeGoal(panic.getGoal());
            horse.goalSelector.addGoal(panic.getPriority(), new UnlessSteedGoal(horse, panic.getGoal()));
        }

        horse.goalSelector.addGoal(1, new AvoidCreeperGoal(horse));
        horse.goalSelector.addGoal(2, new KickAttackGoal(horse));
        horse.goalSelector.addGoal(3, new StayGoal(horse));
        horse.goalSelector.addGoal(4, new FollowOwnerGoal(horse));
        horse.targetSelector.addGoal(1, new DefendOwnerGoal(horse));
        horse.targetSelector.addGoal(2, new AssistOwnerGoal(horse));
    }

    private static boolean has(AbstractHorse horse, ResourceKey<Enchantment> key) {
        return ModdedGear.netLevel(horse.getBodyArmorItem(), key) > 0;
    }

    /** The owner, if the horse is free to act on its own: tamed, unridden, not on a lead, and the owner is nearby. */
    @Nullable
    private static Player freeOwner(AbstractHorse horse) {
        if (!horse.isTamed() || horse.isVehicle() || horse.isLeashed() || horse.isPassenger()) return null;
        Player owner = ArmoredPets.owner(horse);
        return owner != null && owner.isAlive() && !owner.isSpectator() ? owner : null;
    }

    /** The same targets a wolf refuses: creepers, ghasts, armor stands, its owner's pets and protected players. */
    private static boolean wantsToAttack(LivingEntity target, Player owner) {
        if (target instanceof Creeper || target instanceof Ghast || target instanceof ArmorStand) return false;
        if (target == owner) return false;
        if (target instanceof OwnableEntity pet && owner.getUUID().equals(pet.getOwnerUUID())) return false;
        return !(target instanceof Player player) || owner.canHarmPlayer(player);
    }

    // ---------------------------------------------------------------- Equine Tether

    private static String mode(AbstractHorse horse) {
        return horse.getPersistentData().getString(MODE_TAG);
    }

    private static boolean following(AbstractHorse horse) {
        return mode(horse).isEmpty();
    }

    /** Sneak-right-clicking with an empty hand: following, then staying put, then wandering, then following again. */
    @SubscribeEvent
    public void onInteract(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getTarget() instanceof AbstractHorse horse)) return;
        // With something in hand, sneaking opens the horse's inventory as usual
        if (!player.isSecondaryUseActive() || !player.getMainHandItem().isEmpty()) return;
        if (!horse.isTamed() || horse.isVehicle() || !has(horse, EQUINE_TETHER_KEY)) return;
        if (!player.getUUID().equals(horse.getOwnerUUID())) return;
        if (!player.level().isClientSide) {
            CompoundTag data = horse.getPersistentData();
            String next = switch (mode(horse)) {
                case "" -> STAY;
                case STAY -> WANDER;
                default -> "";
            };
            if (next.isEmpty()) data.remove(MODE_TAG); else data.putString(MODE_TAG, next);
            if (next.equals(STAY)) data.putLong(STAY_POS_TAG, horse.blockPosition().asLong()); else data.remove(STAY_POS_TAG);
            horse.getNavigation().stop();
            player.displayClientMessage(Component.translatable("message.funkysenchants.equine_tether."
                    + (next.isEmpty() ? "follow" : next), horse.getName()).withStyle(ChatFormatting.GRAY), true);
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    /**
     * A horse told to stay holds its spot: it walks back after being pulled away (a fight, a push), and while it's
     * ridden or on a lead its spot moves with it, so it stays wherever it was left.
     */
    private static final class StayGoal extends Goal {
        private final AbstractHorse horse;
        private int repathDelay;

        private StayGoal(AbstractHorse horse) {
            this.horse = horse;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        private boolean staying() {
            return horse.isTamed() && STAY.equals(mode(horse)) && has(horse, EQUINE_TETHER_KEY);
        }

        @Override
        public boolean canUse() {
            if (!staying()) return false;
            if (horse.isVehicle() || horse.isLeashed() || horse.isPassenger()) {
                horse.getPersistentData().putLong(STAY_POS_TAG, horse.blockPosition().asLong());
                return false;
            }
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return staying() && !horse.isVehicle() && !horse.isLeashed() && !horse.isPassenger();
        }

        @Override
        public void start() {
            repathDelay = 0;
        }

        @Override
        public void stop() {
            horse.getNavigation().stop();
        }

        @Override
        public void tick() {
            CompoundTag data = horse.getPersistentData();
            if (!data.contains(STAY_POS_TAG)) data.putLong(STAY_POS_TAG, horse.blockPosition().asLong());
            BlockPos spot = BlockPos.of(data.getLong(STAY_POS_TAG));
            if (horse.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(spot)) <= STAY_RETURN_DISTANCE * STAY_RETURN_DISTANCE) {
                horse.getNavigation().stop();
            } else if (--repathDelay <= 0) {
                repathDelay = adjustedTickDelay(10);
                horse.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 1.0);
            }
        }
    }
    /**
     * An Equine Tether horse more than {@link #IDLE_DISTANCE} blocks from its owner. It skips idle animations like
     * grazing, which would otherwise freeze it in place while its owner walks off (see AbstractHorseMixin).
     */
    public static boolean isTetheredAway(AbstractHorse horse) {
        if (horse.level().isClientSide() || !has(horse, EQUINE_TETHER_KEY) || !following(horse)) return false;
        Player owner = freeOwner(horse);
        return owner != null && horse.distanceToSqr(owner) > IDLE_DISTANCE * IDLE_DISTANCE;
    }

    private static final class FollowOwnerGoal extends Goal {
        private final AbstractHorse horse;
        @Nullable private Player owner;
        private int repathDelay;

        private FollowOwnerGoal(AbstractHorse horse) {
            this.horse = horse;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (!has(horse, EQUINE_TETHER_KEY) || !following(horse) || horse.getTarget() != null) return false;
            Player found = freeOwner(horse);
            if (found == null || horse.distanceToSqr(found) < START_FOLLOW_DISTANCE * START_FOLLOW_DISTANCE) return false;
            owner = found;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return owner != null && freeOwner(horse) == owner && has(horse, EQUINE_TETHER_KEY) && following(horse)
                    && horse.getTarget() == null
                    && horse.distanceToSqr(owner) > STOP_FOLLOW_DISTANCE * STOP_FOLLOW_DISTANCE;
        }

        @Override
        public void start() {
            repathDelay = 0;
            // Stops grazing (which holds a horse in place) to come along
            horse.setEating(false);
        }

        @Override
        public void stop() {
            owner = null;
            horse.getNavigation().stop();
        }

        @Override
        public void tick() {
            if (owner == null) return;
            horse.getLookControl().setLookAt(owner, 10.0F, horse.getMaxHeadXRot());
            if (--repathDelay > 0) return;
            repathDelay = adjustedTickDelay(10);
            if (horse.distanceToSqr(owner) >= FunkysConfig.TUNING_HORSE_COMPANIONS_TELEPORT_DISTANCE.get() * FunkysConfig.TUNING_HORSE_COMPANIONS_TELEPORT_DISTANCE.get()) {
                teleportNear(horse, owner);
            } else {
                horse.getNavigation().moveTo(owner, FOLLOW_SPEED);
            }
        }
    }

    /** Tries spots within a few blocks of the owner, the way a wolf does, and moves there if one is safe. */
    private static void teleportNear(AbstractHorse horse, Player owner) {
        BlockPos center = owner.blockPosition();
        for (int attempt = 0; attempt < 10; attempt++) {
            int dx = horse.getRandom().nextIntBetweenInclusive(-3, 3);
            int dz = horse.getRandom().nextIntBetweenInclusive(-3, 3);
            // Not right on top of the owner
            if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue;
            int dy = horse.getRandom().nextIntBetweenInclusive(-1, 1);
            BlockPos spot = center.offset(dx, dy, dz);
            if (WalkNodeEvaluator.getPathTypeStatic(horse, spot) != PathType.WALKABLE) continue;
            if (!horse.level().noCollision(horse, horse.getBoundingBox().move(spot.getCenter()
                    .subtract(horse.position()).add(0.0, -0.5, 0.0)))) continue;
            horse.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, horse.getYRot(), horse.getXRot());
            horse.getNavigation().stop();
            return;
        }
    }

    // ---------------------------------------------------------------- Protective Steed

    /** Like a wolf's: targets whatever last hurt its owner. */
    private static final class DefendOwnerGoal extends TargetGoal {
        private final AbstractHorse horse;
        @Nullable private LivingEntity attacker;
        private int lastTimestamp;

        private DefendOwnerGoal(AbstractHorse horse) {
            super(horse, false);
            this.horse = horse;
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            if (!has(horse, PROTECTIVE_STEED_KEY)) return false;
            Player owner = freeOwner(horse);
            if (owner == null) return false;
            attacker = owner.getLastHurtByMob();
            return attacker != null && owner.getLastHurtByMobTimestamp() != lastTimestamp
                    && canAttack(attacker, TargetingConditions.DEFAULT) && wantsToAttack(attacker, owner);
        }

        @Override
        public void start() {
            horse.setTarget(attacker);
            Player owner = ArmoredPets.owner(horse);
            if (owner != null) lastTimestamp = owner.getLastHurtByMobTimestamp();
            super.start();
        }
    }

    /** Like a wolf's: targets whatever its owner last attacked. */
    private static final class AssistOwnerGoal extends TargetGoal {
        private final AbstractHorse horse;
        @Nullable private LivingEntity victim;
        private int lastTimestamp;

        private AssistOwnerGoal(AbstractHorse horse) {
            super(horse, false);
            this.horse = horse;
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            if (!has(horse, PROTECTIVE_STEED_KEY)) return false;
            Player owner = freeOwner(horse);
            if (owner == null) return false;
            victim = owner.getLastHurtMob();
            return victim != null && owner.getLastHurtMobTimestamp() != lastTimestamp
                    && canAttack(victim, TargetingConditions.DEFAULT) && wantsToAttack(victim, owner);
        }

        @Override
        public void start() {
            horse.setTarget(victim);
            Player owner = ArmoredPets.owner(horse);
            if (owner != null) lastTimestamp = owner.getLastHurtMobTimestamp();
            super.start();
        }
    }

    /**
     * Runs at the target and kicks once in reach. Horses have no attack damage stat, so vanilla's melee goal can't
     * be used: the kick deals its own damage, as a normal mob attack from the horse.
     */
    private static final class KickAttackGoal extends Goal {
        private final AbstractHorse horse;
        private int cooldown;
        private int repathDelay;

        private KickAttackGoal(AbstractHorse horse) {
            this.horse = horse;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = horse.getTarget();
            return target != null && target.isAlive() && has(horse, PROTECTIVE_STEED_KEY) && freeOwner(horse) != null;
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity target = horse.getTarget();
            return canUse() && target != null
                    && horse.distanceToSqr(target) < FunkysConfig.TUNING_HORSE_COMPANIONS_MAX_CHASE_DISTANCE.get() * FunkysConfig.TUNING_HORSE_COMPANIONS_MAX_CHASE_DISTANCE.get();
        }

        @Override
        public void start() {
            repathDelay = 0;
        }

        @Override
        public void stop() {
            LivingEntity target = horse.getTarget();
            // Lost track of it or it's gone: stop chasing, the same way a wolf gives up
            if (target == null || !target.isAlive()
                    || horse.distanceToSqr(target) >= FunkysConfig.TUNING_HORSE_COMPANIONS_MAX_CHASE_DISTANCE.get() * FunkysConfig.TUNING_HORSE_COMPANIONS_MAX_CHASE_DISTANCE.get()) {
                horse.setTarget(null);
            }
            horse.getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            LivingEntity target = horse.getTarget();
            if (target == null) return;
            horse.getLookControl().setLookAt(target, 30.0F, 30.0F);
            if (--repathDelay <= 0) {
                repathDelay = 4 + horse.getRandom().nextInt(7);
                horse.getNavigation().moveTo(target, CHASE_SPEED);
            }
            if (cooldown > 0) cooldown--;
            if (cooldown <= 0 && horse.isWithinMeleeAttackRange(target) && horse.hasLineOfSight(target)) {
                kick(target);
                cooldown = adjustedTickDelay(FunkysConfig.TUNING_HORSE_COMPANIONS_KICK_COOLDOWN.get());
            }
        }

        private void kick(LivingEntity target) {
            // Rears up with an angry whinny, the same as when it throws off a rider
            horse.makeMad();
            if (target.hurt(horse.damageSources().mobAttack(horse), FunkysConfig.TUNING_HORSE_COMPANIONS_KICK_DAMAGE.get())) {
                target.knockback(KICK_KNOCKBACK, horse.getX() - target.getX(), horse.getZ() - target.getZ());
                horse.setLastHurtMob(target);
            }
        }
    }

    /** Backs away from creepers it gets close to, so it never stands next to one when it blows. */
    private static final class AvoidCreeperGoal extends AvoidEntityGoal<Creeper> {
        private final AbstractHorse horse;

        private AvoidCreeperGoal(AbstractHorse horse) {
            super(horse, Creeper.class, CREEPER_AVOID_DISTANCE, 1.0, 1.4);
            this.horse = horse;
        }

        @Override
        public boolean canUse() {
            return has(horse, PROTECTIVE_STEED_KEY) && freeOwner(horse) != null && super.canUse();
        }
    }

    /** Runs the horse's own goal as normal, except while it's a Protective Steed. */
    private static final class UnlessSteedGoal extends Goal {
        private final AbstractHorse horse;
        private final Goal goal;

        private UnlessSteedGoal(AbstractHorse horse, Goal goal) {
            this.horse = horse;
            this.goal = goal;
            setFlags(goal.getFlags());
        }

        private boolean steed() {
            return has(horse, PROTECTIVE_STEED_KEY) && horse.isTamed();
        }

        @Override
        public boolean canUse() {
            return !steed() && goal.canUse();
        }

        @Override
        public boolean canContinueToUse() {
            return !steed() && goal.canContinueToUse();
        }

        @Override
        public boolean isInterruptable() {
            return goal.isInterruptable();
        }

        @Override
        public void start() {
            goal.start();
        }

        @Override
        public void stop() {
            goal.stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return goal.requiresUpdateEveryTick();
        }

        @Override
        public void tick() {
            goal.tick();
        }
    }
}
