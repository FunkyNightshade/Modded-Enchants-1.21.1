package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Draconic Overguard (legendary, chestplates, I-V): a shield of dragon hearts, two per level (10 at V), that takes damage before
 * health. A hit the hearts can't fully take still stops at them: nothing spills over onto real health.
 * <p>
 * The hearts start empty. Once they're used up and the player has been at full health for more than 15 seconds, the
 * Draconic Overguard effect starts by itself; drinking Dragon's Breath while wearing the chestplate (only then can it
 * be drunk) starts it any time the hearts aren't full. The effect drains health like Poison (1 every 25 ticks)
 * and turns every bit of health lost into dragon hearts. It ends once they're full, the player is down to half a
 * heart, the chestplate comes off or the player takes other damage.
 * <p>
 * The hearts are stored on the chestplate, so they come back when it's worn again; taking the mod out of it loses them
 * (see ModdingBenchMenu.applyMods).
 */
public final class DraconicOverguardEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "draconic_overguard"));
    /** Two hearts (four health) per level, so 10 at level V. */
    static final float HEALTH_PER_LEVEL = 4.0F;
    /** Poison's pace at level I. */
    private static final int DRAIN_INTERVAL = 25;
    private static final float DRAIN_AMOUNT = 1.0F;
    /** Down to this much health (half a heart), the effect ends. */
    private static final float HALF_HEART = 1.0F;
    /** With the hearts used up, the effect starts by itself after more than this long (15 s) at full health. */
    private static final int FULL_HEALTH_TICKS = 15 * 20;
    /** Each player's tick count when their health was last not full; weak, so players who leave drop out. */
    private static final java.util.Map<ServerPlayer, Integer> NOT_FULL_AT = new java.util.WeakHashMap<>();

    /** Set while the effect itself drains health, so the dragon hearts don't soak up their own filling. */
    private static boolean draining;

    DraconicOverguardEffect() {}

    // ---------------------------------------------------------------- the hearts, on the chestplate

    public static ItemStack chestplate(Player player) {
        return player.getItemBySlot(EquipmentSlot.CHEST);
    }

    public static int level(ItemStack chestplate) {
        return ModdedGear.netLevel(chestplate, KEY);
    }

    /** How much health the chestplate's dragon hearts can hold. */
    public static float capacity(ItemStack chestplate) {
        return level(chestplate) * HEALTH_PER_LEVEL;
    }

    /** How much health is stored in the chestplate's dragon hearts (none without the mod). */
    public static float stored(ItemStack chestplate) {
        float capacity = capacity(chestplate);
        if (capacity <= 0) return 0;
        return Math.min(capacity, chestplate.getOrDefault(FunkysEnchants.DRACONIC_HEARTS.get(), 0.0F));
    }

    /**
     * Whether the hearts look full: the heart row rounds what they hold up to the next half heart, so a bar that
     * shows full counts as full, even if a hit left them a fraction short.
     */
    private static boolean isFull(float stored, float capacity) {
        return Mth.ceil(stored) >= capacity;
    }

    private static void setStored(ItemStack chestplate, float health) {
        if (health <= 0) chestplate.remove(FunkysEnchants.DRACONIC_HEARTS.get());
        else chestplate.set(FunkysEnchants.DRACONIC_HEARTS.get(), health);
    }

    /** Whether this is a Draconic Overguard mod, for losing the hearts when it's taken out. */
    public static boolean isOverguardMod(ItemStack mod) {
        EnchantMod enchantMod = mod.get(FunkysEnchants.ENCHANT_MOD.get());
        return enchantMod != null && enchantMod.enchantment().equals(KEY);
    }

    // ---------------------------------------------------------------- drinking Dragon's Breath

    /**
     * Dragon's Breath can only be drunk with the mod on, the hearts not full, not already filling them and more than
     * half a heart of health to fill them with.
     */
    public static boolean canDrink(Player player) {
        ItemStack chestplate = chestplate(player);
        return capacity(chestplate) > 0 && !isFull(stored(chestplate), capacity(chestplate))
                && player.getHealth() > HALF_HEART
                && !player.hasEffect(FunkysEnchants.DRACONIC_OVERGUARD_EFFECT);
    }

    /**
     * Finishing a drink of Dragon's Breath: the effect starts and the bottle is left behind. Nothing happens (and none
     * is used up) if it can't be drunk any more, say the chestplate came off mid-drink.
     */
    public static ItemStack finishDrinking(ItemStack stack, Player player) {
        if (!canDrink(player)) return stack;
        if (!player.level().isClientSide) {
            player.addEffect(new MobEffectInstance(FunkysEnchants.DRACONIC_OVERGUARD_EFFECT,
                    MobEffectInstance.INFINITE_DURATION, 0, false, true, true));
            player.awardStat(Stats.ITEM_USED.get(Items.DRAGON_BREATH));
        }
        if (player.hasInfiniteMaterials()) return stack;
        stack.shrink(1);
        if (stack.isEmpty()) return new ItemStack(Items.GLASS_BOTTLE);
        if (!player.getInventory().add(new ItemStack(Items.GLASS_BOTTLE))) {
            player.drop(new ItemStack(Items.GLASS_BOTTLE), false);
        }
        return stack;
    }

    // ---------------------------------------------------------------- filling and taking damage

    /**
     * With the dragon hearts used up, the effect starts by itself once the player has been at full health for more than
     * 15 seconds. Dragon's Breath starts it any time.
     */
    private static void tryStartOnItsOwn(ServerPlayer player) {
        // When this player was last seen not ready to refill (their own tick count, so it starts over with a new entity):
        // short of full health, or with dragon hearts still left. The hearts soak up hits, so health can stay full the
        // whole time they're used up; the 15 seconds only start counting once the last of them is gone
        ItemStack chestplate = chestplate(player);
        if (capacity(chestplate) <= 0) return;
        if (player.getHealth() < player.getMaxHealth() || stored(chestplate) > 0) {
            NOT_FULL_AT.put(player, player.tickCount);
            return;
        }
        int notFullAt = NOT_FULL_AT.computeIfAbsent(player, p -> p.tickCount);
        if (player.tickCount - notFullAt <= FULL_HEALTH_TICKS) return;
        player.addEffect(new MobEffectInstance(FunkysEnchants.DRACONIC_OVERGUARD_EFFECT,
                MobEffectInstance.INFINITE_DURATION, 0, false, true, true));
    }

    /** The effect drains health into the hearts until they're full, or ends if the mod isn't worn. */
    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!player.hasEffect(FunkysEnchants.DRACONIC_OVERGUARD_EFFECT)) {
            tryStartOnItsOwn(player);
            return;
        }
        ItemStack chestplate = chestplate(player);
        float capacity = capacity(chestplate);
        if (capacity <= 0) {
            player.removeEffect(FunkysEnchants.DRACONIC_OVERGUARD_EFFECT);
            return;
        }
        if (isFull(stored(chestplate), capacity)) {
            fill(player, chestplate, capacity);
            return;
        }
        // Down to half a heart: the effect ends, so it never takes the last one
        if (player.getHealth() <= HALF_HEART) {
            player.removeEffect(FunkysEnchants.DRACONIC_OVERGUARD_EFFECT);
            return;
        }
        if (player.tickCount % DRAIN_INTERVAL != 0) return;

        // Takes no more than it takes to fill the hearts (if a hit left them a fraction short), and never below half a
        // heart
        float drain = Math.min(Math.min(DRAIN_AMOUNT, capacity - stored(chestplate)), player.getHealth() - HALF_HEART);
        float before = player.getHealth();
        draining = true;
        try {
            player.hurt(player.damageSources().magic(), drain);
        } finally {
            draining = false;
        }
        // Only health actually lost fills the hearts (absorption hearts soak the drain up first)
        float lost = before - player.getHealth();
        if (lost <= 0) return;
        float stored = Math.min(capacity, stored(chestplate) + lost);
        if (isFull(stored, capacity)) {
            fill(player, chestplate, capacity);
            return;
        }
        setStored(chestplate, stored);
        // That drain left half a heart: the effect ends right away
        if (player.getHealth() <= HALF_HEART) player.removeEffect(FunkysEnchants.DRACONIC_OVERGUARD_EFFECT);
    }

    /** The bar is full: the hearts are topped off to exactly full and the effect ends that same tick. */
    private static void fill(Player player, ItemStack chestplate, float capacity) {
        setStored(chestplate, capacity);
        player.removeEffect(FunkysEnchants.DRACONIC_OVERGUARD_EFFECT);
    }

    /**
     * Damage that gets through armor and absorption goes to the dragon hearts first, and all of a hit stops there,
     * even more than they hold. Damage nothing can stop (the void, /kill) goes straight through.
     * <p>
     * Any damage taken other than the effect's own drain also ends the Draconic Overguard effect, stopping the
     * filling (the 15 seconds at full health start over before it comes back on its own).
     */
    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Pre event) {
        if (draining || !(event.getEntity() instanceof Player player) || player.level().isClientSide) return;
        float damage = event.getNewDamage();
        if (damage <= 0) return;
        player.removeEffect(FunkysEnchants.DRACONIC_OVERGUARD_EFFECT);
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        ItemStack chestplate = chestplate(player);
        float stored = stored(chestplate);
        if (stored <= 0) return;
        setStored(chestplate, Math.max(0, stored - damage));
        event.setNewDamage(0);
    }
}
