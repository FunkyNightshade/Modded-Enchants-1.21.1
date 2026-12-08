package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Wolf armor effects vanilla doesn't provide, because wolf armor sits in the body slot:
 * <ul>
 *     <li>Protection only counts in the four humanoid armor slots, so it's applied here: 4% less damage per level,
 *     which also means less wear on the armor, since wolf armor soaks up most hits itself.</li>
 *     <li>Mending only repairs the player's own gear, so experience the owner picks up while their wolf is within
 *     {@link #RANGE} blocks also mends its armor, at the same rate and using up experience the same way.</li>
 *     <li>Frost Walker only works from the feet slot, so its own effect is run here for the wolf: it freezes water
 *     under its paws as it walks and isn't burned by magma blocks.</li>
 * </ul>
 */
public final class WolfArmorEffects {
    private static final ResourceKey<Enchantment> PROTECTION_KEY = ResourceKey.create(
            Registries.ENCHANTMENT, ResourceLocation.withDefaultNamespace("protection"));
    private static final ResourceKey<Enchantment> MENDING_KEY = ResourceKey.create(
            Registries.ENCHANTMENT, ResourceLocation.withDefaultNamespace("mending"));
    private static final ResourceKey<Enchantment> FROST_WALKER_KEY = ResourceKey.create(
            Registries.ENCHANTMENT, ResourceLocation.withDefaultNamespace("frost_walker"));
    private static final int MAX_PROTECTION = 20; // vanilla's cap on protection points

    // Game time of each player's latest orb pickup, so only orb experience mends wolf armor, not /xp or smelting
    private final Map<Player, Long> orbPickups = new WeakHashMap<>();

    WolfArmorEffects() {}

    /** Living, tamed wolves owned by this player within {@link #RANGE} blocks that wear armor, nearest first. */
    public static List<Wolf> armoredWolvesNear(Player owner) {
        return owner.level().getEntitiesOfClass(Wolf.class, owner.getBoundingBox().inflate(FunkysConfig.TUNING_WOLF_ARMOR_RANGE.get()),
                        wolf -> wolf.isAlive() && wolf.isOwnedBy(owner) && wolf.hasArmor()
                                && wolf.distanceToSqr(owner) <= FunkysConfig.TUNING_WOLF_ARMOR_RANGE.get() * FunkysConfig.TUNING_WOLF_ARMOR_RANGE.get())
                .stream()
                .sorted(Comparator.comparingDouble(wolf -> wolf.distanceToSqr(owner)))
                .toList();
    }

    @SubscribeEvent
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        // Wolves and horses alike
        if (!ArmoredPets.isArmoredPetType(event.getEntity()) || event.getEntity().level().isClientSide) return;
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || event.getSource().is(DamageTypeTags.BYPASSES_ENCHANTMENTS)) return;
        ItemStack armor = ArmoredPets.armorOf(event.getEntity());

        // Frost Walker's immunity to magma blocks
        if (event.getSource().is(DamageTypeTags.BURN_FROM_STEPPING)
                && ModdedGear.netLevel(armor, FROST_WALKER_KEY) > 0) {
            event.setCanceled(true);
            return;
        }

        int level = ModdedGear.netLevel(armor, PROTECTION_KEY);
        if (level > 0) {
            event.setAmount(event.getAmount() * (1.0F - Math.min(level, MAX_PROTECTION) * FunkysConfig.TUNING_WOLF_ARMOR_PROTECTION_PER_LEVEL.get()));
        }
    }

    // Vanilla Frost Walker's own effect, so it freezes the same disk of water it would under a player's boots
    @SubscribeEvent
    public void onWolfTick(EntityTickEvent.Post event) {
        // Wolves and horses alike
        if (!(event.getEntity() instanceof net.minecraft.world.entity.Mob pet) || !ArmoredPets.isArmoredPetType(pet)
                || !(pet.level() instanceof ServerLevel level) || !pet.isAlive()) return;
        ItemStack armor = pet.getBodyArmorItem();
        if (armor.isEmpty()) return;
        int frostWalker = ModdedGear.netLevel(armor, FROST_WALKER_KEY);
        if (frostWalker <= 0) return;
        level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolder(FROST_WALKER_KEY)
                .ifPresent(enchantment -> enchantment.value().runLocationChangedEffects(level, frostWalker,
                        new EnchantedItemInUse(armor, EquipmentSlot.BODY, pet), pet));
    }

    @SubscribeEvent
    public void onPickupXp(PlayerXpEvent.PickupXp event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide) orbPickups.put(player, player.level().getGameTime());
    }

    // Runs after the player's own Mending has had its share, on whatever the orb has left to give
    @SubscribeEvent
    public void onXpChange(PlayerXpEvent.XpChange event) {
        Player player = event.getEntity();
        if (!(player.level() instanceof ServerLevel level) || event.getAmount() <= 0) return;
        Long pickup = orbPickups.remove(player);
        if (pickup == null || pickup != level.getGameTime()) return;

        int xp = event.getAmount();
        for (Wolf wolf : armoredWolvesNear(player)) {
            if (xp <= 0) break;
            ItemStack armor = wolf.getBodyArmorItem();
            if (!armor.isDamaged() || ModdedGear.netLevel(armor, MENDING_KEY) <= 0) continue;
            xp = mend(level, armor, xp);
        }
        event.setAmount(xp);
    }

    /** Vanilla's orb repair: returns the experience left over. */
    private static int mend(ServerLevel level, ItemStack armor, int xp) {
        int repairable = EnchantmentHelper.modifyDurabilityToRepairFromXp(level, armor, xp);
        if (repairable <= 0) return xp;
        int repaired = Math.min(repairable, armor.getDamageValue());
        armor.setDamageValue(armor.getDamageValue() - repaired);
        return xp - repaired * xp / repairable;
    }
}
