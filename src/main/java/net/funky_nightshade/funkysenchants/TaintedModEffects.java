package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.ai.CatAuraGoal;
import net.funky_nightshade.funkysenchants.ai.EnderEyesAggroGoal;
import net.funky_nightshade.funkysenchants.ai.TranslationAggroGoal;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.gui.EnchantmentLevelText;
import net.minecraft.ChatFormatting;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.living.EnderManAngerEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.List;

public final class TaintedModEffects {
    @SubscribeEvent
    public void onCreeperJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof Creeper creeper && !event.getLevel().isClientSide) {
            creeper.goalSelector.addGoal(1, new CatAuraGoal(creeper));
        }
        if (event.getEntity() instanceof EnderMan enderman && !event.getLevel().isClientSide) {
            enderman.targetSelector.addGoal(0, new EnderEyesAggroGoal(enderman));
        }
        if (event.getEntity() instanceof IronGolem ironGolem && !event.getLevel().isClientSide) {
            ironGolem.targetSelector.addGoal(0, new TranslationAggroGoal(ironGolem));
        }
        if (event.getEntity() instanceof SnowGolem snowGolem && !event.getLevel().isClientSide) {
            snowGolem.targetSelector.addGoal(0, new TranslationAggroGoal(snowGolem));
        }
    }

    @SubscribeEvent
    public void onEndermanAnger(EnderManAngerEvent event) {
        if (event.getEntity().level().isClientSide) return;
        ItemStack helmet = event.getPlayer().getItemBySlot(EquipmentSlot.HEAD);
        ModdedGear.EnderEyesLevels levels = ModdedGear.enderEyesLevels(helmet);
        if (levels.positiveLevel() > 0 && levels.negativeLevel() == 0) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onTranslationTrade(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        ItemStack helmet = player.getItemBySlot(EquipmentSlot.HEAD);
        if (event.getTarget() instanceof Villager
                && ModdedGear.hasNegativeTranslation(helmet)) {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            refuseVillager((Villager) event.getTarget());
            return;
        }
        if (event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        if (!ModdedGear.hasTranslation(helmet)
                || (!(event.getTarget() instanceof Piglin) && !(event.getTarget() instanceof Witch))) return;
        // Holding a Conscription helmet, the right-click is for putting it on the piglin (ConscriptionEffect)
        if (ConscriptionEffect.hasMod(player.getMainHandItem())
                && player.getMainHandItem().is(net.minecraft.tags.ItemTags.HEAD_ARMOR)) return;
        // Baby piglins don't trade; the interaction is left to vanilla
        if (event.getTarget() instanceof Piglin piglin && piglin.isBaby()) return;
        LivingEntity trader = (LivingEntity) event.getTarget();

        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.CONSUME);
        if (player.level().isClientSide || isTranslationHostileTo(trader, player)) return;

        TranslationMerchant merchant = new TranslationMerchant(trader);
        merchant.setTradingPlayer(player);
        merchant.openTradingScreen(player, event.getTarget().getDisplayName(), 1);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onVillagerTradeAt(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getTarget() instanceof Villager
                && ModdedGear.hasNegativeTranslation(
                        event.getEntity().getItemBySlot(EquipmentSlot.HEAD))) {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            refuseVillager((Villager) event.getTarget());
        }
    }

    static void refuseVillager(Villager villager) {
        if (villager.level().isClientSide) return;
        villager.setUnhappyCounter(40);
        villager.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 1.0F, 1.0F);
        villager.level().broadcastEntityEvent(villager, (byte) 13);
    }

    @SubscribeEvent
    public void onPiglinTargetWearer(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Piglin || event.getEntity() instanceof Witch)
                || !(event.getNewAboutToBeSetTarget() instanceof Player target)) return;
        LivingEntity mob = (LivingEntity) event.getEntity();
        boolean damagedByTarget = mob instanceof Witch witch && witch.getLastHurtByMob() == target;
        if (wearsTranslation(target) && !isTranslationHostileTo(mob, target) && !damagedByTarget) {
            event.setNewAboutToBeSetTarget(null);
        }
    }

    private static boolean isTranslationHostileTo(LivingEntity mob, Player player) {
        if (mob instanceof Mob creature && creature.getTarget() == player) return true;
        if (mob instanceof Piglin piglin) {
            return piglin.getBrain().getMemory(MemoryModuleType.ANGRY_AT)
                            .filter(player.getUUID()::equals).isPresent()
                    || piglin.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET)
                            .filter(target -> target == player).isPresent()
                    || piglin.getBrain().getMemory(MemoryModuleType.HURT_BY_ENTITY)
                            .filter(attacker -> attacker == player).isPresent();
        }
        return false;
    }

    private static boolean wearsTranslation(Player player) {
        return ModdedGear.hasTranslation(player.getItemBySlot(EquipmentSlot.HEAD));
    }

    /** A melee hit whose knockback pulls instead: every knockback the target takes this tick is reversed. */
    private static final class Pull {
        final long tick;
        final int level;
        final LivingEntity attacker;
        boolean strengthAdded;

        Pull(long tick, int level, LivingEntity attacker) {
            this.tick = tick;
            this.level = level;
            this.attacker = attacker;
        }
    }

    private static final java.util.Map<LivingEntity, Pull> PULLS = new java.util.WeakHashMap<>();

    /**
     * Negative Knockback (melee) and negative Punch (arrows): a hit pulls the target toward the attacker instead of
     * pushing it away, by as much as the positive enchantment of that level would push. The hit's own knockback and
     * any sprint knockback are aimed at the attacker too, so the pull isn't cancelled out.
     */
    @SubscribeEvent
    public void onKnockBack(LivingKnockBackEvent event) {
        LivingEntity target = event.getEntity();
        Pull pull = PULLS.get(target);
        if (pull == null || pull.tick != target.level().getGameTime()) return;
        // knockback() moves the target away from (ratioX, ratioZ), so pointing it from the attacker to the target pulls
        double towardX = target.getX() - pull.attacker.getX();
        double towardZ = target.getZ() - pull.attacker.getZ();
        if (towardX * towardX + towardZ * towardZ < 1.0E-4) return;
        event.setRatioX(towardX);
        event.setRatioZ(towardZ);
        if (!pull.strengthAdded) {
            pull.strengthAdded = true;
            event.setStrength(event.getStrength() + FunkysConfig.NEG_KNOCKBACK_PULL.get() * pull.level);
        }
    }


    @SubscribeEvent
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        DamageSource source = event.getSource();
        float damage = event.getAmount();
        LivingEntity attacker = source.getEntity() instanceof LivingEntity living ? living : null;
        if (attacker != null && !event.getEntity().level().isClientSide) {
            int pullLevel = 0;
            if (source.getDirectEntity() == attacker) {
                pullLevel = negativeLevel(attacker.getMainHandItem(), "knockback");
            } else if (source.getDirectEntity() instanceof AbstractArrow arrow && arrow.getWeaponItem() != null) {
                pullLevel = negativeLevel(arrow.getWeaponItem(), "punch");
            }
            if (pullLevel > 0) {
                PULLS.put(event.getEntity(),
                        new Pull(event.getEntity().level().getGameTime(), pullLevel, attacker));
            }
        }
        if (attacker != null) {
            ItemStack weapon = source.getDirectEntity() instanceof AbstractArrow arrow
                    ? arrow.getWeaponItem() : attacker.getMainHandItem();
            int sharpness = negativeLevel(weapon, "sharpness");
            int power = source.is(DamageTypeTags.IS_PROJECTILE) ? negativeLevel(weapon, "power") : 0;
            LivingEntity target = event.getEntity();
            int smite = target.getType().is(EntityTypeTags.SENSITIVE_TO_SMITE)
                    ? negativeLevel(weapon, "smite") : 0;
            int bane = target.getType().is(EntityTypeTags.SENSITIVE_TO_BANE_OF_ARTHROPODS)
                    ? negativeLevel(weapon, "bane_of_arthropods") : 0;
            int impaling = target.getType().is(EntityTypeTags.SENSITIVE_TO_IMPALING)
                    ? negativeLevel(weapon, "impaling") : 0;
            damage -= sharpness * FunkysConfig.NEG_SHARPNESS_DAMAGE.get() + power * FunkysConfig.NEG_POWER_DAMAGE.get()
                    + smite * FunkysConfig.NEG_SMITE_DAMAGE.get() + bane * FunkysConfig.NEG_BANE_DAMAGE.get()
                    + impaling * FunkysConfig.NEG_IMPALING_DAMAGE.get();

            int fireResistanceTicks = 0;
            if (source.getDirectEntity() instanceof AbstractArrow) {
                fireResistanceTicks = negativeLevel(weapon, "flame") * FunkysConfig.NEG_FLAME_RESISTANCE.get();
            } else if (source.getDirectEntity() == attacker) {
                fireResistanceTicks = negativeLevel(weapon, "fire_aspect") * FunkysConfig.NEG_FIRE_ASPECT_RESISTANCE.get();
            }
            if (fireResistanceTicks > 0) {
                event.getEntity().addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, fireResistanceTicks));
            }
        }

        if (source.is(DamageTypeTags.IS_DROWNING)) {
            int respirationPenalty = negativeLevel(event.getEntity().getItemBySlot(EquipmentSlot.HEAD), "respiration");
            damage += respirationPenalty * FunkysConfig.NEG_RESPIRATION_DAMAGE.get();
            // Negative Frost Walker drags the wearer under, which is how they ended up drowning
            int frostWalkerPenalty = negativeLevel(event.getEntity().getItemBySlot(EquipmentSlot.FEET), "frost_walker");
            if ((respirationPenalty > 0 || frostWalkerPenalty > 0) && event.getEntity() instanceof Player player) {
                ModAdvancements.markTaintedHarm(player);
            }
        }

        int protectionPenalty = 0;
        int featherFallingPenalty = 0;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (!slot.isArmor()) continue;
            ItemStack armor = event.getEntity().getItemBySlot(slot);
            protectionPenalty += negativeLevel(armor, "protection");
            if (source.is(DamageTypeTags.IS_FIRE)) {
                protectionPenalty += negativeLevel(armor, "fire_protection");
            }
            if (source.is(DamageTypeTags.IS_EXPLOSION)) {
                protectionPenalty += negativeLevel(armor, "blast_protection");
            }
            if (source.is(DamageTypeTags.IS_PROJECTILE)) {
                protectionPenalty += negativeLevel(armor, "projectile_protection");
            }
            if (source.is(DamageTypeTags.IS_FALL)) {
                featherFallingPenalty += negativeLevel(armor, "feather_falling");
            }
        }
        if ((protectionPenalty > 0 || featherFallingPenalty > 0) && event.getEntity() instanceof Player player) {
            ModAdvancements.markTaintedHarm(player);
        }
        damage *= 1.0F + protectionPenalty * FunkysConfig.NEG_PROTECTION_DAMAGE.get()
                + featherFallingPenalty * FunkysConfig.NEG_FEATHER_FALLING_DAMAGE.get();
        event.setAmount(Math.max(0.0F, damage));
    }

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) return;

        long gameTime = player.level().getGameTime();
        player.getInventory().items.forEach(stack -> tickTimedModStacks(stack, player.level().registryAccess(), gameTime));
        player.getInventory().armor.forEach(stack -> tickTimedModStacks(stack, player.level().registryAccess(), gameTime));
        player.getInventory().offhand.forEach(stack -> tickTimedModStacks(stack, player.level().registryAccess(), gameTime));

        if (player.isEyeInFluid(FluidTags.WATER)) {
            int respirationPenalty = negativeLevel(player.getItemBySlot(EquipmentSlot.HEAD), "respiration");
            if (respirationPenalty > 0 && player.getAirSupply() > 0) {
                player.setAirSupply(Math.max(0, player.getAirSupply() - respirationPenalty * FunkysConfig.NEG_RESPIRATION_AIR.get()));
            }
        }

        // Negative Depth Strider moves the player, so it runs on both sides in TaintedNegativeEffects
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof Player player) || player.level().isClientSide
                // Killing your own summons over and over would build stacks for free
                || SummonerEffect.isSummon(event.getEntity())) return;
        ItemStack weapon = player.getMainHandItem();
        if (event.getSource().getDirectEntity() instanceof AbstractArrow arrow) {
            ItemStack firedWeapon = arrow.getWeaponItem();
            weapon = findSpecialTool(player, SpecialModType.COMBAT_SHARPENING,
                    firedWeapon.isEmpty() ? null : firedWeapon.getItem());
        }
        addTimedModStack(weapon, SpecialModType.COMBAT_SHARPENING, player.level().registryAccess(),
                player.level().getGameTime());
    }

    @SubscribeEvent
    public void onItemFished(ItemFishedEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) return;
        ItemStack rod = player.getMainHandItem().getItem() instanceof FishingRodItem
                ? player.getMainHandItem() : player.getOffhandItem().getItem() instanceof FishingRodItem
                ? player.getOffhandItem() : ItemStack.EMPTY;
        addTimedModStack(rod, SpecialModType.LUCKY_LURE, player.level().registryAccess(),
                player.level().getGameTime());
    }

    private static ItemStack findSpecialTool(Player player, SpecialModType type, net.minecraft.world.item.Item preferredItem) {
        for (ItemStack candidate : List.of(player.getMainHandItem(), player.getOffhandItem())) {
            if ((preferredItem == null || candidate.is(preferredItem)) && hasSpecialMod(candidate, type))
                return candidate;
        }
        for (ItemStack candidate : player.getInventory().items) {
            if ((preferredItem == null || candidate.is(preferredItem)) && hasSpecialMod(candidate, type))
                return candidate;
        }
        return ItemStack.EMPTY;
    }

    private static boolean hasSpecialMod(ItemStack gear, SpecialModType type) {
        if (type == SpecialModType.LUCKY_LURE && !(gear.getItem() instanceof FishingRodItem)) return false;
        return ModdedGear.installedMods(gear).stream()
                .anyMatch(mod -> SpecialModType.of(mod) == type);
    }

    private static void addTimedModStack(ItemStack gear, SpecialModType type,
                                         net.minecraft.core.RegistryAccess registryAccess, long gameTime) {
        ItemStack specialMod = ModdedGear.installedMods(gear).stream()
                .filter(mod -> SpecialModType.of(mod) == type)
                .findFirst().orElse(ItemStack.EMPTY);
        if (specialMod.isEmpty() || (type == SpecialModType.LUCKY_LURE
                && !(gear.getItem() instanceof FishingRodItem))) return;

        TimedModStacks stacks = gear.getOrDefault(FunkysEnchants.TIMED_MOD_STACKS.get(),
                new TimedModStacks(List.of(), List.of()));
        // Every stack still counted in the enchantment, including any the tick hasn't taken off yet
        List<Long> timers = stacks.timers(type);
        EnchantMod mod = specialMod.get(FunkysEnchants.ENCHANT_MOD.get());
        if (mod == null) return;
        // One stack more (a kill at the cap just restarts the timer). The timer goes back to the full duration, and
        // each time it runs out one stack goes and it starts over: stack i (from 1) runs out i durations from now.
        boolean added = timers.size() < type.maxStacks(mod.level());
        int count = added ? timers.size() + 1 : timers.size();
        List<Long> updated = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) updated.add(gameTime + (long) i * type.durationTicks());
        gear.set(FunkysEnchants.TIMED_MOD_STACKS.get(), stacks.withTimers(type, updated));
        if (!added) return;

        registryAccess.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).get(type.stackedEnchantmentKey())
                .ifPresent(enchantment -> EnchantmentHelper.updateEnchantments(gear, mutable ->
                        mutable.set(enchantment, Math.min(255,
                                EnchantmentHelper.getEnchantmentsForCrafting(gear).getLevel(enchantment) + 1))));
    }

    /**
     * Gear that's dropped (thrown, spilled on death, anything that puts it in the world as an item) loses all its
     * stacks, and its owner's status effect goes at once if nothing else they carry still has stacks of that kind.
     */
    @SubscribeEvent
    public void onItemDropped(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || event.getLevel().isClientSide()
                || !(event.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity item)) return;
        ItemStack gear = item.getItem();
        if (!gear.has(FunkysEnchants.TIMED_MOD_STACKS.get())) return;
        tickTimedModStacks(gear, event.getLevel().registryAccess(), Long.MAX_VALUE);
        item.setItem(gear);

        if (!(item.getOwner() instanceof Player player)) return;
        long gameTime = player.level().getGameTime();
        if (!carriesTimedStacks(player, SpecialModType.COMBAT_SHARPENING, gameTime)) {
            player.removeEffect(FunkysEnchants.BERSERKERS_EDGE_STACKS);
        }
        if (!carriesTimedStacks(player, SpecialModType.LUCKY_LURE, gameTime)) {
            player.removeEffect(FunkysEnchants.LUCKY_LURE_STACKS);
        }
    }

    private static boolean carriesTimedStacks(Player player, SpecialModType type, long gameTime) {
        for (var list : List.of(player.getInventory().items, player.getInventory().armor, player.getInventory().offhand)) {
            for (ItemStack stack : list) {
                TimedModStacks stacks = stack.get(FunkysEnchants.TIMED_MOD_STACKS.get());
                if (stacks != null && stacks.timers(type).stream().anyMatch(expiry -> expiry > gameTime)) return true;
            }
        }
        return false;
    }

    private static void tickTimedModStacks(ItemStack gear, net.minecraft.core.RegistryAccess registryAccess, long gameTime) {
        TimedModStacks stacks = gear.get(FunkysEnchants.TIMED_MOD_STACKS.get());
        if (stacks == null || stacks.isEmpty()) return;

        for (SpecialModType type : SpecialModType.values()) {
            if (!type.isTimed()) continue;
            List<Long> timers = stacks.timers(type);
            if (timers.isEmpty()) continue;
            List<Long> updated = timers.stream().filter(expiry -> expiry > gameTime).toList();
            int expired = timers.size() - updated.size();
            if (expired == 0) continue;
            stacks = stacks.withTimers(type, updated);
            if (!gear.isEmpty()) {
                int expiredStacks = expired;
                registryAccess.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).get(type.stackedEnchantmentKey())
                        .ifPresent(enchantment -> EnchantmentHelper.updateEnchantments(gear, mutable -> {
                            int current = EnchantmentHelper.getEnchantmentsForCrafting(gear).getLevel(enchantment);
                            int remaining = Math.max(0, current - expiredStacks);
                            if (remaining == 0) mutable.removeIf(holder -> holder.equals(enchantment));
                            else mutable.set(enchantment, remaining);
                        }));
            }
        }
        if (stacks.isEmpty()) gear.remove(FunkysEnchants.TIMED_MOD_STACKS.get());
        else gear.set(FunkysEnchants.TIMED_MOD_STACKS.get(), stacks);
    }

    @SubscribeEvent
    public void onArrowCreated(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || !(event.getEntity() instanceof AbstractArrow arrow)
                || !(arrow.getOwner() instanceof Player player)) {
            return;
        }
        int infinityPenalty = negativeLevel(arrow.getWeaponItem(), "infinity");
        if (infinityPenalty <= 0 || player.getAbilities().instabuild) return;

        ItemStack ammunition = player.getProjectile(arrow.getWeaponItem());
        if (!ammunition.isEmpty()) {
            ammunition.shrink(infinityPenalty * FunkysConfig.NEG_INFINITY_ARROWS.get());
            player.getInventory().setChanged();
        }
    }

    @SubscribeEvent
    public void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        int efficiencyPenalty = negativeLevel(event.getEntity().getMainHandItem(), "efficiency");
        if (efficiencyPenalty > 0) {
            event.setNewSpeed(event.getNewSpeed() / (1.0F + FunkysConfig.NEG_EFFICIENCY_SLOWDOWN.get() * efficiencyPenalty));
        }
    }

    @SubscribeEvent
    public void onExperiencePickup(PlayerXpEvent.PickupXp event) {
        Player player = event.getEntity();
        int orbValue = event.getOrb().getValue();
        if (orbValue <= 0) return;

        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.isEmpty() || !stack.isDamageableItem()) continue;
            int mendingPenalty = negativeLevel(stack, "mending");
            if (mendingPenalty > 0) {
                stack.hurtAndBreak(Math.round(orbValue * FunkysConfig.NEG_MENDING_DAMAGE.get() * mendingPenalty), player, slot);
            }
        }
    }

    // Last, so other mods' lines (Enchantment Descriptions' descriptions) are already in place to be stepped past
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public void onItemTooltip(ItemTooltipEvent event) {
        ItemStack gear = event.getItemStack();
        var enchantments = EnchantmentHelper.getEnchantmentsForCrafting(gear);
        // Negative traits go right after the curses (which come first): after the last curse and its description, or
        // where the curses would be, ahead of the first enchantment, if there are none
        int firstEnchantment = -1;
        int lastCurse = -1;
        for (int i = 0; i < event.getToolTip().size(); i++) {
            String tooltipLine = event.getToolTip().get(i).getString();
            for (var entry : enchantments.entrySet()) {
                if (!Enchantment.getFullname(entry.getKey(), entry.getIntValue()).getString().equals(tooltipLine)) continue;
                if (firstEnchantment < 0) firstEnchantment = i;
                if (entry.getKey().is(net.minecraft.tags.EnchantmentTags.CURSE)) lastCurse = i;
                break;
            }
        }
        int insertIndex;
        if (lastCurse >= 0) insertIndex = pastDescriptions(event.getToolTip(), lastCurse + 1, enchantments);
        else if (firstEnchantment >= 0) insertIndex = firstEnchantment;
        else insertIndex = Math.min(1, event.getToolTip().size());

        for (ItemStack modStack : ModdedGear.installedMods(gear)) {
            TaintedMod taintedMod = modStack.get(FunkysEnchants.TAINTED_MOD.get());
            if (taintedMod == null) continue;
            for (TaintedMod.Trait trait : taintedMod.negativeTraits()) {
                if (trait.enchantment().equals(SpecialModType.ENDER_EYES.enchantmentKey())) {
                    int remainingNegativeLevel = ModdedGear.enderEyesLevels(gear).negativeLevel();
                    if (remainingNegativeLevel <= 0) continue;
                    event.getToolTip().add(insertIndex++, Component.literal("- ")
                            .append(Component.translatable(
                                    Util.makeDescriptionId("enchantment", trait.enchantment().location())))
                            .append(EnchantmentLevelText.suffix(remainingNegativeLevel))
                            .withStyle(ChatFormatting.RED));
                    continue;
                }
                if (trait.enchantment().equals(SpecialModType.CAT_AURA.enchantmentKey())) {
                    int remainingNegativeLevel = ModdedGear.catAuraLevels(gear).negativeLevel();
                    if (remainingNegativeLevel <= 0) continue;
                    Component aura = Component.translatable(
                            Util.makeDescriptionId("enchantment", trait.enchantment().location()));
                    event.getToolTip().add(insertIndex++, Component.literal("- ")
                            .append(aura)
                            .append(EnchantmentLevelText.suffix(remainingNegativeLevel))
                            .withStyle(ChatFormatting.RED));
                    continue;
                }
                if (trait.enchantment().equals(SpecialModType.TRANSLATION.enchantmentKey())) {
                    int remainingNegativeLevel = ModdedGear.translationLevels(gear).negativeLevel();
                    if (remainingNegativeLevel <= 0) continue;
                    event.getToolTip().add(insertIndex++, Component.literal("- ")
                            .append(Component.translatable(
                                    Util.makeDescriptionId("enchantment", trait.enchantment().location())))
                            .append(EnchantmentLevelText.suffix(remainingNegativeLevel))
                            .withStyle(ChatFormatting.RED));
                    continue;
                }
                if (trait.enchantment().equals(HomingEffect.HOMING_KEY)) {
                    int remainingNegativeLevel = ModdedGear.homingLevels(gear).negativeLevel();
                    if (remainingNegativeLevel <= 0) continue;
                    event.getToolTip().add(insertIndex++, Component.literal("- ")
                            .append(Component.translatable(
                                    Util.makeDescriptionId("enchantment", trait.enchantment().location())))
                            .withStyle(ChatFormatting.RED));
                    continue;
                }
                if (trait.enchantment().location().equals(
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "imbibition"))) {
                    // Only shown when it's active, i.e. no positive Imbibition on the helmet cancels it out
                    if (!ModdedGear.imbibitionLevels(gear).negative()) continue;
                    event.getToolTip().add(insertIndex++, Component.literal("- ")
                            .append(Component.translatable(
                                    Util.makeDescriptionId("enchantment", trait.enchantment().location())))
                            .withStyle(ChatFormatting.RED));
                    continue;
                }
                // By full id, so negative traits of non-vanilla enchantments (like Swift Reload) are listed too
                int remainingNegativeLevel = ModdedGear.negativeExcess(gear, trait.enchantment());
                if (remainingNegativeLevel <= 0) continue;
                if (enchantments.entrySet().stream().anyMatch(entry ->
                        entry.getKey().unwrapKey().map(trait.enchantment()::equals).orElse(false))) {
                    continue;
                }
                Component enchantment = Component.translatable(
                        Util.makeDescriptionId("enchantment", trait.enchantment().location()));
                event.getToolTip().add(insertIndex++, Component.literal("- ")
                        .append(enchantment)
                        .append(EnchantmentLevelText.suffix(remainingNegativeLevel))
                        .withStyle(ChatFormatting.RED));
            }
        }
        protectColours(event.getToolTip());
    }

    /**
     * Jade's look at a dropped item shows its tooltip, but first strips each line's own colour (to draw it in its
     * theme's), and does it to the line itself, not a copy: curses came out grey there, and a line some mod keeps and
     * reuses (a description) lost its colour in every tooltip after. Each coloured line (all but the name) goes inside
     * a plain one, so there's no colour on the outside to strip and the line itself is never touched.
     */
    private static void protectColours(java.util.List<Component> tooltip) {
        for (int i = 1; i < tooltip.size(); i++) {
            Component line = tooltip.get(i);
            if (line.getStyle().getColor() != null) tooltip.set(i, Component.empty().append(line));
        }
    }

    /**
     * Steps past the description lines Enchantment Descriptions (or a mod like it) shows under the last enchantment,
     * so negative traits don't land between an enchantment and its description. A description line is any part of an
     * enchantment's "enchantment.<namespace>.<name>.desc" text (it may be wrapped over several lines).
     */
    private static int pastDescriptions(java.util.List<net.minecraft.network.chat.Component> tooltip, int index,
                                        net.minecraft.world.item.enchantment.ItemEnchantments enchantments) {
        net.minecraft.locale.Language language = net.minecraft.locale.Language.getInstance();
        java.util.List<String> descriptions = new java.util.ArrayList<>();
        for (var entry : enchantments.entrySet()) {
            entry.getKey().unwrapKey().ifPresent(key -> {
                String descKey = Util.makeDescriptionId("enchantment", key.location()) + ".desc";
                if (language.has(descKey)) descriptions.add(language.getOrDefault(descKey));
            });
        }
        if (descriptions.isEmpty()) return index;
        while (index < tooltip.size()) {
            String line = tooltip.get(index).getString().trim();
            if (line.isEmpty() || descriptions.stream().noneMatch(description -> description.contains(line))) break;
            index++;
        }
        return index;
    }

    private static int negativeLevel(ItemStack gear, String enchantmentPath) {
        int negativeLevel = 0;
        int positiveLevel = 0;
        for (ItemStack modStack : ModdedGear.installedMods(gear)) {
            EnchantMod enchantMod = modStack.get(FunkysEnchants.ENCHANT_MOD.get());
            if (enchantMod != null
                    && isMinecraftEnchantment(enchantMod.enchantment(), enchantmentPath)) {
                positiveLevel += enchantMod.level();
            }
            TaintedMod taintedMod = modStack.get(FunkysEnchants.TAINTED_MOD.get());
            if (taintedMod == null) continue;
            for (TaintedMod.Trait trait : taintedMod.positiveTraits()) {
                if (isMinecraftEnchantment(trait.enchantment(), enchantmentPath)) {
                    positiveLevel += trait.level();
                }
            }
            for (TaintedMod.Trait trait : taintedMod.negativeTraits()) {
                if (isMinecraftEnchantment(trait.enchantment(), enchantmentPath)) {
                    negativeLevel += trait.level();
                }
            }
        }
        return Math.max(0, negativeLevel - positiveLevel);
    }

    private static boolean isMinecraftEnchantment(
            net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> enchantment,
            String path
    ) {
        return enchantment.location().getNamespace().equals("minecraft")
                && enchantment.location().getPath().equals(path);
    }
}
