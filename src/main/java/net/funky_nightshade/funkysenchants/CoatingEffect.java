package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.item.CursingPotionItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.ItemStackedOnOtherEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.List;

/**
 * Coating (swords and elytras; on an elytra each boost leaves the potion in a lingering trail instead: see
 * {@link #onPlayerTick}): a potion carried onto the sword in the inventory with a right-click, as a bundle takes items,
 * coats it. Each melee hit then uses one up, even if the potion does nothing to the target, and puts the potion's effects on what it hit, for 5 seconds (instant
 * ones at once), until the coating's uses run out: 8 for a potion, 1 for a Potion of Cursing (which curses the gear of
 * a player it hits, or an armored pet's armor). Potions with nothing to put on what's hit (water, awkward, mundane,
 * thick) won't coat it, nor will one with an omen.
 */
public final class CoatingEffect {
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "coating"));
    /** Effects a coating can never carry: omens set off raids and trials, not anything a blade should pass on. */
    private static final List<Holder<MobEffect>> OMENS = List.of(MobEffects.BAD_OMEN, MobEffects.RAID_OMEN, MobEffects.TRIAL_OMEN);

    /** A sword's coating: the potion it was coated with (one of it), the hits it has left, and the hits it started with. */
    public record Coating(ItemStack potion, int uses, int maxUses) {
        public static final Codec<Coating> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ItemStack.CODEC.fieldOf("potion").forGetter(Coating::potion),
                Codec.INT.fieldOf("uses").forGetter(Coating::uses),
                // Coatings from before this was kept count what they have left as what they started with
                Codec.INT.optionalFieldOf("max_uses", 0).forGetter(Coating::maxUses)
        ).apply(instance, (potion, uses, max) -> new Coating(potion, uses, Math.max(max, uses))));
        public static final StreamCodec<RegistryFriendlyByteBuf, Coating> STREAM_CODEC = StreamCodec.composite(
                ItemStack.STREAM_CODEC, Coating::potion,
                ByteBufCodecs.VAR_INT, Coating::uses,
                ByteBufCodecs.VAR_INT, Coating::maxUses,
                Coating::new);

        // ItemStack has no equals of its own, so a record's would compare the potions by identity: every copy sent
        // over the network would count as a different coating, and the game would take the coated item for a new one
        // (replaying an elytra's equip sound on every creative inventory click, and sending it back and forth)
        @Override
        public boolean equals(Object other) {
            return other instanceof Coating coating && uses == coating.uses && maxUses == coating.maxUses
                    && ItemStack.matches(potion, coating.potion);
        }

        @Override
        public int hashCode() {
            return 31 * (31 * ItemStack.hashItemAndComponents(potion) + potion.getCount()) * 31 + uses * 31 + maxUses;
        }
    }

    /** Set while a coated hit's instant effects land, so the damage they do isn't taken for another coated hit. */
    private boolean applying;

    CoatingEffect() {}

    static boolean isCursing(ItemStack stack) {
        return stack.is(FunkysEnchants.CURSING_POTION_ITEM.get()) || stack.is(FunkysEnchants.CURSING_SPLASH_POTION_ITEM.get());
    }

    /** Whether a sword can be coated with this: a Potion of Cursing, or a potion with effects and no omen among them. */
    public static boolean canCoat(ItemStack stack) {
        if (isCursing(stack)) return true;
        if (!stack.is(Items.POTION) && !stack.is(Items.SPLASH_POTION) && !stack.is(Items.LINGERING_POTION)) return false;
        PotionContents contents = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (!contents.hasEffects()) return false;
        for (MobEffectInstance effect : contents.getAllEffects()) {
            if (OMENS.stream().anyMatch(effect::is)) return false;
        }
        return true;
    }

    private static int usesOf(ItemStack potion) {
        return isCursing(potion) ? 1 : Math.max(1, FunkysConfig.TUNING_COATING_USES.get());
    }

    // ---------------------------------------------------------------- coating the sword

    /** A potion right-clicked onto a Coating sword in the inventory coats it, leaving an empty bottle. */
    @SubscribeEvent
    public void onStackedOnOther(ItemStackedOnOtherEvent event) {
        if (event.getClickAction() != ClickAction.SECONDARY) return;
        ItemStack weapon = event.getStackedOnItem();
        ItemStack potion = event.getCarriedItem();
        // A milk bucket right-clicked onto anything coated washes the coating off, leaving an empty bucket
        if (potion.is(Items.MILK_BUCKET) && weapon.has(FunkysEnchants.COATING.get())) {
            event.setCanceled(true);
            Player player = event.getPlayer();
            if (!handlesHere(player)) return;
            weapon.remove(FunkysEnchants.COATING.get());
            event.getSlot().setChanged();
            if (!player.hasInfiniteMaterials()) {
                ItemStack bucket = new ItemStack(Items.BUCKET);
                potion.shrink(1);
                if (potion.isEmpty()) event.getCarriedSlotAccess().set(bucket);
                else if (!player.getInventory().add(bucket)) player.drop(bucket, false);
            }
            player.level().playSound(soundSource(player), player.blockPosition(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 1.0F, 1.0F);
            return;
        }
        if (!canCoat(potion) || ModdedGear.netLevel(weapon, KEY) <= 0) return;
        // Handled here, not swapped: the server coats it, and the client is sent the result
        event.setCanceled(true);
        Player player = event.getPlayer();
        if (!handlesHere(player)) return;

                int uses = usesOf(potion);
        weapon.set(FunkysEnchants.COATING.get(), new Coating(potion.copyWithCount(1), uses, uses));
        event.getSlot().setChanged();
        if (!player.hasInfiniteMaterials()) {
            ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
            potion.shrink(1);
            if (potion.isEmpty()) event.getCarriedSlotAccess().set(bottle);
            else if (!player.getInventory().add(bottle)) player.drop(bottle, false);
        }
        player.level().playSound(soundSource(player), player.blockPosition(), SoundEvents.BOTTLE_EMPTY, SoundSource.PLAYERS, 1.0F, 1.0F);
        player.level().playSound(soundSource(player), player.blockPosition(), SoundEvents.BREWING_STAND_BREW, SoundSource.PLAYERS, 0.4F, 1.4F);
    }

    /**
     * Whether this side makes the change. Normally the server, which sends the client the result; but the creative
     * inventory (container 0 in creative) is the client's alone, its clicks never reaching the server, which is just
     * sent the changed slot, so there it's the client.
     */
    private static boolean handlesHere(Player player) {
        boolean creativeScreen = player.hasInfiniteMaterials() && player.containerMenu.containerId == 0;
        return player.level().isClientSide == creativeScreen;
    }

    /** Who the sound is played as: the server plays it for everyone; the client (creative inventory) just for itself. */
    @javax.annotation.Nullable
    private static Player soundSource(Player player) {
        return player.level().isClientSide ? player : null;
    }

    // ---------------------------------------------------------------- hitting with it

    /** The coated weapon behind a melee hit, or empty if the hit doesn't carry a coating. */
    private static ItemStack coatedWeapon(DamageSource source) {
        if (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker) return ItemStack.EMPTY;
        if (!source.is(DamageTypes.PLAYER_ATTACK) && !source.is(DamageTypes.MOB_ATTACK)
                && !source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)) return ItemStack.EMPTY;
        if (source.is(DamageTypeTags.IS_PROJECTILE)) return ItemStack.EMPTY;
        ItemStack weapon = attacker.getMainHandItem();
        Coating coating = weapon.get(FunkysEnchants.COATING.get());
        if (coating == null || coating.uses() <= 0 || ModdedGear.netLevel(weapon, KEY) <= 0) return ItemStack.EMPTY;
        return weapon;
    }

    /**
     * The damage an instant effect does to {@code target}: Harming's (6, doubling each level), or Healing's to the
     * undead; none for anything else.
     */
    private static float instantDamage(MobEffectInstance effect, LivingEntity target) {
        boolean inverted = target.isInvertedHealAndHarm();
        boolean hurts = effect.is(MobEffects.HARM) ? !inverted : effect.is(MobEffects.HEAL) && inverted;
        return hurts ? (float) (6 << effect.getAmplifier()) : 0.0F;
    }

    /**
     * A coated hit's damaging instant effects (Harming, or Healing on the undead) are added to the hit itself rather
     * than landing as a hit of their own (which the target, just hurt, would mostly shrug off), the potion's damage
     * spread over the coating's uses: each hit adds a share of it, the whole coating adding one potion's worth.
     */
    @SubscribeEvent
    public void onDamagePre(LivingDamageEvent.Pre event) {
        LivingEntity target = event.getEntity();
        if (applying || target.level().isClientSide) return;
        ItemStack weapon = coatedWeapon(event.getSource());
        if (weapon.isEmpty()) return;
        Coating coating = weapon.get(FunkysEnchants.COATING.get());
        if (isCursing(coating.potion())) return;
        float extra = 0.0F;
        for (MobEffectInstance effect : coating.potion().getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects()) {
            extra += instantDamage(effect, target);
        }
        if (extra > 0.0F) event.setNewDamage(event.getNewDamage() + extra / Math.max(1, coating.maxUses()));
    }

    /** A coated sword's melee hit puts its potion on what it hits and uses up one of the coating's uses, even if it had no effect. */
    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Post event) {
        LivingEntity target = event.getEntity();
        if (applying || target.level().isClientSide) return;
        ItemStack weapon = coatedWeapon(event.getSource());
        if (weapon.isEmpty()) return;
        LivingEntity attacker = (LivingEntity) event.getSource().getEntity();
        Coating coating = weapon.get(FunkysEnchants.COATING.get());

        // The coating comes off on whatever is hit next, whether or not it does anything to it
        if (target.isAlive()) {
            applying = true;
            try {
                // Its damage is already in the hit (onDamagePre); any other instant effect is spread over the uses too
                applyTo(coating.potion(), target, attacker, 1.0 / Math.max(1, coating.maxUses()), true);
            } finally {
                applying = false;
            }
        }
        int left = coating.uses() - 1;
        if (left <= 0) weapon.remove(FunkysEnchants.COATING.get());
        else weapon.set(FunkysEnchants.COATING.get(), new Coating(coating.potion(), left, coating.maxUses()));
    }

    /**
     * Puts the coating on what was hit (or touched its trail), instant effects at {@code instantScale} of their
     * strength; with {@code damageInHit}, leaving out the damaging ones, already added to the hit. Whether it took.
     */
    static boolean applyTo(ItemStack potion, LivingEntity target, @javax.annotation.Nullable net.minecraft.world.entity.Entity attacker,
                           double instantScale, boolean damageInHit) {
        if (isCursing(potion)) {
            // Curses go on gear: a player's, or an armored pet's armor. Anything else has none to take them
            if (target instanceof Player player) {
                CursingPotionItem.applyTo(player);
                return true;
            }
            if (target instanceof Mob pet && ArmoredPets.isArmoredPetType(pet)) {
                CursingPotionItem.applyTo(pet);
                return true;
            }
            return false;
        }
        int duration = Math.max(1, FunkysConfig.TUNING_COATING_DURATION.get());
        boolean any = false;
        for (MobEffectInstance effect : potion.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects()) {
            MobEffect type = effect.getEffect().value();
            if (type.isInstantenous()) {
                if (damageInHit && instantDamage(effect, target) > 0.0F) {
                    any = true;
                    continue;
                }
                type.applyInstantenousEffect(attacker, attacker, target, effect.getAmplifier(), instantScale);
                any = true;
            } else if (target.addEffect(new MobEffectInstance(effect.getEffect(), duration, effect.getAmplifier(), false, true), attacker)) {
                any = true;
            }
        }
        return any;
    }

    // ---------------------------------------------------------------- on an elytra

    /** How long an Avian Flight flap's boost leaves a trail for. */
    private static final int FLAP_TRAIL_TICKS = 20;
    /** How far from the player a rocket boosting them can be (it rides along at their position). */
    private static final double ROCKET_RANGE = 3.0;
    /** Until when (the player's tick count) their last flap's boost lasts. */
    private static final java.util.Map<Player, Integer> FLAP_BOOST_UNTIL = new java.util.WeakHashMap<>();
    /**
     * Until when (the player's tick count) the firework boosting them would have burned: the trail runs that long even
     * if the rocket goes off early, as one does flying through a mob.
     */
    private static final java.util.Map<Player, Integer> ROCKET_BOOST_UNTIL = new java.util.WeakHashMap<>();
    private static final java.lang.reflect.Field ROCKET_LIFE = net.neoforged.fml.util.ObfuscationReflectionHelper
            .findField(net.minecraft.world.entity.projectile.FireworkRocketEntity.class, "life");
    private static final java.lang.reflect.Field ROCKET_LIFETIME = net.neoforged.fml.util.ObfuscationReflectionHelper
            .findField(net.minecraft.world.entity.projectile.FireworkRocketEntity.class, "lifetime");
    /** The potion each boosting player's trail carries: taken off the elytra (one use) as the boost starts. */
    private static final java.util.Map<Player, ItemStack> BOOST_POTION = new java.util.WeakHashMap<>();
    /** After a trail ends, how long (ticks) until a boost can lay a new one. */
    private static final int TRAIL_COOLDOWN_TICKS = 60;
    /** When (the player's tick count) each player's next trail can start. */
    private static final java.util.Map<Player, Integer> NEXT_TRAIL_AT = new java.util.WeakHashMap<>();
    /** Where each boosting player was last tick, for the trail to run from. */
    private static final java.util.Map<Player, net.minecraft.world.phys.Vec3> LAST_POSITION = new java.util.WeakHashMap<>();

    /** An Avian Flight flap: a boost, for the trail. */
    static void onFlap(Player player) {
        FLAP_BOOST_UNTIL.put(player, player.tickCount + FLAP_TRAIL_TICKS);
    }

    /** Ends a boost's trail where it is: the rest of the boost lays none. */
    static void endTrail(@javax.annotation.Nullable net.minecraft.world.entity.Entity wearer) {
        if (wearer instanceof Player player && BOOST_POTION.containsKey(player)) BOOST_POTION.put(player, ItemStack.EMPTY);
    }

    /** Whether a firework is boosting them, or would still be had it not gone off early. */
    private static boolean rocketBoosted(Player player) {
        for (net.minecraft.world.entity.projectile.FireworkRocketEntity rocket : player.level().getEntitiesOfClass(
                net.minecraft.world.entity.projectile.FireworkRocketEntity.class, player.getBoundingBox().inflate(ROCKET_RANGE),
                rocket -> rocket.isAlive() && rocket.getOwner() == player)) {
            int left = 1;
            try {
                left = Math.max(1, ROCKET_LIFETIME.getInt(rocket) - ROCKET_LIFE.getInt(rocket));
            } catch (IllegalAccessException ignored) {
            }
            ROCKET_BOOST_UNTIL.merge(player, player.tickCount + left, Math::max);
        }
        Integer until = ROCKET_BOOST_UNTIL.get(player);
        if (until == null) return false;
        // A new player entity starts its count over
        if (player.tickCount < until && until - player.tickCount <= 200) return true;
        ROCKET_BOOST_UNTIL.remove(player);
        return false;
    }

    /**
     * A coated elytra, boosted by a flap or a firework while gliding, leaves its potion in a lingering trail behind
     * the player, as Residual Harm's arrows do. Each boost uses up one of the coating's uses.
     */
    @SubscribeEvent
    public void onPlayerTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)) return;
        Integer flapUntil = FLAP_BOOST_UNTIL.get(player);
        boolean flapping = flapUntil != null && player.tickCount < flapUntil && flapUntil - player.tickCount <= FLAP_TRAIL_TICKS;
        if (flapUntil != null && !flapping) FLAP_BOOST_UNTIL.remove(player);
        // Along the middle of the gliding body
        net.minecraft.world.phys.Vec3 here = player.position().add(0.0, player.getBbHeight() / 2.0, 0.0);
        net.minecraft.world.phys.Vec3 last = LAST_POSITION.put(player, here);
        if (!player.isFallFlying() || !(flapping || rocketBoosted(player))) {
            // A trail just ended: the next can't start for TRAIL_COOLDOWN_TICKS
            ItemStack ended = BOOST_POTION.remove(player);
            if (ended != null && !ended.isEmpty()) NEXT_TRAIL_AT.put(player, player.tickCount + TRAIL_COOLDOWN_TICKS);
            return;
        }
        ItemStack potion = BOOST_POTION.get(player);
        if (potion == null) {
            // A new boost: too soon after the last trail, and it lays none all the way through (marked empty)
            Integer nextAt = NEXT_TRAIL_AT.get(player);
            if (nextAt != null && player.tickCount < nextAt && nextAt - player.tickCount <= TRAIL_COOLDOWN_TICKS) {
                BOOST_POTION.put(player, ItemStack.EMPTY);
                return;
            }
            NEXT_TRAIL_AT.remove(player);
            // Otherwise it takes a use off the elytra's coating
            ItemStack elytra = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
            Coating coating = elytra.get(FunkysEnchants.COATING.get());
            if (coating == null || coating.uses() <= 0 || ModdedGear.netLevel(elytra, KEY) <= 0) return;
            potion = coating.potion().copy();
            BOOST_POTION.put(player, potion);
            int left = coating.uses() - 1;
            if (left <= 0) elytra.remove(FunkysEnchants.COATING.get());
            else elytra.set(FunkysEnchants.COATING.get(), new Coating(coating.potion(), left, coating.maxUses()));
        }
        if (potion.isEmpty()) return;
        if (last != null && last.distanceToSqr(here) < 64.0 * 64.0) {
            ResidualHarmEffect.addCoatingTrail(player.serverLevel(), last, here, potion, player);
        }
    }

    /** A coated sword says what it's coated with, and how many hits it has left. */
    @SubscribeEvent
    public void onTooltip(ItemTooltipEvent event) {
        Coating coating = event.getItemStack().get(FunkysEnchants.COATING.get());
        if (coating == null) return;
        event.getToolTip().add(1, Component.translatable("tooltip.funkysenchants.coating",
                coating.potion().getHoverName(), coating.uses(), coating.maxUses()).withStyle(ChatFormatting.DARK_AQUA));
    }
}
