package net.funky_nightshade.moddedenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.funky_nightshade.moddedenchants.block.entity.MerchantHeadEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.BlockDestructionProgress;
import java.util.SortedSet;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Floats a skeleton merchant's head, netherite helmet and all, inside the Tainted Transmuter's cage. Like the
 * merchants, the skull is a plain or wither skeleton's (see {@link MerchantHeadEntity#witherSkull}).
 */
public class MerchantHeadRenderer implements BlockEntityRenderer<MerchantHeadEntity> {
    private static final float BOB_HEIGHT = 0.04F;
    private static final float BOB_SPEED = 0.08F;
    // A fast side-to-side twitch like a piglin about to zombify, swinging each way once every SHAKE_PERIOD_TICKS. The
    // piglin's own formula (see LivingEntityRenderer#setupRotations) drifts in and out of phase with the tick, so its
    // swing fades away and back every second and a half; this one holds the same strength the whole time.
    private static final float SHAKE_PERIOD_TICKS = 2.0F;
    // Turned up from the piglin's ~1.3 degrees, since a lone head is much smaller than a piglin's whole body
    private static final float SHAKE_DEGREES = 5.0F;

    private final MerchantSkullModel skull;
    private final ItemRenderer itemRenderer;

    public MerchantHeadRenderer(BlockEntityRendererProvider.Context context) {
        this.skull = new MerchantSkullModel(context.getModelSet());
        this.itemRenderer = context.getItemRenderer();
    }

    @Override
    public void render(MerchantHeadEntity table, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
                       int packedLight, int packedOverlay) {
        float time = table.time + partialTick;
        // How much it floats: bobbing up and down, with a faint, slow sway on top so the head never sits perfectly
        // still between looks; none while it's resting on something
        float floating = table.renderFloat(partialTick);
        float yaw = Mth.lerp(partialTick, table.oYaw, table.yaw) + Mth.sin(time * 0.031F) * 0.03F * floating
                + table.renderExtraYaw(partialTick);
        float pitch = Mth.lerp(partialTick, table.oPitch, table.pitch)
                + Mth.sin(time * 0.047F + 1.3F) * 0.025F * floating + table.renderExtraPitch(partialTick);
        Vec3 offset = table.renderOffset(partialTick);

        if (beingMined(table)) {
            yaw += Mth.sin(time * Mth.TWO_PI / SHAKE_PERIOD_TICKS) * SHAKE_DEGREES * Mth.DEG_TO_RAD;
            // The game wraps the buffer to draw the mining cracks over everything at this block; drawing straight
            // to the level's own buffer keeps them on the cage or slab and off the skull
            buffer = Minecraft.getInstance().renderBuffers().bufferSource();
        }

        poseStack.pushPose();
        poseStack.translate(0.5 + offset.x,
                table.headCenterY() + Mth.sin(time * BOB_SPEED) * BOB_HEIGHT * floating + offset.y, 0.5 + offset.z);
        // Turns and tilts around the middle of the head; the model's face points toward -Z
        poseStack.mulPose(Axis.YP.rotation(yaw));
        poseStack.mulPose(Axis.XP.rotation(pitch));
        poseStack.mulPose(Axis.ZP.rotation(table.renderExtraRoll(partialTick)));

        // Anything it's carrying hangs from its jaw
        ItemStack carried = table.carriedItem();
        if (!carried.isEmpty()) {
            poseStack.pushPose();
            poseStack.translate(0.0F, -0.3F, -0.3F);
            poseStack.scale(0.6F, 0.6F, 0.6F);
            // Turned round, so a splash or lingering potion's neck is on the same side as when it flies off thrown
            if (carried.is(Items.SPLASH_POTION) || carried.is(Items.LINGERING_POTION)) {
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
            }
            itemRenderer.renderStatic(carried, ItemDisplayContext.GROUND, packedLight, OverlayTexture.NO_OVERLAY,
                    poseStack, buffer, table.getLevel(), (int) table.getBlockPos().asLong());
            poseStack.popPose();
        }
        skull.render(poseStack, buffer, packedLight, table.witherSkull(), table.helmetTrim());
        poseStack.popPose();
    }

    /** Whether anyone is currently breaking the block, going by the cracks the game is drawing on it. */
    private static boolean beingMined(MerchantHeadEntity table) {
        SortedSet<BlockDestructionProgress> progress =
                Minecraft.getInstance().levelRenderer.destructionProgress.get(table.getBlockPos().asLong());
        return progress != null && !progress.isEmpty() && progress.last().getProgress() >= 0;
    }

    @Override
    public AABB getRenderBoundingBox(MerchantHeadEntity table) {
        return table.renderBounds();
    }
}
