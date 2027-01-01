package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.CageDye;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.item.CursingPotionItem;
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
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * Barters like a piglin: it takes a mod that is handed over or tossed to it, admires it in its
 * offhand, then throws a reward at the nearest player. Extends AbstractSkeleton for the vanilla
 * model and undead traits, but never attacks.
 */
public final class Remnant extends AbstractSkeleton {
    private static final double VANISH_RADIUS = 8.0;
    private static final double REWARD_THROW_RANGE = 16.0;
    /** How close a player has to be, with a clear view, to count as seeing the remnant vanish. */
    private static final double WITNESS_RANGE = 48.0;
    // Vanilla piglins admire gold for the same time
    private static final int ADMIRE_DURATION = 119;

    // Two bits per body part, at bits 2i and 2i+1 for part i: the RemnantSkin it wears; see the PART_* constants
    private static final EntityDataAccessor<Integer> SKIN_PARTS =
            SynchedEntityData.defineId(Remnant.class, EntityDataSerializers.INT);
    private static final String SKIN_PARTS_TAG = "SkinParts";
    // Saved before stray and bogged parts: bit i set means part i is a wither skeleton's, the rest a skeleton's
    private static final String LEGACY_WITHER_PARTS_TAG = "WitherParts";
    public static final int PART_HEAD = 0;
    public static final int PART_BODY = 1;
    public static final int PART_RIGHT_ARM = 2;
    public static final int PART_LEFT_ARM = 3;
    public static final int PART_RIGHT_LEG = 4;
    public static final int PART_LEFT_LEG = 5;
    public static final int PART_COUNT = 6;

    // While being caught in a Transmuter Cage (see RemnantCapture): the captor's entity id times two, plus one if they
    // hold the cage in their off hand; -1 otherwise
    private static final EntityDataAccessor<Integer> CAPTOR =
            SynchedEntityData.defineId(Remnant.class, EntityDataSerializers.INT);
    private static final String CAPTURE_RESULT_TAG = "CaptureTransmuter";
    private static final String CAPTOR_TAG = "Captor";
    // How far from its captor a remnant being caught can be, for telling whether a cage is still held up for it
    private static final double CAPTURE_REACH = 16.0;

    private int admireTicks;
    // Ticks since it was caught, counted on both sides
    private int captureTicks;
    // Server only: the Tainted Transmuter to hand over, and who to and into which hand, once the head is in the cage
    private ItemStack captureResult = ItemStack.EMPTY;
    @Nullable
    private UUID captorUuid;
    private InteractionHand captureHand = InteractionHand.MAIN_HAND;
    // Server only: whether the head is in the cage and the transmuter handed over, with only bones left to vanish
    private boolean headCaught;
    private static final String HEAD_CAUGHT_TAG = "HeadCaught";
    /** How hard the head slamming into the cage knocks the captor back; a sword's knockback is 0.4 a level. */
    private static final float CATCH_KNOCKBACK = 0.35F;

    public Remnant(EntityType<? extends Remnant> type, Level level) {
        super(type, level);
        // A wither remnant until it knows where it spawned (see finalizeSpawn); loading from disk overwrites this with
        // the saved parts
        if (!level.isClientSide) patchTogether(RemnantSkin.WITHER);
    }

    /**
     * Picks this remnant's parts: each a coin flip between the skeleton skin and {@code other}, which depends on where
     * it spawned.
     */
    private void patchTogether(RemnantSkin other) {
        int parts = 0;
        for (int part = 0; part < PART_COUNT; part++) {
            RemnantSkin skin = random.nextBoolean() ? other : RemnantSkin.SKELETON;
            parts |= skin.ordinal() << 2 * part;
        }
        entityData.set(SKIN_PARTS, parts);
    }

    @Override
    @Nullable
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType spawnType,
                                        @Nullable SpawnGroupData spawnGroupData) {
        spawnGroupData = super.finalizeSpawn(level, difficulty, spawnType, spawnGroupData);
        patchTogether(skinFor(level.getBiome(blockPosition())));
        return spawnGroupData;
    }

    /**
     * The skin a remnant spawning in {@code biome} mixes with the skeleton's: a stray's where strays spawn (the cold
     * biomes), a bogged's where bogged spawn (the swamps), and a wither skeleton's everywhere else.
     */
    private static RemnantSkin skinFor(Holder<Biome> biome) {
        List<MobSpawnSettings.SpawnerData> monsters =
                biome.value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap();
        if (monsters.stream().anyMatch(spawn -> spawn.type == EntityType.STRAY)) return RemnantSkin.STRAY;
        if (monsters.stream().anyMatch(spawn -> spawn.type == EntityType.BOGGED)) return RemnantSkin.BOGGED;
        return RemnantSkin.WITHER;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN_PARTS, 0);
        builder.define(CAPTOR, -1);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt(SKIN_PARTS_TAG, entityData.get(SKIN_PARTS));
        if (!captureResult.isEmpty()) {
            tag.put(CAPTURE_RESULT_TAG, captureResult.save(registryAccess()));
            if (captorUuid != null) tag.putUUID(CAPTOR_TAG, captorUuid);
        }
        if (headCaught) tag.putBoolean(HEAD_CAUGHT_TAG, true);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains(CAPTURE_RESULT_TAG)) {
            // Caught as it was saved: skips the rest of the show and hands the transmuter over straight away
            captureResult = ItemStack.parseOptional(registryAccess(), tag.getCompound(CAPTURE_RESULT_TAG));
            captorUuid = tag.hasUUID(CAPTOR_TAG) ? tag.getUUID(CAPTOR_TAG) : null;
            captureTicks = RemnantCapture.HEAD_ARRIVE_TICK - 1;
        }
        if (tag.getBoolean(HEAD_CAUGHT_TAG)) {
            // Already caught, with just its last bones left to vanish: gone straight away
            headCaught = true;
            captureTicks = RemnantCapture.END_TICK - 1;
        }
        if (tag.contains(SKIN_PARTS_TAG)) {
            entityData.set(SKIN_PARTS, tag.getInt(SKIN_PARTS_TAG));
        } else if (tag.contains(LEGACY_WITHER_PARTS_TAG)) {
            byte witherParts = tag.getByte(LEGACY_WITHER_PARTS_TAG);
            int parts = 0;
            for (int part = 0; part < PART_COUNT; part++) {
                RemnantSkin skin = (witherParts & 1 << part) != 0 ? RemnantSkin.WITHER : RemnantSkin.SKELETON;
                parts |= skin.ordinal() << 2 * part;
            }
            entityData.set(SKIN_PARTS, parts);
        }
    }

    /** The skin this body part wears; see the PART_* constants. */
    public RemnantSkin partSkin(int part) {
        return RemnantSkin.byId(entityData.get(SKIN_PARTS) >> 2 * part & 3);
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
        if (isBeingCaptured()) return;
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
        return stack.is(FunkysEnchants.TAINTED_MOD_ITEM.get())
                || stack.is(FunkysEnchants.ENCHANT_MOD_ITEM.get()) && stack.has(FunkysEnchants.ENCHANT_MOD.get())
                || ModBooks.isModBook(stack);
    }

    private boolean isAdmiring() {
        return !getOffhandItem().isEmpty();
    }

    private static boolean isBlank(ItemStack stack) {
        return stack.getItem() instanceof net.funky_nightshade.funkysenchants.item.BlankModItem;
    }

    /** The blank mod it was given, held in its main hand until a mod to copy comes along; empty if none. */
    private ItemStack heldBlank() {
        ItemStack held = getMainHandItem();
        return isBlank(held) ? held : ItemStack.EMPTY;
    }

    private boolean canAccept(ItemStack stack) {
        if (isAdmiring()) return false;
        Player nearest = level().getNearestPlayer(this, VANISH_RADIUS);
        if (nearest == null || !wearsTranslation(nearest)) return false;
        // One blank at a time; holding one, it only takes a mod of the blank's rarity to copy
        if (isBlank(stack)) return FunkysConfig.DUPLICATION_ENABLED.get() && heldBlank().isEmpty();
        if (!isMod(stack)) return false;
        ItemStack blank = heldBlank();
        return blank.isEmpty() || BlankModRecipe.isModOfRarity(stack,
                ((net.funky_nightshade.funkysenchants.item.BlankModItem) blank.getItem()).rarity(), level().registryAccess());
    }

    private void takeBlank(ItemStack blank) {
        setItemSlot(EquipmentSlot.MAINHAND, blank);
        setGuaranteedDrop(EquipmentSlot.MAINHAND);
        playSound(SoundEvents.SKELETON_AMBIENT, 1.0F, 1.2F);
    }

    /** Takes a blank mod to hold, or a mod to look over. */
    private void accept(ItemStack offered) {
        if (isBlank(offered)) takeBlank(offered);
        else startAdmiring(offered);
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
        accept(offered);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (isBeingCaptured()) return InteractionResult.PASS;
        if (held.is(FunkysEnchants.TRANSMUTER_CAGE_ITEM.get()) && FunkysConfig.TRANSMUTER_ENABLED.get()) {
            // Held up like a drawn bow, cushion toward the remnant, while it's pulled in
            player.startUsingItem(hand);
            if (!level().isClientSide) capture(player, hand, held);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (!canAccept(held)) return super.mobInteract(player, hand);
        if (!level().isClientSide) accept(held.consumeAndReturn(1, player));
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    private void startAdmiring(ItemStack offered) {
        // Held as it was given: a book standing for a mod stays a book in its hand
        setItemSlot(EquipmentSlot.OFFHAND, offered);
        setGuaranteedDrop(EquipmentSlot.OFFHAND);
        admireTicks = 0;
        getNavigation().stop();
        playSound(SoundEvents.SKELETON_AMBIENT, 1.0F, 1.0F);
    }

    private void finishBarter() {
        ItemStack offered = getOffhandItem();
        setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        Player nearest = level().getNearestPlayer(this, REWARD_THROW_RANGE);
        Vec3 target = nearest != null ? nearest.position() : position().add(getLookAngle());
        // Given a blank first: the mod comes back as it was given, with a level 1 copy (a book if it came as one)
        if (!heldBlank().isEmpty()) {
            setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            EnchantMod mod = ModBooks.asMod(offered).get(FunkysEnchants.ENCHANT_MOD.get());
            ItemStack copy = ModdedGear.modFor(mod.enchantment(), 1);
            if (ModBooks.isModBook(offered)) copy = ModBooks.asBook(copy, level().registryAccess());
            BehaviorUtils.throwItem(this, offered, target);
            BehaviorUtils.throwItem(this, copy, target);
            vanish();
            return;
        }
        // A book standing for a mod is bartered as that mod
        ItemStack reward = BarterRewards.roll(ModBooks.asMod(offered), level().registryAccess(), random);

        if (nearest != null && BarterRewards.isLegendary(offered) && BarterRewards.isCommon(reward)) {
            ModAdvancements.award(nearest, ModAdvancements.BAD_DEAL);
        }
        BehaviorUtils.throwItem(this, reward, target);
        vanish();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // Already on its way into the cage; only the void can stop that
        if (isBeingCaptured() && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (level().isClientSide || isInvulnerableTo(source) || !(source.getEntity() instanceof Player)) {
            return super.hurt(source, amount);
        }
        if (FunkysConfig.REMNANT_HIT_CURSING_POTION.get() && FunkysConfig.CURSING_ITEMS_ENABLED.get()) throwDownCursingPotion();
        vanish();
        return true;
    }

    private void throwDownCursingPotion() {
        ThrownCursingPotion potion = new ThrownCursingPotion(level(), getX(), getY(0.5), getZ());
        potion.setDeltaMovement(0.0, -0.5, 0.0);
        level().addFreshEntity(potion);
        playSound(SoundEvents.SPLASH_POTION_THROW, 1.0F, 0.8F);
    }

    // Natural despawning would otherwise delete a mod the remnant is still holding
    @Override
    public boolean requiresCustomPersistence() {
        return super.requiresCustomPersistence() || isAdmiring() || !heldBlank().isEmpty() || isBeingCaptured();
    }

    private void vanish() {
        if (isAdmiring()) {
            spawnAtLocation(getOffhandItem());
            setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        }
        // An unused blank goes back on the ground too
        if (!heldBlank().isEmpty()) {
            spawnAtLocation(heldBlank());
            setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
        if (level() instanceof ServerLevel server) {
            // Who was that? Anyone close enough with a clear view sees it go
            for (Player player : server.players()) {
                if (!player.isSpectator() && distanceToSqr(player) <= WITNESS_RANGE * WITNESS_RANGE
                        && player.hasLineOfSight(this)) {
                    ModAdvancements.award(player, ModAdvancements.REMNANT_VANISHED);
                }
            }
            puff(server, ParticleTypes.LARGE_SMOKE, 30);
            puff(server, ParticleTypes.POOF, 20);
            server.playSound(null, getX(), getY(), getZ(), SoundEvents.FIRE_EXTINGUISH, getSoundSource(), 1.0F, 1.0F);
        }
        discard();
    }

    /**
     * Starts trapping the remnant in the held Transmuter Cage, using up one cage: it rises, comes apart and its head
     * is pulled into the cage (see {@link RemnantCapture}), which then becomes a Tainted Transmuter with the same
     * cushion colour and this remnant's skull (see {@link #finishCapture}).
     */
    private void capture(Player player, InteractionHand hand, ItemStack cage) {
        // Its cushion colour is set from whichever cage it ends up in (see finishCapture)
        ItemStack transmuter = new ItemStack(FunkysEnchants.TAINTED_TRANSMUTER_ITEM.get());
        transmuter.set(FunkysEnchants.SKULL_SKIN.get(), partSkin(PART_HEAD));
        captureResult = transmuter;
        captorUuid = player.getUUID();
        captureHand = hand;
        captureTicks = 0;
        entityData.set(CAPTOR, player.getId() * 2 + (hand == InteractionHand.OFF_HAND ? 1 : 0));

        // Anything it was looking over goes back on the ground
        if (isAdmiring()) {
            spawnAtLocation(getOffhandItem());
            setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        }
        if (!heldBlank().isEmpty()) {
            spawnAtLocation(heldBlank());
            setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
        // Held still in the air for the show
        getNavigation().stop();
        setNoAi(true);
        setNoGravity(true);
        setDeltaMovement(Vec3.ZERO);
        playSound(SoundEvents.SKELETON_HURT, 1.0F, 0.8F);
        playSound(SoundEvents.CHAIN_PLACE, 1.0F, 0.8F);
    }

    /** Whether it's being caught in a Transmuter Cage. */
    public boolean isBeingCaptured() {
        return entityData.get(CAPTOR) >= 0 || !captureResult.isEmpty() || headCaught;
    }

    /** How far into being caught it is, in ticks; see {@link RemnantCapture}. */
    public float captureTime(float partialTick) {
        return Math.min(captureTicks + partialTick, RemnantCapture.END_TICK);
    }

    /** Where the cage it's being pulled into is, as an offset from its feet; null if the captor isn't around. */
    @Nullable
    public Vec3 captureHandOffset(float partialTick) {
        int captor = entityData.get(CAPTOR);
        if (captor < 0 || !(level().getEntity(captor >> 1) instanceof Player player)) return null;
        InteractionHand hand = (captor & 1) != 0 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        return RemnantCapture.handPosition(player, hand, partialTick).subtract(getPosition(partialTick));
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key.equals(CAPTOR) && level().isClientSide && entityData.get(CAPTOR) >= 0) captureTicks = 0;
    }

    @Override
    public boolean isPushable() {
        return !isBeingCaptured() && super.isPushable();
    }

    @Override
    public void tick() {
        super.tick();
        if (!isBeingCaptured()) return;
        captureTicks++;
        if (level().isClientSide) {
            if (captureTicks == RemnantCapture.HEAD_ARRIVE_TICK) knockBackCaptor();
            return;
        }
        setDeltaMovement(Vec3.ZERO);
        // Let go of too soon, it breaks free (not after a reload, when there's no one holding a cage up to check)
        if (entityData.get(CAPTOR) >= 0 && !headCaught && captureTicks < RemnantCapture.HEAD_ARRIVE_TICK
                && !isCageHeldUp()) {
            breakFree();
            return;
        }
        // The bones rattle as they shake loose, then fly apart
        if (captureTicks < RemnantCapture.BURST_TICK && captureTicks % 4 == 0) {
            float shaking = (float) captureTicks / RemnantCapture.BURST_TICK;
            playSound(SoundEvents.SKELETON_STEP, 0.6F + shaking * 0.6F, 0.8F + shaking * 0.7F);
        } else if (captureTicks == RemnantCapture.BURST_TICK) {
            playSound(SoundEvents.SKELETON_DEATH, 1.0F, 1.2F);
            playSound(SoundEvents.FIRE_EXTINGUISH, 0.8F, 1.0F);
        }
        if (!headCaught && captureTicks >= RemnantCapture.HEAD_ARRIVE_TICK) catchHead();
        if (captureTicks > RemnantCapture.BURST_TICK && captureTicks <= RemnantCapture.LAST_VANISH_TICK) vanishBones();
        // Gone once the last of its bones has too
        if (captureTicks >= RemnantCapture.END_TICK) discard();
    }

    /**
     * Now the head is in the cage, uses up that cage (the one in the hand that held it up, or failing that any other
     * the captor carries), turning it into the Tainted Transmuter, the head's slamming in knocking the captor back a
     * little. With no cage left to catch it in (or no captor), the head goes up in smoke instead.
     */
    private void catchHead() {
        headCaught = true;
        Player captor = captorUuid != null ? level().getPlayerByUUID(captorUuid) : null;
        ItemStack transmuter = captureResult;
        captureResult = ItemStack.EMPTY;
        if (captor != null && captor.isAlive()) {
            captor.stopUsingItem();
            if (putInCage(captor, transmuter)) {
                // The knockback is given on the captor's own client, in step with the head landing (see knockBackCaptor)
                captureSound(captor);
                return;
            }
        }
        if (level() instanceof ServerLevel server) {
            Vec3 head = position().add(RemnantCapture.headPosition(RemnantCapture.HEAD_ARRIVE_TICK, getId(), yBodyRot,
                    captor != null ? RemnantCapture.handPosition(captor, captureHand, 0.0F).subtract(position()) : null));
            server.sendParticles(ParticleTypes.LARGE_SMOKE, head.x, head.y, head.z, 15, 0.2, 0.2, 0.2, 0.02);
            server.playSound(null, head.x, head.y, head.z, SoundEvents.FIRE_EXTINGUISH, getSoundSource(), 1.0F, 1.0F);
        }
    }

    /** Uses up one of the captor's cages, turning it into the transmuter; false if they have none left. */
    private boolean putInCage(Player captor, ItemStack transmuter) {
        ItemStack held = captor.getItemInHand(captureHand);
        if (held.is(FunkysEnchants.TRANSMUTER_CAGE_ITEM.get())) {
            CageDye.setColor(transmuter, CageDye.colorOf(held));
            // Putting the transmuter in the hand or, if more cages are left there, the inventory
            captor.setItemInHand(captureHand, ItemUtils.createFilledResult(held, captor, transmuter, false));
            return true;
        }
        Inventory inventory = captor.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack cage = inventory.getItem(slot);
            if (!cage.is(FunkysEnchants.TRANSMUTER_CAGE_ITEM.get())) continue;
            CageDye.setColor(transmuter, CageDye.colorOf(cage));
            cage.consume(1, captor);
            if (!inventory.add(transmuter)) captor.drop(transmuter, false);
            return true;
        }
        return false;
    }

    /** Whether the captor is still holding a cage up, in the hand they started with. */
    private boolean isCageHeldUp() {
        Player captor = captorUuid != null ? level().getPlayerByUUID(captorUuid) : null;
        return captor != null && captor.isAlive() && captor.isUsingItem()
                && captor.getUsedItemHand() == captureHand
                && captor.getUseItem().is(FunkysEnchants.TRANSMUTER_CAGE_ITEM.get());
    }

    /**
     * The cage was lowered (or put away) before the head was in it: the remnant curses whoever let it go, as if
     * splashed with a cursing potion, and vanishes. No cage is used up.
     */
    private void breakFree() {
        Player captor = captorUuid != null ? level().getPlayerByUUID(captorUuid) : null;
        if (captor != null && captor.isAlive() && !captor.isSpectator() && captor.isAffectedByPotions()
                && FunkysConfig.REMNANT_FAILED_CAPTURE_CURSES.get()) {
            CursingPotionItem.applyTo(captor);
            level().levelEvent(2002, captor.blockPosition(), FunkysEnchants.CURSING_POTION_COLOR);
        }
        if (level() instanceof ServerLevel server) {
            // Its head may be well away from the rest of it by now
            float time = captureTime(0.0F);
            Vec3 head = position().add(RemnantCapture.headPosition(time, getId(), yBodyRot,
                    captor != null ? RemnantCapture.handPosition(captor, captureHand, 0.0F).subtract(position()) : null));
            server.sendParticles(ParticleTypes.LARGE_SMOKE, head.x, head.y, head.z, 15, 0.2, 0.2, 0.2, 0.02);
        }
        captureResult = ItemStack.EMPTY;
        vanish();
    }

    private void captureSound(Player captor) {
        level().playSound(null, captor.getX(), captor.getY(), captor.getZ(), SoundEvents.CHAIN_PLACE,
                getSoundSource(), 1.0F, 0.8F);
    }

    /** Whether this entity is catching a remnant in a Transmuter Cage, going by the remnants around it. */
    public static boolean isCapturing(net.minecraft.world.entity.LivingEntity entity) {
        return !entity.level().getEntitiesOfClass(Remnant.class, entity.getBoundingBox().inflate(CAPTURE_REACH),
                remnant -> remnant.entityData.get(CAPTOR) >> 1 == entity.getId()
                        && remnant.entityData.get(CAPTOR) >= 0).isEmpty();
    }

    /**
     * A puff of smoke where each of the body, arms and legs is as it vanishes, each on its own tick (see
     * RemnantCapture#vanishTick). Sent from the server, ahead of the remnant being removed: done on the client, which
     * runs a little behind, the last puff would be lost along with the remnant.
     */
    private void vanishBones() {
        if (!(level() instanceof ServerLevel server)) return;
        int seed = getId();
        for (int part = PART_BODY; part < PART_COUNT; part++) {
            int vanish = RemnantCapture.vanishTick(part, seed);
            if (captureTicks != vanish) continue;
            Vec3 at = position().add(RemnantCapture.toWorld(RemnantCapture.partCenter(part, vanish, seed), yBodyRot, vanish));
            server.sendParticles(ParticleTypes.POOF, at.x, at.y, at.z, 8, 0.12, 0.12, 0.12, 0.03);
            server.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 5, 0.12, 0.12, 0.12, 0.02);
            server.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, getSoundSource(), 0.35F,
                    1.3F + random.nextFloat() * 0.3F);
        }
    }

    /**
     * The head slamming into the cage knocks its captor back a little, away from where it came from. Done on the
     * captor's own client, which moves them, on the very tick their head is seen to land; from the server it would
     * arrive a moment late.
     */
    private void knockBackCaptor() {
        int captor = entityData.get(CAPTOR);
        if (captor >= 0 && level().getEntity(captor >> 1) instanceof Player player && player.isLocalPlayer()) {
            player.knockback(CATCH_KNOCKBACK, getX() - player.getX(), getZ() - player.getZ());
        }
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
            Player nearest = level().getNearestPlayer(Remnant.this, VANISH_RADIUS);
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
