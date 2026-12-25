package net.funky_nightshade.funkysenchants;

import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.food.Foods;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** The passive traits of every {@link MobEssence}. The ability keybind is handled in {@link MobEssenceAbilities}. */
public final class MobEssenceEffects {
    private static final ResourceLocation HEALTH_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "mob_essence_health");
    private static final int WITHER_TICKS = 200;
    private static final int FIGHT_OR_FLIGHT_TICKS = 5 * 20;
    private static final float POSITIVE_EFFECT_SCALE = 1.25F;
    private static final float NEGATIVE_EFFECT_SCALE = 0.75F;
    // Long enough that Night Vision never reaches its flickering last 10 seconds before the next refresh
    private static final int EFFECT_TICKS = 400;
    private static final int EFFECT_REFRESH_AT = 300;
    private static final List<Holder<MobEffect>> ESSENCE_EFFECTS = List.of(
            MobEffects.SLOW_FALLING, MobEffects.NIGHT_VISION, MobEffects.MOVEMENT_SLOWDOWN, MobEffects.DOLPHINS_GRACE);

    /** Set while a heal an essence allows is running, so the diet-only heal block lets it through. */
    private static boolean allowingHeal;
    private static final Map<Player, Integer> AIR_BEFORE_TICK = new WeakHashMap<>();
    private static final int AIR_REFILL_PER_TICK = 4;
    private static final double TENDRIL_VIEW_RANGE = 64.0;
    /** How long the essence tendrils take to reach the player; the capture completes as the last one lands. */
    private static final int TENDRIL_MIN_TICKS = 22;
    private static final int TENDRIL_EXTRA_TICKS = 8;
    private record PendingCapture(MobEssence essence, long completeAt) {}
    private static final Map<java.util.UUID, PendingCapture> PENDING_CAPTURES = new java.util.HashMap<>();
    private static final int MILK_COOLDOWN_TICKS = 100;
    // Stops holding use on a just-emptied bucket from refilling it straight away
    private static final int MILK_AFTER_DRINK_TICKS = 20;
    private static final Map<java.util.UUID, Long> MILK_READY_AT = new java.util.HashMap<>();
    /** Ticks until each Chicken player's next egg, counted down like a chicken's own egg timer. */
    private static final Map<Player, Integer> EGG_TIME = new WeakHashMap<>();

    MobEssenceEffects() {}

    // ---------------------------------------------------------------- ticking

    @SubscribeEvent
    public void onPlayerTickPre(PlayerTickEvent.Pre event) {
        Player player = event.getEntity();
        if (essenceBreathesWater(player)) AIR_BEFORE_TICK.put(player, player.getAirSupply());
        // Runs on both sides since the client moves the player
        if (MobEssence.is(player, MobEssence.STRIDER)) floatStrider(player);
    }

    /**
     * Strider: rises back to the surface after sinking into lava, the same way a real Strider does. Once on top,
     * standing on lava (from the LivingEntity mixin) holds them there.
     */
    private static void floatStrider(Player player) {
        if (!player.isInLava() || player.isSpectator() || player.getAbilities().flying) return;
        BlockPos feet = player.blockPosition();
        boolean atSurface = CollisionContext.of(player).isAbove(LiquidBlock.STABLE_SHAPE, feet, true)
                && !player.level().getFluidState(feet.above()).is(FluidTags.LAVA);
        if (atSurface) return;
        player.setDeltaMovement(player.getDeltaMovement().scale(0.5).add(0.0, 0.05, 0.0));
        player.resetFallDistance();
    }

    @SubscribeEvent
    public void onPlayerTickPost(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        MobEssence essence = MobEssence.of(player);

        // Runs on both sides so the client's air bubbles don't fight the server's
        if (essenceBreathesWater(player)) tickWaterBreathing(player);
        else AIR_BEFORE_TICK.remove(player);

        if (player.level().isClientSide) return;
        tickPendingCapture(player);
        essence = MobEssence.of(player);
        updateMaxHealth(player, essence);
        updateEffects(player, essence);
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            StriderHeat.tick(serverPlayer, essence == MobEssence.STRIDER);
        }
        if (essence != MobEssence.SHULKER) ShulkerStacking.enforceNormalLimits(player);
        if (essence == null) return;

        if (essence.burnsInSunlight()) tickSunBurn(player);
        if (essence == MobEssence.STRIDER) tickStrider(player);
        if (essence == MobEssence.CHICKEN) tickEggLaying(player);
        else EGG_TIME.remove(player);
    }

    /** Chicken: lays an egg every 5 to 10 minutes, on the same timer and with the same sound as a real chicken. */
    private static void tickEggLaying(Player player) {
        if (player.isSpectator()) return;
        int eggTime = EGG_TIME.computeIfAbsent(player, p -> nextEggTime(p)) - 1;
        if (eggTime <= 0) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHICKEN_EGG,
                    player.getSoundSource(), 1.0F,
                    (player.getRandom().nextFloat() - player.getRandom().nextFloat()) * 0.2F + 1.0F);
            player.spawnAtLocation(Items.EGG);
            player.gameEvent(net.minecraft.world.level.gameevent.GameEvent.ENTITY_PLACE);
            eggTime = nextEggTime(player);
        }
        EGG_TIME.put(player, eggTime);
    }

    private static int nextEggTime(Player player) {
        return player.getRandom().nextInt(6000) + 6000;
    }

    private static boolean essenceBreathesWater(Player player) {
        MobEssence essence = MobEssence.of(player);
        return essence != null && essence.breathesWater() && !player.hasEffect(MobEffects.WATER_BREATHING)
                && !player.getAbilities().invulnerable;
    }

    /** Guardian and Squid: breathe in water, run out of air on land like a fish. */
    private static void tickWaterBreathing(Player player) {
        int before = AIR_BEFORE_TICK.getOrDefault(player, player.getAirSupply());
        if (player.isEyeInFluid(FluidTags.WATER)) {
            // Bubbles come back gradually, at the rate a normal player's do on land
            player.setAirSupply(Math.min(player.getMaxAirSupply(), Math.max(0, before) + AIR_REFILL_PER_TICK));
            return;
        }
        int air = before - 1;
        if (air <= -20) {
            air = 0;
            if (!player.level().isClientSide) player.hurt(player.damageSources().drown(), 2.0F);
        }
        player.setAirSupply(air);
    }

    private static void updateMaxHealth(Player player, @Nullable MobEssence essence) {
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth == null) return;
        int target = essence == null ? 0 : essence.maxHealth();
        AttributeModifier current = maxHealth.getModifier(HEALTH_MODIFIER_ID);
        if (target == 0) {
            if (current != null) maxHealth.removeModifier(HEALTH_MODIFIER_ID);
            return;
        }
        // Offsets the player's base 20 so the result is the mob's health
        double amount = target - maxHealth.getBaseValue();
        if (current == null || current.amount() != amount) {
            maxHealth.addOrReplacePermanentModifier(
                    new AttributeModifier(HEALTH_MODIFIER_ID, amount, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    private static void updateEffects(Player player, @Nullable MobEssence essence) {
        for (Holder<MobEffect> effect : ESSENCE_EFFECTS) {
            int amplifier = essence == null ? -1 : wantedAmplifier(player, essence, effect);
            MobEffectInstance active = player.getEffect(effect);
            // Hidden ambient effects of at most our duration are ones this class applied
            boolean ours = active != null && active.isAmbient() && !active.isVisible()
                    && active.getDuration() <= EFFECT_TICKS;
            if (amplifier >= 0) {
                if (ours && active.getAmplifier() != amplifier) {
                    // A weaker effect can't replace a stronger one, so clear ours first
                    player.removeEffect(effect);
                    active = null;
                }
                if (active == null || ours && active.getDuration() < EFFECT_REFRESH_AT) {
                    player.addEffect(new MobEffectInstance(effect, EFFECT_TICKS, amplifier, true, false, true));
                }
            } else if (ours) {
                player.removeEffect(effect);
            }
        }
    }

    /** The level of an essence's permanent effect (0 is level I), or -1 when it shouldn't have it right now. */
    private static int wantedAmplifier(Player player, MobEssence essence, Holder<MobEffect> effect) {
        if (effect == MobEffects.SLOW_FALLING) return essence == MobEssence.CHICKEN ? 0 : -1;
        if (effect == MobEffects.NIGHT_VISION) return essence == MobEssence.SPIDER ? 0 : -1;
        if (effect == MobEffects.DOLPHINS_GRACE) return essence == MobEssence.DOLPHIN && player.isInWater() ? 0 : -1;
        if (effect == MobEffects.MOVEMENT_SLOWDOWN) {
            return switch (essence) {
                case IRON_GOLEM -> 1;
                case STRIDER -> player.isInLava() ? -1 : 0;
                case DOLPHIN -> player.isInWater() ? -1 : 0;
                default -> -1;
            };
        }
        return -1;
    }

    /** Same odds as a zombie or skeleton catching fire. A helmet blocks it and takes the damage instead. */
    private static void tickSunBurn(Player player) {
        Level level = player.level();
        if (!level.isDay() || player.isCreative() || player.isSpectator()) return;
        float brightness = player.getLightLevelDependentMagicValue();
        BlockPos eyes = BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
        boolean exposed = player.isInWaterRainOrBubble() || player.isInPowderSnow || player.wasInPowderSnow;
        if (brightness <= 0.5F || exposed || !level.canSeeSky(eyes)
                || player.getRandom().nextFloat() * 30.0F >= (brightness - 0.4F) * 2.0F) return;

        ItemStack helmet = player.getItemBySlot(EquipmentSlot.HEAD);
        if (!helmet.isEmpty()) {
            if (helmet.isDamageableItem()) {
                helmet.hurtAndBreak(player.getRandom().nextInt(2), player, EquipmentSlot.HEAD);
            }
            return;
        }
        player.igniteForSeconds(8.0F);
    }

    /** Half a heart of freeze damage every 3 seconds once a Strider player is fully frozen. */
    private static final int STRIDER_FREEZE_DAMAGE_INTERVAL = 3 * 20;

    /** Cold and slow out of lava, and slowly freezing outside the Nether like in powder snow, which starts hurting
     * once it's fully set in. Fire can't take hold until the heat tolerance ({@link StriderHeat}) runs out. */
    private static void tickStrider(Player player) {
        boolean burning = player.isOnFire();
        if (burning && StriderHeat.isProtected(player)) player.clearFire();
        // Fire and lava keep it warm anywhere, so it thaws instead of freezing
        boolean inFire = burning || player.level().getBlockStatesIfLoaded(player.getBoundingBox().deflate(1.0E-6))
                .anyMatch(state -> state.is(net.minecraft.tags.BlockTags.FIRE));
        if (player.isInLava() || inFire || !player.canFreeze()|| player.isCreative() || player.isSpectator()) return;
        if (player.level().dimension() == Level.NETHER) return;
        // Vanilla thaws 2 ticks every tick out of powder snow, so this nets +1 like standing in it
        player.setTicksFrozen(Math.min(player.getTicksRequiredToFreeze(), player.getTicksFrozen() + 3));
        // Vanilla's own freeze damage never fires: its thaw drops the counter just under full before it checks
        if (player.isFullyFrozen() && player.tickCount % STRIDER_FREEZE_DAMAGE_INTERVAL == 0) {
            player.hurt(player.damageSources().freeze(), 1.0F);
        }
    }

    // ---------------------------------------------------------------- damage

    @SubscribeEvent
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        DamageSource source = event.getSource();
        if (MobEssence.is(event.getEntity(), MobEssence.STRIDER) && source.is(DamageTypeTags.IS_FIRE)
                && event.getEntity() instanceof Player strider) {
            StriderHeat.noteFireDamage(strider, source);
            // Once the heat tolerance runs out, fire and lava hurt like normal until it recharges
            if (StriderHeat.isProtected(strider)) {
                event.setCanceled(true);
                return;
            }
        }

        if (!(source.getEntity() instanceof Player attacker)) return;
        MobEssence essence = MobEssence.of(attacker);
        if (essence == null) return;
        boolean boosted = switch (essence) {
            case ZOMBIE -> isMelee(source, attacker);
            case SKELETON -> firedFrom(source) instanceof BowItem;
            case PILLAGER -> firedFrom(source) instanceof CrossbowItem;
            default -> false;
        };
        if (boosted) event.setAmount(event.getAmount() * FunkysConfig.TUNING_MOB_ESSENCE_DAMAGE_BONUS.get());
    }

    @SubscribeEvent
    public void onDamageDealt(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        if (event.getEntity() instanceof Player victim && !victim.level().isClientSide
                && event.getNewDamage() > 0.0F && MobEssence.is(victim, MobEssence.FOX)) {
            fightOrFlight(victim);
        }
        if (!(source.getEntity() instanceof Player attacker) || attacker.level().isClientSide) return;
        if (MobEssence.is(attacker, MobEssence.WITHER_SKELETON) && isMelee(source, attacker)
                && attacker.getRandom().nextFloat() < FunkysConfig.TUNING_MOB_ESSENCE_WITHER_CHANCE.get()) {
            event.getEntity().addEffect(new MobEffectInstance(MobEffects.WITHER, WITHER_TICKS), attacker);
        }
    }

    /** Fox: half the time taking damage gives Strength or Speed (equally likely) for 5 seconds. */
    private static void fightOrFlight(Player player) {
        if (player.getRandom().nextFloat() >= FunkysConfig.TUNING_MOB_ESSENCE_FIGHT_OR_FLIGHT_CHANCE.get()) return;
        Holder<MobEffect> effect = player.getRandom().nextBoolean() ? MobEffects.DAMAGE_BOOST : MobEffects.MOVEMENT_SPEED;
        player.addEffect(new MobEffectInstance(effect, FIGHT_OR_FLIGHT_TICKS));
    }

    private static boolean isMelee(DamageSource source, Player attacker) {
        return source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() == attacker;
    }

    @Nullable
    private static Item firedFrom(DamageSource source) {
        if (!(source.getDirectEntity() instanceof AbstractArrow arrow)) return null;
        ItemStack weapon = arrow.getWeaponItem();
        return weapon == null ? null : weapon.getItem();
    }

    // ---------------------------------------------------------------- healing and food

    /** Shulker: hunger drains twice as fast. Applied through PlayerMixin and FoodDataMixin. */
    public static float scaleExhaustion(Player player, float exhaustion) {
        return MobEssence.is(player, MobEssence.SHULKER) ? exhaustion * 2.0F : exhaustion;
    }

    @SubscribeEvent
    public void onHeal(LivingHealEvent event) {
        MobEssence essence = MobEssence.of(event.getEntity());
        if (essence != null && essence.healsOnlyFromDiet() && !allowingHeal) event.setCanceled(true);
    }

    /** Runs {@code heal} with the diet-only heal block lifted. */
    public static void allowHeal(Runnable heal) {
        boolean previous = allowingHeal;
        allowingHeal = true;
        try {
            heal.run();
        } finally {
            allowingHeal = previous;
        }
    }

    public static void setAllowingHeal(boolean allowing) {
        allowingHeal = allowing;
    }

    /**
     * Bones, iron, nether fungi and common stones become food so the Skeleton, Iron Golem, Strider and Silverfish essences have something
     * to eat. Everyone else is stopped from eating them in {@link #onStartEating}. The values here don't matter:
     * {@link #dietFoodProperties} gives them steak's nutrition when an essence eats them.
     */
    static void makeEssenceFoodsEdible(ModifyDefaultComponentsEvent event) {
        FoodProperties food = Foods.COOKED_BEEF;
        event.modify(Items.BONE, builder -> builder.set(DataComponents.FOOD, food));
        event.modify(Items.IRON_INGOT, builder -> builder.set(DataComponents.FOOD, food));
        event.modify(Items.IRON_NUGGET, builder -> builder.set(DataComponents.FOOD, food));
        event.modify(Items.RAW_IRON, builder -> builder.set(DataComponents.FOOD, food));
        event.modify(Items.ENDER_PEARL, builder -> builder.set(DataComponents.FOOD, food));
        event.modify(Items.CRIMSON_FUNGUS, builder -> builder.set(DataComponents.FOOD, food));
        event.modify(Items.WARPED_FUNGUS, builder -> builder.set(DataComponents.FOOD, food));
        for (Item stone : MobEssence.STONES) {
            event.modify(stone, builder -> builder.set(DataComponents.FOOD, food));
        }
        for (Item ingredient : MobEssence.WITCH_INGREDIENTS) {
            event.modify(ingredient, builder -> builder.set(DataComponents.FOOD, food));
        }
    }

    /**
     * An essence's own specific food (bones, raw fish, iron and so on) fills the food bar as much as steak, except
     * iron nuggets and raw iron, which give an Iron Golem essence 1 and 2 hunger points, and stone, which gives
     * a Silverfish essence 1.
     * Called from a mixin on {@code Player.eat}; keeps the food's own effects and leftover container.
     */
    public static FoodProperties dietFoodProperties(Player player, ItemStack stack, FoodProperties food) {
        MobEssence essence = MobEssence.of(player);
        if (essence == null || !essence.isDietFood(stack)) return food;
        FoodProperties steak = Foods.COOKED_BEEF;
        int nutrition = stack.is(Items.IRON_NUGGET) || MobEssence.isStone(stack) ? 1 : stack.is(Items.RAW_IRON) ? 2 : steak.nutrition();
        // Saturation in the same proportion to nutrition as steak's
        float saturation = steak.saturation() * nutrition / steak.nutrition();
        return new FoodProperties(nutrition, saturation, food.canAlwaysEat(), food.eatSeconds(),
                food.usingConvertsTo(), food.effects());
    }

    @SubscribeEvent
    public void onStartEating(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof Player player)) return;
        ItemStack stack = event.getItem();
        if (stack.getFoodProperties(player) == null) return;
        MobEssence essence = MobEssence.of(player);
        boolean allowed = essence == null ? !MobEssence.isEssenceOnlyFood(stack) : essence.canEat(stack);
        if (!allowed) event.setCanceled(true);
    }

    // Drinking milk (or eating stew) leaves an empty bucket (or bowl) in hand, which shouldn't refill the moment use is
    // held again
    @SubscribeEvent
    public void onFinishDrinking(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) return;
        boolean milk = event.getItem().is(Items.MILK_BUCKET) && MobEssence.is(player, MobEssence.COW);
        boolean stew = event.getItem().is(Items.MUSHROOM_STEW) && MobEssence.is(player, MobEssence.MOOSHROOM);
        if (!milk && !stew) return;
        long delayed = player.level().getGameTime() + MILK_AFTER_DRINK_TICKS;
        MILK_READY_AT.merge(player.getUUID(), delayed, Math::max);
    }

    @SubscribeEvent
    public void onEffectApplicable(MobEffectEvent.Applicable event) {
        Holder<MobEffect> effect = event.getEffectInstance().getEffect();
        MobEssence essence = MobEssence.of(event.getEntity());
        // Zombies don't mind rotten flesh, and iron golems can't regenerate
        if (effect == MobEffects.HUNGER && essence == MobEssence.ZOMBIE
                || effect == MobEffects.REGENERATION && essence == MobEssence.IRON_GOLEM) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    // ---------------------------------------------------------------- capturing an essence

    /**
     * A blank Mob Essence installed in the killer's chestplate captures the essence of a creature it kills, once
     * the tendrils carrying it reach the player. Kills that don't map to one of the essence creatures, or that
     * happen while a capture is already on its way, leave it alone.
     */
    @SubscribeEvent
    public void onCreatureKilled(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof Player player)
                || !(player.level() instanceof ServerLevel level)
                // Summons and Curse of Duplication copies are copies, with no essence of their own to give
                || SummonerEffect.isSummon(event.getEntity())
                || CurseOfDuplicationEffect.isDuplicate(event.getEntity())) return;
        MobEssence essence = MobEssence.fromEntity(event.getEntity().getType());
        if (essence == null || PENDING_CAPTURES.containsKey(player.getUUID())
                || findBlankEssence(player.getItemBySlot(EquipmentSlot.CHEST)) < 0) return;

        LivingEntity victim = event.getEntity();
        // The essence escaping the mob; the client plays the rest as the tendrils land
        level.playSound(null, victim.getX(), victim.getY(0.5), victim.getZ(),
                SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 2.0F, 0.8F);
        level.playSound(null, victim.getX(), victim.getY(0.5), victim.getZ(),
                SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 1.0F, 1.2F);
        int tendrils = 2 + player.getRandom().nextInt(4); // 2 to 5
        int duration = TENDRIL_MIN_TICKS + player.getRandom().nextInt(TENDRIL_EXTRA_TICKS);
        PacketDistributor.sendToPlayersNear(level, null, victim.getX(), victim.getY(0.5), victim.getZ(),
                TENDRIL_VIEW_RANGE, new EssenceCapturePayload(victim.getX(), victim.getY(0.5), victim.getZ(),
                        player.getId(), tendrils, duration));
        PENDING_CAPTURES.put(player.getUUID(), new PendingCapture(essence, level.getGameTime() + duration));
    }

    /** Captures a pending essence once its last tendril has landed, if the blank is still being worn. */
    private static void tickPendingCapture(Player player) {
        PendingCapture pending = PENDING_CAPTURES.get(player.getUUID());
        if (pending == null || player.level().getGameTime() < pending.completeAt()) return;
        PENDING_CAPTURES.remove(player.getUUID());

        ItemStack chestplate = player.getItemBySlot(EquipmentSlot.CHEST);
        int slot = findBlankEssence(chestplate);
        if (slot < 0) return;
        List<ItemStack> mods = ModdedGear.installedMods(chestplate);
        mods.get(slot).set(FunkysEnchants.MOB_ESSENCE.get(), pending.essence());
        chestplate.set(FunkysEnchants.INSTALLED_MODS.get(), ItemContainerContents.fromItems(mods));
        player.displayClientMessage(Component.translatable("message.funkysenchants.mob_essence_captured",
                Component.translatable(pending.essence().translationKey())), true);
    }

    private static int findBlankEssence(ItemStack chestplate) {
        List<ItemStack> mods = ModdedGear.installedMods(chestplate);
        for (int slot = 0; slot < mods.size(); slot++) {
            if (MobEssence.isBlank(mods.get(slot))) return slot;
        }
        return -1;
    }

    /** Shows which creature an installed Mob Essence holds (or that it's empty) in the gear's enchantment list. */
    @SubscribeEvent
    public void onTooltip(ItemTooltipEvent event) {
        ItemStack gear = event.getItemStack();
        Component creature = null;
        for (ItemStack mod : ModdedGear.installedMods(gear)) {
            MobEssence essence = mod.get(FunkysEnchants.MOB_ESSENCE.get());
            if (essence != null) {
                creature = Component.translatable(essence.translationKey());
                break;
            }
            if (MobEssence.isBlank(mod)) {
                creature = Component.translatable("mob_essence.funkysenchants.empty");
                break;
            }
        }
        if (creature == null) return;
        String enchantmentName = Component.translatable("enchantment.funkysenchants.mob_essence").getString();
        List<Component> tooltip = event.getToolTip();
        for (int i = 0; i < tooltip.size(); i++) {
            if (!tooltip.get(i).getString().equals(enchantmentName)) continue;
            tooltip.set(i, Component.translatable("item.funkysenchants.mob_essence", creature)
                    .withStyle(tooltip.get(i).getStyle()));
            return;
        }
    }

    /** Witch: good effects last 25% longer, bad ones 25% shorter. Called from a mixin on every effect added. */
    public static MobEffectInstance adjustEffect(LivingEntity entity, MobEffectInstance instance) {
        if (instance.isInfiniteDuration() || instance.isAmbient() || instance.getEffect().value().isInstantenous()
                || !MobEssence.is(entity, MobEssence.WITCH)) return instance;
        MobEffectCategory category = instance.getEffect().value().getCategory();
        float scale = category == MobEffectCategory.BENEFICIAL ? POSITIVE_EFFECT_SCALE
                : category == MobEffectCategory.HARMFUL ? NEGATIVE_EFFECT_SCALE : 1.0F;
        if (scale == 1.0F) return instance;
        return new MobEffectInstance(instance.getEffect(), Math.max(1, Math.round(instance.getDuration() * scale)),
                instance.getAmplifier(), instance.isAmbient(), instance.isVisible(), instance.showIcon());
    }

    // ---------------------------------------------------------------- interactions

    @SubscribeEvent
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        ItemStack held = event.getItemStack();
        MobEssence essence = MobEssence.of(player);
        boolean milking = essence == MobEssence.COW && held.is(Items.BUCKET) && !isAimingAtFluid(player);
        boolean stewing = essence == MobEssence.MOOSHROOM && held.is(Items.BOWL);
        if (milking || stewing) {
            // Only the server knows the cooldown; the client just sends the use and gets the milk or stew synced back
            if (player.level().isClientSide) return;
            long now = player.level().getGameTime();
            long readyAt = MILK_READY_AT.getOrDefault(player.getUUID(), 0L);
            // Still refilling: nothing happens
            if (now < readyAt) return;
            MILK_READY_AT.put(player.getUUID(), now + MILK_COOLDOWN_TICKS);
            if (milking) fill(event, player, held, new ItemStack(Items.MILK_BUCKET), SoundEvents.COW_MILK);
            else fill(event, player, held, new ItemStack(Items.MUSHROOM_STEW), SoundEvents.MOOSHROOM_MILK);
        } else if (essence == MobEssence.ENDERMAN && held.is(Items.ENDER_PEARL) && player.canEat(false)) {
            // Ender pearls throw themselves on use, so eating has to be started here. With a full food bar the
            // pearl is thrown as normal.
            player.startUsingItem(event.getHand());
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
        }
    }

    /** Enderman: chorus fruit is food, not a way to teleport. */
    @SubscribeEvent
    public void onChorusFruitTeleport(EntityTeleportEvent.ChorusFruit event) {
        MobEssence essence = MobEssence.of(event.getEntityLiving());
        if (essence == MobEssence.ENDERMAN || essence == MobEssence.SHULKER) event.setCanceled(true);
    }

    private static void fill(PlayerInteractEvent.RightClickItem event, Player player, ItemStack held,
                             ItemStack filled, net.minecraft.sounds.SoundEvent sound) {
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(player.level().isClientSide));
        player.playSound(sound, 1.0F, 1.0F);
        if (!player.level().isClientSide) {
            player.setItemInHand(event.getHand(), ItemUtils.createFilledResult(held, player, filled));
            // Always send the inventory back: straight after eating (or drinking) the client has already turned the
            // stew into a bowl itself, but the server may not have sent that yet, so it would think the client still
            // has stew and send nothing, leaving the client showing an empty bowl
            player.inventoryMenu.sendAllDataToRemote();
        }
    }

    // An empty bucket still scoops up water and lava as normal
    private static boolean isAimingAtFluid(Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1.0F).scale(player.blockInteractionRange()));
        BlockHitResult hit = player.level().clip(new ClipContext(
                eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, player));
        return hit.getType() == HitResult.Type.BLOCK
                && !player.level().getFluidState(hit.getBlockPos()).isEmpty();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onVillagerInteract(PlayerInteractEvent.EntityInteract event) {
        refuseIfBanned(event, event.getTarget());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onVillagerInteractAt(PlayerInteractEvent.EntityInteractSpecific event) {
        refuseIfBanned(event, event.getTarget());
    }

    private static void refuseIfBanned(PlayerInteractEvent event, net.minecraft.world.entity.Entity target) {
        MobEssence essence = MobEssence.of(event.getEntity());
        if (!(target instanceof Villager villager)
                || essence != MobEssence.PILLAGER && essence != MobEssence.WITCH) return;
        if (event instanceof PlayerInteractEvent.EntityInteract interact) {
            interact.setCanceled(true);
            interact.setCancellationResult(InteractionResult.SUCCESS);
        } else if (event instanceof PlayerInteractEvent.EntityInteractSpecific interact) {
            interact.setCanceled(true);
            interact.setCancellationResult(InteractionResult.SUCCESS);
        }
        TaintedModEffects.refuseVillager(villager);
    }

    // ---------------------------------------------------------------- gold durability

    /**
     * Piglin: gold gear wears down at the rate of its iron counterpart, by only letting through the share of
     * damage that keeps their effective durability equal.
     */
    public static int adjustDurabilityDamage(ItemStack stack, int damage, @Nullable LivingEntity holder) {
        if (damage <= 0 || holder == null || !MobEssence.is(holder, MobEssence.PIGLIN)) return damage;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!id.getNamespace().equals("minecraft") || !id.getPath().startsWith("golden_")) return damage;
        Item iron = BuiltInRegistries.ITEM.get(
                ResourceLocation.withDefaultNamespace("iron_" + id.getPath().substring("golden_".length())));
        int ironDurability = new ItemStack(iron).getMaxDamage();
        if (iron == Items.AIR || ironDurability <= stack.getMaxDamage()) return damage;

        float keepChance = (float) stack.getMaxDamage() / ironDurability;
        int kept = 0;
        for (int i = 0; i < damage; i++) {
            if (holder.getRandom().nextFloat() < keepChance) kept++;
        }
        return kept;
    }

    static void playAbilitySound(ServerLevel level, Player player, net.minecraft.sounds.SoundEvent sound) {
        level.playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 1.0F, 1.0F);
    }

    /** Skeletons run from Wolf Essence wearers the same way they run from wolves. */
    @SubscribeEvent
    public void onSkeletonJoin(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()
                || !(event.getEntity() instanceof net.minecraft.world.entity.monster.AbstractSkeleton skeleton)) return;
        skeleton.goalSelector.addGoal(3, new net.minecraft.world.entity.ai.goal.AvoidEntityGoal<>(skeleton,
                Player.class, 6.0F, 1.0, 1.2, entity -> MobEssence.is(entity, MobEssence.WOLF)));
    }
}
