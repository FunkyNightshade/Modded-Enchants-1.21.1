package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.WeakHashMap;

public final class CurseOfDisorientationEffect {
    private static final ResourceKey<Enchantment> CURSE_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath("moddedenchants", "curse_of_disorientation")
    );
    private static final ResourceKey<MobEffect> NAUSEA_KEY = ResourceKey.create(
            Registries.MOB_EFFECT,
            ResourceLocation.fromNamespaceAndPath("minecraft", "nausea")
    );

    // Track ticks since last random teleport per player (5-10 minutes = 6000-12000 ticks)
    private final Map<LivingEntity, Integer> teleportTicks = new WeakHashMap<>();
    private final Map<LivingEntity, int[]> targetTicks = new WeakHashMap<>();
    // Cooldown for damage-triggered teleportation (3 seconds = 60 ticks)
    private final Map<LivingEntity, Integer> damageCooldownTicks = new WeakHashMap<>();
    private static final int DAMAGE_COOLDOWN = 60; // 3 seconds
    private static final int TELEPORT_ATTEMPTS = 16; // same as vanilla chorus fruit
    private static final int WOBBLE_TICKS = 100; // 5 seconds from full strength down to nothing
    // The wobble needs the effect active throughout (see DisorientationWobbleClient)
    private static final int NAUSEA_DURATION = WOBBLE_TICKS + 5;

    CurseOfDisorientationEffect() {}

    @SubscribeEvent
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) return;
        // Only players, and wolves and horses through their body armor; other mobs ignore the curse
        if (!(entity instanceof Player) && !ArmoredPets.isArmoredPetType(entity)) return;
        // This event fires before vanilla's shield check, so blocked hits have to be ruled out here
        if (entity.isDamageSourceBlocked(event.getSource())) return;

        if (hasCurse(entity)) {
            // Check cooldown
            int cooldown = damageCooldownTicks.getOrDefault(entity, 0);
            if (cooldown > 0) {
                return;
            }
            // Only a successful teleport starts the cooldown
            if (teleportLikeChorusFruit(entity)) {
                damageCooldownTicks.put(entity, DAMAGE_COOLDOWN);
            }
        }
    }

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        tick(event.getEntity());
    }

    // A wolf or horse wearing the curse on its armor wanders off the same way
    @SubscribeEvent
    public void onEntityTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof LivingEntity pet && ArmoredPets.isArmoredPetType(pet) && pet.isAlive()) tick(pet);
    }

    private void tick(LivingEntity player) {
        if (player.level().isClientSide) return;
        if (!(player.level() instanceof ServerLevel)) return;

        if (!hasCurse(player)) {
            teleportTicks.remove(player);
            targetTicks.remove(player);
            damageCooldownTicks.remove(player);
            return;
        }

        // Get or set target tick (random 5-10 minutes = 6000-12000 ticks)
        int[] target = targetTicks.computeIfAbsent(player, k -> {
            int randomTicks = 6000 + player.getRandom().nextInt(6001); // 6000 to 12000
            return new int[]{randomTicks};
        });

        // Increment current ticks
        int ticks = teleportTicks.merge(player, 1, Integer::sum);

        if (ticks >= target[0]) {
            // Teleport the player
            teleportLikeChorusFruit(player);
            // Reset and set new random target
            teleportTicks.put(player, 0);
            target[0] = 6000 + player.getRandom().nextInt(6001);
        }
        // Decrease damage cooldown
        int cooldown = damageCooldownTicks.getOrDefault(player, 0);
        if (cooldown > 0) {
            damageCooldownTicks.put(player, cooldown - 1);
        }
    }

    private static boolean teleportLikeChorusFruit(LivingEntity player) {
        Level level = player.level();
        int minY = level.getMinBuildHeight();
        int maxY = minY + ((ServerLevel) level).getLogicalHeight() - 1;

        // A single random spot often fails (inside a wall, in liquid, no floor), so retry like chorus fruit
        for (int attempt = 0; attempt < TELEPORT_ATTEMPTS; attempt++) {
            double x = player.getX() + (player.getRandom().nextInt(33) - 16);
            double y = Mth.clamp(player.getY() + (player.getRandom().nextInt(17) - 8), minY, maxY);
            double z = player.getZ() + (player.getRandom().nextInt(33) - 16);

            if (player.isPassenger()) {
                player.stopRiding();
            }
            // A horse that blinks away throws its rider
            if (player.isVehicle()) player.ejectPassengers();

            if (player.randomTeleport(x, y, z, true)) {
                // Play the chorus fruit teleport sound
                level.playSound(
                        null,
                        player.getX(),
                        player.getY(),
                        player.getZ(),
                        net.minecraft.sounds.SoundEvents.CHORUS_FRUIT_TELEPORT,
                        player.getSoundSource(),
                        1.0F,
                        1.0F
                );
                player.resetFallDistance();
                var nauseaOpt = level.registryAccess().registryOrThrow(Registries.MOB_EFFECT).getHolder(NAUSEA_KEY);
                if (nauseaOpt.isPresent() && player instanceof Player) {
                    player.addEffect(new MobEffectInstance(nauseaOpt.get(), NAUSEA_DURATION, 0, false, false, true));
                    // Sent after the effect so the client already has it when the wobble starts
                    if (player instanceof ServerPlayer serverPlayer) {
                        PacketDistributor.sendToPlayer(serverPlayer, new DisorientationWobblePayload(WOBBLE_TICKS));
                    }
                }
                return true;
            }
        }
        return false;
    }

    private static boolean hasCurse(LivingEntity player) {
        // Check all armor slots, and the body slot for a wolf
        EquipmentSlot[] armorSlots = {
                EquipmentSlot.FEET,
                EquipmentSlot.LEGS,
                EquipmentSlot.CHEST,
                EquipmentSlot.HEAD,
                EquipmentSlot.BODY // wolf and horse armor
        };

        for (EquipmentSlot slot : armorSlots) {
            ItemStack armor = player.getItemBySlot(slot);
            if (hasCurseOnItem(armor)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasCurseOnItem(ItemStack item) {
        return ModdedGear.modKeys(item).contains(CURSE_KEY);
    }
}
