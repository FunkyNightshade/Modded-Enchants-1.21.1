package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Tracer (anything that takes mods): a thrown trident glows through walls for its thrower, with a trail of particles
 * leading from them to it, and a dropped item glows through walls for whoever dropped it (see {@link TracerClient}).
 * A player's gear dropped on death counts as theirs; an item nobody dropped glows for everyone nearby. The client
 * doesn't know what's on a thrown trident or a dropped item, so the server reminds the right clients which ones are
 * traced every so often. That also covers rejoining, or the entity's chunk loading again.
 */
public final class TracerEffect {
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "tracer"));
    /** How often the thrower is told, in ticks. The client forgets an entity after a few missed reminders. */
    static final int REMIND_INTERVAL = 10;

    TracerEffect() {}

    @SubscribeEvent
    public void onEntityTick(EntityTickEvent.Post event) {
        Entity entity = event.getEntity();
        if (entity.level().isClientSide || entity.tickCount % REMIND_INTERVAL != 1) return;
        if (entity instanceof ThrownTrident trident) {
            if (!(trident.getOwner() instanceof ServerPlayer owner) || owner.level() != trident.level()
                    || ModdedGear.netLevel(trident.getWeaponItem(), KEY) <= 0) return;
            PacketDistributor.sendToPlayer(owner, new TracerPayload(trident.getId()));
        } else if (entity instanceof ItemEntity item) {
            if (ModdedGear.netLevel(item.getItem(), KEY) <= 0) return;
            // Its owner's to find, if it has one here; otherwise anyone's who can see it
            if (item.getOwner() instanceof ServerPlayer owner) {
                if (owner.level() == item.level()) PacketDistributor.sendToPlayer(owner, new TracerPayload(item.getId()));
            } else {
                PacketDistributor.sendToPlayersTrackingEntity(item, new TracerPayload(item.getId()));
            }
        }
    }

    /** A player's traced gear spilled on death is still theirs to find (vanilla doesn't say who dropped it). */
    @SubscribeEvent
    public void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        for (ItemEntity drop : event.getDrops()) {
            if (drop.getOwner() == null && ModdedGear.netLevel(drop.getItem(), KEY) > 0) drop.setThrower(player);
        }
    }
}
