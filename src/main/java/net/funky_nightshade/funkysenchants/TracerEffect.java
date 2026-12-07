package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Tracer (tridents): a thrown trident glows through walls for its thrower, with a trail of particles leading from
 * them to it (see {@link TracerClient}). The client doesn't know what's on a thrown trident, so the server reminds
 * the thrower's client which tridents are traced every so often. That also covers rejoining, or the trident's chunk
 * loading again.
 */
public final class TracerEffect {
    static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "tracer"));
    /** How often the thrower is told, in ticks. The client forgets a trident after a few missed reminders. */
    static final int REMIND_INTERVAL = 10;

    TracerEffect() {}

    @SubscribeEvent
    public void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ThrownTrident trident) || trident.level().isClientSide
                || trident.tickCount % REMIND_INTERVAL != 1) return;
        if (!(trident.getOwner() instanceof ServerPlayer owner) || owner.level() != trident.level()
                || ModdedGear.netLevel(trident.getWeaponItem(), KEY) <= 0) return;
        PacketDistributor.sendToPlayer(owner, new TracerPayload(trident.getId()));
    }
}
