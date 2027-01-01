package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Ocelot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.BasicItemListing;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityStruckByLightningEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;
import net.neoforged.neoforge.event.village.WandererTradesEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Mods that come from doing something specific rather than from a tier's loot roll: killing a mob a certain way,
 * lightning, and trades. Looting doesn't change any of these chances.
 */
public final class ConditionalModDrops {

    /** The levels a villager rolls for a mod trade on reaching: every level after Novice, Apprentice to Master. */
    private static final java.util.Set<Integer> VILLAGER_MOD_LEVELS = java.util.Set.of(2, 3, 4, 5);

    private static final ResourceKey<Enchantment> VELOCITY = key("velocity");
    private static final ResourceKey<Enchantment> ENDER_EYES = key("ender_eyes");
    private static final ResourceKey<Enchantment> DESTRUCTIVE_SNEAK = key("destructive_sneak");
    private static final ResourceKey<Enchantment> CAT_AURA = key("cat_aura");
    private static final ResourceKey<Enchantment> SPECTRAL_STRIDE = key("spectral_stride");
    private static final ResourceKey<Enchantment> EXPLOSIVE_ARROWS = key("explosive_arrows");
    private static final ResourceKey<Enchantment> IMBIBITION = key("imbibition");
    private static final ResourceKey<Enchantment> IMPRISONING_ASPECT = key("imprisoning_aspect");
    private static final ResourceKey<Enchantment> LIGHTNING_ASPECT = key("lightning_aspect");
    private static final ResourceKey<Enchantment> GAMBLER = key("gambler");
    private static final ResourceKey<Enchantment> LOYAL_RETRIEVER = key("loyal_retriever");
    private static final ResourceKey<Enchantment> BRIDGING = key("bridging");
    private static final ResourceKey<Enchantment> RESIDUAL_HARM = key("residual_harm");
    private static final ResourceKey<Enchantment> NEAT_FREAK = key("neat_freak");
    private static final ResourceKey<Enchantment> SACRIFICIAL_PAWN = key("sacrificial_pawn");
    private static final ResourceKey<Enchantment> EQUINE_TETHER = key("equine_tether");
    private static final ResourceKey<Enchantment> PROTECTIVE_STEED = key("protective_steed");
    private static final ResourceKey<Enchantment> PHASE = PhaseEffect.PHASE_KEY;

    private static final ResourceKey<Enchantment> RECONSTRUCTION = key("reconstruction");
    private static final ResourceKey<Enchantment> TRACER = key("tracer");
    private static final ResourceKey<Enchantment> DEFUSER = key("defuser");
    private static final ResourceKey<Enchantment> SHIELD_BASH = key("shield_bash");
    private static final ResourceKey<Enchantment> PADDED_HELM = key("padded_helm");
    private static final ResourceKey<Enchantment> SHARPNESS = net.minecraft.world.item.enchantment.Enchantments.SHARPNESS;
    private static final ResourceKey<Enchantment> SWEEPING_EDGE = net.minecraft.world.item.enchantment.Enchantments.SWEEPING_EDGE;
    private static final ResourceKey<Enchantment> SOUL_SPEED = net.minecraft.world.item.enchantment.Enchantments.SOUL_SPEED;
    private static final ResourceKey<Enchantment> FEATHER_FALLING = net.minecraft.world.item.enchantment.Enchantments.FEATHER_FALLING;

    // The mods villagers can sell, by profession, are in the config (drops.trades.villagers.mods)

    /** On an iron golem: the players who have healed it with an iron ingot. */
    private static final String REPAIRED_BY_TAG = FunkysEnchants.MODID + ":repaired_by";
    /** On a goat that has had a ram blocked by a player's shield. */
    private static final String RAM_BLOCKED_TAG = FunkysEnchants.MODID + ":ram_blocked";
    /** On a goat whose ram at a player missed (struck nothing). */
    private static final String RAM_MISSED_TAG = FunkysEnchants.MODID + ":ram_missed";
    /** On a zombified piglin that picked up a melee weapon a player dropped. */
    private static final String TOOK_PLAYER_WEAPON_TAG = FunkysEnchants.MODID + ":took_player_weapon";
    /**
     * Goats mid-ram: whether the ram was aimed at a player (one standing where it charges), and whether it has struck
     * anything yet.
     */
    private static final java.util.Map<net.minecraft.world.entity.animal.goat.Goat, boolean[]> RAMS = new java.util.WeakHashMap<>();

    /** Marks TNT that a flaming arrow lit, so its kills can drop Explosive Arrows. */
    private static final String FIRE_ARROW_TNT_TAG = FunkysEnchants.MODID + ":fire_arrow_tnt";
    /** Set on a witch once a potion a player threw has hurt it. */
    private static final String PLAYER_POTION_DAMAGED_TAG = FunkysEnchants.MODID + ":player_potion_damaged";

    private record LitTnt(ResourceKey<Level> level, BlockPos pos) {}

    /** TNT blocks a flaming arrow hit this tick. The arrow primes them right after the impact event. */
    private final Set<LitTnt> fireArrowHits = new HashSet<>();

    ConditionalModDrops() {}

    private static ResourceKey<Enchantment> key(String path) {
        return ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, path));
    }

    @SubscribeEvent
    public void onLivingDrops(LivingDropsEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel) || victim instanceof Player) return;
        DamageSource source = event.getSource();

        if (victim instanceof Skeleton && source.getDirectEntity() instanceof AbstractArrow
                && source.getEntity() instanceof Player shooter
                && shooter.distanceTo(victim) >= FunkysConfig.DROPS_CONDITIONAL_VELOCITY_MIN_DISTANCE.get()) {
            maybeDrop(event, VELOCITY, FunkysConfig.DROPS_CONDITIONAL_VELOCITY_CHANCE.get());
        }
        // Water, rain included, hurts endermen with drowning damage
        if (victim instanceof EnderMan && source.is(DamageTypes.DROWN)) {
            maybeDrop(event, ENDER_EYES, FunkysConfig.DROPS_CONDITIONAL_ENDER_EYES_CHANCE.get());
        }
        if (victim instanceof Creeper && source.is(DamageTypeTags.IS_EXPLOSION)
                && source.getDirectEntity() instanceof Creeper other && other != victim) {
            maybeDrop(event, DESTRUCTIVE_SNEAK, FunkysConfig.DROPS_CONDITIONAL_DESTRUCTIVE_SNEAK_CHANCE.get());
        }
        if ((victim instanceof Cat || victim instanceof Ocelot) && source.getEntity() instanceof Player killer
                && !hasDetected(victim, killer)) {
            maybeDrop(event, CAT_AURA, FunkysConfig.DROPS_CONDITIONAL_CAT_AURA_CHANCE.get());
        }
        // A phantom burned to death at night (standing in fire, or set alight), not by daylight
        if (victim instanceof Phantom && source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)
                && victim.level().isNight()) {
            maybeDrop(event, SPECTRAL_STRIDE, FunkysConfig.DROPS_CONDITIONAL_SPECTRAL_STRIDE_CHANCE.get());
        }
        if (source.getDirectEntity() instanceof PrimedTnt tnt && tnt.getPersistentData().getBoolean(FIRE_ARROW_TNT_TAG)) {
            maybeDrop(event, EXPLOSIVE_ARROWS, FunkysConfig.DROPS_CONDITIONAL_EXPLOSIVE_ARROWS_CHANCE.get());
        }
        // Any time before it died, not necessarily the killing blow
        if (victim instanceof Witch && victim.getPersistentData().getBoolean(PLAYER_POTION_DAMAGED_TAG)) {
            maybeDrop(event, IMBIBITION, FunkysConfig.DROPS_CONDITIONAL_IMBIBITION_CHANCE.get());
        }
        if (victim.level().getBlockStates(victim.getBoundingBox()).anyMatch(state -> state.is(Blocks.COBWEB))) {
            maybeDrop(event, IMPRISONING_ASPECT, FunkysConfig.DROPS_CONDITIONAL_IMPRISONING_ASPECT_CHANCE.get());
        }
        if (source.getEntity() instanceof Player killer && !firedWithPhase(source) && isBlockBetween(killer, victim)) {
            maybeDrop(event, PHASE, FunkysConfig.DROPS_CONDITIONAL_PHASE_CHANCE.get());
        }
        // A chicken caught by a wolf mid-flap, off the ground and out of the water
        if (victim instanceof net.minecraft.world.entity.animal.Chicken && !victim.onGround() && !victim.isInWater()
                && source.getEntity() instanceof net.minecraft.world.entity.animal.Wolf) {
            maybeDrop(event, FEATHER_FALLING, FunkysConfig.DROPS_CONDITIONAL_FEATHER_FALLING_CHANCE.get());
        }
        // A creeper killed with a quarter or less of its fuse left, moments from going off
        if (victim instanceof Creeper creeper
                && creeper.getSwelling(1.0F) >= 1.0F - FunkysConfig.DROPS_CONDITIONAL_DEFUSER_FUSE_LEFT.get()) {
            maybeDrop(event, DEFUSER, FunkysConfig.DROPS_CONDITIONAL_DEFUSER_CHANCE.get());
        }
        // A goat that has had a ram blocked by a player's shield, however it dies
        if (victim instanceof net.minecraft.world.entity.animal.goat.Goat
                && victim.getPersistentData().getBoolean(RAM_BLOCKED_TAG)) {
            maybeDrop(event, SHIELD_BASH, FunkysConfig.DROPS_CONDITIONAL_SHIELD_BASH_CHANCE.get());
        }
        // A goat that tried to ram a player and missed, however it dies
        if (victim instanceof net.minecraft.world.entity.animal.goat.Goat
                && victim.getPersistentData().getBoolean(RAM_MISSED_TAG)) {
            maybeDrop(event, PADDED_HELM, FunkysConfig.DROPS_CONDITIONAL_PADDED_HELM_CHANCE.get());
        }
        // A plain skeleton (not a wither skeleton, stray or bogged) killed in the Nether, as in soul sand valleys.
        // Looting raises it as it does the tier drops.
        if (victim instanceof net.minecraft.world.entity.monster.Skeleton
                && victim.level().dimension() == net.minecraft.world.level.Level.NETHER) {
            float looting = 1.0F + FunkysConfig.DROPS_LOOTING_BONUS_PER_LEVEL.get() * lootingLevel(victim, source);
            maybeDrop(event, SOUL_SPEED, FunkysConfig.DROPS_CONDITIONAL_SOUL_SPEED_CHANCE.get() * looting);
        }
        // Any mob killed by a spectral arrow, whoever shot it
        if (source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.SpectralArrow) {
            maybeDrop(event, TRACER, FunkysConfig.DROPS_CONDITIONAL_TRACER_CHANCE.get());
        }
        // A zombified piglin that picked up a melee weapon a player dropped, however it dies
        if (victim instanceof net.minecraft.world.entity.monster.ZombifiedPiglin
                && victim.getPersistentData().getBoolean(TOOK_PLAYER_WEAPON_TAG)) {
            maybeDrop(event, SHARPNESS, FunkysConfig.DROPS_CONDITIONAL_SHARPNESS_CHANCE.get());
        }
        if (victim instanceof IronGolem && source.getEntity() instanceof Player killer
                && victim.getPersistentData().getList(REPAIRED_BY_TAG, Tag.TAG_INT_ARRAY)
                        .contains(NbtUtils.createUUID(killer.getUUID()))) {
            maybeDrop(event, RECONSTRUCTION, FunkysConfig.DROPS_CONDITIONAL_RECONSTRUCTION_CHANCE.get());
        }
    }

    /**
     * Marks a witch once a potion a player threw actually hurts it: a splash potion, or the cloud a lingering one
     * leaves. Witches shrug off most magic, so only damage that got through counts.
     */
    @SubscribeEvent
    public void onWitchDamaged(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Witch witch) || witch.level().isClientSide || event.getNewDamage() <= 0.0F) return;
        DamageSource source = event.getSource();
        boolean thrownPotion = source.getDirectEntity() instanceof ThrownPotion
                || source.getDirectEntity() instanceof AreaEffectCloud;
        if (thrownPotion && source.getEntity() instanceof Player) {
            witch.getPersistentData().putBoolean(PLAYER_POTION_DAMAGED_TAG, true);
        }
    }

    /**
     * Called by MobMixin when a mob equips an item it picked up: marks a zombified piglin that took a melee weapon
     * (a sword, axe, mace or trident) a player dropped.
     */
    public static void onMobEquippedPickup(net.minecraft.world.entity.Mob mob, net.minecraft.world.entity.item.ItemEntity item) {
        if (!(mob instanceof net.minecraft.world.entity.monster.ZombifiedPiglin) || mob.level().isClientSide
                || !(item.getOwner() instanceof Player)) return;
        ItemStack stack = item.getItem();
        if (stack.is(net.minecraft.tags.ItemTags.WEAPON_ENCHANTABLE) || stack.is(net.minecraft.tags.ItemTags.TRIDENT_ENCHANTABLE)) {
            mob.getPersistentData().putBoolean(TOOK_PLAYER_WEAPON_TAG, true);
        }
    }

    /** Remembers who repairs a golem. Vanilla heals it only when it's hurt, so only that counts. */
    @SubscribeEvent
    public void onGolemInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide() || !(event.getTarget() instanceof IronGolem golem)
                || !event.getItemStack().is(Items.IRON_INGOT) || golem.getHealth() >= golem.getMaxHealth()) return;
        ListTag repairedBy = golem.getPersistentData().getList(REPAIRED_BY_TAG, Tag.TAG_INT_ARRAY);
        Tag player = NbtUtils.createUUID(event.getEntity().getUUID());
        if (!repairedBy.contains(player)) repairedBy.add(player);
        golem.getPersistentData().put(REPAIRED_BY_TAG, repairedBy);
    }

    /** Whether a Phase arrow made the kill, which would make getting Phase through a wall too easy. */
    private static boolean firedWithPhase(DamageSource source) {
        if (!(source.getDirectEntity() instanceof AbstractArrow arrow)) return false;
        ItemStack weapon = arrow.getWeaponItem();
        return weapon != null && !weapon.isEmpty() && ModdedGear.netLevel(weapon, PhaseEffect.PHASE_KEY) > 0;
    }

    /** Whether a solid block blocks the line from the player's eyes to the mob's. */
    private static boolean isBlockBetween(Player player, LivingEntity victim) {
        ClipContext clip = new ClipContext(player.getEyePosition(), victim.getEyePosition(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player);
        return victim.level().clip(clip).getType() == HitResult.Type.BLOCK;
    }

    /**
     * Whether the animal had noticed the player: it can see them, they aren't invisible, and they're somewhere in
     * front of it. A kill from behind, out of sight or while invisible goes unnoticed.
     */
    private static boolean hasDetected(LivingEntity animal, Player player) {
        if (player.isInvisible() || !animal.hasLineOfSight(player)) return false;
        Vec3 toPlayer = new Vec3(player.getX() - animal.getX(), 0.0, player.getZ() - animal.getZ());
        if (toPlayer.lengthSqr() < 1.0E-6) return true;
        Vec3 facing = Vec3.directionFromRotation(0.0F, animal.getYHeadRot());
        return facing.dot(toPlayer.normalize()) >= 0.0;
    }

    /**
     * A goat's ram stopped by a player's shield: the goat remembers it, and may drop Shield Bash when it dies. Lowest
     * priority, so another mod's listener has already decided whether this counts as a block.
     */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public void onShieldBlock(net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent event) {
        if (event.getBlocked() && event.getEntity() instanceof Player player && !player.level().isClientSide
                && event.getDamageSource().getDirectEntity() instanceof net.minecraft.world.entity.animal.goat.Goat goat) {
            goat.getPersistentData().putBoolean(RAM_BLOCKED_TAG, true);
        }
    }

    /**
     * Watches each goat's rams: one aimed at a player (the nearest within RAM_AIM_RANGE of where it charges, creative
     * and spectators aside) that ends without striking anything (it ran out of charge, or hit a block) is a miss,
     * and the goat remembers it, maybe dropping Padded Helm when it dies.
     */
    @SubscribeEvent
    public void onGoatTick(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof net.minecraft.world.entity.animal.goat.Goat goat) || goat.level().isClientSide) return;
        java.util.Optional<net.minecraft.world.phys.Vec3> target =
                goat.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.RAM_TARGET);
        boolean[] ram = RAMS.get(goat);
        if (target.isPresent()) {
            if (ram == null) {
                net.minecraft.world.phys.Vec3 at = target.get();
                boolean atPlayer = goat.level().getNearestPlayer(at.x, at.y, at.z, RAM_AIM_RANGE, false) != null;
                RAMS.put(goat, new boolean[]{atPlayer, false});
            }
        } else if (ram != null) {
            RAMS.remove(goat);
            if (ram[0] && !ram[1]) goat.getPersistentData().putBoolean(RAM_MISSED_TAG, true);
        }
    }

    /** How near where a goat charges a player has to be for the ram to count as aimed at them. */
    private static final double RAM_AIM_RANGE = 3.0;

    /** A ram striking anything (blocked by a shield or not) isn't a miss. */
    @SubscribeEvent
    public void onRamStrike(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        if (event.getSource().getDirectEntity() instanceof net.minecraft.world.entity.animal.goat.Goat goat) {
            boolean[] ram = RAMS.get(goat);
            if (ram != null) ram[1] = true;
        }
    }

    /** The Looting level of whatever made the kill (its main hand), or 0. */
    private static int lootingLevel(LivingEntity victim, DamageSource source) {
        if (!(source.getEntity() instanceof LivingEntity killer)) return 0;
        return victim.level().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .get(net.minecraft.world.item.enchantment.Enchantments.LOOTING)
                .map(holder -> net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantmentLevel(holder, killer))
                .orElse(0);
    }

    private static void maybeDrop(LivingDropsEvent event, ResourceKey<Enchantment> enchantment, float chance) {
        LivingEntity victim = event.getEntity();
        if (!FunkysConfig.isModEnabled(enchantment) || victim.getRandom().nextFloat() >= chance) return;
        ItemEntity item = new ItemEntity(victim.level(), victim.getX(), victim.getY(), victim.getZ(),
                ModdedGear.modFor(enchantment, 1));
        item.setDefaultPickUpDelay();
        event.getDrops().add(item);
    }

    @SubscribeEvent
    public void onStruckByLightning(EntityStruckByLightningEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel)
                // A summon can be stored and struck again and again
                || SummonerEffect.isSummon(mob)) return;
        // A bolt strikes for several ticks; only its first hit on each mob rolls
        if (event.getLightning().getHitEntities().anyMatch(hit -> hit == mob)) return;
        if (!FunkysConfig.isModEnabled(LIGHTNING_ASPECT)
                || mob.getRandom().nextFloat() >= FunkysConfig.DROPS_CONDITIONAL_LIGHTNING_ASPECT_CHANCE.get()) return;
        ItemEntity item = mob.spawnAtLocation(ModdedGear.modFor(LIGHTNING_ASPECT, 1));
        // Otherwise the same bolt, or the fire it starts, burns the mod up
        if (item != null) item.setInvulnerable(true);
    }

    @SubscribeEvent
    public void onProjectileImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof AbstractArrow arrow) || arrow.level().isClientSide()
                || !arrow.isOnFire() || !(event.getRayTraceResult() instanceof BlockHitResult hit)) return;
        if (arrow.level().getBlockState(hit.getBlockPos()).getBlock() instanceof TntBlock) {
            fireArrowHits.add(new LitTnt(arrow.level().dimension(), hit.getBlockPos()));
        }
    }

    /**
     * Rarely, a wandering trader turns up with a tainted mod for sale, on top of its usual trades. Rolled once, when the
     * trader first appears (not each time it's loaded).
     */
    @SubscribeEvent
    public void onTraderJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || event.loadedFromDisk()
                || !(event.getEntity() instanceof net.minecraft.world.entity.npc.WanderingTrader trader)
                || !FunkysConfig.TAINTED_ENABLED.get()
                || trader.getRandom().nextFloat() >= FunkysConfig.DROPS_TAINTED_WANDERING_TRADER_CHANCE.get()) return;
        trader.getOffers().add(new net.minecraft.world.item.trading.MerchantOffer(
                new net.minecraft.world.item.trading.ItemCost(Items.EMERALD,
                        FunkysConfig.DROPS_TAINTED_WANDERING_TRADER_PRICE.get()),
                new ItemStack(FunkysEnchants.TAINTED_MOD_ITEM.get()), 1, 1, 0.05F));
    }

    @SubscribeEvent
    public void onEntityJoin(EntityJoinLevelEvent event) {
        if (fireArrowHits.isEmpty() || event.loadedFromDisk() || !(event.getEntity() instanceof PrimedTnt tnt)) return;
        if (fireArrowHits.remove(new LitTnt(event.getLevel().dimension(), tnt.blockPosition()))) {
            tnt.getPersistentData().putBoolean(FIRE_ARROW_TNT_TAG, true);
        }
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        fireArrowHits.clear();
    }

    @SubscribeEvent
    public void onWandererTrades(WandererTradesEvent event) {
        // Trades are set up before a world's config loads, so the config is read when the trader picks its trades
        event.getRareTrades().add((trader, random) -> {
            int price = FunkysConfig.DROPS_TRADES_WANDERING_TRADER_GAMBLER_PRICE.get();
            if (price < 0 || !FunkysConfig.isModEnabled(GAMBLER)) return null;
            return new BasicItemListing(price, ModBooks.asBook(ModdedGear.modFor(GAMBLER, 1)), 1, 1).getOffer(trader, random);
        });
        event.getRareTrades().add((trader, random) -> {
            int price = FunkysConfig.DROPS_TRADES_WANDERING_TRADER_SWEEPING_EDGE_PRICE.get();
            if (price < 0 || !FunkysConfig.isModEnabled(SWEEPING_EDGE)) return null;
            return new BasicItemListing(price, ModBooks.asBook(ModdedGear.modFor(SWEEPING_EDGE, 1)), 1, 1).getOffer(trader, random);
        });
        // Now and then, a relic: one of the rare trades a trader can roll, its rarity picked by the configured weights
        event.getRareTrades().add((trader, random) -> {
            if (!FunkysConfig.RELICS_ENABLED.get()) return null;
            List<net.minecraft.world.item.Item> relics = List.of(FunkysEnchants.COMMON_RELIC_ITEM.get(),
                    FunkysEnchants.EPIC_RELIC_ITEM.get(), FunkysEnchants.LEGENDARY_RELIC_ITEM.get());
            int[] prices = {FunkysConfig.RELIC_TRADER_PRICE_COMMON.get(), FunkysConfig.RELIC_TRADER_PRICE_EPIC.get(),
                    FunkysConfig.RELIC_TRADER_PRICE_LEGENDARY.get()};
            float[] weights = {FunkysConfig.RELIC_TRADER_WEIGHT_COMMON.get(), FunkysConfig.RELIC_TRADER_WEIGHT_EPIC.get(),
                    FunkysConfig.RELIC_TRADER_WEIGHT_LEGENDARY.get()};
            float total = 0;
            for (int i = 0; i < 3; i++) if (prices[i] < 0) weights[i] = 0; else total += weights[i];
            if (total <= 0) return null;
            float pick = random.nextFloat() * total;
            // The last that can be picked, should rounding leave the pick unspent
            int chosen = weights[2] > 0 ? 2 : weights[1] > 0 ? 1 : 0;
            for (int i = 0; i < 3; i++) {
                pick -= weights[i];
                if (pick < 0 && weights[i] > 0) {
                    chosen = i;
                    break;
                }
            }
            return new BasicItemListing(prices[chosen], new ItemStack(relics.get(chosen)), 1, 1).getOffer(trader, random);
        });
    }

    /**
     * Called after a villager picks its trades for a new level. On reaching each of {@link #VILLAGER_MOD_LEVELS}, one that
     * sells mods has a configured chance (20% by default) that one of the two trades it just picked is one of its
     * mods instead (whichever mod, at random). They aren't in the level's trade pool, where a big pool like the
     * shepherd's would make them far rarer than a small one like the toolsmith's. A villager never sells the same mod
     * twice: it only rolls the mods it doesn't sell yet. A master's trades are often just one, so there the mod is
     * an extra trade rather than taking one's place.
     */
    public static void rollModTrade(net.minecraft.world.entity.npc.Villager villager) {
        int level = villager.getVillagerData().getLevel();
        if (!VILLAGER_MOD_LEVELS.contains(level)) return;
        net.minecraft.world.item.trading.MerchantOffers offers = villager.getOffers();
        net.minecraft.resources.ResourceLocation profession = net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION
                .getKey(villager.getVillagerData().getProfession());
        List<ItemStack> unsold = FunkysConfig.VILLAGER_TRADES.get().stream()
                .filter(trade -> trade.profession().equals(profession) && FunkysConfig.isModEnabled(trade.mod()))
                .map(trade -> ModBooks.asBook(ModdedGear.modFor(trade.mod(), 1)))
                .filter(mod -> offers.stream()
                        .noneMatch(offer -> ItemStack.isSameItemSameComponents(offer.getResult(), mod)))
                .toList();
        if (unsold.isEmpty() || villager.getRandom().nextFloat() >= FunkysConfig.DROPS_TRADES_VILLAGERS_CHANCE.get()) return;
        ItemStack mod = unsold.get(villager.getRandom().nextInt(unsold.size()));
        net.minecraft.world.item.trading.MerchantOffer offer = new BasicItemListing(FunkysConfig.DROPS_TRADES_VILLAGERS_PRICE.get(), mod,
                FunkysConfig.DROPS_TRADES_VILLAGERS_USES.get(), FunkysConfig.DROPS_TRADES_VILLAGERS_XP.get()).getOffer(villager, villager.getRandom());
        if (offer == null) return;
        // The level's trades were just added at the end: below master the last one gives way to the mod
        if (level < 5 && !offers.isEmpty()) offers.remove(offers.size() - 1);
        offers.add(offer);
    }

    /** These drops as JEI's Mod Drops shows them. Trades are left to JEI's villager trade view. */
    static List<ModDropInfo> describe() {
        List<ModDropInfo> drops = new java.util.ArrayList<>(List.of(
                info(true, "skeleton", VELOCITY, FunkysConfig.DROPS_CONDITIONAL_VELOCITY_CHANCE.get(), "long_shot"),
                info(true, "enderman", ENDER_EYES, FunkysConfig.DROPS_CONDITIONAL_ENDER_EYES_CHANCE.get(), "water"),
                info(true, "creeper", DESTRUCTIVE_SNEAK, FunkysConfig.DROPS_CONDITIONAL_DESTRUCTIVE_SNEAK_CHANCE.get(), "creeper_explosion"),
                info(true, "cat", CAT_AURA, FunkysConfig.DROPS_CONDITIONAL_CAT_AURA_CHANCE.get(), "undetected"),
                info(true, "ocelot", CAT_AURA, FunkysConfig.DROPS_CONDITIONAL_CAT_AURA_CHANCE.get(), "undetected"),
                info(true, "phantom", SPECTRAL_STRIDE, FunkysConfig.DROPS_CONDITIONAL_SPECTRAL_STRIDE_CHANCE.get(), "burned_at_night"),
                info(true, "witch", IMBIBITION, FunkysConfig.DROPS_CONDITIONAL_IMBIBITION_CHANCE.get(), "potion"),
                info(false, "fire_arrow_tnt", EXPLOSIVE_ARROWS, FunkysConfig.DROPS_CONDITIONAL_EXPLOSIVE_ARROWS_CHANCE.get(), null),
                info(false, "cobweb", IMPRISONING_ASPECT, FunkysConfig.DROPS_CONDITIONAL_IMPRISONING_ASPECT_CHANCE.get(), null),
                info(false, "lightning", LIGHTNING_ASPECT, FunkysConfig.DROPS_CONDITIONAL_LIGHTNING_ASPECT_CHANCE.get(), null),
                info(false, "behind_block", PHASE, FunkysConfig.DROPS_CONDITIONAL_PHASE_CHANCE.get(), "no_phase_arrow"),
                info(true, "iron_golem", RECONSTRUCTION, FunkysConfig.DROPS_CONDITIONAL_RECONSTRUCTION_CHANCE.get(), "repaired"),
                new ModDropInfo(true, "creeper", ModdedGear.modFor(DEFUSER, 1),
                        FunkysConfig.DROPS_CONDITIONAL_DEFUSER_CHANCE.get(), "common", "almost_exploded"),
                info(true, "zombified_piglin", SHARPNESS, FunkysConfig.DROPS_CONDITIONAL_SHARPNESS_CHANCE.get(), "took_player_weapon"),
                info(true, "goat", PADDED_HELM, FunkysConfig.DROPS_CONDITIONAL_PADDED_HELM_CHANCE.get(), "ram_missed"),
                new ModDropInfo(true, "goat", ModdedGear.modFor(SHIELD_BASH, 1),
                        FunkysConfig.DROPS_CONDITIONAL_SHIELD_BASH_CHANCE.get(), "common", "ram_blocked"),
                new ModDropInfo(true, "skeleton", ModdedGear.modFor(SOUL_SPEED, 1),
                        FunkysConfig.DROPS_CONDITIONAL_SOUL_SPEED_CHANCE.get(), "common", "in_nether"),
                new ModDropInfo(false, "spectral_arrow", ModdedGear.modFor(TRACER, 1),
                        FunkysConfig.DROPS_CONDITIONAL_TRACER_CHANCE.get(), "common", null),
                info(true, "chicken", FEATHER_FALLING, FunkysConfig.DROPS_CONDITIONAL_FEATHER_FALLING_CHANCE.get(), "wolf_in_flight"),
                new ModDropInfo(false, "hundredth_kill", ModdedGear.modFor(ExperiencedHunterEffect.KEY, 1), 1.0F,
                        "legendary", null)));
        // Fished up with a Luck of the Sea III rod, each at its rarity's fishing chance: shown at luck 3, the least it needs
        for (ResourceKey<Enchantment> key : FunkysConfig.DROPS_SPECIAL_LUCK_ROD_MODS.get()) {
            ItemStack mod = ModdedGear.modFor(key, 1);
            boolean luck = FunkysConfig.FISHING_LUCK_RAISES_CHANCE.get();
            drops.add(new ModDropInfo(false, "luck_of_the_sea_fishing", mod,
                    ModDropsLootModifier.fishingRarityChance(mod, null) * ModDropTier.fishingLuckMultiplier(3),
                    ModRarity.of(mod, null).id(), luck ? "fishing_luck_3" : null));
        }
        return drops;
    }

    private static ModDropInfo info(boolean fromMob, String source, ResourceKey<Enchantment> enchantment,
                                    float chance, String note) {
        return new ModDropInfo(fromMob, source, ModdedGear.modFor(enchantment, 1), chance, "epic", note);
    }
}
