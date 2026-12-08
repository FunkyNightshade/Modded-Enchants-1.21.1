package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.funky_nightshade.funkysenchants.mixin.AbstractArrowAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Wolf armor mod. The wolf fetches items lying on the ground near it, one stack at a time, and drops them at its
 * owner's feet.
 * <ul>
 *     <li>Fighting comes first: the goal runs below attacking, stops the moment the wolf has a target, and picks
 *     up again afterwards with whatever the wolf is still carrying.</li>
 *     <li>A sitting wolf doesn't fetch. One told to sit while carrying something holds on to it until it's
 *     told to get up.</li>
 *     <li>Items the owner threw are left alone, except ones knocked out of their hands by Disarming or Curse of
 *     Clumsiness ({@link #markRetrievable}). Items a wolf has already delivered are left alone too, so a full
 *     inventory doesn't start a loop.</li>
 *     <li>Spent arrows that a player could pick up are fetched too, including the owner's own.</li>
 * </ul>
 * The carried stack is kept in the wolf's saved data rather than its hand, so it doesn't change how hard the wolf
 * bites, survives the wolf being unloaded, and drops if the wolf dies. Clients are sent a copy just to draw it in
 * the wolf's mouth ({@link RetrievedItemClient}). Getting hurt makes the wolf let go of it.
 */
public final class LoyalRetrieverEffect {
    private static final ResourceKey<Enchantment> LOYAL_RETRIEVER_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "loyal_retriever")
    );
    private static final String CARRIED_TAG = FunkysEnchants.MODID + ":retrieved_item";
    // Set on an item entity: whether it may be fetched despite being thrown by the owner, or must be left alone
    private static final String RETRIEVABLE_TAG = FunkysEnchants.MODID + ":retrievable";
    private static final String DELIVERED_TAG = FunkysEnchants.MODID + ":delivered";

    // Items this close to the owner are theirs to pick up already
    private static final double NEAR_OWNER = 2.0;
    private static final double PICKUP_DISTANCE = 1.5;
    private static final double ARROW_PICKUP_DISTANCE = 2.0;
    private static final double DELIVER_DISTANCE = 2.0;
    private static final double SPEED = 1.2;
    private static final int SEARCH_INTERVAL = 10;
    private static final int GIVE_UP_TICKS = 200;
    // Items the wolf couldn't reach are skipped for a while
    private static final int UNREACHABLE_COOLDOWN = 200;

    LoyalRetrieverEffect() {}

    /** Lets a wolf fetch an item its owner dropped, which it otherwise ignores. */
    public static void markRetrievable(@Nullable ItemEntity item) {
        if (item != null) item.getPersistentData().putBoolean(RETRIEVABLE_TAG, true);
    }

    @SubscribeEvent
    public void onEntityJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof Wolf wolf) {
            // Same priority as following the owner, below attacking, so a fight always interrupts a fetch
            wolf.goalSelector.addGoal(6, new RetrieveGoal(wolf));
        }
    }

    @SubscribeEvent
    public void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Wolf wolf)) return;
        ItemStack carried = takeCarried(wolf);
        if (!carried.isEmpty()) {
            event.getDrops().add(new ItemEntity(wolf.level(), wolf.getX(), wolf.getY(), wolf.getZ(), carried));
        }
    }

    @SubscribeEvent
    public void onDamaged(LivingDamageEvent.Post event) {
        // A killing blow is left to onDrops
        if (event.getNewDamage() <= 0.0F || !(event.getEntity() instanceof Wolf wolf) || wolf.isDeadOrDying()) return;
        ItemStack carried = takeCarried(wolf);
        if (carried.isEmpty()) return;
        // Left fetchable, so the wolf goes back for it once things calm down
        ItemEntity item = new ItemEntity(wolf.level(), wolf.getX(), wolf.getEyeY() - 0.3, wolf.getZ(), carried);
        item.setDefaultPickUpDelay();
        wolf.level().addFreshEntity(item);
    }

    @SubscribeEvent
    public void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof Wolf wolf && event.getEntity() instanceof ServerPlayer player) {
            ItemStack carried = carried(wolf);
            if (!carried.isEmpty()) PacketDistributor.sendToPlayer(player, new RetrievedItemPayload(wolf.getId(), carried));
        }
    }

    private static boolean hasMod(Wolf wolf) {
        return ModdedGear.modKeys(wolf.getBodyArmorItem()).contains(LOYAL_RETRIEVER_KEY);
    }

    private static ItemStack carried(Wolf wolf) {
        CompoundTag data = wolf.getPersistentData();
        if (!data.contains(CARRIED_TAG)) return ItemStack.EMPTY;
        return ItemStack.parseOptional(wolf.registryAccess(), data.getCompound(CARRIED_TAG));
    }

    private static ItemStack takeCarried(Wolf wolf) {
        ItemStack stack = carried(wolf);
        if (stack.isEmpty()) return stack;
        wolf.getPersistentData().remove(CARRIED_TAG);
        syncCarried(wolf, ItemStack.EMPTY);
        return stack;
    }

    private static void setCarried(Wolf wolf, ItemStack stack) {
        wolf.getPersistentData().put(CARRIED_TAG, stack.save(wolf.registryAccess()));
        syncCarried(wolf, stack);
    }

    private static void syncCarried(Wolf wolf, ItemStack stack) {
        if (!wolf.level().isClientSide) {
            PacketDistributor.sendToPlayersTrackingEntity(wolf, new RetrievedItemPayload(wolf.getId(), stack));
        }
    }

    private static final class RetrieveGoal extends Goal {
        private final Wolf wolf;
        private final Map<UUID, Long> unreachable = new HashMap<>();
        @Nullable private Entity targetItem; // an ItemEntity or an AbstractArrow
        private int ticksRunning;
        private int searchCooldown;
        private boolean failed; // timed out or found no path, as opposed to being interrupted by a fight

        private RetrieveGoal(Wolf wolf) {
            this.wolf = wolf;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Nullable
        private Player owner() {
            return wolf.getOwner() instanceof Player player && player.isAlive() && !player.isSpectator()
                    && player.level() == wolf.level() ? player : null;
        }

        private boolean canAct() {
            return wolf.isTame() && !wolf.isOrderedToSit() && !wolf.isInSittingPose() && !wolf.isPassenger()
                    && !wolf.isLeashed() && wolf.getTarget() == null && owner() != null;
        }

        @Override
        public boolean canUse() {
            // canUse only runs every other tick, on ticks that depend on the entity id, so this counts calls
            // rather than checking tickCount (which could never line up for half of all wolves)
            if (--searchCooldown > 0 || !canAct()) return false;
            searchCooldown = reducedTickDelay(SEARCH_INTERVAL);
            Player owner = owner();
            if (owner == null || wolf.distanceToSqr(owner) > FunkysConfig.TUNING_WOLF_ARMOR_RANGE.get() * FunkysConfig.TUNING_WOLF_ARMOR_RANGE.get()) return false;
            if (!carried(wolf).isEmpty()) return true;
            if (!hasMod(wolf)) return false;
            targetItem = findItem(owner);
            return targetItem != null;
        }

        @Override
        public boolean canContinueToUse() {
            if (!canAct() || failed) return false;
            if (ticksRunning > GIVE_UP_TICKS) {
                failed = true;
                return false;
            }
            return !carried(wolf).isEmpty() || (targetItem != null && targetItem.isAlive());
        }

        @Override
        public void start() {
            ticksRunning = 0;
            failed = false;
        }

        @Override
        public void stop() {
            if (failed && targetItem != null && targetItem.isAlive() && carried(wolf).isEmpty()) {
                unreachable.put(targetItem.getUUID(), wolf.level().getGameTime() + UNREACHABLE_COOLDOWN);
            }
            targetItem = null;
            wolf.getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            ticksRunning++;
            Player owner = owner();
            if (owner == null) return;

            if (!carried(wolf).isEmpty()) {
                wolf.getLookControl().setLookAt(owner, 10.0F, wolf.getMaxHeadXRot());
                if (wolf.distanceToSqr(owner) <= DELIVER_DISTANCE * DELIVER_DISTANCE) {
                    deliver(owner);
                } else if (ticksRunning % 10 == 1) {
                    wolf.getNavigation().moveTo(owner, SPEED);
                }
                return;
            }

            if (targetItem == null || !targetItem.isAlive()) return;
            wolf.getLookControl().setLookAt(targetItem, 10.0F, wolf.getMaxHeadXRot());
            // Arrows sit in walls and ceilings, so they get a little more reach
            double reach = targetItem instanceof AbstractArrow ? ARROW_PICKUP_DISTANCE : PICKUP_DISTANCE;
            if (wolf.distanceToSqr(targetItem) <= reach * reach) {
                pickUp(targetItem);
            } else if (ticksRunning % 10 == 1 && !wolf.getNavigation().moveTo(targetItem, SPEED)) {
                failed = true; // no path; stop() remembers the item
            }
        }

        private void pickUp(Entity target) {
            ItemStack stack = target instanceof AbstractArrow arrow
                    ? arrow.getPickupItemStackOrigin().copy()
                    : ((ItemEntity) target).getItem().copy();
            setCarried(wolf, stack);
            target.discard();
            targetItem = null;
            ticksRunning = 0; // a fresh allowance for the trip back
            wolf.playSound(SoundEvents.ITEM_PICKUP, 0.4F, 1.0F + (wolf.getRandom().nextFloat() - 0.5F) * 0.4F);
        }

        private void deliver(Player owner) {
            ItemStack stack = takeCarried(wolf);
            if (stack.isEmpty()) return;
            ItemEntity item = new ItemEntity(wolf.level(), owner.getX(), owner.getY(), owner.getZ(), stack);
            item.setDeltaMovement(0.0, 0.1, 0.0);
            item.setNoPickUpDelay();
            item.getPersistentData().putBoolean(DELIVERED_TAG, true);
            wolf.level().addFreshEntity(item);
            wolf.getNavigation().stop();
            wolf.playSound(SoundEvents.WOLF_AMBIENT, 1.0F, 1.2F);
        }

        @Nullable
        private Entity findItem(Player owner) {
            long now = wolf.level().getGameTime();
            unreachable.values().removeIf(until -> until <= now);
            return wolf.level().getEntities(wolf, wolf.getBoundingBox().inflate(FunkysConfig.TUNING_LOYAL_RETRIEVER_SEARCH_RANGE.get()),
                            entity -> wolf.distanceToSqr(entity) <= FunkysConfig.TUNING_LOYAL_RETRIEVER_SEARCH_RANGE.get() * FunkysConfig.TUNING_LOYAL_RETRIEVER_SEARCH_RANGE.get()
                                    && !unreachable.containsKey(entity.getUUID())
                                    && entity.distanceToSqr(owner) > NEAR_OWNER * NEAR_OWNER
                                    && (entity instanceof ItemEntity item ? isFetchable(item, owner)
                                        : entity instanceof AbstractArrow arrow && isFetchable(arrow)))
                    .stream()
                    .min(Comparator.comparingDouble(wolf::distanceToSqr))
                    .orElse(null);
        }

        /**
         * Spent arrows a player could pick up: ones shot by a player without Infinity, settled in the ground. Tridents
         * are left alone, since one with Loyalty flies back to its thrower anyway.
         */
        private static boolean isFetchable(AbstractArrow arrow) {
            return arrow.isAlive() && !(arrow instanceof ThrownTrident) && arrow.pickup == AbstractArrow.Pickup.ALLOWED
                    && ((AbstractArrowAccessor) arrow).funkysenchants$isInGround() && arrow.shakeTime <= 0
                    && !arrow.getPickupItemStackOrigin().isEmpty();
        }

        private boolean isFetchable(ItemEntity item, Player owner) {
            if (!item.isAlive() || item.getItem().isEmpty() || item.hasPickUpDelay()) return false;
            var data = item.getPersistentData();
            if (data.getBoolean(DELIVERED_TAG)) return false;
            // Reserved for someone else (vanilla uses this for /give overflow)
            if (item.getTarget() != null && !item.getTarget().equals(owner.getUUID())) return false;
            LivingEntity thrower = item.getOwner() instanceof LivingEntity living ? living : null;
            return thrower != owner || data.getBoolean(RETRIEVABLE_TAG);
        }
    }
}
