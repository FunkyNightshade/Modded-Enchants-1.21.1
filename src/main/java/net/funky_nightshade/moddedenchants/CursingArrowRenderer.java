package net.funky_nightshade.moddedenchants;

import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.TippableArrowRenderer;
import net.minecraft.resources.ResourceLocation;

public class CursingArrowRenderer extends ArrowRenderer<CursingArrow> {
    public CursingArrowRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(CursingArrow arrow) {
        return TippableArrowRenderer.TIPPED_ARROW_LOCATION;
    }
}
