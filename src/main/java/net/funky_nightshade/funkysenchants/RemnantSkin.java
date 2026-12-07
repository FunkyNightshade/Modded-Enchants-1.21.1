package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.function.IntFunction;

/**
 * The skeleton skins a remnant is patched together from. All four share the vanilla skeleton UV layout; the stray
 * and the bogged also wear their ragged clothes over their parts, and a bogged head grows its mushrooms.
 */
public enum RemnantSkin implements StringRepresentable {
    SKELETON("skeleton", "skeleton", null),
    WITHER("wither", "wither_skeleton", null),
    STRAY("stray", "stray", "stray_overlay"),
    BOGGED("bogged", "bogged", "bogged_overlay");

    public static final StringRepresentable.EnumCodec<RemnantSkin> CODEC = StringRepresentable.fromEnum(RemnantSkin::values);
    private static final IntFunction<RemnantSkin> BY_ID =
            ByIdMap.continuous(RemnantSkin::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO);
    public static final StreamCodec<ByteBuf, RemnantSkin> STREAM_CODEC =
            ByteBufCodecs.idMapper(BY_ID, RemnantSkin::ordinal);

    private final String name;
    private final ResourceLocation texture;
    @Nullable
    private final ResourceLocation overlay;

    RemnantSkin(String name, String texture, @Nullable String overlay) {
        this.name = name;
        this.texture = ResourceLocation.withDefaultNamespace("textures/entity/skeleton/" + texture + ".png");
        this.overlay = overlay == null ? null
                : ResourceLocation.withDefaultNamespace("textures/entity/skeleton/" + overlay + ".png");
    }

    public static RemnantSkin byId(int id) {
        return BY_ID.apply(id);
    }

    public ResourceLocation texture() {
        return texture;
    }

    /** The clothes drawn over this skin's parts, or null if it wears none. */
    @Nullable
    public ResourceLocation overlay() {
        return overlay;
    }

    /** The skull on a Tainted Transmuter item, or null if it doesn't say (made before remnants could be caught). */
    @Nullable
    public static RemnantSkin ofSkull(ItemStack transmuter) {
        RemnantSkin skin = transmuter.get(FunkysEnchants.SKULL_SKIN.get());
        if (skin != null) return skin;
        // Transmuters from before stray and bogged skulls only recorded whether the skull was a wither skeleton's
        Boolean wither = transmuter.get(FunkysEnchants.WITHER_SKULL.get());
        return wither == null ? null : wither ? WITHER : SKELETON;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
