package net.funky_nightshade.funkysenchants;

import com.mojang.datafixers.util.Either;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sapphic's Enchantments puts its own description under enchantments, as Enchantment Descriptions does, so with both
 * installed they'd show twice. Enchantment Descriptions is favored: Sapphic's lines are marked as it makes them (see
 * SapphicTooltipRegistryMixin), and when a tooltip is drawn they're all left out wherever Enchantment Descriptions
 * describes the item. Where it doesn't (it's not installed, or set not to describe that item), Sapphic's stay, less any
 * that only repeat a line already there.
 */
@EventBusSubscriber(modid = FunkysEnchants.MODID, value = Dist.CLIENT)
public final class SapphicDescriptions {
    // By identity, not equality: Enchantment Descriptions' line can be an equal component, and it must stay
    private static final Map<Component, Boolean> MARKED =
            new com.google.common.collect.MapMaker().weakKeys().concurrencyLevel(1).makeMap();

    private SapphicDescriptions() {}

    /** Remembers a line Sapphic's Enchantments made. */
    public static void mark(Component line) {
        if (line != null) MARKED.put(line, Boolean.TRUE);
    }

    private static boolean isMarked(FormattedText text) {
        return text instanceof Component component && MARKED.containsKey(component);
    }

    // Last, so every other mod's lines are in place to compare with
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGatherComponents(RenderTooltipEvent.GatherComponents event) {
        if (MARKED.isEmpty()) return;
        List<Either<FormattedText, TooltipComponent>> elements = event.getTooltipElements();
        // Enchantment Descriptions describes this item: only its descriptions show
        if (EnchantmentDescriptionsCompat.describes(event.getItemStack())) {
            elements.removeIf(element -> element.left().filter(SapphicDescriptions::isMarked).isPresent());
            return;
        }
        // Otherwise just the ones that repeat a line already there
        Set<String> others = new HashSet<>();
        for (Either<FormattedText, TooltipComponent> element : elements) {
            element.left().filter(text -> !isMarked(text)).ifPresent(text -> others.add(text.getString().trim()));
        }
        elements.removeIf(element -> element.left()
                .filter(SapphicDescriptions::isMarked)
                .map(text -> others.contains(text.getString().trim()))
                .orElse(false));
    }
}
