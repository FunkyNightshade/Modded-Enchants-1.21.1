package net.funky_nightshade.funkysenchants.mixin.patchouli;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import vazkii.patchouli.client.book.gui.GuiBook;

/**
 * Patchouli (optional; this config only applies when it's installed): the guide's subtitle on its front page (under
 * the book's name, the second line Patchouli draws there) is long enough to run past the end of the nameplate banner,
 * so it's drawn {@link #SHIFT} pixels further left. The name itself stays where Patchouli puts it.
 */
@Pseudo
@Mixin(targets = "vazkii.patchouli.client.book.gui.GuiBookLanding", remap = false)
public abstract class GuiBookLandingMixin {
    private static final int SHIFT = 25;

    @ModifyArg(method = "drawHeader", require = 0,
            at = @At(value = "INVOKE", ordinal = 1, remap = true,
                    target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)I"),
            index = 2)
    private int funkysenchants$shiftTitle(int x) {
        GuiBook book = (GuiBook) (Object) this;
        return book.book.id.getNamespace().equals(FunkysEnchants.MODID) ? x - SHIFT : x;
    }
}
