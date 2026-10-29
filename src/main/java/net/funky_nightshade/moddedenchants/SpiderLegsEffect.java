package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

public final class SpiderLegsEffect {
    private final Map<ServerPlayer, Integer> climbingTicks = new WeakHashMap<>();

    @SubscribeEvent
    public void onPlayerTickPre(PlayerTickEvent.Pre event) {
        climb(event.getEntity());
    }

    @SubscribeEvent
    public void onPlayerTickPost(PlayerTickEvent.Post event) {
        Player entity = event.getEntity();
        if (!(entity instanceof ServerPlayer player)) return;

        ItemStack leggings = player.getItemBySlot(EquipmentSlot.LEGS);
        if (!canClimb(player, leggings)) {
            climbingTicks.remove(player);
            return;
        }

        int ticks = climbingTicks.merge(player, 1, Integer::sum);
        if (ticks >= 20) {
            climbingTicks.put(player, 0);
            ItemStack beforeDamage = leggings.copy();
            leggings.hurtAndBreak(1, player, EquipmentSlot.LEGS);
            if (leggings.isEmpty()) {
                ModdedGear.dropInstalledMods(beforeDamage, player);
            }
            if (leggings.isEmpty() || !hasSpiderLegs(leggings)) {
                climbingTicks.remove(player);
            }
        }
    }

    private static void climb(Player player) {
        ItemStack leggings = player.getItemBySlot(EquipmentSlot.LEGS);
        if (!canClimb(player, leggings)) return;

        Vec3 movement = player.getDeltaMovement();
        player.setDeltaMovement(movement.x, Math.max(movement.y, 0.1), movement.z);
    }

    private static boolean canClimb(Player player, ItemStack leggings) {
        return hasSpiderLegs(leggings) && player.isCrouching() && player.horizontalCollision
                && !player.isSpectator();
    }

    private static boolean hasSpiderLegs(ItemStack leggings) {
        for (ItemStack modStack : ModdedGear.installedMods(leggings)) {
            EnchantMod enchantMod = modStack.get(ModdedEnchants.ENCHANT_MOD.get());
            if (enchantMod != null
                    && enchantMod.enchantment().equals(SpecialModType.SPIDER_LEGS.enchantmentKey())
                    && modStack.get(ModdedEnchants.SPECIAL_MOD.get()) == SpecialModType.SPIDER_LEGS) {
                return true;
            }
        }
        return false;
    }
}
