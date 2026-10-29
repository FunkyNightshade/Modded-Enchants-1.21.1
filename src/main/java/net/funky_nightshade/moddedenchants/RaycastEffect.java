package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

public final class RaycastEffect {
    private static final ResourceKey<Enchantment> RAYCAST_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath("moddedenchants", "raycast")
    );

    RaycastEffect() {}

    @SubscribeEvent
    public void onArrowCreated(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;

        // Only handle arrows
        if (!(event.getEntity() instanceof AbstractArrow arrow)) return;

        // Only handle arrows shot by players
        if (!(arrow.getOwner() instanceof Player player)) return;

        // Get the bow used to shoot the arrow
        ItemStack weapon = arrow.getWeaponItem();
        if (weapon.isEmpty()) return;

        int raycastLevel = getRaycastLevel(weapon);
        if (raycastLevel <= 0) return;

        // Remove gravity from the arrow so it flies straight
        arrow.setNoGravity(true);
    }

    private static int getRaycastLevel(ItemStack bow) {
        int level = 0;
        for (ItemStack modStack : ModdedGear.installedMods(bow)) {
            EnchantMod mod = modStack.get(ModdedEnchants.ENCHANT_MOD.get());
            if (mod != null && mod.enchantment().equals(RAYCAST_KEY)) {
                level += mod.level();
            }
        }
        return level;
    }
}
