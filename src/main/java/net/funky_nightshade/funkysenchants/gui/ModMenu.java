package net.funky_nightshade.funkysenchants.gui;

import net.funky_nightshade.funkysenchants.ModSettings;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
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
    /** Which art the card is drawn on, by the mod's rarity. */
    private final CardArt art;
    /** Whether the card is being revealed for the first time (a tainted mod's), so it plays its reveal animation. */
    private final boolean reveal;

    public ModMenu(int id, Inventory inv, ModSettings settings, int level, int maxLevel) {
        this(id, inv, settings, level, maxLevel, 0, List.of());
    }

    public ModMenu(int id, Inventory inv, ModSettings settings, int level, int maxLevel, int drain, List<CardLine> cardLines) {
        this(id, inv, settings, level, maxLevel, drain, cardLines, "");
    }

    public ModMenu(int id, Inventory inv, ModSettings settings, int level, int maxLevel, int drain,
                   List<CardLine> cardLines, String targetKey) {
        this(id, inv, settings, level, maxLevel, drain, cardLines, targetKey, CardArt.PLAIN);
    }

    public ModMenu(int id, Inventory inv, ModSettings settings, int level, int maxLevel, int drain,
                   List<CardLine> cardLines, String targetKey, CardArt art) {
        this(id, inv, settings, level, maxLevel, drain, cardLines, targetKey, art, false);
    }

    public ModMenu(int id, Inventory inv, ModSettings settings, int level, int maxLevel, int drain,
                   List<CardLine> cardLines, String targetKey, CardArt art, boolean reveal) {
        super(FunkysEnchants.MOD_MENU.get(), id); // keep whatever your menu type holder is called
        this.settings = settings;
        this.level = level;
        this.maxLevel = maxLevel;
        this.drain = drain;
        this.cardLines = cardLines.stream()
                .sorted((first, second) -> Boolean.compare(second.positive(), first.positive()))
                .toList();
        this.targetKey = targetKey;
        this.art = art;
        this.reveal = reveal;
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
        CardArt art = CardArt.byId(buf.readVarInt());
        // Only a tainted mod's card sends this; the others end before it
        boolean reveal = buf.isReadable() && buf.readBoolean();
        return new ModMenu(id, inv, s, level, max, drain, lines, targetKey, art, reveal);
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

    public boolean reveal() {
        return reveal;
    }

    public CardArt art() {
        return art;
    }

    public record CardLine(String translationKey, int level, boolean positive) {
        public Component component() {
            return Component.literal(positive ? "+ " : "- ")
                    .append(Component.translatable(translationKey))
                    .append(EnchantmentLevelText.suffix(level))
                    .withStyle(positive ? net.minecraft.ChatFormatting.LIGHT_PURPLE : net.minecraft.ChatFormatting.RED);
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
