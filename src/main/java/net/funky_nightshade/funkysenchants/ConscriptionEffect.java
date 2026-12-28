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
 * Conscription (helmets): right-clicking a zombie, skeleton or piglin (any of their kinds) that has Weakness with a helmet carrying it
 * puts the helmet on the mob and makes it the player's, a sort of golem that acts like a tamed wolf:
 * <ul>
 *     <li>Right-click it with an empty hand to cycle between following, staying put and wandering around where it was told to; shift + right-click to cycle between neutral
 *     (fighting only what its owner fights), hostile (also attacking hostile mobs on its own) and passive (fighting
 *     nothing).</li>
 *     <li>It goes after whatever its owner hits, whatever hits its owner and whatever hits one of the owner's golems,
 *     and never turns on its owner or the
 *     owner's other golems.</li>
 *     <li>It takes armor, swords, axes and shields (skeletons bows too, piglins crossbows) handed to it with a
 *     right-click, giving back what it had, or dropped on it, dropping what it had; a helmet only for another with
 *     Conscription. Gear it drops it won't take back until a delay has passed. A repair material for its
 *     Reconstruction gear, handed to it, swaps places with whatever is in its off hand, where Reconstruction uses it
 *     as the gear wears down. Other items (name tags, leads) work on it as on any mob.</li>
 *     <li>It blocks with a shield (see {@link ConscriptShields}).</li>
 * </ul>
 * The helmet wears as armor does (hits, and sunlight on a burning zombie or skeleton), and the mob is free (and hostile) again once
 * it breaks. On a player it does nothing.
 */
public final class ConscriptionEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "conscription"));
    private static final ResourceKey<Enchantment> RECONSTRUCTION = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "reconstruction"));

    private static final String OWNER_TAG = FunkysEnchants.MODID + ":conscripted_by";
    private static final String STAYING_TAG = FunkysEnchants.MODID + ":conscripted_staying";
    /** Roaming on its own around where it was told to wander (kept, like a post, in {@link #GUARD_TAG}). */
    private static final String WANDERING_TAG = FunkysEnchants.MODID + ":conscripted_wandering";
    /** Where a golem told to stay guards, as a packed BlockPos. */
    private static final String GUARD_TAG = FunkysEnchants.MODID + ":conscripted_guard";
    private static final String HOSTILE_TAG = FunkysEnchants.MODID + ":conscripted_hostile";
    private static final String PASSIVE_TAG = FunkysEnchants.MODID + ":conscripted_passive";
    /** Whoever its owner just hit or was hit by: the one non-hostile it may go after. */
    private static final String ORDERED_TAG = FunkysEnchants.MODID + ":conscripted_target";

    private static final int DRAIN_INTERVAL = 20;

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

    /** Whether a mob's saved persistent data (its "NeoForgeData") says it's someone's conscript. */
    static boolean wasConscripted(CompoundTag persistentData) {
        return persistentData.hasUUID(OWNER_TAG);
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

    private static boolean wandering(Mob mob) {
        return mob.getPersistentData().getBoolean(WANDERING_TAG);
    }

    private static boolean hostile(Mob mob) {
        return mob.getPersistentData().getBoolean(HOSTILE_TAG);
    }

    /** A passive golem fights nothing: not what its owner fights, not what attacks it. It still raises its shield. */
    static boolean passive(Mob mob) {
        return mob.getPersistentData().getBoolean(PASSIVE_TAG);
    }

    // ---- conscripting, and giving it orders ----

    // Ahead of the Translation trading screen (also highest), which would otherwise take the right-click on a piglin
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getTarget() instanceof Mob mob) || !canWear(mob)) return;
        ItemStack held = player.getMainHandItem();

        // Putting the helmet on: the mob becomes this player's, once Weakness has worn it down enough to take it (the
        // server decides: a mob's effects aren't reliably known on the client)
        if (held.is(ItemTags.HEAD_ARMOR) && hasMod(held) && !conscripted(mob)) {
            if (!player.level().isClientSide && mob.hasEffect(net.minecraft.world.effect.MobEffects.WEAKNESS)) {
                conscript(mob, player, held);
            }
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        // Only an empty hand gives orders, and only gear or a Reconstruction material is handed over: anything else (a
        // name tag, a lead) does what it always does. The client can't tell who owns it, only that it wears a
        // Conscription helmet, so both sides go by that and the server checks the owner
        if (!hasMod(mob.getItemBySlot(EquipmentSlot.HEAD))) return;
        EquipmentSlot giveTo = held.isEmpty() ? null : slotFor(mob, held);
        boolean material = !held.isEmpty() && giveTo == null && repairsOwnGear(mob, held);
        if (!held.isEmpty() && giveTo == null && !material) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (player.level().isClientSide || !conscripted(mob) || !player.getUUID().equals(owner(mob))) return;
        if (giveTo != null) {
            give(mob, player, held, giveTo, 1);
            return;
        }
        if (material) {
            // A Reconstruction material swaps places with whatever it holds in its off hand, the whole stack
            give(mob, player, held, EquipmentSlot.OFFHAND, held.getCount());
            return;
        }
        {
            CompoundTag data = mob.getPersistentData();
            if (player.isShiftKeyDown()) {
                // neutral -> hostile -> passive -> neutral
                String mode;
                if (data.getBoolean(PASSIVE_TAG)) {
                    data.putBoolean(PASSIVE_TAG, false);
                    data.putBoolean(HOSTILE_TAG, false);
                    mode = "neutral";
                } else if (data.getBoolean(HOSTILE_TAG)) {
                    data.putBoolean(HOSTILE_TAG, false);
                    data.putBoolean(PASSIVE_TAG, true);
                    mode = "passive";
                } else {
                    data.putBoolean(HOSTILE_TAG, true);
                    mode = "hostile";
                }
                if (!mode.equals("hostile")) clearTarget(mob);
                player.displayClientMessage(Component.translatable("message.funkysenchants.conscription." + mode,
                        mob.getName()).withStyle(ChatFormatting.GRAY), true);
            } else {
                // follow -> stay -> wander -> follow
                String mode;
                if (data.getBoolean(STAYING_TAG)) {
                    data.putBoolean(STAYING_TAG, false);
                    data.putBoolean(WANDERING_TAG, true);
                    mode = "wander";
                } else if (data.getBoolean(WANDERING_TAG)) {
                    data.putBoolean(WANDERING_TAG, false);
                    mode = "follow";
                } else {
                    data.putBoolean(STAYING_TAG, true);
                    mode = "stay";
                }
                // Staying guards the spot it was told to stay at; wandering roams around it
                if (!mode.equals("follow")) data.putLong(GUARD_TAG, mob.blockPosition().asLong()); else data.remove(GUARD_TAG);
                mob.getNavigation().stop();
                player.displayClientMessage(Component.translatable("message.funkysenchants.conscription." + mode,
                        mob.getName()).withStyle(ChatFormatting.GRAY), true);
            }
        }
    }

    /**
     * Hands the conscript this many of the held item for the slot: what it had there goes back to the player, into
     * the emptied hand if it can, otherwise the inventory, or dropped at their feet if that's full.
     */
    private static void give(Mob mob, Player player, ItemStack held, EquipmentSlot slot, int count) {
        ItemStack old = mob.getItemBySlot(slot).copy();
        if (slot == EquipmentSlot.OFFHAND && mob.isUsingItem()) mob.stopUsingItem(); // a raised shield
        mob.setItemSlot(slot, held.copyWithCount(count));
        mob.setDropChance(slot, 2.0F);
        if (!player.hasInfiniteMaterials()) held.shrink(count);
        if (!old.isEmpty()) {
            if (player.getMainHandItem().isEmpty()) player.setItemInHand(InteractionHand.MAIN_HAND, old);
            else if (!player.getInventory().add(old)) player.drop(old, false);
        }
        mob.playSound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), 1.0F, 1.0F);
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
        data.putBoolean(WANDERING_TAG, false);
        data.putBoolean(HOSTILE_TAG, false);
        data.putBoolean(PASSIVE_TAG, false);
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
        if (ignoresConscript(event.getEntity(), event.getNewAboutToBeSetTarget())) {
            event.setCanceled(true);
            return;
        }
        if (!conscripted(event.getEntity())) return;
        Mob golem = (Mob) event.getEntity();
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null || allowed(golem, target)) return;
        event.setCanceled(true);
    }

    /**
     * Iron golems, snow golems, wolves and the other creatures that go after monsters on sight leave conscripted ones
     * alone: they're on a player's side. Unless provoked: one the conscript hurt fights back, a pet joins its owner's
     * fight with it, and one that's after the conscript's owner goes after the conscript too.
     */
    private static boolean ignoresConscript(LivingEntity attacker, @Nullable LivingEntity target) {
        if (target == null || attacker instanceof Enemy || conscripted(attacker) || !conscripted(target)) return false;
        if (attacker.getLastHurtByMob() == target) return false;
        // One out to get the conscript's owner (an iron golem they angered, a provoked wolf) turns on it as well
        UUID ownerId = owner((Mob) target);
        Player owner = ownerId == null ? null : target.level().getPlayerByUUID(ownerId);
        if (owner != null && attacker instanceof Mob mob && after(mob, owner)) return false;
        if (attacker instanceof net.minecraft.world.entity.OwnableEntity pet
                && pet.getOwner() instanceof LivingEntity petOwner
                && (petOwner.getLastHurtMob() == target || petOwner.getLastHurtByMob() == target)) return false;
        return true;
    }

    private static boolean allowed(Mob golem, LivingEntity target) {
        if (passive(golem)) return false;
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
                <= FunkysConfig.TUNING_CONSCRIPTION_GUARD_RADIUS.get() * FunkysConfig.TUNING_CONSCRIPTION_GUARD_RADIUS.get();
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
        if (victim.level().isClientSide) return;
        if (conscripted(victim)) wearArmor((Mob) victim, event.getSource(), event.getNewDamage());
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker)) return;
        if (victim instanceof Player owner && attacker != owner) order(owner, attacker);
        if (attacker instanceof Player owner && victim != owner) order(owner, victim);
        // Whatever attacks a golem (other than its owner and their golems) has its fellow golems after it too
        if (conscripted(victim) && !sameOwner(victim, attacker) && !conscripted(attacker)) order(owner(victim), victim, attacker);
        // A golem that attacks a monster turns the monsters around it against it
        if (conscripted(attacker) && victim instanceof Enemy && !conscripted(victim)) rallyAgainst(attacker, victim);
    }

    private static final double RALLY_RADIUS = 16.0;

    /**
     * Every idle monster (one not already after something) within 16 blocks of the one a golem attacked goes after the
     * golem, so a golem fighting on its own draws the monsters around it; the one it hit fights back as vanilla has it. Creepers
     * stay out of it, and so do other golems, neutral mobs (endermen, zombified piglins) and piglins, which only fight
     * back themselves, as vanilla has them.
     */
    private static void rallyAgainst(LivingEntity golem, LivingEntity victim) {
        if (!golem.isAlive()) return;
        List<Mob> monsters = victim.level().getEntitiesOfClass(Mob.class, victim.getBoundingBox().inflate(RALLY_RADIUS),
                mob -> mob instanceof Enemy && !(mob instanceof Creeper)
                        && !(mob instanceof net.minecraft.world.entity.NeutralMob) && !(mob instanceof AbstractPiglin)
                        && !conscripted(mob) && mob.isAlive()
                        && mob.distanceToSqr(victim) <= RALLY_RADIUS * RALLY_RADIUS);
        for (Mob monster : monsters) {
            // Only idle monsters join in: one already after something (its owner, say) keeps at it
            if (hasTarget(monster)) continue;
            monster.setTarget(golem);
            // Mobs run by a brain (hoglins, zoglins) pick their target from memory instead
            if (monster.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET,
                    net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)) {
                monster.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, golem);
            }
        }
    }

    private static void order(Player owner, LivingEntity target) {
        order(owner.getUUID(), owner, target);
    }

    /** Sends every golem of this owner within range of {@code around} after the target. */
    private static void order(UUID ownerId, Entity around, LivingEntity target) {
        if (!target.isAlive()) return;
        List<Mob> golems = around.level().getEntitiesOfClass(Mob.class, around.getBoundingBox().inflate(FunkysConfig.TUNING_CONSCRIPTION_COMMAND_RANGE.get()),
                mob -> conscripted(mob) && ownerId.equals(owner(mob)));
        for (Mob golem : golems) {
            if (sameOwner(golem, target) || passive(golem)) continue;
            golem.getPersistentData().putUUID(ORDERED_TAG, target.getUUID());
            attack(golem, target);
        }
    }

    /** Sends this one golem after the target, as if ordered to (never its owner, their golems, or a golem). */
    static void orderToFight(Mob golem, LivingEntity target) {
        if (!target.isAlive() || passive(golem) || sameOwner(golem, target) || conscripted(target)) return;
        golem.getPersistentData().putUUID(ORDERED_TAG, target.getUUID());
        attack(golem, target);
    }

    /**
     * Vanilla's target goals drop a target they lose sight of for a few seconds, or one they didn't pick themselves,
     * and that would make a golem forget what it was ordered after mid-fight. It keeps after that target until it's
     * dead, gone, out of command range or no longer allowed.
     */
    private static void keepOrderedTarget(Mob golem) {
        CompoundTag data = golem.getPersistentData();
        if (golem.tickCount % 5 != 0 || !data.hasUUID(ORDERED_TAG) || !(golem.level() instanceof ServerLevel level)) return;
        LivingEntity current = currentTarget(golem);
        Entity ordered = level.getEntity(data.getUUID(ORDERED_TAG));
        double range = FunkysConfig.TUNING_CONSCRIPTION_COMMAND_RANGE.get();
        boolean valid = ordered instanceof LivingEntity target && target.isAlive() && !target.isRemoved()
                && golem.distanceToSqr(target) <= range * range
                && !(target instanceof Player player && (player.isCreative() || player.isSpectator()))
                && allowed(golem, target);
        if (!valid) {
            // The order's over: forget it, and stop chasing it if that's what it was doing
            if (current != null && current == ordered) clearTarget(golem);
            else data.remove(ORDERED_TAG);
            return;
        }
        if (current == null || !current.isAlive()) attack(golem, (LivingEntity) ordered);
    }

    @Nullable
    private static LivingEntity currentTarget(Mob golem) {
        if (golem instanceof AbstractPiglin piglin) {
            return piglin.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        }
        return golem.getTarget();
    }

    private static void attack(Mob golem, LivingEntity target) {
        if (golem instanceof AbstractPiglin piglin) {
            piglin.getBrain().setMemoryWithExpiry(MemoryModuleType.ANGRY_AT, target.getUUID(), 600L);
            piglin.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, target);
        } else {
            golem.setTarget(target);
        }
    }

    private static final double OWNERS_ENEMIES_RANGE = 16.0;

    /**
     * Mobs out to get a golem's owner (a zombie chasing them, piglins or zombified piglins angry at them) turn on the
     * golem too, whenever it's nearer to them than the owner is. Not creepers.
     */
    private static void drawOwnersEnemies(Mob golem) {
        UUID ownerId = owner(golem);
        Player owner = ownerId == null ? null : golem.level().getPlayerByUUID(ownerId);
        if (owner == null || !owner.isAlive()) return;
        List<Mob> enemies = golem.level().getEntitiesOfClass(Mob.class, golem.getBoundingBox().inflate(OWNERS_ENEMIES_RANGE),
                mob -> mob != golem && !(mob instanceof Creeper) && !conscripted(mob) && mob.isAlive()
                        && after(mob, owner));
        for (Mob enemy : enemies) {
            if (enemy.distanceToSqr(golem) >= enemy.distanceToSqr(owner)) continue;
            enemy.setTarget(golem);
            if (enemy.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET,
                    net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)) {
                enemy.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, golem);
            }
        }
    }

    /** Whether a mob is already after something alive, by its target or (brain-run mobs) its attack memory. */
    private static boolean hasTarget(Mob mob) {
        if (mob.getTarget() != null && mob.getTarget().isAlive()) return true;
        var brain = mob.getBrain();
        return brain.checkMemory(MemoryModuleType.ATTACK_TARGET, net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)
                && brain.getMemory(MemoryModuleType.ATTACK_TARGET).map(LivingEntity::isAlive).orElse(false);
    }

    /** Whether a mob is after this player: targeting them, or angry at them (neutral mobs, piglins). */
    private static boolean after(Mob mob, Player player) {
        if (mob.getTarget() == player) return true;
        if (mob instanceof net.minecraft.world.entity.NeutralMob neutral
                && player.getUUID().equals(neutral.getPersistentAngerTarget())) return true;
        var brain = mob.getBrain();
        if (brain.checkMemory(MemoryModuleType.ATTACK_TARGET, net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)
                && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == player) return true;
        return brain.checkMemory(MemoryModuleType.ANGRY_AT, net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)
                && brain.getMemory(MemoryModuleType.ANGRY_AT).map(player.getUUID()::equals).orElse(false);
    }

    // ---- every tick: orders, gear dropped on it ----

    @SubscribeEvent
    public void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide || owner(mob) == null) return;
        ItemStack helmet = mob.getItemBySlot(EquipmentSlot.HEAD);
        if (!hasMod(helmet)) {
            // The helmet broke or came off: it's free again
            release(mob);
            return;
        }
        dropHiddenMaterial(mob);
        if (mob instanceof AbstractPiglin piglin) keepPiglinOnDuty(piglin);
        // Its orders end with the one it was ordered after
        LivingEntity target = mob.getTarget();
        if (target != null && !allowed(mob, target)) clearTarget(mob);
        keepOrderedTarget(mob);
        if (mob.tickCount % 20 == 0) drawOwnersEnemies(mob);
        pickUpGear(mob);
        ConscriptShields.tick(mob);
        if (mob.tickCount % DRAIN_INTERVAL == 0) dropForbiddenGear(mob);
    }

    /**
     * A conscript's armor wears as a player's does when hit (vanilla never wears a mob's): each piece loses a quarter
     * of the damage (at least 1), unless the damage goes through armor. Sunlight wears a burning zombie's or
     * skeleton's helmet as in vanilla.
     */
    private static void wearArmor(Mob mob, net.minecraft.world.damagesource.DamageSource source, float amount) {
        if (amount <= 0 || source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_ARMOR)) return;
        int wear = Math.max(1, (int) (amount / 4.0F));
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack piece = mob.getItemBySlot(slot);
            if (piece.getItem() instanceof net.minecraft.world.item.ArmorItem && piece.canBeHurtBy(source)) {
                piece.hurtAndBreak(wear, mob, slot);
            }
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
        // Any shield it carries stays, other mods' included
        if (!held.isEmpty() && !held.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK)
                && !repairsOwnGear(piglin, held)) {
            piglin.spawnAtLocation(held.copy());
            piglin.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        }
    }

    private static boolean repairsOwnGear(Mob mob, ItemStack material) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (repairs(mob.getItemBySlot(slot), material)) return true;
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
        for (String key : new String[]{OWNER_TAG, STAYING_TAG, WANDERING_TAG, GUARD_TAG, HOSTILE_TAG, PASSIVE_TAG, ORDERED_TAG}) {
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
        // Free, it has no use for its shield raised
        dropHiddenMaterial(mob);
        ConscriptShields.lower(mob);
        CompoundTag data = mob.getPersistentData();
        data.remove(OWNER_TAG);
        data.remove(STAYING_TAG);
        data.remove(WANDERING_TAG);
        data.remove(GUARD_TAG);
        data.remove(HOSTILE_TAG);
        data.remove(PASSIVE_TAG);
        data.remove(ORDERED_TAG);
    }

    /**
     * Takes gear dropped on it: armor into its slot (a helmet only if it carries Conscription too), a sword or axe in
     * hand, a shield in its off hand, a bow for a skeleton or crossbow for a piglin. What it had drops. (Repair
     * materials are handed to it with a right-click, into its off hand.)
     */
    private static void pickUpGear(Mob mob) {
        for (ItemEntity item : mob.level().getEntitiesOfClass(ItemEntity.class,
                mob.getBoundingBox().inflate(0.5, 0.25, 0.5))) {
            if (item.isRemoved() || item.hasPickUpDelay() || justShed(mob, item)) continue;
            ItemStack stack = item.getItem();

            EquipmentSlot slot = slotFor(mob, stack);
            if (slot == null) continue;
            ItemStack old = mob.getItemBySlot(slot);
            if (!old.isEmpty()) shed(mob, old.copy());
            mob.setItemSlot(slot, stack.copyWithCount(1));
            mob.setDropChance(slot, 2.0F);
            mob.take(item, 1);
            stack.shrink(1);
            if (stack.isEmpty()) item.discard();
        }
    }

    /** With bows and crossbows, or shields, turned off in the config, a conscript drops any it holds. */
    private static void dropForbiddenGear(Mob mob) {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            ItemStack held = mob.getItemBySlot(slot);
            boolean forbidden = held.getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem
                    ? !FunkysConfig.TUNING_CONSCRIPTION_RANGED_WEAPONS.get()
                    : held.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK)
                    && !FunkysConfig.TUNING_CONSCRIPTION_SHIELDS.get();
            if (!forbidden) continue;
            if (mob.isUsingItem()) mob.stopUsingItem();
            shed(mob, held.copy());
            mob.setItemSlot(slot, ItemStack.EMPTY);
        }
    }

    private static final String SHED_BY = FunkysEnchants.MODID + ":shed_by";
    private static final String SHED_UNTIL = FunkysEnchants.MODID + ":shed_until";

    /** Drops gear it swapped out, marked so it won't take that same item straight back (see justShed). */
    private static void shed(Mob mob, ItemStack gear) {
        ItemEntity dropped = mob.spawnAtLocation(gear);
        if (dropped == null) return;
        dropped.getPersistentData().putUUID(SHED_BY, mob.getUUID());
        dropped.getPersistentData().putLong(SHED_UNTIL,
                mob.level().getGameTime() + FunkysConfig.TUNING_CONSCRIPTION_REEQUIP_DELAY.get());
    }

    /** Whether this is gear this mob swapped out too recently to pick back up. Anyone else can take it. */
    private static boolean justShed(Mob mob, ItemEntity item) {
        var data = item.getPersistentData();
        if (!data.hasUUID(SHED_BY) || !mob.getUUID().equals(data.getUUID(SHED_BY))) return false;
        if (mob.level().getGameTime() < data.getLong(SHED_UNTIL)) return true;
        data.remove(SHED_BY);
        data.remove(SHED_UNTIL);
        return false;
    }

    /** Whatever Reconstruction would repair it with: its own material, or one the config adds (netherite scrap). */
    private static boolean repairs(ItemStack gear, ItemStack material) {
        return ReconstructionEffect.repairs(gear, material);
    }

    /** Conscripts once kept a repair material in a hidden slot; one still holding some from then drops it. */
    private static final String MATERIAL_TAG = FunkysEnchants.MODID + ":material";

    private static void dropHiddenMaterial(Mob mob) {
        CompoundTag data = mob.getPersistentData();
        if (!data.contains(MATERIAL_TAG)) return;
        ItemStack kept = ItemStack.parseOptional(mob.registryAccess(), data.getCompound(MATERIAL_TAG));
        data.remove(MATERIAL_TAG);
        if (!kept.isEmpty()) mob.spawnAtLocation(kept);
    }
    @Nullable
    private static EquipmentSlot slotFor(Mob mob, ItemStack stack) {
        if (stack.getItem() instanceof ArmorItem armor) {
            EquipmentSlot slot = armor.getEquipmentSlot();
            if (slot == EquipmentSlot.HEAD && !hasMod(stack)) return null;
            return slot;
        }
        if (stack.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK)) return FunkysConfig.TUNING_CONSCRIPTION_SHIELDS.get() ? EquipmentSlot.OFFHAND : null;
        if (stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES)) return EquipmentSlot.MAINHAND;
        if (stack.is(Items.BOW) && mob instanceof AbstractSkeleton && FunkysConfig.TUNING_CONSCRIPTION_RANGED_WEAPONS.get()) return EquipmentSlot.MAINHAND;
        if (stack.is(Items.CROSSBOW) && mob instanceof AbstractPiglin && FunkysConfig.TUNING_CONSCRIPTION_RANGED_WEAPONS.get()) return EquipmentSlot.MAINHAND;
        return null;
    }


    // ---- following and staying ----

    @SubscribeEvent
    public void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof PathfinderMob mob) || !canWear(mob)) return;
        mob.goalSelector.addGoal(1, new AvoidEntityGoal<>(mob, Creeper.class, (float) FunkysConfig.TUNING_CONSCRIPTION_CREEPER_DISTANCE.get(), 1.0, 1.2) {
            @Override
            public boolean canUse() {
                return conscripted(mob) && super.canUse();
            }
        });
        mob.goalSelector.addGoal(2, new StayGoal(mob));
        mob.goalSelector.addGoal(3, new WanderGoal(mob));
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

    /**
     * Told to wander: strolls about on its own, never straying further from where it was told to than the guard radius.
     * Out past it, it heads back in; inside, it picks a new spot to amble to every so often. Fights as it would while
     * following (this goal steps aside while it has a target).
     */
    private static final class WanderGoal extends Goal {
        /** On average, one new stroll every this many ticks while it stands about. */
        private static final int STROLL_INTERVAL = 100;
        private static final double SPEED = 0.8;
        private final PathfinderMob mob;

        WanderGoal(PathfinderMob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        private boolean idle() {
            LivingEntity target = mob.getTarget();
            return target == null || !target.isAlive();
        }

        @Override
        public boolean canUse() {
            return conscripted(mob) && wandering(mob) && idle();
        }

        @Override
        public boolean canContinueToUse() {
            return canUse();
        }

        @Override
        public void stop() {
            mob.getNavigation().stop();
        }

        @Override
        public void tick() {
            if (!mob.getNavigation().isDone()) return;
            BlockPos home = guardPost(mob);
            double radius = FunkysConfig.TUNING_CONSCRIPTION_GUARD_RADIUS.get();
            net.minecraft.world.phys.Vec3 homeCenter = home == null ? null : net.minecraft.world.phys.Vec3.atBottomCenterOf(home);
            if (homeCenter != null && mob.position().distanceToSqr(homeCenter) > radius * radius) {
                // Strayed (chasing something, say): back toward where it was told to wander
                net.minecraft.world.phys.Vec3 back = net.minecraft.world.entity.ai.util.LandRandomPos.getPosTowards(
                        mob, 10, 7, homeCenter);
                mob.getNavigation().moveTo(back != null ? back.x : homeCenter.x, back != null ? back.y : homeCenter.y,
                        back != null ? back.z : homeCenter.z, 1.0);
                return;
            }
            if (mob.getRandom().nextInt(STROLL_INTERVAL) != 0) return;
            net.minecraft.world.phys.Vec3 spot = net.minecraft.world.entity.ai.util.LandRandomPos.getPos(mob, 10, 7);
            if (spot != null && (homeCenter == null || spot.distanceToSqr(homeCenter) <= radius * radius)) {
                mob.getNavigation().moveTo(spot.x, spot.y, spot.z, SPEED);
            }
        }
    }

    /**
     * Follows its owner on foot as a wolf does, but never teleports to them: one left far behind stays behind.
     * <p>
     * While following it keeps this goal the whole time, close by or not, so the mob's own idle goals (a zombie's
     * strolls and trips to villages or turtle eggs, a skeleton fleeing the sun) never get a turn to lead it off: it
     * sets off once its owner is further than the follow distance and stops once within the stop distance. A piglin
     * walks by its brain instead, so it's given its owner as its walk target (which also keeps the brain's own
     * wandering from starting). Paths are searched further than the mob's follow range would allow, so it doesn't
     * give up, or head off toward the nearest spot it can reach, in winding caves.
     */
    private static final class FollowOwnerGoal extends Goal {
        /** How many times further than usual a path to its owner is searched. */
        private static final float PATH_SEARCH = 4.0F;
        private static final double SPEED = 1.2;

        private final PathfinderMob mob;
        private Player owner;
        private boolean moving;
        private int recalc;

        FollowOwnerGoal(PathfinderMob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        private boolean following() {
            if (!conscripted(mob) || staying(mob) || wandering(mob)) return false;
            if (mob.getTarget() != null && mob.getTarget().isAlive()) return false;
            Player player = ownerPlayer(mob);
            return player != null && player.isAlive() && !player.isSpectator();
        }

        @Override
        public boolean canUse() {
            if (!following()) return false;
            owner = ownerPlayer(mob);
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return following() && owner == ownerPlayer(mob);
        }

        @Override
        public void start() {
            moving = false;
            recalc = 0;
            mob.getNavigation().setMaxVisitedNodesMultiplier(PATH_SEARCH);
        }

        @Override
        public void stop() {
            owner = null;
            moving = false;
            mob.getNavigation().stop();
            mob.getNavigation().setMaxVisitedNodesMultiplier(1.0F);
            if (mob instanceof AbstractPiglin piglin) piglin.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        }

        @Override
        public void tick() {
            mob.getLookControl().setLookAt(owner, 10.0F, mob.getMaxHeadXRot());
            double distance = mob.distanceToSqr(owner);
            double start = FunkysConfig.TUNING_CONSCRIPTION_FOLLOW_DISTANCE.get();
            double stop = FunkysConfig.TUNING_CONSCRIPTION_STOP_DISTANCE.get();
            if (distance > start * start) moving = true;
            else if (distance <= stop * stop) moving = false;

            if (mob instanceof AbstractPiglin piglin) {
                // Its brain does the walking: a walk target it's already within counts as reached, so it stands by
                piglin.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new net.minecraft.world.entity.ai.memory.WalkTarget(
                        owner, (float) SPEED, moving ? (int) Math.ceil(stop) : (int) Math.ceil(start)));
                return;
            }
            if (!moving) {
                if (!mob.getNavigation().isDone()) mob.getNavigation().stop();
                return;
            }
            if (--recalc > 0) return;
            recalc = 10;
            mob.getNavigation().moveTo(owner, SPEED);
        }
    }
}
