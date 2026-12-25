package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

import javax.annotation.Nullable;

public final class SpectralSlashEffect {
    public static final ResourceKey<Enchantment> SPECTRAL_SLASH_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "spectral_slash")
    );
    // Upright, like an overhead chop. Each slash then varies from this by up to MAX_TILT_RADIANS either way.
    private static final float BASE_TILT_RADIANS = 90.0F * Mth.DEG_TO_RAD;
    private static final float MAX_TILT_RADIANS = 35.0F * Mth.DEG_TO_RAD;
    // Same cutoff vanilla uses for a fully charged hit, so spam clicking can't spray waves
    private static final float MIN_ATTACK_CHARGE = 0.9F;

    SpectralSlashEffect() {}

    // Swings that hit an entity reach the server on their own. Other swings arrive as a SpectralSlashSwingPayload.
    @SubscribeEvent
    public void onAttackEntity(AttackEntityEvent event) {
        Player player = event.getEntity();
        // Player.attack resets the attack charge itself once this event has finished
        if (!player.level().isClientSide && canFire(player)) fire(player, event.getTarget());
    }

    /** Whether a swing right now should send out a wave. The client uses this too, to avoid sending useless packets. */
    public static boolean canFire(Player player) {
        return !player.isSpectator() && player.isAlive()
                && player.getAttackStrengthScale(0.5F) >= MIN_ATTACK_CHARGE
                && level(player.getMainHandItem()) > 0;
    }

    static void fire(Player player, @Nullable Entity meleeTarget) {
        Level level = player.level();
        Vec3 eyes = player.getEyePosition();
        Vec3 direction = player.getLookAngle();
        Vec3 center = eyes.add(direction.scale(SpectralSlash.SPAWN_DISTANCE));
        // Without this the wave could start on the far side of a wall the player is standing against
        if (level.clip(new ClipContext(eyes, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                .getType() != HitResult.Type.MISS) return;

        ItemStack weapon = player.getMainHandItem();
        float tilt = BASE_TILT_RADIANS + (player.getRandom().nextFloat() * 2.0F - 1.0F) * MAX_TILT_RADIANS;
        level.addFreshEntity(new SpectralSlash(level, player, weapon,
                (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE),
                level(weapon) * FunkysConfig.TUNING_SPECTRAL_SLASH_RANGE_PER_LEVEL.get(), center, direction, tilt, meleeTarget));
        // A ghostly wisp
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 2.0F, 2.0F);
    }

    private static int level(ItemStack sword) {
        return ModdedGear.netLevel(sword, SPECTRAL_SLASH_KEY);
    }
}
