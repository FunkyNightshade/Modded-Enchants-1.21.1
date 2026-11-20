package net.funky_nightshade.moddedenchants.gui;

import net.funky_nightshade.moddedenchants.ModSettings;
import net.funky_nightshade.moddedenchants.ModdedEnchants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class ModMenu extends AbstractContainerMenu {
    private final ModSettings settings;
    private final int level;
    private final int maxLevel;
    private final int drain;
    private final List<CardLine> cardLines;
    private final String targetKey;
    /** Whether the card is a common mod, which uses the common card art. */
    private final boolean common;

    public ModMenu(int id, Inventory inv, ModSettings settings, int level, int maxLevel) {
        this(id, inv, settings, level, maxLevel, 0, List.of());
    }

    public ModMenu(int id, Inventory inv, ModSettings settings, int level, int maxLevel, int drain, List<CardLine> cardLines) {
        this(id, inv, settings, level, maxLevel, drain, cardLines, "");
    }

    public ModMenu(int id, Inventory inv, ModSettings settings, int level, int maxLevel, int drain,
                   List<CardLine> cardLines, String targetKey) {
        this(id, inv, settings, level, maxLevel, drain, cardLines, targetKey, false);
    }

    public ModMenu(int id, Inventory inv, ModSettings settings, int level, int maxLevel, int drain,
                   List<CardLine> cardLines, String targetKey, boolean common) {
        super(ModdedEnchants.MOD_MENU.get(), id); // keep whatever your menu type holder is called
        this.settings = settings;
        this.level = level;
        this.maxLevel = maxLevel;
        this.drain = drain;
        this.cardLines = cardLines.stream()
                .sorted((first, second) -> Boolean.compare(second.positive(), first.positive()))
                .toList();
        this.targetKey = targetKey;
        this.common = common;
    }

    // Client side: rebuilds the menu from the data the server wrote
    public static ModMenu fromNetwork(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        ModSettings s = ModSettings.STREAM_CODEC.decode(buf);
        int level = buf.readVarInt();
        int max = buf.readVarInt();
        int drain = buf.readVarInt();
        int lineCount = buf.readVarInt();
        List<CardLine> lines = new ArrayList<>(lineCount);
        for (int i = 0; i < lineCount; i++) {
            lines.add(new CardLine(buf.readUtf(), buf.readVarInt(), buf.readBoolean()));
        }
        String targetKey = buf.readUtf();
        return new ModMenu(id, inv, s, level, max, drain, lines, targetKey, buf.readBoolean());
    }

    public ModSettings settings() {
        return settings;
    }

    public int level() {
        return level;
    }

    public int maxLevel() {
        return maxLevel;
    }

    public int drain() {
        return drain;
    }

    public List<CardLine> cardLines() {
        return cardLines;
    }

    public String targetKey() {
        return targetKey;
    }

    public boolean common() {
        return common;
    }

    public record CardLine(String translationKey, int level, boolean positive) {
        public Component component() {
            return Component.literal(positive ? "+ " : "- ")
                    .append(Component.translatable(translationKey))
                    .append(EnchantmentLevelText.suffix(level))
                    .withStyle(positive ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }
}
