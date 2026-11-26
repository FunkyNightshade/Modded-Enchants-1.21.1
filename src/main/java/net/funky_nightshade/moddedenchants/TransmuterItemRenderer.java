package net.funky_nightshade.moddedenchants;

import com.mojang.blaze3d.vertex.PoseStack;
import net.funky_nightshade.moddedenchants.block.CageDye;
import net.funky_nightshade.moddedenchants.block.entity.TaintedTransmuterEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws the Tainted Transmuter item as the placed block looks: the cage, in its cushion colour, with the caught
 * remnant's skull (and any helmet trim) resting inside. Used through models/item/tainted_transmuter.json, whose
 * builtin/entity parent hands the item to this renderer.
 */
public class TransmuterItemRenderer extends BlockEntityWithoutLevelRenderer {
    private RemnantSkullModel skull;

    public TransmuterItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext displayContext, PoseStack poseStack,
                             MultiBufferSource buffer, int packedLight, int packedOverlay) {
        Minecraft minecraft = Minecraft.getInstance();
        BlockState state = ModdedEnchants.TAINTED_TRANSMUTER_BLOCK.get().defaultBlockState()
                .setValue(CageDye.COLOR, CageDye.colorOf(stack));
        minecraft.getBlockRenderer().renderSingleBlock(state, poseStack, buffer, packedLight, packedOverlay);

        if (skull == null) skull = new RemnantSkullModel(minecraft.getEntityModels());
        poseStack.pushPose();
        poseStack.translate(0.5F, TaintedTransmuterEntity.CAGE_HEAD_CENTER_Y, 0.5F);
        RemnantSkin skin = RemnantSkin.ofSkull(stack);
        skull.render(poseStack, buffer, packedLight, skin != null ? skin : RemnantSkin.SKELETON,
                stack.get(DataComponents.TRIM));
        poseStack.popPose();
    }
}
