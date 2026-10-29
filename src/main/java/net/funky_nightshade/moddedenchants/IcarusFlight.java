package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.effect.MobEffects;

public final class IcarusFlight {
    public static boolean canStartFlying(Player player) {
        return !player.onGround() && !player.isFallFlying() && !player.isInWater()
                && !player.hasEffect(MobEffects.LEVITATION)
                && hasIcarus(player.getItemBySlot(EquipmentSlot.CHEST));
    }

    public static void damageChestplate(LivingEntity entity, int flightTicks) {
        if (entity.level().isClientSide || flightTicks <= 0 || flightTicks % 20 != 0) return;

        ItemStack chestplate = entity.getItemBySlot(EquipmentSlot.CHEST);
        if (hasIcarus(chestplate)) {
            ItemStack beforeDamage = chestplate.copy();
            chestplate.hurtAndBreak(1, entity, EquipmentSlot.CHEST);
            if (chestplate.isEmpty()) {
                ModdedGear.dropInstalledMods(beforeDamage, entity);
            }
        }
    }

    public static ItemStack getElytraForFlight(LivingEntity entity, EquipmentSlot slot, ItemStack equipped) {
        if (slot == EquipmentSlot.CHEST && hasIcarus(equipped)) {
            return new ItemStack(Items.ELYTRA);
        }
        return equipped;
    }

    public static boolean canElytraFly(ItemStack stack, LivingEntity entity) {
        if (entity instanceof Player player
                && player.getItemBySlot(EquipmentSlot.CHEST) == stack
                && hasIcarus(stack)) {
            return true;
        }
        return stack.canElytraFly(entity);
    }

    private static boolean hasIcarus(ItemStack chestplate) {
        for (ItemStack mod : ModdedGear.installedMods(chestplate)) {
            if (mod.get(ModdedEnchants.SPECIAL_MOD.get()) == SpecialModType.ICARUS) return true;
        }
        return false;
    }

}
