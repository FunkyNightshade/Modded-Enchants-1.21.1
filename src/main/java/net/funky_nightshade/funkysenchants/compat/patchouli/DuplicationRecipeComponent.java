package net.funky_nightshade.funkysenchants.compat.patchouli;

import net.funky_nightshade.funkysenchants.FunkysConfig;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.ModRarity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import java.util.List;
import java.util.function.UnaryOperator;

/**
 * The first Duplicating Mods page's crafting grid, centred between the end of the page's text and the bottom of the
 * page: the blank mod recipes, cycling common, epic, legendary. With relics switched off, the middle slot shows the
 * mods of that rarity that stand in for the relic. Only Patchouli loads this (named by class in the
 * duplication_recipe template), so it never loads without Patchouli.
 */
public class DuplicationRecipeComponent implements ICustomComponent {
    private static final ResourceLocation GRID = ResourceLocation.fromNamespaceAndPath("patchouli", "textures/gui/crafting.png");
    private static final int GRID_WIDTH = 100, GRID_HEIGHT = 62;

    /** The page's text (the template passes #text#), measured to centre the grid under it. */
    private String text = "";
    /** Where the page's text starts. */
    private int textY = 22;

    private transient int x, y;
    private transient String shownText = "";
    private transient List<DuplicationComponent.Example> examples = List.of();
    private transient Level examplesLevel;

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
    }

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider registries) {
        shownText = lookup.apply(IVariable.wrap(text, registries)).asString();
    }

    @Override
    public void render(GuiGraphics graphics, IComponentRenderContext context, float pticks, int mouseX, int mouseY) {
        int ticks = context.getTicksInBook();
        ModRarity rarity = switch (ticks / DuplicationComponent.TICKS_PER_MOD % 3) {
            case 1 -> ModRarity.EPIC;
            case 2 -> ModRarity.LEGENDARY;
            default -> ModRarity.COMMON;
        };
        Item relic = switch (rarity) {
            case EPIC -> FunkysEnchants.EPIC_RELIC_ITEM.get();
            case LEGENDARY -> FunkysEnchants.LEGENDARY_RELIC_ITEM.get();
            default -> FunkysEnchants.COMMON_RELIC_ITEM.get();
        };
        Item blank = switch (rarity) {
            case EPIC -> FunkysEnchants.BLANK_EPIC_MOD_ITEM.get();
            case LEGENDARY -> FunkysEnchants.BLANK_LEGENDARY_MOD_ITEM.get();
            default -> FunkysEnchants.BLANK_COMMON_MOD_ITEM.get();
        };
        ItemStack center = new ItemStack(relic);
        if (!FunkysConfig.RELICS_ENABLED.get()) center = modOfRarity(rarity, ticks);

        // Centred in the space between the text and the bottom of the page
        int textBottom = DuplicationComponent.textBottom(shownText, textY);
        int gridX = x + (DuplicationComponent.PAGE_WIDTH - GRID_WIDTH) / 2;
        int gridY = y + textBottom + (DuplicationComponent.CONTENT_BOTTOM - textBottom - GRID_HEIGHT) / 2 - 10;
        // Blended as Patchouli draws its own images, or the grid's soft edge comes out solid
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        graphics.blit(GRID, gridX, gridY, 0, 0, GRID_WIDTH, GRID_HEIGHT, 128, 256);

        ItemStack scrap = new ItemStack(Items.NETHERITE_SCRAP);
        ItemStack shard = new ItemStack(FunkysEnchants.NETHER_STAR_SHARD_ITEM.get());
        ItemStack[] slots = {scrap, shard, scrap, shard, center, shard, scrap, shard, scrap};
        for (int i = 0; i < 9; i++) {
            context.renderItemStack(graphics, gridX + 5 + i % 3 * 19, gridY + 5 + i / 3 * 19, mouseX, mouseY, slots[i]);
        }
        context.renderItemStack(graphics, gridX + 81, gridY + 24, mouseX, mouseY, new ItemStack(blank));
    }

    /** With relics off: the mods of this rarity that stand in for the relic, one at a time. */
    private ItemStack modOfRarity(ModRarity rarity, int ticks) {
        Level level = Minecraft.getInstance().level;
        if (level == null) return ItemStack.EMPTY;
        if (examplesLevel != level) {
            examplesLevel = level;
            examples = DuplicationComponent.examples(level);
        }
        ItemStack blank = new ItemStack(switch (rarity) {
            case EPIC -> FunkysEnchants.BLANK_EPIC_MOD_ITEM.get();
            case LEGENDARY -> FunkysEnchants.BLANK_LEGENDARY_MOD_ITEM.get();
            default -> FunkysEnchants.BLANK_COMMON_MOD_ITEM.get();
        });
        List<ItemStack> mods = examples.stream().filter(example -> example.blank().is(blank.getItem()))
                .map(DuplicationComponent.Example::mod).toList();
        if (mods.isEmpty()) return ItemStack.EMPTY;
        // Moves on a mod each time this rarity comes round again
        return mods.get(ticks / (DuplicationComponent.TICKS_PER_MOD * 3) % mods.size());
    }
}
