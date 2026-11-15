package net.funky_nightshade.moddedenchants.mixin;

import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractArrow.class)
public interface AbstractArrowAccessor {
    @Accessor("inGround")
    boolean moddedenchants$isInGround();

    @Accessor("inGround")
    void moddedenchants$setInGround(boolean inGround);

    @Invoker("onHitBlock")
    void moddedenchants$onHitBlock(BlockHitResult result);
}
