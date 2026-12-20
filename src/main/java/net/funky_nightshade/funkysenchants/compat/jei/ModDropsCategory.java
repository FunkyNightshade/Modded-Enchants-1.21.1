package net.funky_nightshade.funkysenchants.compat.jei;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.funky_nightshade.funkysenchants.ModDropInfo;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Where mods, Tainted Mods, Mob Essences and Potions of Cursing come from: the source (a mob's spawn egg or an icon
 * for the loot table) on the left, the drop on the right, and its name, chance and rarity as text.
 */
final class ModDropsCategory implements IRecipeCategory<ModDropInfo> {
    static final RecipeType<ModDropInfo> TYPE = RecipeType.create(FunkysEnchants.MODID, "mod_drops", ModDropInfo.class);
    /** Capturing a Mob Essence reads as its own category, though it's laid out the same way. */
    static final RecipeType<ModDropInfo> CAPTURE_TYPE =
            RecipeType.create(FunkysEnchants.MODID, "essence_capture", ModDropInfo.class);

    private static final int WIDTH = 160;
    private static final int HEIGHT = 44;
    private static final int SLOT_Y = 14;
    private static final int TEXT_X = 76;
    private static final int TEXT_COLOR = 0xFF404040;
    private static final DecimalFormat PERCENT = new DecimalFormat("0.##");

    private final RecipeType<ModDropInfo> type;
    private final Component title;
    private final IDrawable icon;

    ModDropsCategory(IGuiHelper guiHelper, RecipeType<ModDropInfo> type, String titleKey, ItemStack icon) {
        this.type = type;
        this.title = Component.translatable(titleKey);
        this.icon = guiHelper.createDrawableItemStack(icon);
    }

    @Override
    public RecipeType<ModDropInfo> getRecipeType() {
        return type;
    }

    @Override
    public Component getTitle() {
        return title;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public int getWidth() {
        return WIDTH;
    }

    @Override
    public int getHeight() {
        return HEIGHT;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, ModDropInfo drop, IFocusGroup focuses) {
        var source = builder.addInputSlot(8, SLOT_Y).setStandardSlotBackground();
        sourceIcon(drop).ifPresent(source::addItemStack);
        // With mods as books, the book is what drops
        var level = net.minecraft.client.Minecraft.getInstance().level;
        ItemStack result = level == null ? drop.result()
                : net.funky_nightshade.funkysenchants.ModBooks.asBook(drop.result(), level.registryAccess());
        builder.addOutputSlot(52, SLOT_Y).setOutputSlotBackground().addItemStack(result);
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder builder, ModDropInfo drop, IFocusGroup focuses) {
        builder.addRecipeArrow(26, SLOT_Y);
        builder.addText(sourceName(drop), 2, 2, WIDTH - 4, 10).setColor(TEXT_COLOR);

        List<FormattedText> lines = new ArrayList<>();
        if (!drop.tier().equals("capture")) {
            lines.add(Component.translatable("jei.funkysenchants.chance", PERCENT.format(drop.chance() * 100.0F)));
        }
        lines.add(Component.translatable("jei.funkysenchants.tier." + drop.tier()).withStyle(tierColor(drop.tier())));
        builder.addText(lines, TEXT_X, SLOT_Y, WIDTH - TEXT_X - 2, 20).setColor(TEXT_COLOR);

        if (drop.note() != null) {
            builder.addText(Component.translatable("jei.funkysenchants.note." + drop.note())
                    .withStyle(ChatFormatting.ITALIC), 2, SLOT_Y + 20, WIDTH - 4, 10).setColor(0xFF606060);
        }
    }

    private static ChatFormatting tierColor(String tier) {
        return switch (tier) {
            case "epic" -> ChatFormatting.DARK_PURPLE;
            case "legendary" -> ChatFormatting.GOLD;
            case "tainted", "potion" -> ChatFormatting.DARK_RED;
            case "essence", "capture" -> ChatFormatting.DARK_AQUA;
            case "upgrade" -> ChatFormatting.AQUA;
            default -> ChatFormatting.DARK_GRAY;
        };
    }

    private static Optional<EntityType<?>> entity(ModDropInfo drop) {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.withDefaultNamespace(drop.source()));
    }

    private static Optional<ItemStack> sourceIcon(ModDropInfo drop) {
        if (drop.fromMob()) {
            if (drop.source().equals("ender_dragon")) return Optional.of(new ItemStack(Items.DRAGON_HEAD));
            if (drop.source().equals("wither")) return Optional.of(new ItemStack(Items.WITHER_SKELETON_SKULL));
            return entity(drop).map(SpawnEggItem::byId).map(ItemStack::new);
        }
        String source = drop.source();
        if (source.equals("breeding")) return Optional.of(new ItemStack(Items.WHEAT));
        if (source.equals("fire_arrow_tnt")) return Optional.of(new ItemStack(Items.TNT));
        if (source.equals("cobweb")) return Optional.of(new ItemStack(Items.COBWEB));
        if (source.equals("behind_block")) return Optional.of(new ItemStack(Items.STONE));
        if (source.equals("hundredth_kill")) return Optional.of(new ItemStack(Items.SKELETON_SKULL));
        if (source.equals("spectral_arrow")) return Optional.of(new ItemStack(Items.SPECTRAL_ARROW));
        if (source.equals("lightning")) return Optional.of(new ItemStack(Items.LIGHTNING_ROD));
        if (source.contains("buried_treasure")) return Optional.of(new ItemStack(Items.HEART_OF_THE_SEA));
        if (source.contains("bastion")) return Optional.of(new ItemStack(Items.GILDED_BLACKSTONE));
        if (source.contains("fishing")) return Optional.of(new ItemStack(Items.FISHING_ROD));
        if (source.contains("piglin_bartering")) return Optional.of(new ItemStack(Items.GOLD_INGOT));
        if (source.contains("reward_ominous")) return Optional.of(new ItemStack(Items.OMINOUS_TRIAL_KEY));
        if (source.contains("trial_chambers")) return Optional.of(new ItemStack(Items.TRIAL_KEY));
        if (source.contains("end_city")) return Optional.of(new ItemStack(Items.PURPUR_BLOCK));
        if (source.contains("nether_bridge")) return Optional.of(new ItemStack(Items.NETHER_BRICKS));
        if (source.contains("bastion")) return Optional.of(new ItemStack(Items.GILDED_BLACKSTONE));
        return Optional.of(new ItemStack(Items.CHEST));
    }

    private static Component sourceName(ModDropInfo drop) {
        if (drop.fromMob()) {
            Component name = entity(drop).map(EntityType::getDescription)
                    .orElseGet(() -> Component.literal(prettify(drop.source())));
            return Component.translatable("jei.funkysenchants.source.mob", name);
        }
        String key = "jei.funkysenchants.source." + drop.source().replace('/', '.').replaceAll("\\.$", "");
        return Component.translatableWithFallback(key, prettify(drop.source()));
    }

    /** "abandoned_mineshaft" to "Abandoned Mineshaft", for sources without a translation. */
    private static String prettify(String id) {
        String last = id.replaceAll("/$", "");
        last = last.substring(last.lastIndexOf('/') + 1);
        StringBuilder out = new StringBuilder();
        for (String word : last.split("_")) {
            if (word.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.toString();
    }
}
