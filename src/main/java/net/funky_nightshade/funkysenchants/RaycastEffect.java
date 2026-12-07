package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Raycast (bows and tridents): arrows and thrown tridents fly in a straight line, with no gravity. A trident that hits
 * nothing would slow to a stop and hang in the air out of reach (Loyalty only brings back one that's hit something),
 * so once it has slowed down it gets its gravity back and falls.
 */
public final class RaycastEffect {
    private static final ResourceKey<Enchantment> RAYCAST_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath("funkysenchants", "raycast")
    );

    /** On a raycast trident still flying without gravity. */
    private static final String FLOATING_TAG = "funkysenchants:raycast_floating";
    /** Below this speed (blocks per tick) a raycast trident falls. Thrown at full strength it starts at 2.5. */
    private static final double FALL_SPEED = 0.6;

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
        if (arrow instanceof ThrownTrident) arrow.getPersistentData().putBoolean(FLOATING_TAG, true);
    }

    /** A raycast trident gets its gravity back once it's slowed down, so it can't be stranded in the air. */
    @SubscribeEvent
    public void onTridentTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ThrownTrident trident) || trident.level().isClientSide
                || !trident.getPersistentData().getBoolean(FLOATING_TAG)) return;
        if (trident.getDeltaMovement().length() >= FALL_SPEED) return;
        trident.setNoGravity(false);
        trident.getPersistentData().remove(FLOATING_TAG);
    }

    private static int getRaycastLevel(ItemStack bow) {
        return ModdedGear.netLevel(bow, RAYCAST_KEY);
    }
}
