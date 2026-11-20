package net.funky_nightshade.moddedenchants.mixin;

import net.minecraft.world.entity.projectile.ThrownTrident;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ThrownTrident.class)
public interface ThrownTridentAccessor {
    @Accessor("dealtDamage")
    boolean moddedenchants$hasDealtDamage();

    @Accessor("dealtDamage")
    void moddedenchants$setDealtDamage(boolean dealtDamage);
}
