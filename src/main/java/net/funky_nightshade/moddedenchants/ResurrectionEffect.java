package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Resurrection: when the wearer dies (and no totem saved them), they keep their whole inventory and XP,
 * and respawn exactly where they died at half a heart with just enough Regeneration to heal to full.
 * The mod is used up on respawn.
 *
 * <p>On wolf or horse armor, the pet is brought back on the spot instead, with the same half-heart start and effects.
 */
public final class ResurrectionEffect {
    private static final ResourceKey<Enchantment> RESURRECTION_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "resurrection")
    );
    /** Set on the dying player; holds where to bring them back. */
    private static final String DEATH_POINT_TAG = ModdedEnchants.MODID + ":resurrection_point";
    /** Set on the respawned player until the respawn event applies the half-heart start. */
    private static final String PENDING_TAG = ModdedEnchants.MODID + ":resurrection_pending";

    private static final int REGEN_AMPLIFIER = 1;
    // Regeneration heals 1 HP every (50 >> amplifier) ticks
    private static final int TICKS_PER_HEAL = 50 >> REGEN_AMPLIFIER;
    private static final double EFFECT_RANGE = 64.0;

    ResurrectionEffect() {}

    public static boolean isResurrecting(Player player) {
        return player.getPersistentData().contains(DEATH_POINT_TAG);
    }

    // Lowest priority so anything that cancels the death runs first. Vanilla and Phoenix
    // totems are checked before death is even reached, so they always take precedence.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDeath(LivingDeathEvent event) {
        // Void and /kill: coming back in place would just die again
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (event.getEntity() instanceof net.minecraft.world.entity.Mob pet && ArmoredPets.isArmoredPetType(pet)
                && !pet.level().isClientSide()) {
            if (revivePet(pet)) event.setCanceled(true);
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()) return;
        if (!ModdedGear.modKeys(player.getItemBySlot(EquipmentSlot.CHEST)).contains(RESURRECTION_KEY)) return;

        CompoundTag point = new CompoundTag();
        point.putString("dimension", player.level().dimension().location().toString());
        point.putDouble("x", player.getX());
        point.putDouble("y", player.getY());
        point.putDouble("z", player.getZ());
        point.putFloat("yRot", player.getYRot());
        point.putFloat("xRot", player.getXRot());
        player.getPersistentData().put(DEATH_POINT_TAG, point);
    }

    @SubscribeEvent
    public void onExperienceDrop(LivingExperienceDropEvent event) {
        if (event.getEntity() instanceof Player player && isResurrecting(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onRespawnPosition(PlayerRespawnPositionEvent event) {
        if (event.isFromEndFight()) return;
        CompoundTag point = event.getEntity().getPersistentData().getCompound(DEATH_POINT_TAG);
        if (point.isEmpty() || !(event.getEntity() instanceof ServerPlayer player)) return;

        ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.parse(point.getString("dimension")));
        ServerLevel level = player.server.getLevel(dimension);
        if (level == null) return;

        event.setDimensionTransition(new DimensionTransition(
                level,
                new Vec3(point.getDouble("x"), point.getDouble("y"), point.getDouble("z")),
                Vec3.ZERO,
                point.getFloat("yRot"),
                point.getFloat("xRot"),
                DimensionTransition.DO_NOTHING));
    }

    @SubscribeEvent
    public void onClone(PlayerEvent.Clone event) {
        Player original = event.getOriginal();
        if (!event.isWasDeath() || !isResurrecting(original)) return;
        Player player = event.getEntity();

        // Same as the keepInventory game rule
        player.getInventory().replaceWith(original.getInventory());
        player.experienceLevel = original.experienceLevel;
        player.totalExperience = original.totalExperience;
        player.experienceProgress = original.experienceProgress;
        player.setScore(original.getScore());

        ModdedGear.consumeMod(player.getItemBySlot(EquipmentSlot.CHEST), RESURRECTION_KEY);
        player.getPersistentData().putBoolean(PENDING_TAG, true);
    }

    @SubscribeEvent
    public void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        Player player = event.getEntity();
        if (!player.getPersistentData().getBoolean(PENDING_TAG)) return;
        player.getPersistentData().remove(PENDING_TAG);

        startAtHalfHeart(player);
        ModAdvancements.award(player, ModAdvancements.RESURRECTED);
        playResurrectionEffects(player);
    }

    /** Brings a wolf or horse wearing Resurrection on its armor back where it fell, as fresh as a respawned player. */
    private static boolean revivePet(net.minecraft.world.entity.Mob pet) {
        ItemStack armor = pet.getItemBySlot(EquipmentSlot.BODY);
        if (!ModdedGear.modKeys(armor).contains(RESURRECTION_KEY)) return false;
        ModdedGear.consumeMod(armor, RESURRECTION_KEY);

        // A respawned player starts clean, so the pet does too
        pet.removeAllEffects();
        pet.clearFire();
        pet.setAirSupply(pet.getMaxAirSupply());
        pet.resetFallDistance();
        pet.setDeltaMovement(Vec3.ZERO);
        startAtHalfHeart(pet);
        SacrificialPawnEffect.markRevived(pet);
        playResurrectionEffects(pet);
        return true;
    }

    /** Half a heart, with just enough Regeneration to heal back to full. */
    private static void startAtHalfHeart(LivingEntity entity) {
        entity.setHealth(1.0F);
        int missingHealth = Mth.ceil(entity.getMaxHealth() - entity.getHealth());
        if (missingHealth > 0) {
            entity.addEffect(new MobEffectInstance(MobEffects.REGENERATION,
                    missingHealth * TICKS_PER_HEAL, REGEN_AMPLIFIER));
        }
    }

    private static void playResurrectionEffects(LivingEntity entity) {
        if (!(entity.level() instanceof ServerLevel level)) return;
        double x = entity.getX();
        double y = entity.getY();
        double z = entity.getZ();
        level.playSound(null, x, y, z, SoundEvents.TOTEM_USE, entity.getSoundSource(), 1.0F, 1.0F);
        PacketDistributor.sendToPlayersNear(level, null, x, y, z, EFFECT_RANGE, new ResurrectionPayload(x, y, z));
    }
}
