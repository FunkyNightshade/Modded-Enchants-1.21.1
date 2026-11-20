package net.funky_nightshade.moddedenchants;

import io.netty.buffer.ByteBuf;
import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Dolphin;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.animal.Panda;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobSplitEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Chestplate mod. Killing a mob stores a copy of it, which charges for a minute. Killing a player stores a
 * {@link PlayerBody}: a generic body with a player's stats wearing a copy of their equipment. The ability key then summons the
 * copy, gear and all, as a companion that acts like a tamed wolf: it follows its summoner and attacks whatever hurts
 * them or whatever they attack, leaving creepers alone. Mobs with no attack of their own just follow.
 * <p>
 * A summon lasts a minute, then vanishes in a puff of smoke like a Curse of Duplication copy, and like those copies it
 * never drops anything. Another mob can only be stored 30 seconds after the summon is gone. Bosses can't be stored.
 * <p>
 * The state lives in the player's persistent data: the stored copy, when it's ready, the active summon and the
 * cooldown. Summons carry their owner's UUID, and vanish if that player no longer claims them.
 */
public final class SummonerEffect {
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(
            Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "summoner"));
    /** Chance per Evoker kill of dropping a Summoner mod. */
    static final float EVOKER_DROP_CHANCE = 0.10F;

    private static final int CHARGE_TICKS = 60 * 20;
    private static final int LIFETIME_TICKS = 60 * 20;
    private static final int COOLDOWN_TICKS = 30 * 20;
    private static final int CHECK_INTERVAL_TICKS = 20;

    // A wolf follows from 10 blocks and stops at 2. A summon stays a little closer, to guard its summoner.
    private static final double START_FOLLOW_DISTANCE = 6.0;
    private static final double STOP_FOLLOW_DISTANCE = 2.5;
    private static final double TELEPORT_DISTANCE = 12.0;
    private static final double FOLLOW_SPEED = 1.2;
    // Gives up on a target this far away
    private static final double MAX_CHASE_DISTANCE = 32.0;

    private static final TagKey<EntityType<?>> BOSSES_TAG = net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES;

    // On the summoned mob: the ticks it has existed, and its summoner
    private static final String AGE_TAG = ModdedEnchants.MODID + ":summon_age";
    private static final String OWNER_TAG = ModdedEnchants.MODID + ":summon_owner";
    // On the player
    private static final String DATA_TAG = ModdedEnchants.MODID + ":summoner";
    private static final String STORED = "Stored";
    private static final String READY_AT = "ReadyAt";
    private static final String NOTIFIED = "Notified";
    private static final String SUMMON = "Summon";
    private static final String COOLDOWN_UNTIL = "CooldownUntil";

    /** The one target each summon is allowed to have, chosen by its guard goal. Anything else it tries is blocked. */
    private static final Map<UUID, UUID> TARGETS = new HashMap<>();

    SummonerEffect() {}

    /** Sent by the client when the ability key is pressed while wearing a Summoner chestplate. */
    public record UsePayload() implements CustomPacketPayload {
        public static final Type<UsePayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "summoner_use"));
        public static final StreamCodec<ByteBuf, UsePayload> STREAM_CODEC = StreamCodec.unit(new UsePayload());

        @Override
        public Type<UsePayload> type() {
            return TYPE;
        }
    }

    /** Works on both sides. */
    public static boolean isWearing(Player player) {
        return ModdedGear.modKeys(player.getItemBySlot(EquipmentSlot.CHEST)).contains(KEY);
    }

    public static boolean isSummon(Entity entity) {
        return entity.getPersistentData().hasUUID(OWNER_TAG);
    }

    // ---------------------------------------------------------------- player state

    private static CompoundTag data(Player player) {
        CompoundTag persistent = player.getPersistentData();
        if (!persistent.contains(DATA_TAG)) persistent.put(DATA_TAG, new CompoundTag());
        return persistent.getCompound(DATA_TAG);
    }

    /** Overworld time, which every dimension shares, so timers keep running across dimension changes. */
    private static long now(ServerPlayer player) {
        return player.server.overworld().getGameTime();
    }

    private static int secondsLeft(long until, long now) {
        return (int) ((until - now + 19) / 20);
    }

    private static Component storedName(CompoundTag data) {
        CompoundTag stored = data.getCompound(STORED);
        if (stored.contains(PlayerBody.NAME_TAG)) return Component.literal(stored.getString(PlayerBody.NAME_TAG));
        return EntityType.by(stored).map(EntityType::getDescription)
                .orElse(Component.translatable("message.moddedenchants.summoner.creature"));
    }

    /** The message key for the stored copy, worded without "the" when it's a player ("Steve is ready"). */
    private static String storedKey(CompoundTag data, String message) {
        boolean player = data.getCompound(STORED).contains(PlayerBody.NAME_TAG);
        return "message.moddedenchants.summoner." + message + (player ? "_player" : "");
    }

    // The player entity is replaced on death and when leaving the End, so the state is carried over
    @SubscribeEvent
    public void onClone(PlayerEvent.Clone event) {
        CompoundTag old = event.getOriginal().getPersistentData();
        if (old.contains(DATA_TAG)) event.getEntity().getPersistentData().put(DATA_TAG, old.getCompound(DATA_TAG).copy());
    }

    // ---------------------------------------------------------------- storing a kill

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDeath(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity().level().isClientSide()
                || !(event.getSource().getEntity() instanceof ServerPlayer player) || !isWearing(player)) return;
        LivingEntity killed = event.getEntity();
        boolean isPlayer = killed instanceof ServerPlayer;
        if (isPlayer ? killed == player || killed.isSpectator() : !(killed instanceof Mob mob) || !canStore(mob)) return;

        CompoundTag data = data(player);
        long now = now(player);
        if (data.contains(STORED) || data.hasUUID(SUMMON) || now < data.getLong(COOLDOWN_UNTIL)) return;

        // A player is stored as a generic body wearing a copy of their gear (taken now, before it drops)
        Mob victim = isPlayer ? PlayerBody.copyOf((ServerPlayer) killed) : (Mob) killed;
        data.put(STORED, snapshot(victim));
        data.putLong(READY_AT, now + CHARGE_TICKS);
        data.remove(NOTIFIED);
        player.displayClientMessage(Component.translatable(
                "message.moddedenchants.summoner.stored" + (isPlayer ? "_player" : ""),
                isPlayer ? killed.getName() : victim.getType().getDescription(), CHARGE_TICKS / 20), true);
    }

    private static boolean canStore(Mob victim) {
        return !CurseOfDuplicationEffect.BOSSES.contains(victim.getType()) && !victim.getType().is(BOSSES_TAG)
                // A copied merchant could finish a barter or drop the mod it's holding
                && !(victim instanceof SkeletonMerchant)
                && !CurseOfDuplicationEffect.isDuplicate(victim) && !isSummon(victim);
    }

    /** The mob as it was when it died, minus what would make the copy act up: its memories, anger, owner and lead. */
    private static CompoundTag snapshot(Mob victim) {
        CompoundTag tag = victim.saveWithoutId(new CompoundTag());
        tag.putString("id", EntityType.getKey(victim.getType()).toString());
        for (String key : new String[]{"UUID", "Brain", "leash", "AngerTime", "AngryAt", "Owner", "Sitting",
                "active_effects", "NeoForgeData", "HurtByTimestamp"}) {
            tag.remove(key);
        }
        // An armadillo about to shed would drop a scute
        tag.putInt("scute_time", Integer.MAX_VALUE / 2);
        return tag;
    }

    // ---------------------------------------------------------------- summoning

    static void handleUse(UsePayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()
                || !isWearing(player)) return;

        CompoundTag data = data(player);
        long now = now(player);
        if (data.hasUUID(SUMMON)) {
            player.displayClientMessage(Component.translatable("message.moddedenchants.summoner.active"), true);
        } else if (!data.contains(STORED)) {
            long cooldownUntil = data.getLong(COOLDOWN_UNTIL);
            player.displayClientMessage(now < cooldownUntil
                    ? Component.translatable("message.moddedenchants.summoner.cooldown", secondsLeft(cooldownUntil, now))
                    : Component.translatable("message.moddedenchants.summoner.empty"), true);
        } else if (now < data.getLong(READY_AT)) {
            player.displayClientMessage(Component.translatable(storedKey(data, "charging"),
                    storedName(data), secondsLeft(data.getLong(READY_AT), now)), true);
        } else {
            summon(player, data);
        }
    }

    private static void summon(ServerPlayer player, CompoundTag data) {
        ServerLevel level = player.serverLevel();
        Optional<Entity> created = EntityType.create(data.getCompound(STORED), level);
        if (created.isEmpty() || !(created.get() instanceof Mob mob)) {
            // The creature no longer exists (a removed mod's mob, say), so the copy is lost
            data.remove(STORED);
            data.remove(READY_AT);
            return;
        }

        mob.setUUID(UUID.randomUUID());
        Vec3 spot = spawnSpot(player, mob);
        mob.moveTo(spot.x, spot.y, spot.z, player.getYRot(), 0.0F);
        mob.setYHeadRot(player.getYRot());
        mob.setDeltaMovement(Vec3.ZERO);
        mob.setHealth(mob.getMaxHealth());
        mob.deathTime = 0;
        mob.hurtTime = 0;
        mob.clearFire();
        mob.resetFallDistance();
        mob.setTarget(null);
        mob.setPersistenceRequired();
        removeItemLeaks(mob);
        mob.getPersistentData().putInt(AGE_TAG, 0);
        mob.getPersistentData().putUUID(OWNER_TAG, player.getUUID());
        if (!level.addFreshEntity(mob)) return;

        data.remove(STORED);
        data.remove(READY_AT);
        data.remove(NOTIFIED);
        data.putUUID(SUMMON, mob.getUUID());

        CurseOfDuplicationEffect.puff(level, mob);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.EVOKER_CAST_SPELL,
                player.getSoundSource(), 1.0F, 1.0F);
    }

    /** Two blocks in front of the player if the mob fits there, otherwise on the player. */
    private static Vec3 spawnSpot(ServerPlayer player, Mob mob) {
        Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
        if (look.lengthSqr() > 1.0E-4) {
            Vec3 front = player.position().add(look.normalize().scale(2.0));
            if (player.level().noCollision(mob, mob.getBoundingBox().move(front.subtract(mob.position())))) {
                return front;
            }
        }
        return player.position();
    }

    /**
     * The Curse of Duplication's leak fixes, plus the ways a passive copy could hand out items: picking up loot,
     * a fox, allay, dolphin or panda dropping what it carries, villagers and allays giving away their inventory.
     */
    private static void removeItemLeaks(Mob mob) {
        CurseOfDuplicationEffect.removeItemLeaks(mob);
        mob.setCanPickUpLoot(false);
        if (mob instanceof Fox || mob instanceof Allay || mob instanceof Dolphin || mob instanceof Panda) {
            mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
        if (mob instanceof InventoryCarrier carrier) carrier.getInventory().clearContent();
    }

    // ---------------------------------------------------------------- the summon's life

    @SubscribeEvent
    public void onSummonJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob mob) || !isSummon(mob)) return;

        boolean fights = canFight(mob);
        // Its own targeting goes: no more hunting players or anything else on its own
        mob.targetSelector.removeAllGoals(goal -> true);
        if (fights) mob.targetSelector.addGoal(1, new GuardGoal(mob));
        mob.goalSelector.addGoal(2, new FollowSummonerGoal(mob));

        // Everything the mob drops through spawnAtLocation (eggs, scutes, a panda's sneeze, mod drops from
        // lightning and so on) lands in this list instead of the world, and is thrown away each tick
        mob.captureDrops(new ArrayList<>());

        Brain<?> brain = mob.getBrain();
        // A sniffer would dig up seeds
        if (brain.checkMemory(MemoryModuleType.SNIFF_COOLDOWN, MemoryStatus.REGISTERED)) {
            brain.setMemoryWithExpiry(MemoryModuleType.SNIFF_COOLDOWN, Unit.INSTANCE, LIFETIME_TICKS * 2L);
        }
        // A goat ramming a log or stone would snap off a horn
        if (brain.checkMemory(MemoryModuleType.RAM_COOLDOWN_TICKS, MemoryStatus.REGISTERED)) {
            brain.setMemory(MemoryModuleType.RAM_COOLDOWN_TICKS, LIFETIME_TICKS * 2);
        }
    }

    /**
     * Items a summon throws by hand rather than dropping: a villager's gifts to a Hero of the Village, a piglin's
     * barter, a fox spitting out food. They all record the summon as the thrower.
     */
    @SubscribeEvent
    public void onItemJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof ItemEntity item)) return;
        Entity thrower = item.getOwner();
        if (thrower != null && isSummon(thrower)) event.setCanceled(true);
    }

    /**
     * Whether the mob has an attack of its own. Hostile and neutral mobs and ranged attackers do; other animals
     * only if they have a melee attack goal (foxes, pandas, dolphins). The rest stay passive and just follow.
     */
    private static boolean canFight(Mob mob) {
        if (mob instanceof Enemy || mob instanceof NeutralMob || mob instanceof RangedAttackMob) return true;
        return mob.goalSelector.getAvailableGoals().stream().anyMatch(goal -> goal.getGoal() instanceof MeleeAttackGoal);
    }

    @SubscribeEvent
    public void onSummonTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)
                || !isSummon(mob) || mob.isRemoved()) return;

        int age = mob.getPersistentData().getInt(AGE_TAG) + 1;
        mob.getPersistentData().putInt(AGE_TAG, age);

        ServerPlayer owner = owner(mob);
        boolean claimed = owner != null && mob.getUUID().equals(summonId(owner));
        if (!claimed) {
            // Its summoner logged off, or this is a leftover from before a crash
            vanish(level, mob);
            return;
        }
        if (mob.isDeadOrDying() || age >= LIFETIME_TICKS || owner.level() != mob.level()) {
            vanish(level, mob);
            endSummon(owner);
            return;
        }

        if (mob instanceof Chicken chicken) chicken.eggTime = Math.max(chicken.eggTime, 100);
        Collection<ItemEntity> captured = mob.captureDrops();
        if (captured == null) {
            mob.captureDrops(new ArrayList<>());
        } else {
            captured.clear();
        }
        dropInvalidTarget(mob, owner);
    }

    @Nullable
    private static ServerPlayer owner(Mob mob) {
        if (mob.getServer() == null) return null;
        return mob.getServer().getPlayerList().getPlayer(mob.getPersistentData().getUUID(OWNER_TAG));
    }

    @Nullable
    private static UUID summonId(Player owner) {
        CompoundTag data = data(owner);
        return data.hasUUID(SUMMON) ? data.getUUID(SUMMON) : null;
    }

    /** The summon is gone: starts the 30 seconds before another mob can be stored. */
    private static void endSummon(ServerPlayer owner) {
        CompoundTag data = data(owner);
        data.remove(SUMMON);
        data.putLong(COOLDOWN_UNTIL, now(owner) + COOLDOWN_TICKS);
        owner.displayClientMessage(Component.translatable("message.moddedenchants.summoner.ended",
                COOLDOWN_TICKS / 20), true);
    }

    private static void vanish(ServerLevel level, Mob mob) {
        TARGETS.remove(mob.getUUID());
        CurseOfDuplicationEffect.puff(level, mob);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE,
                mob.getSoundSource(), 1.0F, 0.6F);
        mob.discard();
    }

    // Lost track of the summon (it was unloaded or despawned without ticking), and tells the player once it's ready
    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % CHECK_INTERVAL_TICKS != 0) return;
        CompoundTag persistent = player.getPersistentData();
        if (!persistent.contains(DATA_TAG)) return;
        CompoundTag data = data(player);

        if (data.hasUUID(SUMMON)) {
            Entity summon = player.serverLevel().getEntity(data.getUUID(SUMMON));
            if (summon == null || summon.isRemoved()) endSummon(player);
        }

        if (data.contains(STORED) && !data.getBoolean(NOTIFIED) && now(player) >= data.getLong(READY_AT)
                && isWearing(player)) {
            data.putBoolean(NOTIFIED, true);
            player.displayClientMessage(Component.translatable(storedKey(data, "ready"),
                    storedName(data)), true);
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        UUID id = summonId(player);
        if (id == null) return;
        if (player.serverLevel().getEntity(id) instanceof Mob summon) vanish(player.serverLevel(), summon);
        CompoundTag data = data(player);
        data.remove(SUMMON);
        data.putLong(COOLDOWN_UNTIL, now(player) + COOLDOWN_TICKS);
    }

    // ---------------------------------------------------------------- no loot, ever

    @SubscribeEvent
    public void onDrops(LivingDropsEvent event) {
        if (!isSummon(event.getEntity())) return;
        event.setCanceled(true);
        // The kill was already counted by now. Taking it back stops summons from farming kill counts, which
        // Experienced Hunter's drops and bonuses are based on.
        if (event.getSource().getEntity() instanceof ServerPlayer killer) {
            uncount(killer, Stats.ENTITY_KILLED.get(event.getEntity().getType()));
            uncount(killer, Stats.CUSTOM.get(Stats.MOB_KILLS));
        }
    }

    private static void uncount(ServerPlayer player, Stat<?> stat) {
        int value = player.getStats().getValue(stat);
        if (value > 0) player.getStats().setValue(player, stat, value - 1);
    }

    @SubscribeEvent
    public void onExperienceDrop(LivingExperienceDropEvent event) {
        if (isSummon(event.getEntity())) event.setCanceled(true);
    }

    // A converted summon would lose its tags and keep the copied gear
    @SubscribeEvent
    public void onConversion(LivingConversionEvent.Pre event) {
        if (isSummon(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onSplit(MobSplitEvent event) {
        if (isSummon(event.getParent())) event.setCanceled(true);
    }

    // No trading, shearing, milking, riding, leashing or feeding: all ways to get items or keep the copy
    @SubscribeEvent
    public void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (isSummon(event.getTarget())) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (isSummon(event.getTarget())) event.setCanceled(true);
    }

    // ---------------------------------------------------------------- loyalty

    /** A summon never hurts its summoner or their other summons: stray arrows, explosions and the like. */
    @SubscribeEvent
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof Mob attacker) || !isSummon(attacker)) return;
        UUID ownerId = attacker.getPersistentData().getUUID(OWNER_TAG);
        LivingEntity victim = event.getEntity();
        if (victim.getUUID().equals(ownerId)
                || (isSummon(victim) && ownerId.equals(victim.getPersistentData().getUUID(OWNER_TAG)))) {
            event.setCanceled(true);
        }
    }

    /** A summon can only target what its guard goal picked. This blocks its own instincts, brain-driven ones too. */
    @SubscribeEvent
    public void onChangeTarget(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide() || !isSummon(mob)) return;
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null) return;
        if (!target.getUUID().equals(TARGETS.get(mob.getUUID()))) event.setCanceled(true);
    }

    /** The same targets a tamed wolf leaves alone, except ghasts, plus its summoner's other summons. */
    private static boolean wantsToAttack(Mob mob, LivingEntity target, Player owner) {
        if (target == mob || target == owner || !target.isAlive() || target.level() != mob.level()) return false;
        if (target instanceof Creeper || target instanceof ArmorStand) return false;
        if (isSummon(target) && owner.getUUID().equals(target.getPersistentData().getUUID(OWNER_TAG))) return false;
        if (target instanceof OwnableEntity pet && owner.getUUID().equals(pet.getOwnerUUID())) return false;
        return !(target instanceof Player player) || owner.canHarmPlayer(player);
    }

    private static void setSummonTarget(Mob mob, @Nullable LivingEntity target) {
        if (target == null) {
            TARGETS.remove(mob.getUUID());
        } else {
            TARGETS.put(mob.getUUID(), target.getUUID());
        }
        mob.setTarget(target);
        // Piglins, hoglins and other brain-driven mobs attack whatever is in this memory
        Brain<?> brain = mob.getBrain();
        if (brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
            if (target == null) {
                brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            } else {
                brain.setMemory(MemoryModuleType.ATTACK_TARGET, target);
            }
        }
        if (brain.checkMemory(MemoryModuleType.ANGRY_AT, MemoryStatus.REGISTERED)) {
            brain.eraseMemory(MemoryModuleType.ANGRY_AT);
        }
    }

    /**
     * Vanilla clears a dead or lost target through the target goals, which summons no longer have. Without this the
     * summon would keep a dead target forever and never follow again.
     */
    private static void dropInvalidTarget(Mob mob, Player owner) {
        LivingEntity target = mob.getTarget();
        if (target == null) return;
        if (!wantsToAttack(mob, target, owner) || target.isRemoved()
                || mob.distanceToSqr(target) > MAX_CHASE_DISTANCE * MAX_CHASE_DISTANCE) {
            setSummonTarget(mob, null);
        }
    }

    /**
     * Like a wolf's two target goals plus its retaliation: targets whatever last hurt its summoner, whatever its
     * summoner last attacked, or whatever hurt the summon itself, whichever happened most recently.
     */
    private static final class GuardGoal extends Goal {
        private final Mob mob;
        private int ownerHurtByTimestamp;
        private int ownerHurtTimestamp;
        private int selfHurtTimestamp;
        @Nullable private LivingEntity picked;

        private GuardGoal(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            ServerPlayer owner = owner(mob);
            if (owner == null) return false;
            picked = null;
            int newest = Integer.MIN_VALUE;

            if (owner.getLastHurtByMobTimestamp() != ownerHurtByTimestamp) {
                ownerHurtByTimestamp = owner.getLastHurtByMobTimestamp();
                newest = consider(owner.getLastHurtByMob(), ownerHurtByTimestamp, newest, owner);
            }
            if (owner.getLastHurtMobTimestamp() != ownerHurtTimestamp) {
                ownerHurtTimestamp = owner.getLastHurtMobTimestamp();
                newest = consider(owner.getLastHurtMob(), ownerHurtTimestamp, newest, owner);
            }
            if (mob.getLastHurtByMobTimestamp() != selfHurtTimestamp) {
                selfHurtTimestamp = mob.getLastHurtByMobTimestamp();
                consider(mob.getLastHurtByMob(), selfHurtTimestamp, newest, owner);
            }
            return picked != null && picked != mob.getTarget();
        }

        private int consider(@Nullable LivingEntity candidate, int timestamp, int newest, Player owner) {
            if (candidate == null || timestamp <= newest || !wantsToAttack(mob, candidate, owner)) return newest;
            picked = candidate;
            return timestamp;
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }

        @Override
        public void start() {
            setSummonTarget(mob, picked);
            picked = null;
        }
    }

    /** Like a wolf's: walks after its summoner when it falls behind, and teleports next to them when far away. */
    private static final class FollowSummonerGoal extends Goal {
        private final Mob mob;
        @Nullable private ServerPlayer owner;
        private int repathDelay;

        private FollowSummonerGoal(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (mob.getTarget() != null || mob.isLeashed() || mob.isPassenger()) return false;
            ServerPlayer found = owner(mob);
            if (found == null || found.isSpectator() || found.level() != mob.level()
                    || mob.distanceToSqr(found) < START_FOLLOW_DISTANCE * START_FOLLOW_DISTANCE) return false;
            owner = found;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return owner != null && owner.isAlive() && owner.level() == mob.level() && mob.getTarget() == null
                    && mob.distanceToSqr(owner) > STOP_FOLLOW_DISTANCE * STOP_FOLLOW_DISTANCE;
        }

        @Override
        public void start() {
            repathDelay = 0;
        }

        @Override
        public void stop() {
            owner = null;
            mob.getNavigation().stop();
            Brain<?> brain = mob.getBrain();
            if (brain.checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) {
                brain.eraseMemory(MemoryModuleType.WALK_TARGET);
            }
        }

        @Override
        public void tick() {
            if (owner == null) return;
            mob.getLookControl().setLookAt(owner, 10.0F, mob.getMaxHeadXRot());
            if (--repathDelay > 0) return;
            repathDelay = adjustedTickDelay(10);
            if (mob.distanceToSqr(owner) >= TELEPORT_DISTANCE * TELEPORT_DISTANCE && canTeleport(mob)) {
                teleportNear(mob, owner);
                return;
            }
            mob.getNavigation().moveTo(owner, FOLLOW_SPEED);
            // Brain-driven mobs walk wherever this memory says, and would override the navigation otherwise
            Brain<?> brain = mob.getBrain();
            if (brain.checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) {
                brain.setMemory(MemoryModuleType.WALK_TARGET,
                        new WalkTarget(owner, (float) FOLLOW_SPEED, (int) STOP_FOLLOW_DISTANCE));
            }
        }
    }

    /** Fish, squid, dolphins and guardians would be stranded on land, so they only swim after their summoner. */
    private static boolean canTeleport(Mob mob) {
        return !(mob instanceof WaterAnimal) && !(mob instanceof Guardian);
    }

    /** Tries spots within a few blocks of the summoner, the way a wolf does, and moves there if one is safe. */
    private static void teleportNear(Mob mob, Player owner) {
        BlockPos center = owner.blockPosition();
        for (int attempt = 0; attempt < 10; attempt++) {
            int dx = mob.getRandom().nextIntBetweenInclusive(-3, 3);
            int dz = mob.getRandom().nextIntBetweenInclusive(-3, 3);
            if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue;
            int dy = mob.getRandom().nextIntBetweenInclusive(-1, 1);
            BlockPos spot = center.offset(dx, dy, dz);
            if (WalkNodeEvaluator.getPathTypeStatic(mob, spot) != PathType.WALKABLE) continue;
            if (!mob.level().noCollision(mob, mob.getBoundingBox().move(spot.getCenter()
                    .subtract(mob.position()).add(0.0, -0.5, 0.0)))) continue;
            mob.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, mob.getYRot(), mob.getXRot());
            mob.getNavigation().stop();
            return;
        }
    }
}
