package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

public final class CurseOfEncumbermentEffect {
    private static final ResourceKey<Enchantment> CURSE_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "curse_of_encumberment")
    );
    // 25% of the 36 main inventory slots (hotbar included; armor and offhand are not counted)
    private static final int SLOTS_PER_LEVEL = 9;

    CurseOfEncumbermentEffect() {}

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) return;

        int level = hasCurse(player) ? countFullSlots(player) / SLOTS_PER_LEVEL : 0;
        int amplifier = level - 1;
        MobEffectInstance current = player.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        boolean fromCurse = current != null && isFromCurse(current);

        if (level == 0) {
            if (fromCurse) player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
            return;
        }
        if (fromCurse && current.getAmplifier() == amplifier) return;
        // Slowness from elsewhere that is at least as strong wins; the curse reapplies when it ends
        if (current != null && !fromCurse && current.getAmplifier() >= amplifier) return;

        // addEffect can't lower an existing level, so ours has to be removed first
        if (fromCurse) player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        player.addEffect(new MobEffectInstance(
                MobEffects.MOVEMENT_SLOWDOWN, MobEffectInstance.INFINITE_DURATION, amplifier, false, false, true));
    }

    // Identified by its flags rather than tracked in a map, so it still gets cleaned up after a relog
    private static boolean isFromCurse(MobEffectInstance effect) {
        return effect.isInfiniteDuration() && !effect.isAmbient() && !effect.isVisible() && effect.showIcon();
    }

    private static int countFullSlots(Player player) {
        int full = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty()) full++;
        }
        return full;
    }

    private static boolean hasCurse(Player player) {
        for (ItemStack armor : player.getArmorSlots()) {
            if (ModdedGear.modKeys(armor).contains(CURSE_KEY)) return true;
        }
        return false;
    }
}
