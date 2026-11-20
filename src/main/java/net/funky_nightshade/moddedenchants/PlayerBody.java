package net.funky_nightshade.moddedenchants;

import com.mojang.authlib.GameProfile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * A generic body standing in for a player, used when a Summoner stores a player it killed. It has a player's stats
 * (20 health, 1 attack damage, attack speed 4 and walking pace) and wears a copy of the player's equipment, so its
 * armor, weapon damage and attack cooldown all come from that gear. It fights in melee, or with a bow or crossbow if
 * it's holding one, and is drawn with the player's skin.
 */
public class PlayerBody extends PathfinderMob implements RangedAttackMob {
    /** The player's name, kept in the stored copy so the Summoner's messages can name it. */
    public static final String NAME_TAG = "BodyName";
    private static final String PROFILE_TAG = "BodyProfile";
    private static final EntityDataAccessor<CompoundTag> DATA_PROFILE =
            SynchedEntityData.defineId(PlayerBody.class, EntityDataSerializers.COMPOUND_TAG);

    // How long a full bow draw takes, and how far it shoots from (a skeleton's range)
    private static final int BOW_DRAW_TICKS = 20;
    private static final double BOW_RANGE = 15.0;

    // Decoded once on the client for the skin
    @Nullable
    private CompoundTag decodedTag;
    @Nullable
    private GameProfile decodedProfile;

    public PlayerBody(EntityType<? extends PlayerBody> type, Level level) {
        super(type, level);
    }

    /**
     * A player's base stats. Movement speed is 0.3 rather than a player's 0.1 because mobs move by speed squared
     * (their input and speed are both the attribute), so this walks at a player's pace and runs at about sprint speed.
     */
    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.ATTACK_DAMAGE, 1.0)
                .add(Attributes.ATTACK_SPEED, 4.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 32.0);
    }

    /** A body for {@code player}, wearing copies of everything they have equipped. Not added to the world. */
    public static PlayerBody copyOf(ServerPlayer player) {
        PlayerBody body = new PlayerBody(ModdedEnchants.PLAYER_BODY.get(), player.level());
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() == EquipmentSlot.Type.HAND || slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR) {
                body.setItemSlot(slot, player.getItemBySlot(slot).copy());
            }
        }
        body.setLeftHanded(player.getMainArm() == HumanoidArm.LEFT);
        body.setProfile(player.getGameProfile());
        body.setCustomName(Component.literal(player.getGameProfile().getName()));
        body.setHealth(body.getMaxHealth());
        return body;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new RangedWeaponGoal());
        goalSelector.addGoal(2, new PlayerMeleeGoal());
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }

    // ---------------------------------------------------------------- skin

    private void setProfile(GameProfile profile) {
        ResolvableProfile.CODEC.encodeStart(NbtOps.INSTANCE, new ResolvableProfile(profile)).result()
                .filter(tag -> tag instanceof CompoundTag)
                .ifPresent(tag -> entityData.set(DATA_PROFILE, (CompoundTag) tag));
    }

    /** The player this body copies, for their skin, or null if it has none. */
    @Nullable
    public GameProfile profile() {
        CompoundTag tag = entityData.get(DATA_PROFILE);
        if (tag != decodedTag) {
            decodedTag = tag;
            decodedProfile = tag.isEmpty() ? null : ResolvableProfile.CODEC.parse(NbtOps.INSTANCE, tag).result()
                    .map(ResolvableProfile::gameProfile).orElse(null);
        }
        return decodedProfile;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_PROFILE, new CompoundTag());
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put(PROFILE_TAG, entityData.get(DATA_PROFILE).copy());
        GameProfile profile = profile();
        if (profile != null) tag.putString(NAME_TAG, profile.getName());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains(PROFILE_TAG)) entityData.set(DATA_PROFILE, tag.getCompound(PROFILE_TAG));
    }

    // ---------------------------------------------------------------- fighting

    private static boolean isRangedWeapon(Item item) {
        return item instanceof BowItem || item instanceof CrossbowItem;
    }

    private boolean holdsRangedWeapon() {
        return isRangedWeapon(getMainHandItem().getItem()) || isRangedWeapon(getOffhandItem().getItem());
    }

    /** Fires an arrow the way a player's fully drawn bow does: three times a skeleton's speed and nearly dead on. */
    @Override
    public void performRangedAttack(LivingEntity target, float power) {
        InteractionHand hand = ProjectileUtil.getWeaponHoldingHand(this, PlayerBody::isRangedWeapon);
        ItemStack weapon = getItemInHand(hand);
        AbstractArrow arrow = ProjectileUtil.getMobArrow(this, new ItemStack(Items.ARROW), power, weapon);
        double dx = target.getX() - getX();
        double dz = target.getZ() - getZ();
        double dy = target.getY(1.0 / 3.0) - arrow.getY();
        double distance = Math.sqrt(dx * dx + dz * dz);
        float speed = 3.0F * power;
        // Aims a little high to make up for the drop over the distance
        double flightTicks = distance / Math.max(speed, 0.5F);
        arrow.shoot(dx, dy + 0.025 * flightTicks * flightTicks, dz, speed, 1.0F);
        playSound(SoundEvents.ARROW_SHOOT, 1.0F, 1.0F / (getRandom().nextFloat() * 0.4F + 1.2F) + power * 0.5F);
        level().addFreshEntity(arrow);
    }

    /** A melee attack goal that swings as often as a player's attack cooldown allows with the weapon held. */
    private final class PlayerMeleeGoal extends MeleeAttackGoal {
        private PlayerMeleeGoal() {
            super(PlayerBody.this, 1.2, true);
        }

        @Override
        public boolean canUse() {
            return !holdsRangedWeapon() && super.canUse();
        }

        @Override
        public boolean canContinueToUse() {
            return !holdsRangedWeapon() && super.canContinueToUse();
        }

        @Override
        protected int getAttackInterval() {
            double attacksPerSecond = Math.max(0.1, getAttributeValue(Attributes.ATTACK_SPEED));
            return adjustedTickDelay(Math.max(1, Mth.ceil(20.0 / attacksPerSecond)));
        }
    }

    /** Like a skeleton's bow goal: closes to within range, draws for a second and looses. Works for crossbows too. */
    private final class RangedWeaponGoal extends Goal {
        private int seeTime;
        private int cooldown;

        private RangedWeaponGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = getTarget();
            return target != null && target.isAlive() && holdsRangedWeapon();
        }

        @Override
        public void start() {
            setAggressive(true);
        }

        @Override
        public void stop() {
            setAggressive(false);
            seeTime = 0;
            cooldown = 0;
            stopUsingItem();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            LivingEntity target = getTarget();
            if (target == null) return;
            boolean canSee = getSensing().hasLineOfSight(target);
            seeTime = canSee ? Math.max(seeTime, 0) + 1 : Math.min(seeTime, 0) - 1;

            if (distanceToSqr(target) > BOW_RANGE * BOW_RANGE || seeTime < 5) {
                getNavigation().moveTo(target, 1.0);
            } else {
                getNavigation().stop();
            }
            getLookControl().setLookAt(target, 30.0F, 30.0F);

            if (isUsingItem()) {
                if (!canSee && seeTime < -60) {
                    stopUsingItem();
                } else if (canSee && getTicksUsingItem() >= BOW_DRAW_TICKS) {
                    stopUsingItem();
                    performRangedAttack(target, BowItem.getPowerForTime(BOW_DRAW_TICKS));
                    cooldown = 10;
                }
            } else if (--cooldown <= 0 && seeTime >= -60) {
                startUsingItem(ProjectileUtil.getWeaponHoldingHand(PlayerBody.this, PlayerBody::isRangedWeapon));
            }
        }
    }
}
