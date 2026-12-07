package net.funky_nightshade.funkysenchants.mixin;

import net.minecraft.world.entity.projectile.ThrownTrident;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ThrownTrident.class)
public interface ThrownTridentAccessor {
    @Accessor("dealtDamage")
    boolean funkysenchants$hasDealtDamage();

    @Accessor("dealtDamage")
    void funkysenchants$setDealtDamage(boolean dealtDamage);
}
