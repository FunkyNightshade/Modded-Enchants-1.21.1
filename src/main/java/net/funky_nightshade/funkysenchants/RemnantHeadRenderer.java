package net.funky_nightshade.funkysenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.funky_nightshade.funkysenchants.block.entity.RemnantHeadEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Nameable;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.joml.Matrix4f;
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
 * Floats a remnant's head, netherite helmet and all, inside the Tainted Transmuter's cage. Like the
 * remnants, the skull is a skeleton's, wither skeleton's, stray's or bogged's (see {@link RemnantHeadEntity#skullSkin}).
 */
public class RemnantHeadRenderer implements BlockEntityRenderer<RemnantHeadEntity> {
    private static final float BOB_HEIGHT = 0.04F;
    private static final float BOB_SPEED = 0.08F;
    // A fast side-to-side twitch like a piglin about to zombify, swinging each way once every SHAKE_PERIOD_TICKS. The
    // piglin's own formula (see LivingEntityRenderer#setupRotations) drifts in and out of phase with the tick, so its
    // swing fades away and back every second and a half; this one holds the same strength the whole time.
    private static final float SHAKE_PERIOD_TICKS = 2.0F;
    // Turned up from the piglin's ~1.3 degrees, since a lone head is much smaller than a piglin's whole body
    private static final float SHAKE_DEGREES = 5.0F;
    // How far over the middle of the head its name floats, clear of the helmet
    private static final float NAME_ABOVE_HEAD = 0.65F;

    private final RemnantSkullModel skull;
    private final ItemRenderer itemRenderer;
    private final Font font;
    private final EntityRenderDispatcher entityRenderDispatcher;

    public RemnantHeadRenderer(BlockEntityRendererProvider.Context context) {
        this.skull = new RemnantSkullModel(context.getModelSet());
        this.itemRenderer = context.getItemRenderer();
        this.font = context.getFont();
        this.entityRenderDispatcher = context.getEntityRenderer();
    }

    @Override
    public void render(RemnantHeadEntity table, float partialTick, PoseStack poseStack, MultiBufferSource buffer,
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

        float headY = (float) headPosition(table, partialTick).y;
        if (table instanceof Nameable nameable && nameable.hasCustomName() && lookedAt(table)) {
            renderName(nameable.getCustomName(), 0.5 + offset.x, headY + NAME_ABOVE_HEAD, 0.5 + offset.z,
                    poseStack, buffer, packedLight);
        }

        poseStack.pushPose();
        poseStack.translate(0.5 + offset.x, headY, 0.5 + offset.z);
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
        skull.render(poseStack, buffer, packedLight, table.skullSkin(), table.helmetTrim());
        poseStack.popPose();
    }

    /** The middle of the head as drawn this frame, bobbing and all, relative to the block's corner. */
    public static Vec3 headPosition(RemnantHeadEntity table, float partialTick) {
        float time = table.time + partialTick;
        Vec3 offset = table.renderOffset(partialTick);
        return new Vec3(0.5 + offset.x,
                table.headCenterY() + Mth.sin(time * BOB_SPEED) * BOB_HEIGHT * table.renderFloat(partialTick) + offset.y,
                0.5 + offset.z);
    }

    /** Whether the player's crosshair is on the block, which is when a named mob's name shows too. */
    private static boolean lookedAt(RemnantHeadEntity table) {
        Minecraft minecraft = Minecraft.getInstance();
        return !minecraft.options.hideGui
                && minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && hit.getBlockPos().equals(table.getBlockPos());
    }

    /** Draws a name tag facing the camera, as a named mob's is drawn (see EntityRenderer#renderNameTag). */
    private void renderName(Component name, double x, double y, double z, PoseStack poseStack,
                            MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.mulPose(entityRenderDispatcher.cameraOrientation());
        poseStack.scale(0.025F, -0.025F, 0.025F);
        Matrix4f pose = poseStack.last().pose();
        int background = (int) (Minecraft.getInstance().options.getBackgroundOpacity(0.25F) * 255.0F) << 24;
        float left = -font.width(name) / 2.0F;
        font.drawInBatch(name, left, 0, 0x20FFFFFF, false, pose, buffer, Font.DisplayMode.SEE_THROUGH,
                background, packedLight);
        font.drawInBatch(name, left, 0, 0xFFFFFFFF, false, pose, buffer, Font.DisplayMode.NORMAL, 0, packedLight);
        poseStack.popPose();
    }

    /** Whether anyone is currently breaking the block, going by the cracks the game is drawing on it. */
    private static boolean beingMined(RemnantHeadEntity table) {
        SortedSet<BlockDestructionProgress> progress =
                Minecraft.getInstance().levelRenderer.destructionProgress.get(table.getBlockPos().asLong());
        return progress != null && !progress.isEmpty() && progress.last().getProgress() >= 0;
    }

    @Override
    public AABB getRenderBoundingBox(RemnantHeadEntity table) {
        return table.renderBounds();
    }
}
