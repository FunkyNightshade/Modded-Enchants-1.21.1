package net.funky_nightshade.moddedenchants;

import net.funky_nightshade.moddedenchants.block.entity.ModInfuserEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Optional;

/** The client side of right-clicking an allay infuser's allay (see AllayClick). */
@EventBusSubscriber(modid = ModdedEnchants.MODID, value = Dist.CLIENT)
public final class AllayClickClient {
    /** Half the allay's width, and its height, a little generous so it's easy to hit. */
    private static final double HALF_WIDTH = 0.3, HEIGHT = 0.7;

    private AllayClickClient() {}

    /** The block the local player is in, or null when there isn't one. */
    @javax.annotation.Nullable
    public static BlockPos viewerBlockPos() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? null : player.blockPosition();
    }

    @SubscribeEvent
    static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        if (event.isUseItem() && tryClick(event.getHand())) {
            event.setCanceled(true);
            event.setSwingHand(true);
        }
    }

    /**
     * Called on the client when the use key is pressed: if an allay is the nearest thing the player's aiming at,
     * clicks it and returns true (the normal use should then be skipped).
     */
    public static boolean tryClick(InteractionHand hand) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null) return false;
        double reach = player.blockInteractionRange();
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1.0F).scale(reach));
        // Only nearer than whatever block or entity it would otherwise use
        double nearest = minecraft.hitResult != null && minecraft.hitResult.getType() != HitResult.Type.MISS
                ? minecraft.hitResult.getLocation().distanceToSqr(eye) : reach * reach;

        BlockPos found = null;
        int range = (int) Math.ceil(reach) + 2;
        BlockPos center = player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-range, -range, -range), center.offset(range, range, range))) {
            if (!(level.getBlockEntity(pos) instanceof ModInfuserEntity infuser) || !infuser.hasAllay()) continue;
            Vec3 feet = Vec3.atLowerCornerOf(pos).add(infuser.allayPos);
            AABB box = new AABB(feet.x - HALF_WIDTH, feet.y, feet.z - HALF_WIDTH,
                    feet.x + HALF_WIDTH, feet.y + HEIGHT, feet.z + HALF_WIDTH);
            Optional<Vec3> hit = box.contains(eye) ? Optional.of(eye) : box.clip(eye, end);
            if (hit.isEmpty()) continue;
            double distance = hit.get().distanceToSqr(eye);
            if (distance < nearest) {
                nearest = distance;
                found = pos.immutable();
            }
        }
        if (found == null) return false;
        PacketDistributor.sendToServer(new AllayClick.Payload(found, hand == InteractionHand.OFF_HAND));
        return true;
    }
}
