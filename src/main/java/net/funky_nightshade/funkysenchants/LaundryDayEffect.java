package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Laundry Day (melee weapons): each melee hit has a 10% chance to knock one piece of the target's armor off, at
 * random, and drop it at their feet. Armor with Curse of Binding (or anything else that stops armor coming off)
 * stays on. Copies made by Curse of Duplication and summons lose the piece rather than dropping it, since theirs is
 * a copy.
 */
public final class LaundryDayEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "laundry_day")
    );
    private static final float CHANCE = 0.10F;
    private static final int PICKUP_DELAY_TICKS = 40;
    private static final EquipmentSlot[] ARMOR = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    LaundryDayEffect() {}

    // After the hit lands, so a blocked or cancelled hit doesn't strip anything
    @SubscribeEvent
    public void onDamaged(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || event.getNewDamage() <= 0.0F) return;
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.IS_PROJECTILE)
                || !(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker) return;
        if (ModdedGear.netLevel(ModdedGear.attackGear(attacker), KEY) <= 0) return;
        if (victim.getRandom().nextFloat() >= CHANCE) return;

        List<EquipmentSlot> removable = new ArrayList<>();
        for (EquipmentSlot slot : ARMOR) {
            ItemStack worn = victim.getItemBySlot(slot);
            if (!worn.isEmpty() && !EnchantmentHelper.has(worn, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
                removable.add(slot);
            }
        }
        if (removable.isEmpty()) return;

        EquipmentSlot slot = removable.get(victim.getRandom().nextInt(removable.size()));
        ItemStack piece = victim.getItemBySlot(slot).copy();
        victim.setItemSlot(slot, ItemStack.EMPTY);
        victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.NEUTRAL, 1.0F, 0.8F);
        if (CurseOfDuplicationEffect.isDuplicate(victim) || SummonerEffect.isSummon(victim)) return;
        // Gear put on after the mob spawned (by a command) can still carry vanilla enchantments: they become bound mods,
        // as they would have on spawning, or the dropped piece would be deleted as unmodded
        UnmoddedEnchantmentRemover.keepsMobEnchantments(piece, victim.level());
        // Flung off away from the attacker, so it lands where it can be seen
        ItemEntity dropped = new ItemEntity(victim.level(), victim.getX(), victim.getY() + victim.getBbHeight() * 0.6,
                victim.getZ(), piece);
        net.minecraft.world.phys.Vec3 away = victim.position().subtract(attacker.position()).multiply(1, 0, 1);
        away = away.lengthSqr() < 1.0E-4 ? net.minecraft.world.phys.Vec3.ZERO : away.normalize().scale(0.25);
        dropped.setDeltaMovement(away.x, 0.3, away.z);
        // Long enough that neither the wearer nor the attacker snatches it straight back up
        dropped.setPickUpDelay(PICKUP_DELAY_TICKS);
        // Knocked off rather than thrown, so a Loyal Retriever wolf can fetch its owner's back
        LoyalRetrieverEffect.markRetrievable(dropped);
        victim.level().addFreshEntity(dropped);
    }
}
