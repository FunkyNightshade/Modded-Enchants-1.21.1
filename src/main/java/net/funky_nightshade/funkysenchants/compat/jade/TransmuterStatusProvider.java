package net.funky_nightshade.funkysenchants.compat.jade;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.block.entity.TaintedTransmuterEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec2;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.ui.IElement;
import snownee.jade.api.ui.IElementHelper;

/**
 * The tainted transmuter's status in Jade: what it's doing, the mod it holds with its next reroll's cost, and the
 * lapis it has stored.
 */
public enum TransmuterStatusProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
    INSTANCE;

    private static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "tainted_transmuter");
    private static final String LANG = "jade.funkysenchants.tainted_transmuter.";

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public void appendServerData(CompoundTag data, BlockAccessor accessor) {
        if (accessor.getBlockEntity() instanceof TaintedTransmuterEntity transmuter) {
            transmuter.writeStatus(data, accessor.getLevel().registryAccess());
        }
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        CompoundTag data = accessor.getServerData();
        if (!data.contains("Status")) return;
        IElementHelper elements = IElementHelper.get();
        String status = data.getString("Status");

        Component statusText = data.contains("Needs")
                ? Component.translatable(LANG + "status." + status, data.getInt("Needs"))
                : Component.translatable(LANG + "status." + status);
        tooltip.add(Component.translatable(LANG + "status", statusText.copy().withStyle(statusColor(status))));

        ItemStack drinking = readStack(accessor, data, "Drinking");
        if (!drinking.isEmpty()) {
            tooltip.add(icon(elements, drinking));
            tooltip.append(elements.text(drinking.getHoverName()));
        }

        ItemStack mod = readStack(accessor, data, "Mod");
        if (!mod.isEmpty()) {
            tooltip.add(icon(elements, mod));
            // While it's rolling, the mod's name is kept hidden until the new one comes out
            Component name = status.equals("transmuting")
                    ? Component.translatable("item.funkysenchants.tainted_mod") : mod.getHoverName();
            tooltip.append(elements.text(name.copy().withStyle(ChatFormatting.DARK_PURPLE)));
            // Only a tainted mod has a reroll cost; a mod handed over to grind doesn't
            if (data.contains("Cost")) {
                tooltip.append(elements.text(Component.translatable(LANG + "cost", data.getInt("Cost"))
                        .withStyle(ChatFormatting.GRAY)));
            }
        }

        tooltip.add(icon(elements, new ItemStack(Items.LAPIS_LAZULI)));
        tooltip.append(elements.text(Component.translatable(LANG + "lapis",
                data.getInt("Lapis"), data.getInt("MaxLapis"))));
    }

    private static IElement icon(IElementHelper elements, ItemStack stack) {
        // Nudged to sit level with the text beside it
        return elements.smallItem(stack).translate(new Vec2(0, -1));
    }

    private static ItemStack readStack(BlockAccessor accessor, CompoundTag data, String key) {
        if (!data.contains(key)) return ItemStack.EMPTY;
        return ItemStack.parseOptional(accessor.getLevel().registryAccess(), data.getCompound(key));
    }

    private static ChatFormatting statusColor(String status) {
        return switch (status) {
            case "transmuting", "grinding" -> ChatFormatting.LIGHT_PURPLE;
            case "awaiting_grind" -> ChatFormatting.GREEN;
            case "needs_lapis", "cant_transmute", "refusing" -> ChatFormatting.RED;
            case "sugar_rush" -> ChatFormatting.GOLD;
            case "idle" -> ChatFormatting.GRAY;
            default -> ChatFormatting.WHITE;
        };
    }
}
