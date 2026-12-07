package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;

/**
 * Overguard (epic, chestplates, I-V): the epic version of Draconic Overguard. Extra hearts, one per level (5 at V),
 * that take damage before health. Unlike dragon hearts, a hit bigger than they hold goes through to health.
 * <p>
 * The hearts are filled by Regeneration and Instant Health: whatever healing they'd give past full health goes into
 * them instead of being lost (see RegenerationMobEffectMixin and HealOrHarmMobEffectMixin, which mark the heals).
 * Imbibition counts the empty extra hearts as missing health, so it drinks to fill them too.
 * <p>
 * The hearts are stored on the chestplate, like dragon hearts; taking the mod out loses them
 * (see ModdingBenchMenu.applyMods). Incompatible with Draconic Overguard and Mob Essence.
 */
public final class OverguardEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "overguard"));
    /** One heart (two health) per level, so 5 at level V. */
    static final float HEALTH_PER_LEVEL = 2.0F;

    /** Set while Regeneration or Instant Health heals, so only their overflow fills the hearts. */
    private static boolean potionHealing;

    OverguardEffect() {}

    public static void setPotionHealing(boolean healing) {
        potionHealing = healing;
    }

    // ---------------------------------------------------------------- the hearts, on the chestplate

    public static ItemStack chestplate(LivingEntity entity) {
        return entity.getItemBySlot(EquipmentSlot.CHEST);
    }

    public static int level(ItemStack chestplate) {
        return ModdedGear.netLevel(chestplate, KEY);
    }

    /** How much health the chestplate's overguard hearts can hold. */
    public static float capacity(ItemStack chestplate) {
        return level(chestplate) * HEALTH_PER_LEVEL;
    }

    /** How much health is stored in the chestplate's overguard hearts (none without the mod). */
    public static float stored(ItemStack chestplate) {
        float capacity = capacity(chestplate);
        if (capacity <= 0) return 0;
        return Math.min(capacity, chestplate.getOrDefault(FunkysEnchants.OVERGUARD_HEARTS.get(), 0.0F));
    }

    /** How much more health the player's overguard hearts could take: Imbibition counts it as missing health. */
    public static float space(LivingEntity entity) {
        ItemStack chestplate = chestplate(entity);
        return Math.max(0, capacity(chestplate) - stored(chestplate));
    }

    private static void setStored(ItemStack chestplate, float health) {
        if (health <= 0) chestplate.remove(FunkysEnchants.OVERGUARD_HEARTS.get());
        else chestplate.set(FunkysEnchants.OVERGUARD_HEARTS.get(), health);
    }

    /** Whether this is an Overguard mod, for losing the hearts when it's taken out. */
    public static boolean isOverguardMod(ItemStack mod) {
        EnchantMod enchantMod = mod.get(FunkysEnchants.ENCHANT_MOD.get());
        return enchantMod != null && enchantMod.enchantment().equals(KEY);
    }

    /** Puts health into the overguard hearts, as much as fits. */
    public static void fill(LivingEntity entity, float health) {
        if (health <= 0 || !(entity instanceof Player) || entity.level().isClientSide) return;
        ItemStack chestplate = chestplate(entity);
        float capacity = capacity(chestplate);
        if (capacity <= 0) return;
        setStored(chestplate, Math.min(capacity, stored(chestplate) + health));
    }

    // ---------------------------------------------------------------- filling and taking damage

    /**
     * Regeneration and Instant Health healing past full health goes into the hearts. Runs last, so the amount is
     * the one that actually heals. (Regeneration at full health never calls heal: its mixin fills the hearts itself.)
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onHeal(LivingHealEvent event) {
        if (!potionHealing || event.isCanceled()) return;
        LivingEntity entity = event.getEntity();
        if (entity.getHealth() <= 0) return;
        fill(entity, entity.getHealth() + event.getAmount() - entity.getMaxHealth());
    }

    /**
     * Damage that gets through armor and absorption goes to the overguard hearts first; whatever they can't hold
     * goes on to health. Damage nothing can stop (the void, /kill) goes straight through.
     */
    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) return;
        float damage = event.getNewDamage();
        if (damage <= 0 || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        ItemStack chestplate = chestplate(player);
        float stored = stored(chestplate);
        if (stored <= 0) return;
        float absorbed = Math.min(stored, damage);
        setStored(chestplate, stored - absorbed);
        event.setNewDamage(damage - absorbed);
    }
}
