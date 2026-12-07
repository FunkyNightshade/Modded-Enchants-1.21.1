package net.funky_nightshade.funkysenchants;

import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.funky_nightshade.funkysenchants.mixin.LivingEntityJumpingAccessor;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Boots with this curse make the wearer buoyant: in water they swim as if jump were always held, so they keep
 * bobbing up and down at the surface. Crouching doesn't sink them and diving in doesn't take them under:
 * their head never goes below the surface. */
public final class CurseOfBuoyancyEffect {
    private static final ResourceKey<Enchantment> CURSE_KEY = ResourceKey.create(
            Registries.ENCHANTMENT,
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "curse_of_buoyancy")
    );
    // Deepest the feet can go under the surface. Eyes sit 1.62 (1.27 crouching) above the feet, so the head stays out.
    private static final double MAX_DEPTH = 1.0;

    CurseOfBuoyancyEffect() {}

    public static boolean isBuoyant(Player player) {
        return !player.isSpectator() && !player.isPassenger() && !player.getAbilities().flying && hasCurse(player);
    }

    // Movement belongs to the client, so the push only runs for the local player.
    // Post-tick, so the velocity set here is what the next tick's movement uses.
    @SubscribeEvent
    public void onPlayerTickPost(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (!isBuoyant(player)) return;
        if (player.isInWater()) player.setSwimming(false);
        if (!player.level().isClientSide || !player.isLocalPlayer()) return;

        // The wearer swims as if jump were always held: the same upward kick vanilla gives a held jump key in water,
        // which bobs them up and down at the surface. Skipped when they really are holding jump, so it doesn't double.
        // Same conditions as vanilla, so standing in shallow water doesn't turn into hopping.
        // (Crouching doesn't pull them down either, see LocalPlayerMixin.)
        double depth = player.isInWater() ? player.getFluidHeight(FluidTags.WATER) : 0.0;
        if (depth > 0.0 && !((LivingEntityJumpingAccessor) player).funkysenchants$isJumping()
                && !(player.onGround() && depth <= player.getFluidJumpThreshold())) {
            player.jumpInFluid(NeoForgeMod.WATER_TYPE.value());
        }
        limitDepth(player);
    }

    /**
     * Stops the next move from carrying the feet more than {@link #MAX_DEPTH} under the surface, so diving in
     * from a height (or a downward bubble column) can't take the wearer's head under. Checked before they reach
     * the water too, since a fast fall can cover the whole distance in one tick.
     */
    private static void limitDepth(Player player) {
        Vec3 motion = player.getDeltaMovement();
        if (motion.y >= 0.0) return;
        double feet = player.getY();
        double surface = waterSurfaceAt(player, feet + motion.y);
        if (Double.isNaN(surface)) return;
        double lowest = surface - MAX_DEPTH;
        if (feet + motion.y < lowest) {
            // Already deeper (came in from the side or below): just stop sinking, the kick lifts them back up
            player.setDeltaMovement(motion.x, Math.min(0.0, lowest - feet), motion.z);
        }
    }

    /** Top of the water column the given height is in, under the player, or NaN if that spot isn't water. */
    private static double waterSurfaceAt(Player player, double y) {
        BlockPos.MutableBlockPos pos = BlockPos.containing(player.getX(), y, player.getZ()).mutable();
        FluidState fluid = player.level().getFluidState(pos);
        if (!fluid.is(FluidTags.WATER)) return Double.NaN;
        while (player.level().getFluidState(pos.move(0, 1, 0)).is(FluidTags.WATER)) {
            fluid = player.level().getFluidState(pos);
        }
        pos.move(0, -1, 0);
        return pos.getY() + fluid.getHeight(player.level(), pos);
    }

    private static boolean hasCurse(Player player) {
        return ModdedGear.modKeys(player.getItemBySlot(EquipmentSlot.FEET)).contains(CURSE_KEY);
    }
}
