package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

public final class DisarmingEffect {
    private static final ResourceKey<Enchantment> DISARMING_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath("moddedenchants", "disarming")
    );

    DisarmingEffect() {}

    @SubscribeEvent
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;

        DamageSource source = event.getSource();

        // Only trigger for melee attacks from living entities
        // Exclude projectile damage (arrows/tridents) to avoid interfering with ranged attacker AI
        if (source.is(DamageTypeTags.IS_PROJECTILE)) return;

        Entity attackerEntity = source.getDirectEntity();
        if (!(attackerEntity instanceof LivingEntity attacker)) return;

        // Check if the victim blocked with a shield
        if (!(victim instanceof Player player)) return;
        if (!player.isUsingItem() || !player.getUseItem().is(Items.SHIELD)) return;

        // Get the shield (the item being used for blocking)
        ItemStack shield = player.getUseItem();

        int disarmingLevel = getDisarmingLevel(shield);
        if (disarmingLevel <= 0) return;

        // 5% chance per level (up to 15% at level 3)
        double chance = disarmingLevel * 0.05;
        if (player.getRandom().nextDouble() >= chance) return;

        // Disarm the attacker: drop the item in their main hand
        ItemStack weapon = attacker.getMainHandItem();
        if (weapon.isEmpty()) return;

        // Copy the weapon BEFORE shrinking, so the drop has the correct item
        ItemStack drop = weapon.copy();
        attacker.getMainHandItem().shrink(1);
        attacker.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(
                attacker.level(),
                attacker.getX(),
                attacker.getY() + 0.5,
                attacker.getZ(),
                drop
        ));
    }

    private static int getDisarmingLevel(ItemStack shield) {
        int level = 0;
        for (ItemStack modStack : ModdedGear.installedMods(shield)) {
            EnchantMod mod = modStack.get(ModdedEnchants.ENCHANT_MOD.get());
            if (mod != null && mod.enchantment().equals(DISARMING_KEY)) {
                level += mod.level();
            }
        }
        return level;
    }
}
