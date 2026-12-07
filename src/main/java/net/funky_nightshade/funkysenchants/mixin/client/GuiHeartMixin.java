package net.funky_nightshade.funkysenchants.mixin.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draconic Overguard: while the effect drains health, the health hearts are filled with Dragon's Breath. Only the
 * plain red hearts change: their containers, absorption hearts and other effects' hearts (Poison, Wither, freezing)
 * are drawn as usual.
 */
@Mixin(Gui.class)
public abstract class GuiHeartMixin {
    @Unique
    private static final ResourceLocation FUNKYSENCHANTS$BREATH_FULL = ResourceLocation.fromNamespaceAndPath(
            FunkysEnchants.MODID, "textures/gui/dragons_breath_heart_full.png");
    @Unique
    private static final ResourceLocation FUNKYSENCHANTS$BREATH_HALF = ResourceLocation.fromNamespaceAndPath(
            FunkysEnchants.MODID, "textures/gui/dragons_breath_heart_half.png");

    @Inject(method = "renderHeart", at = @At("HEAD"), cancellable = true)
    private void funkysenchants$dragonsBreathHeart(GuiGraphics graphics, Gui.HeartType type, int x, int y,
                                                   boolean hardcore, boolean halfHeart, boolean blinking,
                                                   CallbackInfo callback) {
        if (type != Gui.HeartType.NORMAL || !(Minecraft.getInstance().getCameraEntity() instanceof Player player)
                || !player.hasEffect(FunkysEnchants.DRACONIC_OVERGUARD_EFFECT)) return;
        RenderSystem.enableBlend();
        graphics.blit(halfHeart ? FUNKYSENCHANTS$BREATH_HALF : FUNKYSENCHANTS$BREATH_FULL, x, y, 0, 0, 9, 9, 9, 9);
        RenderSystem.disableBlend();
        callback.cancel();
    }
}
