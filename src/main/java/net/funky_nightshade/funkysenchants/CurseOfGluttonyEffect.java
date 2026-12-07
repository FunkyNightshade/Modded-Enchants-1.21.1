package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/** Applied through PlayerMixin and FoodDataMixin, which cover every source of food exhaustion. */
public final class CurseOfGluttonyEffect {
    private static final ResourceKey<Enchantment> CURSE_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "curse_of_gluttony")
    );
    private static final float EXHAUSTION_MULTIPLIER = 2.0F;

    private CurseOfGluttonyEffect() {}

    public static float scaleExhaustion(Player player, float exhaustion) {
        return hasCurse(player) ? exhaustion * EXHAUSTION_MULTIPLIER : exhaustion;
    }

    private static boolean hasCurse(Player player) {
        for (ItemStack armor : player.getArmorSlots()) {
            if (ModdedGear.modKeys(armor).contains(CURSE_KEY)) return true;
        }
        return false;
    }
}
