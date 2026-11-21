package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.CageDye;
import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * Barters like a piglin: it takes a mod that is handed over or tossed to it, admires it in its
 * offhand, then throws a reward at the nearest player. Extends AbstractSkeleton for the vanilla
 * model and undead traits, but never attacks.
 */
public final class SkeletonMerchant extends AbstractSkeleton {
    private static final double VANISH_RADIUS = 8.0;
    private static final double REWARD_THROW_RANGE = 16.0;
    /** How close a player has to be, with a clear view, to count as seeing the merchant vanish. */
    private static final double WITNESS_RANGE = 48.0;
    // Vanilla piglins admire gold for the same time
    private static final int ADMIRE_DURATION = 119;

    // Bit i set means body part i wears the wither skeleton skin; see the PART_* constants
    private static final EntityDataAccessor<Byte> WITHER_PARTS =
            SynchedEntityData.defineId(SkeletonMerchant.class, EntityDataSerializers.BYTE);
    private static final String WITHER_PARTS_TAG = "WitherParts";
    public static final int PART_HEAD = 0;
    public static final int PART_BODY = 1;
    public static final int PART_RIGHT_ARM = 2;
    public static final int PART_LEFT_ARM = 3;
    public static final int PART_RIGHT_LEG = 4;
    public static final int PART_LEFT_LEG = 5;
    private static final int PART_COUNT = 6;

    private int admireTicks;

    public SkeletonMerchant(EntityType<? extends SkeletonMerchant> type, Level level) {
        super(type, level);
        // Loading from disk overwrites this with the saved mask
        if (!level.isClientSide) entityData.set(WITHER_PARTS, (byte) random.nextInt(1 << PART_COUNT));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(WITHER_PARTS, (byte) 0);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putByte(WITHER_PARTS_TAG, entityData.get(WITHER_PARTS));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains(WITHER_PARTS_TAG)) entityData.set(WITHER_PARTS, tag.getByte(WITHER_PARTS_TAG));
    }

    public boolean isWitherPart(int part) {
        return (entityData.get(WITHER_PARTS) & (1 << part)) != 0;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new AdmireGoal());
        goalSelector.addGoal(3, new AvoidEntityGoal<>(this, Wolf.class, 6.0F, 1.0, 1.2));
        goalSelector.addGoal(4, new FetchModGoal());
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 1.0));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    // AbstractSkeleton would otherwise add a melee or bow attack goal here
    @Override
    public void reassessWeaponGoal() {}

    @Override
    protected boolean isSunBurnTick() {
        return false;
    }

    @Override
    public boolean isPreventingPlayerRest(Player player) {
        return false;
    }

    @Override
    protected void populateDefaultEquipmentSlots(RandomSource random, DifficultyInstance difficulty) {
        setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
        setDropChance(EquipmentSlot.HEAD, 0.0F);
    }

    @Override
    protected void populateDefaultEquipmentEnchantments(
            ServerLevelAccessor level, RandomSource random, DifficultyInstance difficulty) {}

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (isApproachedWithoutTranslation()) {
            vanish();
        } else if (isAdmiring() && ++admireTicks >= ADMIRE_DURATION) {
            finishBarter();
        }
    }

    private boolean isApproachedWithoutTranslation() {
        for (Player player : level().players()) {
            if (!player.isSpectator() && distanceToSqr(player) <= VANISH_RADIUS * VANISH_RADIUS
                    && !wearsTranslation(player)) {
                return true;
            }
        }
        return false;
    }

    private static boolean wearsTranslation(Player player) {
        return ModdedGear.hasTranslation(player.getItemBySlot(EquipmentSlot.HEAD));
    }

    private static boolean isMod(ItemStack stack) {
        return stack.is(ModdedEnchants.TAINTED_MOD_ITEM.get())
                || stack.is(ModdedEnchants.ENCHANT_MOD_ITEM.get()) && stack.has(ModdedEnchants.ENCHANT_MOD.get());
    }

    private boolean isAdmiring() {
        return !getOffhandItem().isEmpty();
    }

    private boolean canAccept(ItemStack stack) {
        if (!isMod(stack) || isAdmiring()) return false;
        Player nearest = level().getNearestPlayer(this, VANISH_RADIUS);
        return nearest != null && wearsTranslation(nearest);
    }

    @Override
    public boolean canPickUpLoot() {
        return true;
    }

    @Override
    public boolean wantsToPickUp(ItemStack stack) {
        return canAccept(stack);
    }

    @Override
    protected void pickUpItem(ItemEntity itemEntity) {
        take(itemEntity, 1);
        ItemStack offered = itemEntity.getItem().split(1);
        if (itemEntity.getItem().isEmpty()) itemEntity.discard();
        startAdmiring(offered);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (held.is(ModdedEnchants.TRANSMUTER_CAGE_ITEM.get())) {
            if (!level().isClientSide) capture(player, hand, held);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (!canAccept(held)) return super.mobInteract(player, hand);
        if (!level().isClientSide) startAdmiring(held.consumeAndReturn(1, player));
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    private void startAdmiring(ItemStack offered) {
        setItemSlot(EquipmentSlot.OFFHAND, offered);
        setGuaranteedDrop(EquipmentSlot.OFFHAND);
        admireTicks = 0;
        getNavigation().stop();
        playSound(SoundEvents.SKELETON_AMBIENT, 1.0F, 1.0F);
    }

    private void finishBarter() {
        ItemStack offered = getOffhandItem();
        setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        ItemStack reward = BarterRewards.roll(offered, level().registryAccess(), random);

        Player nearest = level().getNearestPlayer(this, REWARD_THROW_RANGE);
        if (nearest != null && BarterRewards.isLegendary(offered) && BarterRewards.isCommon(reward)) {
            ModAdvancements.award(nearest, ModAdvancements.BAD_DEAL);
        }
        Vec3 target = nearest != null ? nearest.position() : position().add(getLookAngle());
        BehaviorUtils.throwItem(this, reward, target);
        vanish();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isInvulnerableTo(source) || !(source.getEntity() instanceof Player)) {
            return super.hurt(source, amount);
        }
        throwDownCursingPotion();
        vanish();
        return true;
    }

    private void throwDownCursingPotion() {
        ThrownCursingPotion potion = new ThrownCursingPotion(level(), getX(), getY(0.5), getZ());
        potion.setDeltaMovement(0.0, -0.5, 0.0);
        level().addFreshEntity(potion);
        playSound(SoundEvents.SPLASH_POTION_THROW, 1.0F, 0.8F);
    }

    // Natural despawning would otherwise delete a mod the merchant is still holding
    @Override
    public boolean requiresCustomPersistence() {
        return super.requiresCustomPersistence() || isAdmiring();
    }

    private void vanish() {
        if (isAdmiring()) {
            spawnAtLocation(getOffhandItem());
            setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        }
        if (level() instanceof ServerLevel server) {
            // Who was that? Anyone close enough with a clear view sees it go
            for (Player player : server.players()) {
                if (!player.isSpectator() && distanceToSqr(player) <= WITNESS_RANGE * WITNESS_RANGE
                        && player.hasLineOfSight(this)) {
                    ModAdvancements.award(player, ModAdvancements.MERCHANT_VANISHED);
                }
            }
            puff(server, ParticleTypes.LARGE_SMOKE, 30);
            puff(server, ParticleTypes.POOF, 20);
            server.playSound(null, getX(), getY(), getZ(), SoundEvents.FIRE_EXTINGUISH, getSoundSource(), 1.0F, 1.0F);
        }
        discard();
    }

    /**
     * Traps the merchant in the held Transmuter Cage, which becomes a Tainted Transmuter with the same cushion colour
     * and this merchant's skull.
     */
    private void capture(Player player, InteractionHand hand, ItemStack cage) {
        ItemStack transmuter = new ItemStack(ModdedEnchants.TAINTED_TRANSMUTER_ITEM.get());
        CageDye.setColor(transmuter, CageDye.colorOf(cage));
        transmuter.set(ModdedEnchants.WITHER_SKULL.get(), isWitherPart(PART_HEAD));
        // Uses up one cage, putting the transmuter in the hand or, if more cages are left there, the inventory
        player.setItemInHand(hand, ItemUtils.createFilledResult(cage, player, transmuter, false));

        // Anything it was looking over goes back on the ground
        if (isAdmiring()) {
            spawnAtLocation(getOffhandItem());
            setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        }
        if (level() instanceof ServerLevel server) {
            puff(server, ParticleTypes.SOUL, 15);
            puff(server, ParticleTypes.POOF, 20);
            server.playSound(null, getX(), getY(), getZ(), SoundEvents.CHAIN_PLACE, getSoundSource(), 1.0F, 0.8F);
            server.playSound(null, getX(), getY(), getZ(), SoundEvents.SKELETON_HURT, getSoundSource(), 1.0F, 1.0F);
        }
        discard();
    }

    private void puff(ServerLevel server, ParticleOptions particle, int count) {
        server.sendParticles(particle, getX(), getY(0.5), getZ(), count,
                getBbWidth() / 2.0, getBbHeight() / 3.0, getBbWidth() / 2.0, 0.02);
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(getStepSound(), 0.15F, 1.0F);
    }

    @Override
    protected SoundEvent getStepSound() {
        return SoundEvents.SKELETON_STEP;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.SKELETON_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource damageSource) {
        return SoundEvents.SKELETON_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SKELETON_DEATH;
    }

    private final class AdmireGoal extends Goal {
        private AdmireGoal() {
            setFlags(EnumSet.of(Flag.JUMP, Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return isAdmiring();
        }

        @Override
        public void start() {
            getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            Player nearest = level().getNearestPlayer(SkeletonMerchant.this, VANISH_RADIUS);
            if (nearest != null) getLookControl().setLookAt(nearest);
        }
    }

    /** Walks to a tossed mod, as piglins do for gold. Picking it up is handled by Mob.aiStep. */
    private final class FetchModGoal extends Goal {
        private static final double SEARCH_RADIUS = 8.0;

        @Nullable
        private ItemEntity wanted;

        private FetchModGoal() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            wanted = level().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(SEARCH_RADIUS),
                            item -> canAccept(item.getItem())).stream()
                    .findFirst().orElse(null);
            return wanted != null;
        }

        @Override
        public boolean canContinueToUse() {
            return wanted.isAlive() && !isAdmiring() && !getNavigation().isDone();
        }

        @Override
        public void start() {
            getNavigation().moveTo(wanted, 1.0);
        }

        @Override
        public void stop() {
            wanted = null;
            getNavigation().stop();
        }
    }
}
