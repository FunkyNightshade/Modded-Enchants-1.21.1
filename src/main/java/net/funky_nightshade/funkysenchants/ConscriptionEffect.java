package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * Conscription (helmets): right-clicking a zombie, skeleton or piglin (any of their kinds) with a helmet carrying it
 * puts the helmet on the mob and makes it the player's, a sort of golem that acts like a tamed wolf:
 * <ul>
 *     <li>Right-click it to switch between following and staying put; shift + right-click to switch between neutral
 *     (fighting only what its owner fights) and hostile (also attacking hostile mobs on its own).</li>
 *     <li>It goes after whatever its owner hits, whatever hits its owner and whatever hits one of the owner's golems,
 *     and never turns on its owner or the
 *     owner's other golems.</li>
 *     <li>It picks up armor, swords, axes and shields dropped on it (skeletons bows too, piglins crossbows), swapping
 *     out what it had; a helmet only for another with Conscription. Repair materials for its Reconstruction gear go
 *     in its off hand, where Reconstruction uses them as the gear wears down.</li>
 * </ul>
 * The helmet loses 1 durability a second while it's in charge of a mob, and the mob is free (and hostile) again once
 * it breaks. On a player it does nothing.
 */
public final class ConscriptionEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "conscription"));
    private static final ResourceKey<Enchantment> RECONSTRUCTION = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "reconstruction"));

    private static final String OWNER_TAG = FunkysEnchants.MODID + ":conscripted_by";
    private static final String STAYING_TAG = FunkysEnchants.MODID + ":conscripted_staying";
    /** Where a golem told to stay guards, as a packed BlockPos. */
    private static final String GUARD_TAG = FunkysEnchants.MODID + ":conscripted_guard";
    /** How far from its post a staying golem goes after hostile mobs. */
    private static final double GUARD_RADIUS = 16.0;
    private static final String HOSTILE_TAG = FunkysEnchants.MODID + ":conscripted_hostile";
    /** Whoever its owner just hit or was hit by: the one non-hostile it may go after. */
    private static final String ORDERED_TAG = FunkysEnchants.MODID + ":conscripted_target";

    private static final int DRAIN_INTERVAL = 20;
    private static final double COMMAND_RANGE = 32.0;

    ConscriptionEffect() {}

    // ---- who ----

    static boolean canWear(Entity entity) {
        return entity instanceof Zombie || entity instanceof AbstractSkeleton || entity instanceof AbstractPiglin;
    }

    /**
     * Carries Conscription: installed as a mod, or as a plain enchantment (a helmet from /give or the creative menu,
     * which a creative player keeps unconverted).
     */
    static boolean hasMod(ItemStack helmet) {
        if (helmet.isEmpty()) return false;
        if (ModdedGear.modKeys(helmet).contains(KEY)) return true;
        for (var entry : helmet.getEnchantments().entrySet()) {
            if (entry.getKey().is(KEY)) return true;
        }
        return false;
    }

    @Nullable
    static UUID owner(Entity entity) {
        CompoundTag data = entity.getPersistentData();
        return data.hasUUID(OWNER_TAG) ? data.getUUID(OWNER_TAG) : null;
    }

    /** A golem: still wearing its Conscription helmet, with an owner. */
    static boolean conscripted(Entity entity) {
        return entity instanceof Mob mob && owner(mob) != null && hasMod(mob.getItemBySlot(EquipmentSlot.HEAD));
    }

    private static boolean sameOwner(Entity golem, Entity other) {
        UUID owner = owner(golem);
        if (owner == null) return false;
        if (other instanceof Player player) return player.getUUID().equals(owner);
        return conscripted(other) && owner.equals(owner(other));
    }

    @Nullable
    private static Player ownerPlayer(Mob mob) {
        UUID owner = owner(mob);
        return owner == null ? null : mob.level().getPlayerByUUID(owner);
    }

    private static boolean staying(Mob mob) {
        return mob.getPersistentData().getBoolean(STAYING_TAG);
    }

    private static boolean hostile(Mob mob) {
        return mob.getPersistentData().getBoolean(HOSTILE_TAG);
    }

    // ---- conscripting, and giving it orders ----

    // Ahead of the Translation trading screen (also highest), which would otherwise take the right-click on a piglin
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getTarget() instanceof Mob mob) || !canWear(mob)) return;
        ItemStack held = player.getMainHandItem();

        // Putting the helmet on: the mob becomes this player's
        if (held.is(ItemTags.HEAD_ARMOR) && hasMod(held) && !conscripted(mob)) {
            if (!player.level().isClientSide) conscript(mob, player, held);
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        if (!conscripted(mob) || !player.getUUID().equals(owner(mob))) return;
        if (!player.level().isClientSide) {
            CompoundTag data = mob.getPersistentData();
            if (player.isShiftKeyDown()) {
                boolean hostile = !data.getBoolean(HOSTILE_TAG);
                data.putBoolean(HOSTILE_TAG, hostile);
                if (!hostile) clearTarget(mob);
                player.displayClientMessage(Component.translatable(hostile
                        ? "message.funkysenchants.conscription.hostile" : "message.funkysenchants.conscription.neutral",
                        mob.getName()).withStyle(ChatFormatting.GRAY), true);
            } else {
                boolean stay = !data.getBoolean(STAYING_TAG);
                data.putBoolean(STAYING_TAG, stay);
                // Staying means guarding the spot it was told to stay at
                if (stay) data.putLong(GUARD_TAG, mob.blockPosition().asLong()); else data.remove(GUARD_TAG);
                mob.getNavigation().stop();
                player.displayClientMessage(Component.translatable(stay
                        ? "message.funkysenchants.conscription.stay" : "message.funkysenchants.conscription.follow",
                        mob.getName()).withStyle(ChatFormatting.GRAY), true);
            }
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    private static void conscript(Mob mob, Player player, ItemStack held) {
        ItemStack old = mob.getItemBySlot(EquipmentSlot.HEAD);
        if (!old.isEmpty()) mob.spawnAtLocation(old.copy());
        mob.setItemSlot(EquipmentSlot.HEAD, held.copyWithCount(1));
        mob.setDropChance(EquipmentSlot.HEAD, 2.0F);
        if (!player.hasInfiniteMaterials()) held.shrink(1);
        CompoundTag data = mob.getPersistentData();
        data.putUUID(OWNER_TAG, player.getUUID());
        data.putBoolean(STAYING_TAG, false);
        data.putBoolean(HOSTILE_TAG, false);
        data.remove(ORDERED_TAG);
        mob.setPersistenceRequired();
        clearTarget(mob);
        mob.playSound(SoundEvents.ARMOR_EQUIP_IRON.value(), 1.0F, 1.0F);
        if (mob.level() instanceof ServerLevel level) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,
                    mob.getX(), mob.getEyeY(), mob.getZ(), 8, 0.3, 0.3, 0.3, 0.0);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.displayClientMessage(Component.translatable("message.funkysenchants.conscription.conscripted",
                    mob.getName()).withStyle(ChatFormatting.GRAY), true);
        }
    }

    private static void clearTarget(Mob mob) {
        mob.setTarget(null);
        mob.getPersistentData().remove(ORDERED_TAG);
        if (mob instanceof AbstractPiglin piglin) {
            piglin.getBrain().eraseMemory(MemoryModuleType.ANGRY_AT);
            piglin.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
        }
    }

    // ---- who it fights ----

    /** Never its owner or the owner's golems; otherwise only what it's been ordered to, and hostile mobs when hostile. */
    @SubscribeEvent
    public void onChangeTarget(LivingChangeTargetEvent event) {
        if (!conscripted(event.getEntity())) return;
        Mob golem = (Mob) event.getEntity();
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null || allowed(golem, target)) return;
        event.setCanceled(true);
    }

    private static boolean allowed(Mob golem, LivingEntity target) {
        // Golems never fight golems, whoever owns them, and keep clear of creepers rather than set them off
        if (sameOwner(golem, target) || conscripted(target) || target instanceof Creeper) return false;
        // A guard doesn't leave its area, whatever it's after
        if (staying(golem) && !inGuardArea(golem, target)) return false;
        CompoundTag data = golem.getPersistentData();
        if (data.hasUUID(ORDERED_TAG) && data.getUUID(ORDERED_TAG).equals(target.getUUID())) return true;
        // Hostile golems, and guards, go after hostile mobs on their own, but leave neutral ones (endermen,
        // zombified piglins) alone unless their owner is fighting them
        return (hostile(golem) || staying(golem)) && target instanceof Enemy && !(target instanceof Player)
                && !(target instanceof net.minecraft.world.entity.NeutralMob);
    }

    @Nullable
    private static BlockPos guardPost(Mob golem) {
        CompoundTag data = golem.getPersistentData();
        return data.contains(GUARD_TAG) ? BlockPos.of(data.getLong(GUARD_TAG)) : null;
    }

    private static boolean inGuardArea(Mob golem, Entity entity) {
        BlockPos post = guardPost(golem);
        return post == null || entity.distanceToSqr(post.getX() + 0.5, post.getY(), post.getZ() + 0.5)
                <= GUARD_RADIUS * GUARD_RADIUS;
    }

    /** Golems can't hurt golems (a stray arrow or sweep), so they're never set against each other. */
    @SubscribeEvent
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (conscripted(event.getEntity()) && conscripted(event.getSource().getEntity())) event.setCanceled(true);
    }

    /** What its owner hits, and what hits its owner, every one of the owner's golems nearby goes after. */
    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !(event.getSource().getEntity() instanceof LivingEntity attacker)) return;
        if (victim instanceof Player owner && attacker != owner) order(owner, attacker);
        if (attacker instanceof Player owner && victim != owner) order(owner, victim);
        // Whatever attacks a golem (other than its owner and their golems) has its fellow golems after it too
        if (conscripted(victim) && !sameOwner(victim, attacker) && !conscripted(attacker)) order(owner(victim), victim, attacker);
    }

    private static void order(Player owner, LivingEntity target) {
        order(owner.getUUID(), owner, target);
    }

    /** Sends every golem of this owner within range of {@code around} after the target. */
    private static void order(UUID ownerId, Entity around, LivingEntity target) {
        if (!target.isAlive()) return;
        List<Mob> golems = around.level().getEntitiesOfClass(Mob.class, around.getBoundingBox().inflate(COMMAND_RANGE),
                mob -> conscripted(mob) && ownerId.equals(owner(mob)));
        for (Mob golem : golems) {
            if (sameOwner(golem, target)) continue;
            golem.getPersistentData().putUUID(ORDERED_TAG, target.getUUID());
            attack(golem, target);
        }
    }

    private static void attack(Mob golem, LivingEntity target) {
        if (golem instanceof AbstractPiglin piglin) {
            piglin.getBrain().setMemoryWithExpiry(MemoryModuleType.ANGRY_AT, target.getUUID(), 600L);
            piglin.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, target);
        } else {
            golem.setTarget(target);
        }
    }

    // ---- every second: wear on the helmet, gear dropped on it ----

    @SubscribeEvent
    public void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide || owner(mob) == null) return;
        ItemStack helmet = mob.getItemBySlot(EquipmentSlot.HEAD);
        if (!hasMod(helmet)) {
            // The helmet broke or came off: it's free again
            release(mob);
            return;
        }
        if (mob instanceof AbstractPiglin piglin) keepPiglinOnDuty(piglin);
        // Its orders end with the one it was ordered after
        LivingEntity target = mob.getTarget();
        if (target != null && !allowed(mob, target)) clearTarget(mob);
        pickUpGear(mob);
        if (mob.tickCount % DRAIN_INTERVAL == 0) {
            helmet.hurtAndBreak(1, mob, EquipmentSlot.HEAD);
        }
    }

    /**
     * A golem piglin doesn't pick up gold to admire: a piglin admiring gold won't fight, and one that finishes
     * admiring a golden helmet puts it on, knocking off its Conscription helmet. Gold it was already admiring drops
     * (unless it's the repair material its gear needs, which it keeps in hand on purpose).
     */
    private static void keepPiglinOnDuty(AbstractPiglin piglin) {
        piglin.setCanPickUpLoot(false);
        if (!piglin.getBrain().hasMemoryValue(MemoryModuleType.ADMIRING_ITEM)) return;
        piglin.getBrain().eraseMemory(MemoryModuleType.ADMIRING_ITEM);
        ItemStack held = piglin.getOffhandItem();
        if (!held.isEmpty() && !held.is(Items.SHIELD) && !repairsOwnGear(piglin, held)) {
            piglin.spawnAtLocation(held.copy());
            piglin.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        }
    }

    private static boolean repairsOwnGear(Mob mob, ItemStack material) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack gear = mob.getItemBySlot(slot);
            if (gear.isDamageableItem() && ModdedGear.netLevel(gear, RECONSTRUCTION) > 0
                    && gear.getItem().isValidRepairItem(gear, material)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Golems never despawn, not even hostile ones in Peaceful (which persistence alone doesn't stop).
     */
    @SubscribeEvent
    public void onDespawnCheck(net.neoforged.neoforge.event.entity.living.MobDespawnEvent event) {
        if (conscripted(event.getEntity())) {
            event.setResult(net.neoforged.neoforge.event.entity.living.MobDespawnEvent.Result.DENY);
        }
    }

    /**
     * A golem that converts into another mob (a piglin zombifying in the Overworld, a zombie drowning) stays a golem:
     * its helmet comes along with the rest of its gear, and its owner, orders and post are copied over.
     */
    @SubscribeEvent
    public void onConvert(net.neoforged.neoforge.event.entity.living.LivingConversionEvent.Post event) {
        if (!conscripted(event.getEntity()) || !(event.getOutcome() instanceof Mob converted)) return;
        CompoundTag from = event.getEntity().getPersistentData();
        CompoundTag to = converted.getPersistentData();
        for (String key : new String[]{OWNER_TAG, STAYING_TAG, GUARD_TAG, HOSTILE_TAG, ORDERED_TAG}) {
            if (from.contains(key)) to.put(key, from.get(key).copy());
        }
        // In case the conversion left the helmet behind
        if (!hasMod(converted.getItemBySlot(EquipmentSlot.HEAD))) {
            converted.setItemSlot(EquipmentSlot.HEAD, ((Mob) event.getEntity()).getItemBySlot(EquipmentSlot.HEAD).copy());
        }
        converted.setDropChance(EquipmentSlot.HEAD, 2.0F);
        converted.setPersistenceRequired();
    }

    private static void release(Mob mob) {
        CompoundTag data = mob.getPersistentData();
        data.remove(OWNER_TAG);
        data.remove(STAYING_TAG);
        data.remove(GUARD_TAG);
        data.remove(HOSTILE_TAG);
        data.remove(ORDERED_TAG);
    }

    /**
     * Takes gear dropped on it: armor into its slot (a helmet only if it carries Conscription too), a sword or axe in
     * hand, a shield in its off hand, a bow for a skeleton or crossbow for a piglin. What it had drops. Repair
     * materials for its Reconstruction gear go in its off hand (see holdMaterial).
     */
    private static void pickUpGear(Mob mob) {
        for (ItemEntity item : mob.level().getEntitiesOfClass(ItemEntity.class,
                mob.getBoundingBox().inflate(0.5, 0.25, 0.5))) {
            if (item.isRemoved() || item.hasPickUpDelay()) continue;
            ItemStack stack = item.getItem();
            if (holdMaterial(mob, item, stack)) continue;
            EquipmentSlot slot = slotFor(mob, stack);
            if (slot == null) continue;
            ItemStack old = mob.getItemBySlot(slot);
            if (!old.isEmpty()) mob.spawnAtLocation(old.copy());
            mob.setItemSlot(slot, stack.copyWithCount(1));
            mob.setDropChance(slot, 2.0F);
            mob.take(item, 1);
            stack.shrink(1);
            if (stack.isEmpty()) item.discard();
        }
    }

    /**
     * Takes a repair material its Reconstruction gear uses into its off hand (filling the stack it holds there, or an
     * empty hand), where Reconstruction uses it as it does for any mob: one at a time, as the gear wears down.
     * Returns whether this was such a material, taken or not.
     */
    private static boolean holdMaterial(Mob mob, ItemEntity item, ItemStack stack) {
        boolean needed = false;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack gear = mob.getItemBySlot(slot);
            if (gear.isDamageableItem() && ModdedGear.netLevel(gear, RECONSTRUCTION) > 0
                    && gear.getItem().isValidRepairItem(gear, stack)) {
                needed = true;
                break;
            }
        }
        if (!needed) return false;
        ItemStack held = mob.getOffhandItem();
        int room;
        if (held.isEmpty()) room = stack.getMaxStackSize();
        else if (ItemStack.isSameItemSameComponents(held, stack)) room = held.getMaxStackSize() - held.getCount();
        else return true; // its off hand is busy (a shield): leave the material lying
        int taken = Math.min(room, stack.getCount());
        if (taken <= 0) return true;
        if (held.isEmpty()) {
            mob.setItemSlot(EquipmentSlot.OFFHAND, stack.copyWithCount(taken));
            mob.setDropChance(EquipmentSlot.OFFHAND, 2.0F);
        } else {
            held.grow(taken);
        }
        mob.take(item, taken);
        stack.shrink(taken);
        if (stack.isEmpty()) item.discard();
        return true;
    }

    @Nullable
    private static EquipmentSlot slotFor(Mob mob, ItemStack stack) {
        if (stack.getItem() instanceof ArmorItem armor) {
            EquipmentSlot slot = armor.getEquipmentSlot();
            if (slot == EquipmentSlot.HEAD && !hasMod(stack)) return null;
            return slot;
        }
        if (stack.is(Items.SHIELD)) return EquipmentSlot.OFFHAND;
        if (stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES)) return EquipmentSlot.MAINHAND;
        if (stack.is(Items.BOW) && mob instanceof AbstractSkeleton) return EquipmentSlot.MAINHAND;
        if (stack.is(Items.CROSSBOW) && mob instanceof AbstractPiglin) return EquipmentSlot.MAINHAND;
        return null;
    }


    // ---- following and staying ----

    @SubscribeEvent
    public void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof PathfinderMob mob) || !canWear(mob)) return;
        mob.goalSelector.addGoal(1, new AvoidEntityGoal<>(mob, Creeper.class, 6.0F, 1.0, 1.2) {
            @Override
            public boolean canUse() {
                return conscripted(mob) && super.canUse();
            }
        });
        mob.goalSelector.addGoal(2, new StayGoal(mob));
        mob.goalSelector.addGoal(3, new FollowOwnerGoal(mob));
        mob.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(mob, Mob.class, 10, true, false,
                target -> conscripted(mob) && allowed(mob, target)) {
            @Override
            public boolean canUse() {
                return conscripted(mob) && (hostile(mob) || staying(mob)) && super.canUse();
            }
        });
    }

    /**
     * Told to stay: guards its post. With nothing to fight it walks back to the post and holds it; when a hostile mob
     * comes within {@link #GUARD_RADIUS} of the post it's free to go after it (this goal steps aside while it has a
     * target), and comes back once it's dealt with.
     */
    private static final class StayGoal extends Goal {
        private final Mob mob;

        StayGoal(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
        }

        private boolean idle() {
            LivingEntity target = mob.getTarget();
            return target == null || !target.isAlive();
        }

        @Override
        public boolean canUse() {
            return conscripted(mob) && staying(mob) && idle();
        }

        @Override
        public boolean canContinueToUse() {
            return canUse();
        }

        @Override
        public void start() {
            mob.getNavigation().stop();
        }

        @Override
        public void tick() {
            BlockPos post = guardPost(mob);
            if (post != null && mob.distanceToSqr(post.getX() + 0.5, post.getY(), post.getZ() + 0.5) > 2.25) {
                if (mob.getNavigation().isDone()) {
                    mob.getNavigation().moveTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, 1.0);
                }
            } else {
                mob.getNavigation().stop();
            }
        }
    }

    /** Follows its owner as a wolf does, teleporting to them when it falls too far behind. */
    private static final class FollowOwnerGoal extends Goal {
        private static final double START = 10.0, STOP = 2.5, TELEPORT = 12.0;

        private final PathfinderMob mob;
        private Player owner;
        private int recalc;

        FollowOwnerGoal(PathfinderMob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (!conscripted(mob) || staying(mob)) return false;
            owner = ownerPlayer(mob);
            if (owner == null || owner.isSpectator()) return false;
            if (mob.getTarget() != null && mob.getTarget().isAlive()) return false;
            return mob.distanceToSqr(owner) > START * START / 4;
        }

        @Override
        public boolean canContinueToUse() {
            return conscripted(mob) && !staying(mob) && owner != null && owner.isAlive()
                    && (mob.getTarget() == null || !mob.getTarget().isAlive())
                    && mob.distanceToSqr(owner) > STOP * STOP;
        }

        @Override
        public void stop() {
            owner = null;
            mob.getNavigation().stop();
        }

        @Override
        public void tick() {
            mob.getLookControl().setLookAt(owner, 10.0F, mob.getMaxHeadXRot());
            if (--recalc > 0) return;
            recalc = 10;
            if (mob.distanceToSqr(owner) >= TELEPORT * TELEPORT) {
                teleportNear(owner);
            } else {
                mob.getNavigation().moveTo(owner, 1.2);
            }
        }

        private void teleportNear(Player owner) {
            Level level = mob.level();
            BlockPos center = owner.blockPosition();
            for (int i = 0; i < 10; i++) {
                int dx = mob.getRandom().nextInt(7) - 3, dz = mob.getRandom().nextInt(7) - 3;
                if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue;
                BlockPos pos = center.offset(dx, mob.getRandom().nextInt(3) - 1, dz);
                AABB box = mob.getType().getDimensions().makeBoundingBox(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
                if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)
                        || !level.noCollision(mob, box)) continue;
                mob.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, mob.getYRot(), mob.getXRot());
                mob.getNavigation().stop();
                return;
            }
        }
    }
}
