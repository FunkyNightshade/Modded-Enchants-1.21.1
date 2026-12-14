package net.funky_nightshade.funkysenchants.mixin.client;

import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The spyglass scope's current size, as it grows while zooming in (for SpyglassTintClient). */
@Mixin(Gui.class)
public interface GuiAccessor {
    @Accessor("scopeScale")
    float funkysenchants$getScopeScale();
}
