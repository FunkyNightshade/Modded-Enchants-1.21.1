package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.mixin.FishingHookAccessor;
import net.funky_nightshade.funkysenchants.mixin.ThrownTridentAccessor;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Negative tainted traits that do something of their own once they outweigh the enchantment's positive levels,
 * mostly the reverse of what the enchantment does. The older ones (protection, damage, Respiration and so on) are in
 * {@link TaintedModEffects}.
 */
public final class TaintedNegativeEffects {
    private static final ResourceLocation SNEAK_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "negative_swift_sneak");
    private static final ResourceLocation SOUL_SPEED_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "negative_soul_speed");
    private static final String PULLED_TAG = FunkysEnchants.MODID + ":negative_loyalty_done";
    /** Tridents with negative Loyalty whose thrower is on the way to them. */
    private static final Map<ThrownTrident, Pull> PULLS = new WeakHashMap<>();
    /** Average flight speed in blocks per tick at level 0; each level adds the configured speed per level. */
    private static final double PULL_BASE_SPEED = 0.5;
    /** Flight time limits in ticks: short hops still arc a little, long throws don't go sky-high. */
    private static final int PULL_MIN_TICKS = 10;
    private static final int PULL_MAX_TICKS = 30;
    /** Long throws may fly longer than {@link #PULL_MAX_TICKS} (a higher arc), so the push stays under the cap. */
    private static final int PULL_LONGEST_TICKS = 40;
    /**
     * The fastest push through vanilla's velocity packet, in blocks per tick on each axis: the packet cuts it off at
     * 3.9, which would leave them short. Only for a client without NegativeLoyaltyFlight's own launch message, which
     * goes up to {@link NegativeLoyaltyFlight#MAX_LAUNCH_SPEED}.
     */
    private static final double PULL_MAX_LAUNCH_SPEED = 3.8;
    /** An upward hop first when on the ground, so the push starts in the air where there's no ground friction. */
    static final double PULL_HOP_SPEED = 0.42;
    /** Ticks to wait for the hop to leave the ground before pushing anyway. */
    static final int PULL_HOP_WAIT_TICKS = 3;

    // A player's own air physics each tick (LivingEntity.travel): move, then lose speed to drag and gain gravity
    private static final double AIR_DRAG_HORIZONTAL = 0.91;
    private static final double AIR_DRAG_VERTICAL = 0.98;

    /** A pull waiting to push: the thrower hopping off the ground first. */
    private static final class Pull {
        final int loyalty;
        int ticks;

        Pull(int loyalty) {
            this.loyalty = loyalty;
        }
    }


    /** How far negative tainted traits of this vanilla enchantment outweigh its positive levels on the gear. */
    static int level(@Nullable ItemStack gear, String vanillaEnchantment) {
        if (gear == null || gear.isEmpty()) return 0;
        return ModdedGear.negativeExcess(gear, vanilla(vanillaEnchantment));
    }

    private static ResourceKey<Enchantment> vanilla(String path) {
        return ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.withDefaultNamespace(path));
    }

    private static boolean roll(Entity entity, int level, float chancePerLevel) {
        return level > 0 && entity.getRandom().nextFloat() < Math.min(1.0F, chancePerLevel * level);
    }

    // ---------------------------------------------------------------- crossbows

    /**
     * Negative Quick Charge adds the quarter second per level that Quick Charge takes off, and negative Swift Reload
     * makes every draw a quarter longer per level. Called from the crossbow's charge time on both sides.
     */
    public static int slowCrossbowCharge(ItemStack crossbow, int duration) {
        int quickCharge = level(crossbow, "quick_charge");
        int swiftReload = ModdedGear.negativeExcess(crossbow, SwiftReloadEffect.SWIFT_RELOAD_KEY);
        if (quickCharge == 0 && swiftReload == 0) return duration;
        return Math.round((duration + FunkysConfig.NEG_QUICK_CHARGE_TIME.get() * quickCharge)
                * (1.0F + FunkysConfig.NEG_SWIFT_RELOAD_SLOWDOWN.get() * swiftReload));
    }

    // ---------------------------------------------------------------- durability

    /** Negative Unbreaking: each level makes the item take that much more durability damage again. */
    public static int extraDurabilityDamage(ItemStack stack, int damage) {
        if (damage <= 0) return damage;
        int unbreaking = level(stack, "unbreaking");
        return unbreaking > 0 ? damage * (1 + FunkysConfig.NEG_UNBREAKING_EXTRA.get() * unbreaking) : damage;
    }

    // ---------------------------------------------------------------- projectiles

    @SubscribeEvent
    public void onProjectileImpact(ProjectileImpactEvent event) {
        if (event.getProjectile().level().isClientSide
                || !(event.getRayTraceResult() instanceof EntityHitResult hit)) return;

        if (event.getProjectile() instanceof ThrownTrident trident) {
            strikeThrower(trident);
        } else if (event.getProjectile() instanceof AbstractArrow arrow && hit.getEntity() instanceof LivingEntity target
                && roll(arrow, level(arrow.getWeaponItem(), "piercing"), FunkysConfig.NEG_PIERCING_CHANCE.get())) {
            // Negative Piercing: a chance per level (25% by default) to glance off, the way an arrow bounces off a blocking target
            event.setCanceled(true);
            arrow.deflect(ProjectileDeflection.REVERSE, target, arrow.getOwner(), false);
            arrow.setDeltaMovement(arrow.getDeltaMovement().scale(0.2));
        }
    }

    /** Negative Channeling: the lightning Channeling would call down on the target strikes the thrower instead. */
    private static void strikeThrower(ThrownTrident trident) {
        if (!(trident.getOwner() instanceof LivingEntity thrower) || !(trident.level() instanceof ServerLevel level)
                || level(trident.getWeaponItem(), "channeling") <= 0) return;
        if (!level.isThundering() || !level.canSeeSky(thrower.blockPosition())) return;
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) return;
        bolt.moveTo(Vec3.atBottomCenterOf(thrower.blockPosition()));
        level.addFreshEntity(bolt);
        level.playSound(null, thrower.getX(), thrower.getY(), thrower.getZ(), SoundEvents.TRIDENT_THUNDER.value(),
                SoundSource.WEATHER, 5.0F, 1.0F);
    }

    /**
     * Negative Loyalty: once the trident has hit something or landed, it stays put and its thrower is flung to it.
     * Standing on the ground, they hop first; then one push, worked out from the player's own gravity and drag so the
     * arc comes down on the trident. Higher levels fly faster. After the push the game's physics does the rest (so
     * it's smooth on the player's screen). Landing hard still hurts, and so does flying into a wall, like an elytra
     * (see NegativeLoyaltyFlight, which also sends the push past vanilla's speed cap). Nothing happens if the thrower
     * is farther away than the configured range (40 blocks per level, and at most 40 for a client without this mod's launch message), gone or in another dimension.
     */
    @SubscribeEvent
    public void onEntityTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof ThrownTrident trident) || trident.level().isClientSide
                || trident.getPersistentData().getBoolean(PULLED_TAG)) return;

        Pull pull = PULLS.get(trident);
        Player owner = trident.getOwner() instanceof Player p ? p : null;
        if (pull == null) {
            if (!((ThrownTridentAccessor) trident).funkysenchants$hasDealtDamage()) return;
            int loyalty = level(trident.getWeaponItem(), "loyalty");
            if (loyalty <= 0) return;
            if (owner == null || !canPull(owner, trident, loyalty)) {
                trident.getPersistentData().putBoolean(PULLED_TAG, true);
                return;
            }
            trident.playSound(SoundEvents.TRIDENT_RETURN, 10.0F, 0.7F);
            if (owner instanceof ServerPlayer player && NegativeLoyaltyFlight.canLaunch(player)) {
                // The thrower's own client hops and launches them, from where it knows they really are
                NegativeLoyaltyFlight.start(player, trident.position(), pullSpeed(loyalty));
                finishPull(trident);
                return;
            }
            pull = new Pull(loyalty);
            PULLS.put(trident, pull);
            if (owner.onGround()) {
                push(owner, new Vec3(0.0, PULL_HOP_SPEED, 0.0));
                return;
            }
        }

        if (owner == null || !owner.isAlive() || owner.level() != trident.level()) {
            finishPull(trident);
            return;
        }
        // Pushed once the hop is off the ground (or it's taking too long), from wherever they are now
        if (owner.onGround() && ++pull.ticks < PULL_HOP_WAIT_TICKS) return;
        launch(owner, trident.position(), pull);
        finishPull(trident);
    }

    /** Average flight speed in blocks per tick for this Loyalty level. */
    private static double pullSpeed(int loyalty) {
        return PULL_BASE_SPEED + FunkysConfig.NEG_LOYALTY_SPEED_PER_LEVEL.get() * loyalty;
    }

    /** The old way, for a client without the launch message: pushed by the server, capped by vanilla's packet. */
    private static void launch(Player owner, Vec3 target, Pull pull) {
        push(owner, pullVelocity(owner, target, pullSpeed(pull.loyalty), false));
    }

    /**
     * The push that brings the player down on {@code target}, flying at about {@code speed} on average, from where
     * they are now. Uncapped (NegativeLoyaltyFlight's own launch) it's held to that message's top speed, otherwise
     * to what vanilla's velocity packet carries. Used by the server, and by the thrower's client for its own launch.
     */
    static Vec3 pullVelocity(Player player, Vec3 target, double speed, boolean uncapped) {
        Vec3 offset = target.subtract(player.position());
        int ticks = Math.clamp(Math.round(offset.horizontalDistance() / speed), PULL_MIN_TICKS, PULL_MAX_TICKS);
        Vec3 velocity = launchVelocity(player, offset, ticks);
        // Too fast to send: a longer, higher flight needs less push
        while (tooFast(velocity, uncapped) && ticks < PULL_LONGEST_TICKS) {
            ticks++;
            velocity = launchVelocity(player, offset, ticks);
        }
        if (uncapped) {
            return velocity.length() > NegativeLoyaltyFlight.MAX_LAUNCH_SPEED
                    ? velocity.normalize().scale(NegativeLoyaltyFlight.MAX_LAUNCH_SPEED) : velocity;
        }
        return new Vec3(Math.clamp(velocity.x, -PULL_MAX_LAUNCH_SPEED, PULL_MAX_LAUNCH_SPEED),
                Math.clamp(velocity.y, -PULL_MAX_LAUNCH_SPEED, PULL_MAX_LAUNCH_SPEED),
                Math.clamp(velocity.z, -PULL_MAX_LAUNCH_SPEED, PULL_MAX_LAUNCH_SPEED));
    }

    private static boolean tooFast(Vec3 velocity, boolean uncapped) {
        if (uncapped) return velocity.length() > NegativeLoyaltyFlight.MAX_LAUNCH_SPEED;
        return Math.abs(velocity.x) > PULL_MAX_LAUNCH_SPEED || Math.abs(velocity.y) > PULL_MAX_LAUNCH_SPEED
                || Math.abs(velocity.z) > PULL_MAX_LAUNCH_SPEED;
    }

    private static void push(Player owner, Vec3 velocity) {
        owner.setDeltaMovement(velocity);
        owner.hurtMarked = true; // players move themselves: this sends the velocity to their client
    }

    private static void finishPull(ThrownTrident trident) {
        PULLS.remove(trident);
        trident.getPersistentData().putBoolean(PULLED_TAG, true);
    }

    /**
     * The velocity that carries the player {@code offset} away in exactly {@code ticks} ticks of their own air
     * physics. Each tick they move by their velocity, then horizontal speed is multiplied by 0.91 and vertical speed
     * loses gravity and is multiplied by 0.98. Starting on the ground, the first tick's horizontal drag is the block's
     * friction instead. Both are linear in the starting speed, so stepping the physics once gives the answer.
     */
    private static Vec3 launchVelocity(Player player, Vec3 offset, int ticks) {
        double groundDrag = player.onGround()
                ? player.level().getBlockState(player.getBlockPosBelowThatAffectsMyMovement())
                        .getFriction(player.level(), player.getBlockPosBelowThatAffectsMyMovement(), player)
                        * AIR_DRAG_HORIZONTAL
                : AIR_DRAG_HORIZONTAL;
        double gravity = player.getGravity();
        double horizontalReach = 0; // distance covered per unit of starting horizontal speed
        double verticalReach = 0;   // distance covered per unit of starting vertical speed
        double fallen = 0;          // distance gravity pulls down over the flight
        double horizontalScale = 1, verticalScale = 1, fallSpeed = 0;
        for (int i = 0; i < ticks; i++) {
            horizontalReach += horizontalScale;
            verticalReach += verticalScale;
            fallen += fallSpeed;
            horizontalScale *= i == 0 ? groundDrag : AIR_DRAG_HORIZONTAL;
            verticalScale *= AIR_DRAG_VERTICAL;
            fallSpeed = (fallSpeed + gravity) * AIR_DRAG_VERTICAL;
        }
        return new Vec3(offset.x / horizontalReach, (offset.y + fallen) / verticalReach, offset.z / horizontalReach);
    }

    private static boolean canPull(Player owner, ThrownTrident trident, int loyalty) {
        double reach = FunkysConfig.NEG_LOYALTY_RANGE.get() * loyalty;
        if (!(owner instanceof ServerPlayer player && NegativeLoyaltyFlight.canLaunch(player))) {
            reach = Math.min(reach, FunkysConfig.NEG_LOYALTY_RANGE_UNMODDED_CLIENT.get());
        }
        return owner.isAlive() && !owner.isSpectator() && owner.level() == trident.level()
                && owner.distanceToSqr(trident) <= reach * reach;
    }

    /**
     * Negative Riptide: in water or rain, releasing the trident throws the player backwards as hard as Riptide of
     * that level throws them forwards, and the trident stays in hand. Elsewhere it's thrown as normal.
     */
    @SubscribeEvent
    public void onStopUsing(LivingEntityUseItemEvent.Stop event) {
        ItemStack stack = event.getItem();
        if (!(event.getEntity() instanceof Player player) || !(stack.getItem() instanceof TridentItem)) return;
        int riptide = level(stack, "riptide");
        if (riptide <= 0 || !player.isInWaterOrRain()
                || stack.getUseDuration(player) - event.getDuration() < 10) return;
        event.setCanceled(true);
        if (player.level().isClientSide) return;

        double strength = FunkysConfig.NEG_RIPTIDE_STRENGTH.get() + FunkysConfig.NEG_RIPTIDE_STRENGTH_PER_LEVEL.get() * (riptide - 1);
        player.push(player.getLookAngle().scale(-strength));
        // The client moves its own player, so the new speed has to be sent to it
        player.hurtMarked = true;
        stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(player.getUsedItemHand()));
        player.level().playSound(null, player, SoundEvents.TRIDENT_RIPTIDE_1.value(), SoundSource.PLAYERS, 1.0F, 1.0F);
    }

    // ---------------------------------------------------------------- fishing

    /** Negative Lure adds the 5 seconds per level Lure takes off the wait; negative Luck of the Sea lowers luck. */
    @SubscribeEvent
    public void onHookCast(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || !(event.getEntity() instanceof FishingHook hook)
                || hook.getPlayerOwner() == null) return;
        Player player = hook.getPlayerOwner();
        ItemStack rod = player.getMainHandItem().getItem() instanceof FishingRodItem
                ? player.getMainHandItem() : player.getOffhandItem();
        int lure = level(rod, "lure");
        int luck = level(rod, "luck_of_the_sea");
        FishingHookAccessor accessor = (FishingHookAccessor) hook;
        if (lure > 0) accessor.funkysenchants$setLureSpeed(accessor.funkysenchants$getLureSpeed() - FunkysConfig.NEG_LURE_WAIT.get() * lure);
        if (luck > 0) accessor.funkysenchants$setLuck(accessor.funkysenchants$getLuck() - FunkysConfig.NEG_LUCK_OF_THE_SEA_LUCK.get() * luck);
    }

    // ---------------------------------------------------------------- drops

    /** Negative Fortune: a 25% chance per level that a mined block drops nothing. */
    @SubscribeEvent
    public void onBlockDrops(BlockDropsEvent event) {
        if (event.getBreaker() instanceof Player player && roll(player, level(event.getTool(), "fortune"), FunkysConfig.NEG_FORTUNE_CHANCE.get())) {
            event.getDrops().clear();
        }
    }

    /** Negative Looting: a 25% chance per level that a kill drops no loot at all. */
    @SubscribeEvent
    public void onLivingDrops(LivingDropsEvent event) {
        if (!(event.getSource().getEntity() instanceof Player player)) return;
        ItemStack weapon = event.getSource().getDirectEntity() instanceof AbstractArrow arrow
                ? arrow.getWeaponItem() : player.getMainHandItem();
        if (roll(player, level(weapon, "looting"), FunkysConfig.NEG_LOOTING_CHANCE.get())) event.setCanceled(true);
    }

    // ---------------------------------------------------------------- armor

    /** Negative Thorns: hitting something has the 15% chance per level Thorns would, to hurt you for 1 to 4. */
    @SubscribeEvent
    public void onMeleeHit(LivingDamageEvent.Post event) {
        if (!(event.getSource().getEntity() instanceof Player attacker) || attacker.level().isClientSide
                || event.getSource().getDirectEntity() != attacker) return;
        int thorns = 0;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.isArmor()) thorns += level(attacker.getItemBySlot(slot), "thorns");
        }
        if (thorns > 0 && attacker.getRandom().nextFloat() < Math.min(1.0F, FunkysConfig.NEG_THORNS_CHANCE.get() * thorns)) {
            ModAdvancements.markTaintedHarm(attacker);
            attacker.hurt(attacker.damageSources().thorns(event.getEntity()), 1 + attacker.getRandom().nextInt(FunkysConfig.NEG_THORNS_MAX_DAMAGE.get()));
        }
    }

    /** Negative Aqua Affinity: mining underwater is slower still, halved again per level. */
    @SubscribeEvent
    public void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        int aquaAffinity = level(player.getItemBySlot(EquipmentSlot.HEAD), "aqua_affinity");
        if (aquaAffinity > 0 && player.isEyeInFluid(FluidTags.WATER)) {
            event.setNewSpeed(event.getNewSpeed() / (1 + FunkysConfig.NEG_AQUA_AFFINITY_SLOWDOWN.get() * aquaAffinity));
        }
    }

    /**
     * Movement in water: negative Frost Walker drags the player to the bottom (swimming up
     * still beats level I, but not level II), and negative Depth Strider slows them. The client moves its own player, so this runs on both
     * sides.
     */
    @SubscribeEvent
    public void onPlayerTickPre(PlayerTickEvent.Pre event) {
        Player player = event.getEntity();
        if (!player.isInWater() || player.isSpectator() || player.getAbilities().flying) return;
        ItemStack boots = player.getItemBySlot(EquipmentSlot.FEET);

        int frostWalker = level(boots, "frost_walker");
        if (frostWalker > 0) {
            // Holding jump in water adds 0.04 a tick against the water's drag, which settles at rising about
            // 0.135 - 4 * pull a tick. So 0.02 at level I still lets the player swim up slowly, and 0.05 at level II
            // sinks them even while swimming up.
            double pull = Math.max(0.0, FunkysConfig.NEG_FROST_WALKER_SINK.get() * frostWalker - 0.01);
            player.setDeltaMovement(player.getDeltaMovement().add(0.0, -pull, 0.0));
        }
        int depthStrider = level(boots, "depth_strider");
        if (depthStrider > 0) {
            double multiplier = 1.0 / (1.0 + FunkysConfig.NEG_DEPTH_STRIDER_SLOWDOWN.get() * depthStrider);
            Vec3 velocity = player.getDeltaMovement();
            player.setDeltaMovement(velocity.x * multiplier, velocity.y, velocity.z * multiplier);
        }
    }

    /**
     * Negative Swift Sneak makes sneaking a quarter slower per level, and negative Soul Speed makes soul sand and
     * soul soil a fifth slower per level. Both are attribute changes, which the server sends to the client.
     */
    @SubscribeEvent
    public void onPlayerTickPost(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) return;

        int swiftSneak = level(player.getItemBySlot(EquipmentSlot.LEGS), "swift_sneak");
        setModifier(player.getAttribute(Attributes.SNEAKING_SPEED), SNEAK_MODIFIER_ID,
                swiftSneak > 0 ? -Math.min(0.9, FunkysConfig.NEG_SWIFT_SNEAK_SLOWDOWN.get() * swiftSneak) : 0.0);

        int soulSpeed = level(player.getItemBySlot(EquipmentSlot.FEET), "soul_speed");
        boolean onSoulBlock = soulSpeed > 0 && player.onGround()
                && player.level().getBlockState(player.getBlockPosBelowThatAffectsMyMovement())
                .is(BlockTags.SOUL_SPEED_BLOCKS);
        setModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), SOUL_SPEED_MODIFIER_ID,
                onSoulBlock ? -Math.min(0.9, FunkysConfig.NEG_SOUL_SPEED_SLOWDOWN.get() * soulSpeed) : 0.0);
    }

    /** Applies a multiplier to the attribute, or takes it off when it's 0. */
    private static void setModifier(@Nullable AttributeInstance attribute, ResourceLocation id, double amount) {
        if (attribute == null) return;
        AttributeModifier current = attribute.getModifier(id);
        if (amount == 0.0) {
            if (current != null) attribute.removeModifier(id);
        } else if (current == null || current.amount() != amount) {
            attribute.addOrUpdateTransientModifier(
                    new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    // ---------------------------------------------------------------- Breach, Density, Multishot

    /** Negative Breach: the target's armor works 15% better per level against your hits (Breach makes it 15% worse). */
    @SubscribeEvent
    public void onIncomingDamageBreach(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker)
                || event.getSource().getDirectEntity() != attacker) return;
        int breach = level(attacker.getMainHandItem(), "breach");
        if (breach <= 0) return;
        float factor = 1.0F + FunkysConfig.NEG_BREACH_ARMOR.get() * breach;
        event.getContainer().addModifier(net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction.ARMOR,
                (container, reduction) -> Math.min(container.getNewDamage(), reduction * factor));
    }

    /**
     * Negative Density: a smash attack does 0.5 less damage per block fallen per level (Density adds that much),
     * taking at most the smash's own bonus away, never the mace's base damage.
     */
    @SubscribeEvent
    public void onIncomingDamageDensity(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker)
                || event.getSource().getDirectEntity() != attacker) return;
        ItemStack mace = attacker.getMainHandItem();
        if (!(mace.getItem() instanceof net.minecraft.world.item.MaceItem)
                || !net.minecraft.world.item.MaceItem.canSmashAttack(attacker)) return;
        int density = level(mace, "density");
        if (density <= 0) return;
        float fall = attacker.fallDistance;
        // The smash's own bonus, as MaceItem works it out
        float smashBonus = fall <= 3.0F ? 4.0F * fall : fall <= 8.0F ? 12.0F + 2.0F * (fall - 3.0F) : 22.0F + fall - 8.0F;
        float lost = Math.min(smashBonus, FunkysConfig.NEG_DENSITY_DAMAGE.get() * density * fall);
        event.setAmount(Math.max(0.0F, event.getAmount() - lost));
    }

    /** Negative Multishot: each arrow a crossbow fires has a 25% chance per level to misfire, wasting it. */
    @SubscribeEvent
    public void onArrowFired(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || event.getLevel().isClientSide()
                || !(event.getEntity() instanceof AbstractArrow arrow)
                || !(arrow.getOwner() instanceof LivingEntity shooter)) return;
        ItemStack crossbow = arrow.getWeaponItem();
        if (crossbow == null || !(crossbow.getItem() instanceof net.minecraft.world.item.CrossbowItem)) return;
        if (!roll(shooter, level(crossbow, "multishot"), FunkysConfig.NEG_MULTISHOT_CHANCE.get())) return;
        event.setCanceled(true);
        event.getLevel().playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(),
                SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.8F, 1.2F);
        if (event.getLevel() instanceof ServerLevel level) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, arrow.getX(), arrow.getY(), arrow.getZ(),
                    6, 0.1, 0.1, 0.1, 0.01);
        }
    }
}
