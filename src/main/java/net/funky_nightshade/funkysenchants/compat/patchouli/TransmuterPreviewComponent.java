package net.funky_nightshade.funkysenchants.compat.patchouli;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.RemnantSkin;
import net.funky_nightshade.funkysenchants.TransmuterItemRenderer;
import net.funky_nightshade.funkysenchants.block.CageDye;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.world.item.armortrim.TrimMaterial;
import net.minecraft.world.item.armortrim.TrimPattern;
import net.minecraft.world.level.Level;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import java.util.List;
import java.util.function.UnaryOperator;

/**
 * A Tainted Transmuter in the guide, standing still and seen a little from above, as the Mod Infuser is shown. Every
 * couple of seconds it takes on a random look: cushion colour, skull, and helmet trim (pattern and material). Drawn
 * just as the item is (see {@link TransmuterItemRenderer}). Named by class in the transmuter_section template, so only
 * Patchouli loads it.
 */
public class TransmuterPreviewComponent implements ICustomComponent {
    private static final int TICKS_PER_LOOK = 40;
    private static final float YAW = -30F, PITCH = 20F;
    /** Pixels a block takes up. */
    private float blockSize = 40F;
    /** False for the plain transmuter, as crafted, instead of a new random look every couple of seconds. */
    private boolean cycle = true;

    private transient int x, y;
    private transient TransmuterItemRenderer renderer;
    private transient ItemStack shown = ItemStack.EMPTY;
    private transient int shownLook = -1;
    private static final RandomSource RANDOM = RandomSource.create();

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
        shownLook = -1;
    }

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider registries) {}

    @Override
    public void render(GuiGraphics graphics, IComponentRenderContext context, float pticks, int mouseX, int mouseY) {
        Minecraft minecraft = Minecraft.getInstance();
        Level level = minecraft.level;
        if (level == null) return;
        int look = context.getTicksInBook() / TICKS_PER_LOOK;
        if (look != shownLook || shown.isEmpty()) {
            shownLook = look;
            shown = cycle ? randomLook(level.registryAccess()) : new ItemStack(FunkysEnchants.TAINTED_TRANSMUTER_ITEM.get());
        }
        if (renderer == null) renderer = new TransmuterItemRenderer();

        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 100);
        // The book's y runs downward, which mirrors the model: flipped back left to right, so its faces aren't drawn
        // inside out (the game hides the faces it takes for the back ones)
        pose.scale(-1F, 1F, 1F);
        pose.scale(blockSize, blockSize, blockSize);
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        pose.mulPose(Axis.XP.rotationDegrees(PITCH));
        // Built facing the other way from the infuser and mobs, so turned round to face the reader
        pose.mulPose(Axis.YP.rotationDegrees(YAW + 180));
        // The block's middle on (x, y)
        pose.translate(-0.5F, -0.5F, -0.5F);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        renderer.renderByItem(shown, ItemDisplayContext.NONE, pose, buffers, 0xF000F0, OverlayTexture.NO_OVERLAY);
        buffers.endBatch();
        pose.popPose();
    }

    /** A transmuter with a random cushion colour, skull and helmet trim. */
    static ItemStack randomLook(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(FunkysEnchants.TAINTED_TRANSMUTER_ITEM.get());
        DyeColor[] colors = DyeColor.values();
        CageDye.setColor(stack, colors[RANDOM.nextInt(colors.length)]);
        RemnantSkin[] skins = RemnantSkin.values();
        stack.set(FunkysEnchants.SKULL_SKIN.get(), skins[RANDOM.nextInt(skins.length)]);
        List<Holder.Reference<TrimPattern>> patterns =
                registries.lookupOrThrow(Registries.TRIM_PATTERN).listElements().toList();
        List<Holder.Reference<TrimMaterial>> materials =
                registries.lookupOrThrow(Registries.TRIM_MATERIAL).listElements().toList();
        if (!patterns.isEmpty() && !materials.isEmpty()) {
            stack.set(DataComponents.TRIM, new ArmorTrim(materials.get(RANDOM.nextInt(materials.size())),
                    patterns.get(RANDOM.nextInt(patterns.size()))));
        }
        return stack;
    }
}
