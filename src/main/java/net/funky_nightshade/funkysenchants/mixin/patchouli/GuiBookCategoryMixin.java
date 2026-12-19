package net.funky_nightshade.funkysenchants.mixin.patchouli;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.compat.patchouli.CategoryModCards;
import net.funky_nightshade.funkysenchants.compat.patchouli.CategoryRemnants;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vazkii.patchouli.client.book.BookCategory;
import vazkii.patchouli.client.book.gui.GuiBook;

/**
 * Patchouli (optional; this config only applies when it's installed): the guide's Mods and Curses categories show a
 * mod card cycling through random mods (or curses) on their left page, under the title, where Patchouli would put the
 * description. The Misc category shows a Remnant there instead, switching between its variants.
 */
@Pseudo
@Mixin(targets = "vazkii.patchouli.client.book.gui.GuiBookCategory", remap = false)
public abstract class GuiBookCategoryMixin {
    @Shadow @Final private BookCategory category;

    @Inject(method = "<init>", at = @At("TAIL"), require = 0)
    private void funkysenchants$reshuffle(CallbackInfo callback) {
        if (cyclingCategory() != null) CategoryModCards.reshuffle();
    }

    @Inject(method = "drawForegroundElements", at = @At("TAIL"), require = 0)
    private void funkysenchants$drawModCard(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks,
                                            CallbackInfo callback) {
        GuiBook book = (GuiBook) (Object) this;
        String which = cyclingCategory();
        if (which == null || book.getSpread() != 0) return;
        if (which.equals("misc")) {
            CategoryRemnants.render(graphics, GuiBook.LEFT_PAGE_X, GuiBook.TOP_PADDING, GuiBook.PAGE_WIDTH,
                    book.ticksInBook, book.book.headerColor);
            return;
        }
        CategoryModCards.render(graphics, GuiBook.LEFT_PAGE_X, GuiBook.TOP_PADDING, GuiBook.PAGE_WIDTH, book.ticksInBook,
                which.equals("curses"));
    }

    /** "mods" or "curses" for the categories that show a cycling card, "misc" for the Remnants, otherwise null. */
    @org.spongepowered.asm.mixin.Unique
    private String cyclingCategory() {
        if (category == null || !category.getId().getNamespace().equals(FunkysEnchants.MODID)) return null;
        String path = category.getId().getPath();
        return path.equals("mods") || path.equals("curses") || path.equals("misc") ? path : null;
    }
}
