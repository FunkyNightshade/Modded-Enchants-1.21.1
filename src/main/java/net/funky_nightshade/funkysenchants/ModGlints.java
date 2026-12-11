package net.funky_nightshade.funkysenchants;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.funky_nightshade.funkysenchants.item.EnchantModItem;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Client only. Coloured enchantment glints for mod items: emerald for legendary mods, red for curse mods (epic mods
 * keep the vanilla purple), and blue for Drain Reducers. They're copies of vanilla's item glint render types with a recoloured texture;
 * ItemRendererMixin swaps them in while a mod item is being drawn.
 */
public final class ModGlints {
    private static final RenderType LEGENDARY = glint("legendary", false);
    private static final RenderType LEGENDARY_TRANSLUCENT = glint("legendary", true);
    private static final RenderType CURSE = glint("curse", false);
    private static final RenderType CURSE_TRANSLUCENT = glint("curse", true);
    private static final RenderType DRAIN_REDUCER = glint("drain_reducer", false);
    private static final RenderType DRAIN_REDUCER_TRANSLUCENT = glint("drain_reducer", true);

    /** Each needs its own buffer, since a glint is drawn at the same time as the item under it. */
    public static final List<RenderType> ALL = List.of(LEGENDARY, LEGENDARY_TRANSLUCENT, CURSE, CURSE_TRANSLUCENT,
            DRAIN_REDUCER, DRAIN_REDUCER_TRANSLUCENT);

    // The item ItemRenderer is drawing right now (render thread only)
    private static ItemStack rendering = ItemStack.EMPTY;

    private ModGlints() {}

    public static void setRendering(ItemStack stack) {
        rendering = stack;
    }

    /** The glint to draw over the item being rendered: a coloured one for legendary and curse mods, blue for Drain Reducers. */
    public static RenderType glintFor(RenderType vanilla, boolean translucent) {
        if (rendering.is(FunkysEnchants.DRAIN_REDUCER_ITEM.get())) {
            return translucent ? DRAIN_REDUCER_TRANSLUCENT : DRAIN_REDUCER;
        }
        if (!(rendering.getItem() instanceof EnchantModItem)) return vanilla;
        return switch (ModRarity.of(rendering, null)) {
            case LEGENDARY -> translucent ? LEGENDARY_TRANSLUCENT : LEGENDARY;
            case CURSE -> translucent ? CURSE_TRANSLUCENT : CURSE;
            default -> vanilla;
        };
    }

    // Same as vanilla's RenderType.GLINT / GLINT_TRANSLUCENT, with our texture
    private static RenderType glint(String name, boolean translucent) {
        ResourceLocation texture = ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID,
                "textures/misc/" + name + "_glint_item.png");
        RenderType.CompositeState.CompositeStateBuilder state = RenderType.CompositeState.builder()
                .setShaderState(translucent ? RenderStateShard.RENDERTYPE_GLINT_TRANSLUCENT_SHADER
                        : RenderStateShard.RENDERTYPE_GLINT_SHADER)
                .setTextureState(new RenderStateShard.TextureStateShard(texture, true, false))
                .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                .setCullState(RenderStateShard.NO_CULL)
                .setDepthTestState(RenderStateShard.EQUAL_DEPTH_TEST)
                .setTransparencyState(RenderStateShard.GLINT_TRANSPARENCY)
                .setTexturingState(RenderStateShard.GLINT_TEXTURING);
        if (translucent) state.setOutputState(RenderStateShard.ITEM_ENTITY_TARGET);
        return RenderType.create(FunkysEnchants.MODID + "_" + name + "_glint" + (translucent ? "_translucent" : ""),
                DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS, 1536, state.createCompositeState(false));
    }
}
