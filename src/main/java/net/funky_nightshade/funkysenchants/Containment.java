package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Comparator;

/**
 * Containment (shulker boxes): a placed box catches a creature. When one that's been weakened (it has Weakness), tamed
 * or conscripted (by whoever placed the box, unless it's weakened) comes within 5 blocks, the box opens, shoots chains out that grab it, reels it in, and shuts with it inside. It holds
 * one at a time, kept through breaking and placing the box (in its {@link FunkysEnchants#CAPTURED_MOB} component).
 * Right-clicking the box frees it in front of the box's mouth, and the box never takes that creature again. Its own
 * inventory is out of reach: it opens for no one, and hoppers can't get at it. Players and bosses are never caught.
 */
public final class Containment {
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(
            Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "containment"));

    /**
     * The box's own event for its chains setting out for a creature (its entity id), or drawn back in (-1), raised on
     * clients by {@link ContainmentChainPayload} (vanilla's lid is 1, Suction's sound 2).
     */
    public static final int CHAIN_EVENT = 3;
    /** Ticks the chains take to reach the creature, then to reel it in. */
    public static final int CHAIN_TICKS = 8;
    private static final int PULL_TICKS = 12;
    /** How often an idle box looks around, and how long it waits at most for its lid. */
    private static final int SCAN_TICKS = 10;
    private static final int OPEN_TICKS = 20;
    /** How long the lid stays up after a catch, or a release. */
    private static final int CLOSE_TICKS = 8;
    /** A wild creature held inside bangs to get out this often, at random in between. */
    private static final int BANG_MIN_TICKS = 40;
    private static final int BANG_MAX_TICKS = 160;
    /** The creature inside is heard this often, at random in between. */
    private static final int VOICE_MIN_TICKS = 100;
    private static final int VOICE_MAX_TICKS = 300;
    /** What a held pet is heard making, for the pets that have their own; any other is heard as usual. */
    private static final java.util.Map<EntityType<?>, java.util.List<net.minecraft.sounds.SoundEvent>> PET_SOUNDS = java.util.Map.of(
            EntityType.WOLF, java.util.List.of(SoundEvents.WOLF_WHINE, SoundEvents.WOLF_AMBIENT, SoundEvents.WOLF_PANT),
            EntityType.CAT, java.util.List.of(SoundEvents.CAT_AMBIENT, SoundEvents.CAT_STRAY_AMBIENT,
                    SoundEvents.CAT_BEG_FOR_FOOD, SoundEvents.CAT_PURR, SoundEvents.CAT_PURREOW),
            EntityType.HORSE, java.util.List.of(SoundEvents.HORSE_AMBIENT, SoundEvents.HORSE_ANGRY, SoundEvents.HORSE_BREATHE),
            EntityType.PARROT, java.util.List.of(SoundEvents.PARROT_AMBIENT));
    /** What a held creature that isn't a pet is heard making, for those with their own; any other makes its idle sound. */
    private static final java.util.Map<EntityType<?>, java.util.List<net.minecraft.sounds.SoundEvent>> CAPTIVE_SOUNDS = java.util.Map.of(
            EntityType.VILLAGER, java.util.List.of(SoundEvents.VILLAGER_AMBIENT, SoundEvents.VILLAGER_NO, SoundEvents.VILLAGER_TRADE));
    /**
     * The angry or frustrated sounds of creatures that have them, heard now and then from a wild one held inside (a pet
     * isn't, and a creature with its own held sounds above keeps to those).
     */
    private static final java.util.Map<EntityType<?>, java.util.List<net.minecraft.sounds.SoundEvent>> ANGRY_SOUNDS = java.util.Map.ofEntries(
            java.util.Map.entry(EntityType.WOLF, java.util.List.of(SoundEvents.WOLF_GROWL)),
            java.util.Map.entry(EntityType.CAT, java.util.List.of(SoundEvents.CAT_HISS)),
            java.util.Map.entry(EntityType.HORSE, java.util.List.of(SoundEvents.HORSE_ANGRY)),
            java.util.Map.entry(EntityType.DONKEY, java.util.List.of(SoundEvents.DONKEY_ANGRY)),
            java.util.Map.entry(EntityType.MULE, java.util.List.of(SoundEvents.MULE_ANGRY)),
            java.util.Map.entry(EntityType.LLAMA, java.util.List.of(SoundEvents.LLAMA_ANGRY)),
            java.util.Map.entry(EntityType.TRADER_LLAMA, java.util.List.of(SoundEvents.LLAMA_ANGRY)),
            java.util.Map.entry(EntityType.POLAR_BEAR, java.util.List.of(SoundEvents.POLAR_BEAR_WARNING)),
            java.util.Map.entry(EntityType.PANDA, java.util.List.of(SoundEvents.PANDA_AGGRESSIVE_AMBIENT, SoundEvents.PANDA_WORRIED_AMBIENT)),
            java.util.Map.entry(EntityType.FOX, java.util.List.of(SoundEvents.FOX_AGGRO, SoundEvents.FOX_SCREECH)),
            java.util.Map.entry(EntityType.GOAT, java.util.List.of(SoundEvents.GOAT_SCREAMING_AMBIENT)),
            java.util.Map.entry(EntityType.ENDERMAN, java.util.List.of(SoundEvents.ENDERMAN_SCREAM, SoundEvents.ENDERMAN_STARE)),
            java.util.Map.entry(EntityType.PIGLIN, java.util.List.of(SoundEvents.PIGLIN_ANGRY)),
            java.util.Map.entry(EntityType.PIGLIN_BRUTE, java.util.List.of(SoundEvents.PIGLIN_BRUTE_ANGRY)),
            java.util.Map.entry(EntityType.ZOMBIFIED_PIGLIN, java.util.List.of(SoundEvents.ZOMBIFIED_PIGLIN_ANGRY)),
            java.util.Map.entry(EntityType.HOGLIN, java.util.List.of(SoundEvents.HOGLIN_ANGRY)),
            java.util.Map.entry(EntityType.ZOGLIN, java.util.List.of(SoundEvents.ZOGLIN_ANGRY)),
            java.util.Map.entry(EntityType.RAVAGER, java.util.List.of(SoundEvents.RAVAGER_ROAR)),
            java.util.Map.entry(EntityType.GHAST, java.util.List.of(SoundEvents.GHAST_WARN)),
            java.util.Map.entry(EntityType.VEX, java.util.List.of(SoundEvents.VEX_CHARGE)),
            java.util.Map.entry(EntityType.WARDEN, java.util.List.of(SoundEvents.WARDEN_ANGRY, SoundEvents.WARDEN_AGITATED)),
            java.util.Map.entry(EntityType.WANDERING_TRADER, java.util.List.of(SoundEvents.WANDERING_TRADER_NO)));
    /** A freed creature lands on a random spot this far from the box at most. */
    private static final int RELEASE_RADIUS = 2;

    /** Whether a saved creature is someone's pet: tamed (with an owner, or a tamed horse), or a conscript. */
    private static boolean isPet(CompoundTag creature) {
        return creature.hasUUID("Owner") || creature.getBoolean("Tame")
                || ConscriptionEffect.wasConscripted(creature.getCompound("NeoForgeData"));
    }

    /** An enderman's teleport: its sound, and a burst of portal particles over where the creature stands. */
    private static void warp(ServerLevel level, Entity creature, Vec3 at) {
        level.playSound(null, at.x, at.y, at.z, SoundEvents.SHULKER_TELEPORT, SoundSource.NEUTRAL, 1.0F, 1.0F);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL, at.x, at.y + creature.getBbHeight() / 2, at.z,
                64, creature.getBbWidth() / 2, creature.getBbHeight() / 2, creature.getBbWidth() / 2, 0.5);
    }

    Containment() {}

    /** Whether a placed box has Containment. */
    public static boolean has(BlockEntity box) {
        if (box.components().isEmpty()) return false;
        ItemStack probe = new ItemStack(Items.SHULKER_BOX);
        probe.applyComponents(box.components());
        return ModdedGear.netLevel(probe, KEY) > 0;
    }

    /** The creature the box holds, saved, or null. */
    public static CompoundTag held(BlockEntity box) {
        CustomData data = box.components().get(FunkysEnchants.CAPTURED_MOB.get());
        return data == null ? null : data.copyTag();
    }

    private static void setHeld(ShulkerBoxBlockEntity box, CompoundTag creature) {
        DataComponentMap.Builder components = DataComponentMap.builder()
                .addAll(box.components().filter(type -> type != FunkysEnchants.CAPTURED_MOB.get()));
        if (creature != null) components.set(FunkysEnchants.CAPTURED_MOB.get(), CustomData.of(creature));
        box.setComponents(components.build());
        box.setChanged();
    }

    /** Whether a box can catch this creature: weakened, tamed or conscripted, alive, not a boss, and not one it freed. */
    private static boolean catchable(Mob mob, ShulkerBoxBehaviour.Lid box) {
        return !box.funkysenchants$freed().contains(mob.getUUID()) && catchable(mob) && mayTake(mob, box);
    }

    /** Someone's conscript goes only into a box its owner placed, unless it's been weakened. */
    private static boolean mayTake(Mob mob, ShulkerBoxBehaviour.Lid box) {
        if (mob.hasEffect(MobEffects.WEAKNESS) || !ConscriptionEffect.conscripted(mob)) return true;
        return java.util.Objects.equals(ConscriptionEffect.owner(mob), box.funkysenchants$placer());
    }

    /** A player placing a shulker box is remembered as the one who placed it (for whose conscripts it may take). */
    @SubscribeEvent
    public void onPlace(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof net.minecraft.world.entity.player.Player player)) return;
        if (event.getLevel().getBlockEntity(event.getPos()) instanceof ShulkerBoxBlockEntity box
                && box instanceof ShulkerBoxBehaviour.Lid lid) {
            lid.funkysenchants$setPlacer(player.getUUID());
            box.setChanged();
        }
    }

    /** Whether a creature can be caught at all: weakened, tamed or conscripted, alive, and not a boss. */
    private static boolean catchable(Mob mob) {
        if (!mob.isAlive() || mob.isRemoved()) return false;
        if (mob.getType().is(Tags.EntityTypes.BOSSES) || mob.getType().is(Tags.EntityTypes.CAPTURING_NOT_SUPPORTED)) return false;
        if (mob.hasEffect(MobEffects.WEAKNESS)) return true;
        // Pets and conscripts come quietly
        if (ConscriptionEffect.conscripted(mob)) return true;
        return mob instanceof TamableAnimal pet && pet.isTame() || mob instanceof AbstractHorse horse && horse.isTamed();
    }

    /**
     * The whole stack a creature is part of (a jockey: the mount at the bottom, everything riding it), if every one of
     * them could be caught on its own (weakened, tamed or conscripted): the mount at its bottom. Otherwise null, and
     * only the one creature is taken (a player riding along is never taken).
     */
    private static Mob wholeJockey(Mob mob) {
        if (!(mob.getRootVehicle() instanceof Mob root) || root.getPassengers().isEmpty() || !catchable(root)) return null;
        for (Entity rider : root.getIndirectPassengers()) {
            if (!(rider instanceof Mob riding) || !catchable(riding)) return null;
        }
        return root;
    }

    /** Where the box's mouth is: half a block out from its middle, the way it faces. */
    private static Vec3 mouth(BlockPos pos, BlockState state) {
        Direction facing = state.getValue(ShulkerBoxBlock.FACING);
        return Vec3.atCenterOf(pos).add(facing.getStepX() * 0.5, facing.getStepY() * 0.5, facing.getStepZ() * 0.5);
    }

    /** One box's catch in progress: its lid opening, chains going out, the creature reeled in, the lid shutting. */
    public static final class Capture {
        private static final int IDLE = 0;
        private static final int OPENING = 1;
        private static final int REACHING = 2;
        private static final int REELING = 3;
        private static final int CLOSING = 4;

        private int stage = IDLE;
        private int timer;
        private Mob target;
        private Vec3 from;
        /**
         * Whether the target floated on its own before the chains took it: while held it floats (synced to clients, so
         * their copy doesn't sag under gravity between position updates), and gets back what it had after.
         */
        private boolean hadNoGravity;

        void tick(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box, ShulkerBoxBehaviour.Lid lid,
                  boolean containment) {
            if (!containment) {
                if (stage != IDLE) letGo(level, pos, state, lid);
                return;
            }
            switch (stage) {
                case IDLE -> {
                    bang(level, pos, box);
                    voice(level, pos, box);
                    look(level, pos, state, box, lid);
                }
                case OPENING, REACHING, REELING -> {
                    if (target == null || !target.isAlive() || target.isRemoved() || target.level() != level) {
                        letGo(level, pos, state, lid);
                        return;
                    }
                    if (stage == REELING) reel(level, pos, state, box, lid);
                    else hold(level, pos, state);
                }
                default -> {
                    if (++timer >= CLOSE_TICKS) {
                        stage = IDLE;
                        lid.funkysenchants$closeLid();
                    }
                }
            }
        }

        /** When the box next checks whether what it holds bangs to get out. */
        private long nextBang;

        /**
         * A wild creature shut in the box bangs on its walls now and then, every 2 to 8 seconds; a pet sits quietly.
         */
        private void bang(ServerLevel level, BlockPos pos, ShulkerBoxBlockEntity box) {
            long now = level.getGameTime();
            if (now < nextBang) return;
            nextBang = now + BANG_MIN_TICKS + level.random.nextInt(BANG_MAX_TICKS - BANG_MIN_TICKS + 1);
            CompoundTag creature = held(box);
            if (creature == null || isPet(creature)) return;
            level.playSound(null, pos, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.BLOCKS,
                    0.4F + level.random.nextFloat() * 0.3F, 0.8F + level.random.nextFloat() * 0.5F);
            // The blow knocks bits off the box, as walking on it does, from a random spot on a random side
            Direction side = Direction.getRandom(level.random);
            Vec3 at = Vec3.atCenterOf(pos).add(
                    side.getStepX() != 0 ? side.getStepX() * 0.52 : level.random.nextDouble() * 0.8 - 0.4,
                    side.getStepY() != 0 ? side.getStepY() * 0.52 : level.random.nextDouble() * 0.8 - 0.4,
                    side.getStepZ() != 0 ? side.getStepZ() * 0.52 : level.random.nextDouble() * 0.8 - 0.4);
            level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(
                            net.minecraft.core.particles.ParticleTypes.BLOCK, box.getBlockState()),
                    at.x, at.y, at.z, 8, 0.08, 0.08, 0.08, 0.15);
        }

        /** When the box next lets what it holds be heard. */
        private long nextVoice;

        /**
         * Now and then (every 5 to 15 seconds) the creature inside is heard: a pet dog, cat, horse or parrot with its
         * own homely sounds, anything else with its usual idle sound (its own, variants and all, as it would make it).
         */
        private void voice(ServerLevel level, BlockPos pos, ShulkerBoxBlockEntity box) {
            long now = level.getGameTime();
            if (now < nextVoice) return;
            nextVoice = now + VOICE_MIN_TICKS + level.random.nextInt(VOICE_MAX_TICKS - VOICE_MIN_TICKS + 1);
            CompoundTag creature = held(box);
            if (creature == null) return;
            EntityType<?> type = EntityType.by(creature).orElse(null);
            if (type == null) return;
            java.util.List<net.minecraft.sounds.SoundEvent> petSounds = isPet(creature) ? PET_SOUNDS.get(type) : CAPTIVE_SOUNDS.get(type);
            if (petSounds != null) {
                level.playSound(null, pos, petSounds.get(level.random.nextInt(petSounds.size())), SoundSource.NEUTRAL,
                        0.8F, 0.9F + level.random.nextFloat() * 0.2F);
                return;
            }
            // A wild creature with an angry or frustrated sound makes it about half the time, fed up at being shut in
            java.util.List<net.minecraft.sounds.SoundEvent> angry = isPet(creature) ? null : ANGRY_SOUNDS.get(type);
            if (angry != null && level.random.nextBoolean()) {
                level.playSound(null, pos, angry.get(level.random.nextInt(angry.size())), SoundSource.HOSTILE,
                        0.8F, 0.9F + level.random.nextFloat() * 0.2F);
                return;
            }
            // Anything else: rebuilt from what was saved, just long enough to make its own idle sound from the box
            if (EntityType.create(creature, level).orElse(null) instanceof Mob mob) {
                mob.setPos(Vec3.atCenterOf(pos));
                mob.playAmbientSound();
            }
        }

        /** An empty box looks for the nearest creature it can catch in range, and opens for it. */
        private void look(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box, ShulkerBoxBehaviour.Lid lid) {
            if ((level.getGameTime() + pos.hashCode()) % SCAN_TICKS != 0 || held(box) != null) return;
            start(level, pos, state, box, lid, nearest(level, pos, mob -> catchable(mob, lid)));
        }

        /**
         * Right-clicking an empty box: it reaches again for the nearest creature it freed before (and so had been
         * leaving be), forgetting it was freed. False if there's none in range.
         */
        boolean recapture(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box, ShulkerBoxBehaviour.Lid lid) {
            if (stage != IDLE || held(box) != null) return false;
            Mob freed = nearest(level, pos, mob -> lid.funkysenchants$freed().contains(mob.getUUID()) && catchable(mob) && mayTake(mob, lid));
            if (freed == null || !ShulkerBoxBehaviour.lidCanOpen(level, pos, state, box)) return false;
            // Forgotten as freed, along with the rest of its jockey (the whole stack is reached for again)
            Entity stack = freed.getRootVehicle();
            lid.funkysenchants$freed().remove(stack.getUUID());
            for (Entity rider : stack.getIndirectPassengers()) lid.funkysenchants$freed().remove(rider.getUUID());
            lid.funkysenchants$freed().remove(freed.getUUID());
            box.setChanged();
            start(level, pos, state, box, lid, freed);
            return true;
        }

        private static Mob nearest(ServerLevel level, BlockPos pos, java.util.function.Predicate<Mob> which) {
            double range = FunkysConfig.TUNING_CONTAINMENT_RANGE.get();
            Vec3 middle = Vec3.atCenterOf(pos);
            return level.getEntitiesOfClass(Mob.class, new AABB(middle, middle).inflate(range),
                            mob -> mob.distanceToSqr(middle) <= range * range && which.test(mob))
                    .stream().min(Comparator.comparingDouble(mob -> mob.distanceToSqr(middle))).orElse(null);
        }

        /** The lid opens for this creature, which is held where it stands for the chains. */
        private void start(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box,
                           ShulkerBoxBehaviour.Lid lid, Mob nearest) {
            if (nearest == null || !ShulkerBoxBehaviour.lidCanOpen(level, pos, state, box)) return;
            // A jockey that can all be caught comes in whole: the chains take its mount, the riders coming along
            Mob whole = wholeJockey(nearest);
            if (whole != null) nearest = whole;
            target = nearest;
            from = nearest.position();
            hadNoGravity = nearest.isNoGravity();
            nearest.getPersistentData().putBoolean(CHAINED_NO_GRAVITY, hadNoGravity);
            nearest.setNoGravity(true);
            stage = OPENING;
            timer = 0;
            lid.funkysenchants$openLid();
        }

        /** The lid opening, then the chains reaching out: the creature is held where it stood. */
        private void hold(ServerLevel level, BlockPos pos, BlockState state) {
            pin(target, from);
            timer++;
            if (stage == OPENING) {
                ShulkerBoxBlockEntity box = (ShulkerBoxBlockEntity) level.getBlockEntity(pos);
                boolean open = box != null && box.getAnimationStatus() == ShulkerBoxBlockEntity.AnimationStatus.OPENED;
                if (!open && timer < OPEN_TICKS) return;
                // The chains shoot out
                stage = REACHING;
                timer = 0;
                ContainmentChainPayload.send(level, pos, target.getId());
                level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
            } else if (timer >= CHAIN_TICKS) {
                // ...and grab it
                stage = REELING;
                timer = 0;
                level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.CHAIN_HIT,
                        SoundSource.BLOCKS, 1.0F, 0.9F);
            }
        }

        /** Reeled in along a straight line to the box's mouth, then taken in. */
        private void reel(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box, ShulkerBoxBehaviour.Lid lid) {
            timer++;
            // Its middle into the box's mouth, but never its feet below the box's own floor
            Vec3 end = mouth(pos, state).subtract(0, target.getBbHeight() / 2, 0);
            if (state.getValue(ShulkerBoxBlock.FACING) != Direction.DOWN) end = new Vec3(end.x, Math.max(end.y, pos.getY()), end.z);
            double t = Math.min(1.0, timer / (double) PULL_TICKS);
            pin(target, from.lerp(end, t * t));
            if (timer < PULL_TICKS) return;
            // Taken in: it's saved into the box, and gone from the world. A jockey that can still all be caught is
            // saved whole, its riders with it; otherwise just this one, off whatever it rode and shrugging off riders
            boolean whole = !target.getPassengers().isEmpty() && wholeJockey(target) == target;
            java.util.List<Entity> riders = new java.util.ArrayList<>();
            if (whole) target.getIndirectPassengers().forEach(riders::add);
            target.stopRiding();
            if (!whole) target.ejectPassengers();
            if (target instanceof Leashable leashed && leashed.isLeashed()) leashed.dropLeash(true, true);
            // Saved as it was, not floating
            unchain(target, hadNoGravity);
            CompoundTag saved = new CompoundTag();
            if (!target.save(saved)) {
                letGo(level, pos, state, lid);
                return;
            }
            setHeld(box, saved);
            warp(level, target, target.position());
            // Vanilla's own teleport: the creature bursts into an enderman's trail of portal particles where it stood
            level.broadcastEntityEvent(target, net.minecraft.world.entity.EntityEvent.TELEPORT);
            // And it's locked away: a heavy core set down in the box
            level.playSound(null, pos, SoundEvents.HEAVY_CORE_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
            // Its riders vanish with it (they're saved on it), so none is left behind as a second copy
            for (Entity rider : riders) {
                warp(level, rider, rider.position());
                level.broadcastEntityEvent(rider, net.minecraft.world.entity.EntityEvent.TELEPORT);
                rider.discard();
            }
            target.discard();
            target = null;
            ContainmentChainPayload.send(level, pos, -1);
            stage = CLOSING;
            timer = 0;
        }

        /** The catch fell through (it died, left, the box changed): the chains draw back and the lid shuts. */
        private void letGo(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBehaviour.Lid lid) {
            if (stage >= REACHING && stage <= REELING) ContainmentChainPayload.send(level, pos, -1);
            // Dropped where it hangs, falling as usual again
            if (target != null && stage >= OPENING && stage <= REELING) unchain(target, hadNoGravity);
            if (stage != IDLE) lid.funkysenchants$closeLid();
            stage = IDLE;
            target = null;
        }

        /** Freed: the lid stays up a moment, then shuts. */
        void released(ShulkerBoxBehaviour.Lid lid) {
            stage = CLOSING;
            timer = 0;
        }

        boolean busy() {
            return stage != IDLE;
        }

        /** How long an empty box stays open when it's right-clicked with nothing to catch. */
        private static final int PEEK_TICKS = 20;

        /** Right-clicked with nothing to catch: the lid lifts a moment, showing the empty box, then shuts. */
        void peek(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box, ShulkerBoxBehaviour.Lid lid) {
            if (stage != IDLE || !ShulkerBoxBehaviour.lidCanOpen(level, pos, state, box)) return;
            lid.funkysenchants$openLid();
            stage = CLOSING;
            timer = CLOSE_TICKS - PEEK_TICKS;
        }
    }

    /**
     * A chained creature's float lasts until this game time, renewed each tick the box holds it, and what it had
     * before (saved on it). Should the box stop holding it without letting go (its chunk unloaded mid-catch), the
     * creature falls as usual again once the time's up (see {@link #onMobTick}).
     */
    private static final String CHAINED_UNTIL = "funkysenchants:chained_until";
    private static final String CHAINED_NO_GRAVITY = "funkysenchants:chained_no_gravity";
    private static final int CHAINED_GRACE_TICKS = 5;

    /** Keeps a creature still at a spot, as the chains hold it. */
    private static void pin(Mob mob, Vec3 at) {
        mob.getPersistentData().putLong(CHAINED_UNTIL, mob.level().getGameTime() + CHAINED_GRACE_TICKS);
        mob.getNavigation().stop();
        mob.setDeltaMovement(Vec3.ZERO);
        mob.setPos(at);
        mob.hurtMarked = true;
    }

    /** Back to how it was before the chains: its own gravity, and no mark of them. */
    private static void unchain(Mob mob, boolean noGravity) {
        mob.setNoGravity(noGravity);
        mob.getPersistentData().remove(CHAINED_UNTIL);
        mob.getPersistentData().remove(CHAINED_NO_GRAVITY);
    }

    /** A creature left chained by a box that's gone (unloaded mid-catch) falls as usual again. */
    @SubscribeEvent
    public void onMobTick(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide) return;
        CompoundTag data = mob.getPersistentData();
        if (!data.contains(CHAINED_UNTIL) || mob.level().getGameTime() <= data.getLong(CHAINED_UNTIL)) return;
        unchain(mob, data.getBoolean(CHAINED_NO_GRAVITY));
    }

    // ---------------------------------------------------------------- right-clicking the box

    /** Right-clicking a Containment box frees what it holds; it never opens onto its inventory. */
    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ShulkerBoxBlock)) return;
        if (!(level.getBlockEntity(pos) instanceof ShulkerBoxBlockEntity box) || !has(box)) return;
        // Sneaking with something in hand uses the item, as for any block
        if (player.isSecondaryUseActive() && !(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty())) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);

        ShulkerBoxBehaviour.Lid lid = (ShulkerBoxBehaviour.Lid) box;
        Containment.Capture capture = lid.funkysenchants$behaviour().capture();
        CompoundTag creature = held(box);
        if (creature == null) {
            // Empty: it goes after a creature it freed before, if one's in range, or else just opens and closes
            if (!capture.recapture(level, pos, state, box, lid)) capture.peek(level, pos, state, box, lid);
            return;
        }
        release(level, pos, state, box, player);
    }

    /** Frees what a placed box holds, with no one to blame for it. */
    static void release(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box) {
        release(level, pos, state, box, null);
    }

    /**
     * Frees what a placed box holds: its lid opens, and the creature warps out to a spot near it. The box then leaves
     * it be. Nothing happens while the box is busy catching, or its lid is blocked.
     */
    static void release(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box,
                        @org.jetbrains.annotations.Nullable ServerPlayer freer) {
        ShulkerBoxBehaviour.Lid lid = (ShulkerBoxBehaviour.Lid) box;
        Containment.Capture capture = lid.funkysenchants$behaviour().capture();
        CompoundTag creature = held(box);
        if (creature == null || capture.busy() || !ShulkerBoxBehaviour.lidCanOpen(level, pos, state, box)) return;
        Entity freed = expel(level, pos, state, box);
        if (freed == null) return;
        resent(freed, creature, freer);
        lid.funkysenchants$freed().add(freed.getUUID());
        // A jockey let out whole: its riders were freed too, so the box leaves them be as well
        for (Entity rider : freed.getIndirectPassengers()) lid.funkysenchants$freed().add(rider.getUUID());
        lid.funkysenchants$openLid();
        capture.released(lid);
    }

    /**
     * Puts the creature a placed box holds back in the world, warping to a spot near the box, and empties the box.
     * The creature, or null if it couldn't be (nothing held, or it can't be added yet). Leaves the lid to the caller.
     */
    static Entity expel(ServerLevel level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity box) {
        CompoundTag creature = held(box);
        if (creature == null) return null;
        Out out = bringOut(level, creature, pos, freed -> outsideMouth(pos, state, freed));
        if (out.emptied()) setHeld(box, null);
        return out.creature();
    }

    /**
     * A creature that's normally neutral (a wolf, an enderman, a bee, an iron golem...) comes out of the box angry at
     * whoever let it out, as if they'd struck it. A pet doesn't hold it against them.
     */
    private static void resent(Entity freed, CompoundTag saved, @org.jetbrains.annotations.Nullable ServerPlayer freer) {
        if (freer == null || isPet(saved) || freer.isCreative() || freer.isSpectator()) return;
        if (!(freed instanceof Mob mob) || !(freed instanceof net.minecraft.world.entity.NeutralMob neutral)) return;
        neutral.setPersistentAngerTarget(freer.getUUID());
        neutral.startPersistentAngerTimer();
        mob.setTarget(freer);
        mob.setLastHurtByPlayer(freer);
    }

    /** How far a creature Curse of Eviction throws out looks for someone to blame. */
    private static final double BLAME_RANGE = 16.0;

    /** The nearest player in survival or adventure within {@link #BLAME_RANGE}, or null. */
    @org.jetbrains.annotations.Nullable
    static ServerPlayer nearestPlayer(ServerLevel level, Vec3 at) {
        return level.getNearestPlayer(at.x, at.y, at.z, BLAME_RANGE,
                net.minecraft.world.entity.EntitySelector.NO_CREATIVE_OR_SPECTATOR) instanceof ServerPlayer player ? player : null;
    }

    /** What came of letting a saved creature out: it (if it's now in the world), and whether its box is now empty. */
    private record Out(Entity creature, boolean emptied) {}

    /**
     * Lets a saved creature out near here, warping in (an enderman's way) to a free spot, or the fallback. Never makes a
     * second of a creature: if it's already in the world (it was let out of a copy of the box), that one warps here
     * instead. A creature whose kind no longer exists (its mod removed) is let go of, as nothing. Not emptied, and
     * null, if it can't come out just now.
     */
    private static Out bringOut(ServerLevel level, CompoundTag creature, BlockPos near,
                                java.util.function.Function<Entity, Vec3> fallback) {
        Entity existing = creature.hasUUID("UUID") ? level.getEntity(creature.getUUID("UUID")) : null;
        if (existing != null && existing.isAlive()) {
            Vec3 at = spotNear(level, near, existing, () -> fallback.apply(existing));
            existing.stopRiding();
            existing.teleportTo(at.x, at.y, at.z);
            existing.setDeltaMovement(Vec3.ZERO);
            warp(level, existing, at);
            unlocked(level, near);
            return new Out(existing, true);
        }
        Entity freed = EntityType.loadEntityRecursive(creature, level, entity -> entity);
        if (freed == null) return new Out(null, true);
        Vec3 at = spotNear(level, near, freed, () -> fallback.apply(freed));
        freed.moveTo(at.x, at.y, at.z, freed.getYRot(), freed.getXRot());
        freed.setDeltaMovement(Vec3.ZERO);
        if (!level.tryAddFreshEntityWithPassengers(freed)) return new Out(null, false);
        warp(level, freed, at);
        unlocked(level, near);
        return new Out(freed, true);
    }

    /** A creature let out: its box's heavy core taken up again. */
    private static void unlocked(ServerLevel level, BlockPos box) {
        level.playSound(null, box, SoundEvents.HEAVY_CORE_BREAK, SoundSource.BLOCKS, 1.0F, 1.0F);
    }

    // ---------------------------------------------------------------- Curse of Eviction on a Containment box

    /** A carried box with Curse of Eviction lets its creature out about once every 10 seconds, at random. */
    private static final int CARRIED_EVICTION_ODDS = 10;

    /**
     * Curse of Eviction on a Containment box has no inventory to throw from, so it throws out the creature instead:
     * even from a box carried in a player's inventory, where it warps out beside them and the box is left empty.
     * (A placed one frees it on the curse's usual timer: see {@link ShulkerBoxBehaviour}.) A carried box that had
     * Containment taken off lets its creature out straight away, the same way.
     */
    @SubscribeEvent
    public void onPlayerTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level)) return;
        if (player.tickCount % 20 != 0 || player.isSpectator()) return;
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.has(FunkysEnchants.CAPTURED_MOB.get()) || !ModdedGear.isShulkerBox(stack)) continue;
            // A box that lost Containment (at the bench, or a grindstone) can't hold its creature: out it comes at once
            boolean lostContainment = ModdedGear.netLevel(stack, KEY) <= 0;
            if (!lostContainment) {
                if (ModdedGear.netLevel(stack, ShulkerBoxBehaviour.EVICTION) <= 0) continue;
                if (level.random.nextInt(CARRIED_EVICTION_ODDS) != 0) continue;
            }
            CompoundTag creature = stack.get(FunkysEnchants.CAPTURED_MOB.get()).copyTag();
            Out out = bringOut(level, creature, player.blockPosition(), freed -> player.position());
            if (!out.emptied()) continue;
            stack.remove(FunkysEnchants.CAPTURED_MOB.get());
            if (out.creature() != null) {
                // Taken off at the bench: the carrier let it out. Cursed out: it blames whoever's nearest
                resent(out.creature(), creature, lostContainment ? player : nearestPlayer(level, out.creature().position()));
                level.playSound(null, player.blockPosition(), SoundEvents.SHULKER_BOX_OPEN, SoundSource.PLAYERS, 0.5F, 1.0F);
            }
        }
    }

    /**
     * Where a freed creature warps to: a random spot within {@link #RELEASE_RADIUS} blocks of this one with room for it
     * and ground under it (or any room, for one that flies). If none turns up, the fallback.
     */
    private static Vec3 spotNear(ServerLevel level, BlockPos pos, Entity creature, java.util.function.Supplier<Vec3> fallback) {
        boolean flies = creature instanceof Mob mob && mob.isNoGravity()
                || creature instanceof net.minecraft.world.entity.animal.FlyingAnimal;
        for (int attempt = 0; attempt < 32; attempt++) {
            BlockPos spot = pos.offset(level.random.nextInt(RELEASE_RADIUS * 2 + 1) - RELEASE_RADIUS,
                    level.random.nextInt(3) - 1,
                    level.random.nextInt(RELEASE_RADIUS * 2 + 1) - RELEASE_RADIUS);
            if (spot.equals(pos)) continue;
            Vec3 at = Vec3.atBottomCenterOf(spot);
            if (!level.noCollision(creature, creature.getDimensions(creature.getPose()).makeBoundingBox(at))) continue;
            if (!flies && !level.getBlockState(spot.below()).isFaceSturdy(level, spot.below(), Direction.UP)) continue;
            return at;
        }
        return fallback.get();
    }

    /** Just outside a box's mouth, for a creature with nowhere better to land. */
    private static Vec3 outsideMouth(BlockPos pos, BlockState state, Entity creature) {
        Direction facing = state.getValue(ShulkerBoxBlock.FACING);
        Vec3 mouth = mouth(pos, state);
        double out = facing.getAxis().isHorizontal() ? creature.getBbWidth() / 2 + 0.05 : 0.05;
        double y = switch (facing) {
            case UP -> pos.getY() + 1.0;
            case DOWN -> pos.getY() - creature.getBbHeight() - 0.05;
            default -> pos.getY();
        };
        return new Vec3(mouth.x + facing.getStepX() * out, y, mouth.z + facing.getStepZ() * out);
    }

    /** A Containment box's item says what it holds. */
    @SubscribeEvent
    public void onTooltip(ItemTooltipEvent event) {
        CustomData data = event.getItemStack().get(FunkysEnchants.CAPTURED_MOB.get());
        if (data == null) return;
        CompoundTag creature = data.copyTag();
        // A jockey caught whole (riders saved on its mount) is named for its mount, as vanilla's are: "Spider Jockey"
        boolean jockey = !creature.getList("Passengers", net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty();
        EntityType.by(creature).ifPresent(type -> event.getToolTip().add(1,
                Component.translatable("tooltip.funkysenchants.containment.holding", jockey
                                ? Component.translatable("tooltip.funkysenchants.containment.jockey", type.getDescription())
                                : type.getDescription())
                        .withStyle(net.minecraft.ChatFormatting.GRAY)));
    }
}
