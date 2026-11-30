package net.funky_nightshade.moddedenchants;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.GatherEffectScreenTooltipsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Hovering a stacking mod's status effect in the inventory lists what its stacks are doing (damage types protected,
 * bonus levels on which item, and when the next runs out). Vanilla only shows effect tooltips when the effect panel is
 * squeezed to icons, so for the full-width panel this draws the tooltip itself, working out which effect is under
 * the mouse the same way the panel lays them out.
 */
@EventBusSubscriber(modid = ModdedEnchants.MODID, value = Dist.CLIENT)
public final class StackStatusClient {
    private static Map<String, List<String>> lines = new HashMap<>();

    private StackStatusClient() {}

    static void update(Map<String, List<String>> newLines) {
        lines = newLines;
    }

    private static boolean isStackEffect(MobEffectInstance instance) {
        return instance.getEffect().value() instanceof StackStatus.StackEffect;
    }

    private static List<Component> details(MobEffectInstance instance) {
        List<Component> out = new ArrayList<>();
        for (String line : lines.getOrDefault(StackStatus.key(instance.getEffect()), List.of())) {
            out.add(Component.literal(line).withStyle(ChatFormatting.GRAY));
        }
        return out;
    }

    /** The narrow panel: vanilla's tooltip, with the details added. */
    @SubscribeEvent
    static void onEffectTooltip(GatherEffectScreenTooltipsEvent event) {
        if (isStackEffect(event.getEffectInstance())) event.getTooltip().addAll(details(event.getEffectInstance()));
    }

    /** The full-width panel has no tooltip of its own: draw one for a hovered stack effect. */
    @SubscribeEvent
    static void onScreenRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof EffectRenderingInventoryScreen<?> screen)) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) return;
        int x = screen.getGuiLeft() + screen.getXSize() + 2;
        if (screen.width - x < 120) return; // narrow: vanilla's own tooltip (above) covers it
        int mouseX = event.getMouseX(), mouseY = event.getMouseY();
        if (mouseX < x || mouseX > x + 120) return;

        var effects = minecraft.player.getActiveEffects();
        if (effects.isEmpty()) return;
        int step = effects.size() > 5 ? 132 / (effects.size() - 1) : 33;
        List<MobEffectInstance> shown = effects.stream().filter(ClientHooks::shouldRenderEffect).sorted().toList();
        int y = screen.getGuiTop();
        MobEffectInstance hovered = null;
        for (MobEffectInstance instance : shown) {
            if (mouseY >= y && mouseY <= y + Math.min(step, 32)) hovered = instance;
            y += step;
        }
        if (hovered == null || !isStackEffect(hovered)) return;

        List<Component> tooltip = new ArrayList<>();
        MobEffect effect = hovered.getEffect().value();
        tooltip.add(effect.getDisplayName().copy().withStyle(ChatFormatting.GOLD));
        tooltip.add(MobEffectUtil.formatDuration(hovered, 1.0F, minecraft.level.tickRateManager().tickrate())
                .copy().withStyle(ChatFormatting.DARK_GRAY));
        tooltip.addAll(details(hovered));
        event.getGuiGraphics().renderTooltip(minecraft.font, tooltip, Optional.empty(), mouseX, mouseY);
    }
}
