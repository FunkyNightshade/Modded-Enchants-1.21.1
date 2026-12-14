package net.funky_nightshade.funkysenchants;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;

/**
 * A placed shulker box keeps every component of the item it was placed from, but vanilla's loot only hands its name,
 * contents and lock back to the item it drops. This hands back the rest too, mods and all (Capacity and Endbound among
 * them), however the box is broken (a player, an explosion).
 */
public final class ShulkerComponentsLootModifier extends LootModifier {
    public static final MapCodec<ShulkerComponentsLootModifier> CODEC =
            RecordCodecBuilder.mapCodec(instance ->
                    codecStart(instance).apply(instance, ShulkerComponentsLootModifier::new));

    /** What vanilla's shulker box loot copies from the box itself. */
    private static final java.util.Set<net.minecraft.core.component.DataComponentType<?>> VANILLA_COPIED = java.util.Set.of(
            net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.core.component.DataComponents.CONTAINER,
            net.minecraft.core.component.DataComponents.LOCK, net.minecraft.core.component.DataComponents.CONTAINER_LOOT);

    public ShulkerComponentsLootModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
        if (!(context.getParamOrNull(LootContextParams.BLOCK_ENTITY) instanceof ShulkerBoxBlockEntity box)) return generatedLoot;
        if (box.components().isEmpty()) return generatedLoot;
        for (ItemStack stack : generatedLoot) {
            if (!ModdedGear.isShulkerBox(stack)) continue;
            // The box's own components, and nothing another modifier put on the dropped item meanwhile (a mod's
            // binding left behind without its mod): only what vanilla copied from the box stays
            for (var entry : stack.getComponentsPatch().entrySet()) {
                if (!VANILLA_COPIED.contains(entry.getKey())) stack.remove(entry.getKey());
            }
            stack.applyComponents(box.components());
        }
        return generatedLoot;
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
