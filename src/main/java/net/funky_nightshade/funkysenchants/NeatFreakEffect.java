package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Boots: everything dropped on death lands in one neat pile where the wearer died, instead of scattering. */
public final class NeatFreakEffect {
    private static final ResourceKey<Enchantment> NEAT_FREAK_KEY = ResourceKey.create(
            Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "neat_freak"));

    // Who died wearing the boots. Checked at death, since by the time the drops are handed out the boots are
    // already off the wearer and among them.
    private final Set<LivingEntity> tidyDeaths = Collections.newSetFromMap(new WeakHashMap<>());

    NeatFreakEffect() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || event.isCanceled()) return;
        if (ModdedGear.netLevel(entity.getItemBySlot(EquipmentSlot.FEET), NEAT_FREAK_KEY) > 0) {
            tidyDeaths.add(entity);
        }
    }

    // Lowest, so drops other mods add (a retriever's carried item, duplicates) are tidied up too
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDrops(LivingDropsEvent event) {
        LivingEntity entity = event.getEntity();
        if (!tidyDeaths.remove(entity) || event.isCanceled()) return;
        // The middle of the block the wearer died in, so the pile sits square on it
        double x = Math.floor(entity.getX()) + 0.5;
        double z = Math.floor(entity.getZ()) + 0.5;
        double y = entity.getY();
        for (ItemEntity item : event.getDrops()) {
            item.setPos(x, y, z);
            item.setDeltaMovement(Vec3.ZERO);
        }
    }
}
