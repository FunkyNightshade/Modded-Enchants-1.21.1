package net.funky_nightshade.moddedenchants.compat.jade;

import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.funky_nightshade.moddedenchants.block.entity.InfuserBaseEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/**
 * The mod infuser in Jade: how many levels upgrading the mod in it costs (green if the player has them, red if not),
 * or that it's already at its max level.
 */
public enum ModInfuserProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
    INSTANCE;

    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(ModdedEnchants.MODID, "mod_infuser");
    private static final String LANG = "jade.moddedenchants.mod_infuser.";

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public void appendServerData(CompoundTag data, BlockAccessor accessor) {
        if (accessor.getBlockEntity() instanceof InfuserBaseEntity infuser) infuser.writeStatus(data);
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        CompoundTag data = accessor.getServerData();
        switch (data.getString("Upgrade")) {
            case "cost" -> {
                long cost = data.getLong("Cost");
                Player player = accessor.getPlayer();
                boolean affordable = player.hasInfiniteMaterials() || player.experienceLevel >= cost;
                tooltip.add(Component.translatable(LANG + "cost", data.getInt("NextLevel"),
                        Component.literal(String.valueOf(cost))
                                .withStyle(affordable ? ChatFormatting.GREEN : ChatFormatting.RED)));
            }
            case "maxed" -> tooltip.add(Component.translatable(LANG + "maxed").withStyle(ChatFormatting.GOLD));
            case "not_upgradable" -> tooltip.add(Component.translatable(LANG + "not_upgradable")
                    .withStyle(ChatFormatting.GRAY));
            default -> {}
        }
    }
}
