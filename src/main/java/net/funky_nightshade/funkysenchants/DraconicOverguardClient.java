package net.funky_nightshade.funkysenchants;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.Locale;

/**
 * Draconic Overguard (and Overguard) on the client: the dragon (or overguard) hearts that hold health as their own row just above the health bar (pushing the armor
 * bar up, like a second row of health) and the stored hearts on the chestplate's tooltip. Both sit in vanilla heart
 * containers; dragon hearts are filled with their own textures, overguard hearts with vanilla's red hearts. The Dragon's Breath health
 * hearts while the effect drains them are drawn by GuiHeartMixin.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class DraconicOverguardClient {
    // Both rows sit in vanilla's heart containers (sprites, from the GUI atlas), hardcore ones in hardcore
    private static final ResourceLocation CONTAINER = vanillaSprite("container");
    private static final ResourceLocation CONTAINER_HARDCORE = vanillaSprite("container_hardcore");
    // Dragon hearts are filled with their own textures (full, half)
    private static final ResourceLocation[] DRACONIC = {
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/draconic_heart_full.png"),
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/draconic_heart_half.png")};
    // Overguard hearts are vanilla's red hearts (full, half sprites)
    private static final ResourceLocation[] OVERGUARD = {vanillaSprite("full"), vanillaSprite("half")};
    private static final ResourceLocation[] OVERGUARD_HARDCORE = {vanillaSprite("hardcore_full"),
            vanillaSprite("hardcore_half")};
    private static final int HEART_SIZE = 9;
    private static final int HEART_SEPARATION = 8;
    private static final int ROW_HEIGHT = 10;

    private DraconicOverguardClient() {}

    private static ResourceLocation vanillaSprite(String name) {
        return ResourceLocation.withDefaultNamespace("hud/heart/" + name);
    }

    @SubscribeEvent
    static void onRenderLayer(RenderGuiLayerEvent.Post event) {
        if (!event.getName().equals(VanillaGuiLayers.PLAYER_HEALTH)) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.gameMode == null || !minecraft.gameMode.canHurtPlayer()
                || !(minecraft.getCameraEntity() instanceof Player player)) return;
        ItemStack chestplate = DraconicOverguardEffect.chestplate(player);
        // Overguard's hearts get the same row; the two mods can't be on one chestplate
        boolean hardcore = player.level().getLevelData().isHardcore();
        ResourceLocation container = hardcore ? CONTAINER_HARDCORE : CONTAINER;
        drawRow(minecraft.gui, event.getGuiGraphics(), DraconicOverguardEffect.stored(chestplate), container,
                DRACONIC, false);
        drawRow(minecraft.gui, event.getGuiGraphics(), OverguardEffect.stored(chestplate), container,
                hardcore ? OVERGUARD_HARDCORE : OVERGUARD, true);
    }

    /** fills: the full and half heart; spriteFills: whether they're GUI atlas sprites rather than plain textures. */
    private static void drawRow(Gui gui, GuiGraphics g, float health, ResourceLocation container,
                                ResourceLocation[] fills, boolean spriteFills) {
        // Like absorption hearts: only the hearts holding something show, and none at all when they're empty
        int stored = Mth.ceil(health);
        if (stored <= 0) return;
        int left = g.guiWidth() / 2 - 91;
        int top = g.guiHeight() - gui.leftHeight;
        int hearts = Mth.ceil(stored / 2.0F);
        for (int i = 0; i < hearts; i++) {
            int x = left + i * HEART_SEPARATION;
            ResourceLocation fill = stored >= i * 2 + 2 ? fills[0] : fills[1];
            g.blitSprite(container, x, top, HEART_SIZE, HEART_SIZE);
            if (spriteFills) {
                g.blitSprite(fill, x, top, HEART_SIZE, HEART_SIZE);
            } else {
                g.blit(fill, x, top, 0, 0, HEART_SIZE, HEART_SIZE, HEART_SIZE, HEART_SIZE);
            }
        }
        // The rows above (armor and so on) move up past it
        gui.leftHeight += ROW_HEIGHT;
    }

    /** The chestplate shows how full its dragon or overguard hearts are. */
    @SubscribeEvent
    static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        float capacity = DraconicOverguardEffect.capacity(stack);
        if (capacity > 0) {
            event.getToolTip().add(Component.translatable("item.funkysenchants.draconic_overguard.hearts",
                            hearts(DraconicOverguardEffect.stored(stack)), hearts(capacity))
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        capacity = OverguardEffect.capacity(stack);
        if (capacity > 0) {
            event.getToolTip().add(Component.translatable("item.funkysenchants.overguard.hearts",
                            hearts(OverguardEffect.stored(stack)), hearts(capacity))
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    private static String hearts(float health) {
        float hearts = health / 2.0F;
        return hearts == Math.floor(hearts) ? String.valueOf((int) hearts)
                : String.format(Locale.ROOT, "%.1f", hearts);
    }
}
