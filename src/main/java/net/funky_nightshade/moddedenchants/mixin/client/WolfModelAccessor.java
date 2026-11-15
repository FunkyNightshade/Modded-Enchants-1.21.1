package net.funky_nightshade.moddedenchants.mixin.client;

import net.minecraft.client.model.WolfModel;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WolfModel.class)
public interface WolfModelAccessor {
    @Accessor("head")
    ModelPart moddedenchants$getHead();

    // Child of head, carries the begging tilt and the shake when drying off
    @Accessor("realHead")
    ModelPart moddedenchants$getRealHead();
}
