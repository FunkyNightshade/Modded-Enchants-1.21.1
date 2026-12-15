package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Helmet mod that drinks potions from anywhere in the inventory on the player's behalf:
 * <ul>
 *     <li>Instant Health or Regeneration once the player is missing at least as much health as the potion restores
 *     (empty Overguard hearts count as missing health), or at 3 hearts or less whatever it restores.</li>
 *     <li>A bucket of milk when a harmful effect milk cures is on the player, as long as it wouldn't also wash away a
 *     beneficial effect (a beacon's or conduit's doesn't count: those come straight back).</li>
 *     <li>A potion matching a beneficial effect that's about to run out, to top its timer back up.</li>
 * </ul>
 * Drinking takes as long as normal and makes the same sounds. Taking damage restarts it.
 * Effects removed by milk (or anything else that isn't the timer running out) are never replenished.
 * <p>
 * Negative Imbibition (a tainted trait) instead drinks only harmful potions, and ominous bottles if the config allows. Positive and negative on the same
 * helmet cancel out and nothing is drunk. Taking damage doesn't restart a negative drink.
 */
public final class ImbibitionEffect {
    // Start topping up an effect when it has this little left, so a full drink finishes before it runs out
    private static final int REFRESH_THRESHOLD_TICKS = 40;
    // How long an effect that ran out mid-drink (e.g. the drink was restarted by damage) can still be replenished
    private static final int LAPSED_GRACE_TICKS = 200;
    // Matches vanilla: drinking sounds start after this fraction of the drink time, then play every 4 ticks
    private static final float SOUND_START_FRACTION = 0.21875F;

    private final Map<ServerPlayer, State> states = new WeakHashMap<>();

    ImbibitionEffect() {}

    private enum Mode { POSITIVE, NEGATIVE }

    private static final class State {
        final Mode mode;
        @Nullable Drink drink;
        // Effects that ran out on their own, mapped to the game time they did, still waiting to be replenished
        final Map<Holder<MobEffect>, Lapsed> lapsed = new HashMap<>();

        State(Mode mode) {
            this.mode = mode;
        }
    }

    private record Lapsed(MobEffectInstance effect, long time) {}

    private static final class Drink {
        final int slot;
        final ItemStack potion;
        // The effect being topped up, or null when drinking for health (or a harmful potion)
        @Nullable final Holder<MobEffect> refreshing;
        int ticks;

        Drink(int slot, ItemStack potion, @Nullable Holder<MobEffect> refreshing) {
            this.slot = slot;
            this.potion = potion.copyWithCount(1);
            this.refreshing = refreshing;
        }
    }

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Mode mode = player.isAlive() && !player.isSpectator() ? modeOf(player) : null;
        if (mode == null) {
            states.remove(player);
            return;
        }

        State state = states.get(player);
        if (state == null || state.mode != mode) {
            state = new State(mode);
            states.put(player, state);
        }
        long now = player.level().getGameTime();
        state.lapsed.values().removeIf(lapsed -> now - lapsed.time() > LAPSED_GRACE_TICKS);

        if (state.drink != null && !stillValid(player, state, state.drink)) state.drink = null;
        if (state.drink == null) {
            state.drink = mode == Mode.POSITIVE ? chooseDrink(player, state) : chooseHarmfulPotion(player);
        }
        if (state.drink == null) return;

        Drink drink = state.drink;
        ItemStack stack = player.getInventory().getItem(drink.slot);
        int duration = stack.getUseDuration(player);
        drink.ticks++;
        int remaining = duration - drink.ticks;

        if (remaining <= 0) {
            playDrinkSound(player, stack);
            finishDrinking(player, drink);
            if (drink.refreshing != null) state.lapsed.remove(drink.refreshing);
            state.drink = null;
        } else if (drink.ticks > (int) (duration * SOUND_START_FRACTION) && remaining % 4 == 0) {
            playDrinkSound(player, stack);
        }
    }

    // Any hit, even one fully soaked up by absorption hearts, starts the drink over.
    // Negative Imbibition ignores damage: the curse keeps drinking no matter what.
    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (event.getNewDamage() <= 0.0F && event.getReduction(DamageContainer.Reduction.ABSORPTION) <= 0.0F) return;

        State state = states.get(player);
        if (state != null && state.mode == Mode.POSITIVE) state.drink = null;
    }

    // The timer ran out on its own: still worth replenishing if a drink for it was cut short
    @SubscribeEvent
    public void onEffectExpired(MobEffectEvent.Expired event) {
        MobEffectInstance effect = event.getEffectInstance();
        if (effect == null || !(event.getEntity() instanceof ServerPlayer player) || !isRefreshable(effect)) return;

        State state = states.get(player);
        if (state != null && state.mode == Mode.POSITIVE) {
            state.lapsed.put(effect.getEffect(), new Lapsed(effect, player.level().getGameTime()));
        }
    }

    // Milk, totems, commands, etc. The player lost the effect on purpose, so don't bring it back
    @SubscribeEvent
    public void onEffectRemoved(MobEffectEvent.Remove event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        State state = states.get(player);
        if (state == null) return;
        state.lapsed.remove(event.getEffect());
        if (state.drink != null && event.getEffect().equals(state.drink.refreshing)) state.drink = null;
    }

    /** Positive and negative Imbibition on the same helmet cancel each other out. */
    @Nullable
    private static Mode modeOf(ServerPlayer player) {
        ModdedGear.ImbibitionLevels levels = ModdedGear.imbibitionLevels(player.getItemBySlot(EquipmentSlot.HEAD));
        if (levels.positive()) return Mode.POSITIVE;
        if (levels.negative()) return Mode.NEGATIVE;
        return null;
    }

    private static boolean stillValid(ServerPlayer player, State state, Drink drink) {
        ItemStack stack = player.getInventory().getItem(drink.slot);
        if (stack.isEmpty() || !ItemStack.isSameItemSameComponents(stack, drink.potion)) return false;
        if (state.mode == Mode.NEGATIVE) return wantsHarmfulPotion(player, drink.potion);
        if (drink.potion.is(Items.MILK_BUCKET)) return wantsMilk(player);
        // Health drinks stop if something else healed the player in the meantime, so the potion isn't wasted
        return drink.refreshing != null || fitsMissingHealth(player, healAmount(player, drink.potion));
    }

    @Nullable
    private static Drink chooseDrink(ServerPlayer player, State state) {
        Drink heal = chooseHealthPotion(player);
        if (heal != null) return heal;
        Drink milk = chooseMilk(player);
        return milk != null ? milk : chooseRefreshPotion(player, state);
    }

    /** A bucket of milk, if the player has a harmful effect it's worth washing away. */
    @Nullable
    private static Drink chooseMilk(ServerPlayer player) {
        if (!wantsMilk(player)) return null;
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.is(Items.MILK_BUCKET)) continue;
            // Not started while poison or wither would hurt (and so restart it) before it's drunk: it waits for a gap
            if (hurtWithin(player, stack.getUseDuration(player))) return null;
            return new Drink(slot, stack, null);
        }
        return null;
    }

    /**
     * Whether poison or wither will hurt the player within this many ticks, going by vanilla's own timing for each
     * (how often it strikes at its level, counted from its remaining time). Poison stops at half a heart.
     */
    private static boolean hurtWithin(ServerPlayer player, int ticks) {
        for (MobEffectInstance active : player.getActiveEffects()) {
            boolean poison = active.is(MobEffects.POISON);
            if (!poison && !active.is(MobEffects.WITHER)) continue;
            if (poison && player.getHealth() <= 1.0F) continue;
            MobEffect type = active.getEffect().value();
            boolean infinite = active.isInfiniteDuration();
            // Vanilla times an endless effect by the player's age instead of its (endless) remaining time
            int start = infinite ? player.tickCount : active.getDuration();
            for (int t = 0; t <= ticks; t++) {
                int value = infinite ? start + t : start - t;
                if (!infinite && value <= 0) break;
                if (type.shouldApplyEffectTickThisTick(value, active.getAmplifier())) return true;
            }
        }
        return false;
    }

    /**
     * Whether milk is worth drinking: it would cure a harmful effect, and cost no beneficial one. Effects from beacons
     * and conduits (ambient ones) don't count either way, since they come straight back.
     */
    private static boolean wantsMilk(ServerPlayer player) {
        boolean harmful = false;
        for (MobEffectInstance active : player.getActiveEffects()) {
            if (active.isAmbient() || !active.getCures().contains(net.neoforged.neoforge.common.EffectCures.MILK)) continue;
            MobEffectCategory category = active.getEffect().value().getCategory();
            if (category == MobEffectCategory.BENEFICIAL) return false;
            if (category == MobEffectCategory.HARMFUL) harmful = true;
        }
        return harmful;
    }

    /**
     * The potion that restores the most health without restoring more than the player is missing. At 3 hearts or
     * less, when none fits, the one that heals least instead, so as little of it as possible is wasted.
     */
    @Nullable
    private static Drink chooseHealthPotion(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        int bestSlot = -1;
        int bestHeal = 0;
        int leastSlot = -1;
        int leastHeal = Integer.MAX_VALUE;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!isBeneficialPotion(stack)) continue;
            int heal = healAmount(player, stack);
            if (heal <= 0) continue;
            if (heal > bestHeal && fitsExactly(player, heal)) {
                bestHeal = heal;
                bestSlot = slot;
            }
            if (heal < leastHeal) {
                leastHeal = heal;
                leastSlot = slot;
            }
        }
        if (bestSlot < 0 && isLow(player)) bestSlot = leastSlot;
        return bestSlot < 0 ? null : new Drink(bestSlot, inventory.getItem(bestSlot), null);
    }

    /** A potion matching a beneficial effect that's about to run out (or just did, mid-drink). */
    @Nullable
    private static Drink chooseRefreshPotion(ServerPlayer player, State state) {
        for (MobEffectInstance active : player.getActiveEffects()) {
            if (!isRefreshable(active) || active.getDuration() > REFRESH_THRESHOLD_TICKS) continue;
            Drink drink = findMatchingPotion(player, active);
            if (drink != null) return drink;
        }
        for (Lapsed lapsed : state.lapsed.values()) {
            if (player.hasEffect(lapsed.effect().getEffect())) continue;
            Drink drink = findMatchingPotion(player, lapsed.effect());
            if (drink != null) return drink;
        }
        return null;
    }

    /** Prefers the same level of the effect, then the strongest, then the longest. */
    @Nullable
    private static Drink findMatchingPotion(ServerPlayer player, MobEffectInstance target) {
        Inventory inventory = player.getInventory();
        int bestSlot = -1;
        MobEffectInstance best = null;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!isBeneficialPotion(stack)) continue;
            for (MobEffectInstance effect : contents(stack).getAllEffects()) {
                if (effect.getEffect().equals(target.getEffect()) && isBetterMatch(effect, best, target.getAmplifier())) {
                    best = effect;
                    bestSlot = slot;
                }
            }
        }
        return bestSlot < 0 ? null : new Drink(bestSlot, inventory.getItem(bestSlot), target.getEffect());
    }

    private static boolean isBetterMatch(MobEffectInstance candidate, @Nullable MobEffectInstance best, int amplifier) {
        if (best == null) return true;
        boolean candidateExact = candidate.getAmplifier() == amplifier;
        boolean bestExact = best.getAmplifier() == amplifier;
        if (candidateExact != bestExact) return candidateExact;
        if (candidate.getAmplifier() != best.getAmplifier()) return candidate.getAmplifier() > best.getAmplifier();
        return candidate.getDuration() > best.getDuration();
    }

    /** Negative Imbibition: the first harmful potion (or ominous bottle) in the inventory that would do something. */
    @Nullable
    private static Drink chooseHarmfulPotion(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (wantsHarmfulPotion(player, stack)) return new Drink(slot, stack, null);
        }
        return null;
    }

    /**
     * A harmful potion is drunk when one of its timed harmful effects isn't already running (or is about to run
     * out), or when its instant damage wouldn't kill the player outright. Otherwise it'd be drunk back to back.
     */
    private static boolean wantsHarmfulPotion(ServerPlayer player, ItemStack stack) {
        if (stack.is(Items.OMINOUS_BOTTLE)) return wantsOminousBottle(player, stack);
        if (!stack.is(Items.POTION)) return false;
        boolean useful = false;
        int instantDamage = 0;
        for (MobEffectInstance effect : contents(stack).getAllEffects()) {
            if (effect.getEffect().value().getCategory() != MobEffectCategory.HARMFUL) continue;
            if (effect.is(MobEffects.HARM)) {
                instantDamage += Math.max(6 << effect.getAmplifier(), 0);
                useful = true;
            } else if (!effect.getEffect().value().isInstantenous()) {
                MobEffectInstance current = player.getEffect(effect.getEffect());
                if (current == null || current.getAmplifier() < effect.getAmplifier()
                        || (!current.isInfiniteDuration() && current.getDuration() <= REFRESH_THRESHOLD_TICKS)) {
                    useful = true;
                }
            }
        }
        return useful && (instantDamage == 0 || player.getHealth() > instantDamage);
    }

    /**
     * Negative Imbibition drinks an ominous bottle (if the config lets it) when it would give a Bad Omen stronger than
     * any omen the player already has: Bad Omen, or the Raid or Trial Omen it turns into. So it isn't drunk back to
     * back while an omen is waiting to go off.
     */
    private static boolean wantsOminousBottle(ServerPlayer player, ItemStack bottle) {
        if (!FunkysConfig.TUNING_IMBIBITION_OMINOUS_BOTTLES.get()) return false;
        int amplifier = bottle.getOrDefault(DataComponents.OMINOUS_BOTTLE_AMPLIFIER, 0);
        for (Holder<MobEffect> omen : java.util.List.of(MobEffects.BAD_OMEN, MobEffects.RAID_OMEN, MobEffects.TRIAL_OMEN)) {
            MobEffectInstance current = player.getEffect(omen);
            if (current != null && current.getAmplifier() >= amplifier) return false;
        }
        return true;
    }

    /** Health the potion would restore: Instant Health heals at once, Regeneration over its whole duration. */
    private static int healAmount(ServerPlayer player, ItemStack potion) {
        int heal = 0;
        for (MobEffectInstance effect : contents(potion).getAllEffects()) {
            int amplifier = effect.getAmplifier();
            if (effect.is(MobEffects.HEAL)) {
                heal += Math.max(4 << amplifier, 0);
            } else if (effect.is(MobEffects.REGENERATION)) {
                // Drinking won't do anything if an equal or stronger Regeneration is already running
                MobEffectInstance current = player.getEffect(MobEffects.REGENERATION);
                if (current != null && current.getAmplifier() >= amplifier) continue;
                int interval = Math.max(50 >> amplifier, 1);
                heal += effect.getDuration() / interval;
            }
        }
        return heal;
    }

    /** Worth drinking: it fits what the player is missing, or they're at 3 hearts or less, where any heal will do. */
    private static boolean fitsMissingHealth(ServerPlayer player, int heal) {
        return heal > 0 && (isLow(player) || fitsExactly(player, heal));
    }

    /** Empty Overguard hearts count as missing health: healing past full health fills them, so none is wasted. */
    private static boolean fitsExactly(ServerPlayer player, int heal) {
        return heal > 0 && player.getMaxHealth() - player.getHealth() + OverguardEffect.space(player) >= heal;
    }

    /** At or below this much health, a health potion is drunk even if some of it is wasted. */
    private static final float LOW_HEALTH = 6.0F;

    private static boolean isLow(ServerPlayer player) {
        return player.getHealth() <= LOW_HEALTH;
    }

    // Positive Imbibition: only regular drinkable potions, and never one that would also hurt the player
    private static boolean isBeneficialPotion(ItemStack stack) {
        if (!stack.is(Items.POTION)) return false;
        for (MobEffectInstance effect : contents(stack).getAllEffects()) {
            if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) return false;
        }
        return true;
    }

    // Beacon/conduit effects top themselves up, and infinite or instant effects have no timer to replenish
    private static boolean isRefreshable(MobEffectInstance effect) {
        MobEffect type = effect.getEffect().value();
        return type.getCategory() == MobEffectCategory.BENEFICIAL && !type.isInstantenous()
                && !effect.isAmbient() && !effect.isInfiniteDuration();
    }

    private static PotionContents contents(ItemStack stack) {
        return stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
    }

    // Player#playSound skips the player themselves (their client normally predicts it), so broadcast to everyone
    private static void playDrinkSound(ServerPlayer player, ItemStack stack) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), stack.getDrinkingSound(),
                SoundSource.PLAYERS, 0.5F, player.getRandom().nextFloat() * 0.1F + 0.9F);
    }

    // Same as drinking it by hand: effects, stats, advancements, and the empty bottle
    private static void finishDrinking(ServerPlayer player, Drink drink) {
        Inventory inventory = player.getInventory();
        ItemStack stack = inventory.getItem(drink.slot);
        ItemStack result = stack.finishUsingItem(player.level(), player);
        if (result != stack) inventory.setItem(drink.slot, result);
    }
}
