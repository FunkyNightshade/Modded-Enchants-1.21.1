package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Boots mod. The wearer never tramples farmland, and can walk on powder snow as if in leather boots (see
 * PowderSnowBlockMixin).
 */
public final class LightFootedEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "light_footed")
    );

    LightFootedEffect() {}

    public static boolean isWearing(Entity entity) {
        return entity instanceof LivingEntity living
                && ModdedGear.netLevel(living.getItemBySlot(EquipmentSlot.FEET), KEY) > 0;
    }

    @SubscribeEvent
    public void onFarmlandTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (isWearing(event.getEntity())) event.setCanceled(true);
    }
}
