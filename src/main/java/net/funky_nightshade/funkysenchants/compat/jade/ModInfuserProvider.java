package net.funky_nightshade.funkysenchants.compat.jade;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.block.entity.InfuserBaseEntity;
import net.funky_nightshade.funkysenchants.block.entity.ModInfuserEntity;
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

    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "mod_infuser");
    private static final String LANG = "jade.funkysenchants.mod_infuser.";

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public void appendServerData(CompoundTag data, BlockAccessor accessor) {
        if (accessor.getBlockEntity() instanceof InfuserBaseEntity infuser) infuser.writeStatus(data);
        if (accessor.getBlockEntity() instanceof ModInfuserEntity infuser) infuser.writeVexStatus(data);
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        CompoundTag data = accessor.getServerData();
        // A caught vex: what stage of being purified into an allay it's at
        switch (data.getString("Vex")) {
            case "caught" -> tooltip.add(vexStatus(Component.translatable(LANG + "vex.caught")
                    .withStyle(ChatFormatting.RED)));
            case "weakened" -> tooltip.add(vexStatus(Component.translatable(LANG + "vex.weakened")
                    .withStyle(ChatFormatting.GRAY)));
            case "purifying" -> tooltip.add(vexStatus(Component.translatable(LANG + "vex.purifying",
                    data.getInt("VexProgress")).withStyle(ChatFormatting.LIGHT_PURPLE)));
            default -> {}
        }
        if (data.contains("VexHealth")) {
            tooltip.add(Component.translatable(LANG + "vex.health",
                    String.format(java.util.Locale.ROOT, "%.1f", data.getFloat("VexHealth") / 2.0F),
                    String.format(java.util.Locale.ROOT, "%.1f", data.getFloat("VexMaxHealth") / 2.0F))
                    .withStyle(ChatFormatting.RED));
        }
        switch (data.getString("Upgrade")) {
            case "cost" -> {
                long cost = data.getLong("Cost");
                Player player = accessor.getPlayer();
                boolean inPoints = data.getBoolean("CostInPoints");
                boolean affordable = player.hasInfiniteMaterials() || (inPoints
                        ? player.totalExperience >= cost : player.experienceLevel >= cost);
                tooltip.add(Component.translatable(LANG + (inPoints ? "cost.points" : "cost"), data.getInt("NextLevel"),
                        Component.literal(String.valueOf(cost))
                                .withStyle(affordable ? ChatFormatting.GREEN : ChatFormatting.RED)));
            }
            case "maxed" -> tooltip.add(Component.translatable(LANG + "maxed").withStyle(ChatFormatting.GOLD));
            case "not_upgradable" -> tooltip.add(Component.translatable(LANG + "not_upgradable")
                    .withStyle(ChatFormatting.GRAY));
            default -> {}
        }
    }

    private static Component vexStatus(Component status) {
        return Component.translatable(LANG + "vex", status);
    }
}
