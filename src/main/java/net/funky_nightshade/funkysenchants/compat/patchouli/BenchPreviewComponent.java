package net.funky_nightshade.funkysenchants.compat.patchouli;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.ModPointSystem;
import net.funky_nightshade.funkysenchants.block.entity.ModdedGear;
import net.funky_nightshade.funkysenchants.gui.ModdingBenchMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * The Modding Bench's screen in the guide, drawn as the bench draws it (its panel, the ring of mod slots, the points
 * counter) without the inventory, and scaled down to fit a page. The state picks what's in it: "empty" (nothing
 * placed), "sword" (a diamond sword with Sharpness I and Mending), "reduced" (the same with a Drain Reducer used on
 * the Sharpness slot), "bound" (the same with a Curse of Vanishing chained into a bound slot) or "loot" (the sword as
 * found in the world, both its mods bound) or "tainted" (a diamond chestplate with Protection I and a tainted mod
 * giving it Fire Protection II, which Protection would otherwise rule out, and a Curse of Binding). Named by class in the bench_preview template, so only Patchouli ever loads it.
 */
public class BenchPreviewComponent implements ICustomComponent {
    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/modding_bench.png");
    private static final ResourceLocation XP_ORB_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/entity/experience_orb.png");
    // The bench's background texture: its top panel down to here, then a strip of plain panel repeated, then its edge
    private static final int WIDTH = 176, SPLIT_Y = 76, FILLER_V = 16, TEXTURE_HEIGHT = 166, BOTTOM_EDGE = 4;
    /** How much of the panel is shown: down past the points counter, stopping above the inventory. */
    private static final int HEIGHT = 140;
    private static final int ORB_SIZE = 5;

    private String state = "empty";
    private float scale = 0.65F;

    private transient int x, y;
    private transient String shownState = "empty";
    private transient HolderLookup.Provider builtFor;
    private transient ItemStack gear = ItemStack.EMPTY;
    private transient List<ItemStack> mods = new ArrayList<>();
    private transient int reducedSlot = -1;
    private transient List<Integer> boundSlots = new ArrayList<>();

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
    }

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider registries) {
        shownState = lookup.apply(IVariable.wrap(state, registries)).asString();
    }

    private void buildContents(HolderLookup.Provider registries) {
        builtFor = registries;
        mods.clear();
        gear = ItemStack.EMPTY;
        reducedSlot = -1;
        boundSlots = new ArrayList<>();
        if (shownState.equals("empty")) return;
        var enchantments = registries.lookupOrThrow(Registries.ENCHANTMENT);
        if (shownState.equals("tainted")) {
            gear = new ItemStack(Items.DIAMOND_CHESTPLATE);
            ItemEnchantments.Mutable list = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
            enchantments.get(Enchantments.PROTECTION).ifPresent(holder -> list.set(holder, 1));
            enchantments.get(Enchantments.FIRE_PROTECTION).ifPresent(holder -> list.set(holder, 2));
            enchantments.get(Enchantments.BINDING_CURSE).ifPresent(holder -> list.set(holder, 1));
            gear.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS, list.toImmutable());
            mods.add(ModdedGear.modFor(Enchantments.PROTECTION, 1));
            ItemStack tainted = new ItemStack(FunkysEnchants.TAINTED_MOD_ITEM.get());
            tainted.set(FunkysEnchants.TAINTED_MOD.get(), new net.funky_nightshade.funkysenchants.TaintedMod(
                    ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "tainted/chestplates"),
                    List.of(new net.funky_nightshade.funkysenchants.TaintedMod.Trait(Enchantments.FIRE_PROTECTION, 2)),
                    List.of(new net.funky_nightshade.funkysenchants.TaintedMod.Trait(Enchantments.BINDING_CURSE, 1)),
                    java.util.Optional.empty()));
            mods.add(tainted);
            return;
        }
        gear = new ItemStack(Items.DIAMOND_SWORD);
        // "upgraded": the same sword after a capacity upgrade in the smithing table
        if (shownState.equals("upgraded")) gear.set(FunkysEnchants.MOD_POINT_CAPACITY.get(), 40);
        ItemEnchantments.Mutable list = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        List<ResourceKey<Enchantment>> keys = shownState.equals("bound")
                ? List.of(Enchantments.SHARPNESS, Enchantments.MENDING, Enchantments.VANISHING_CURSE)
                : List.of(Enchantments.SHARPNESS, Enchantments.MENDING);
        for (ResourceKey<Enchantment> key : keys) {
            enchantments.get(key).ifPresent(holder -> list.set(holder, 1));
            mods.add(ModdedGear.modFor(key, 1));
        }
        gear.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS, list.toImmutable());
        if (shownState.equals("reduced")) {
            reducedSlot = 0;
            ModPointSystem.setSlotReductions(gear, 0, 1);
        }
        if (shownState.equals("bound")) boundSlots.add(2);
        if (shownState.equals("loot")) boundSlots.addAll(List.of(0, 1));
        for (int slot : boundSlots) ModdedGear.setSlotBound(gear, slot, true);
    }

    @Override
    public void render(GuiGraphics g, IComponentRenderContext context, float pticks, int mouseX, int mouseY) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        if (builtFor != level.registryAccess()) buildContents(level.registryAccess());
        Font font = Minecraft.getInstance().font;
        int slotCount = ModdingBenchMenu.modSlots();

        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);

        // The panel, cut short above the inventory and closed with its bottom edge
        int filler = HEIGHT - SPLIT_Y - BOTTOM_EDGE;
        g.blit(BG, 0, 0, 0f, 0f, WIDTH, SPLIT_Y, 256, 256);
        g.blit(BG, 0, SPLIT_Y, 0f, FILLER_V, WIDTH, filler, 256, 256);
        g.blit(BG, 0, HEIGHT - BOTTOM_EDGE, 0f, TEXTURE_HEIGHT - BOTTOM_EDGE, WIDTH, BOTTOM_EDGE, 256, 256);

        g.drawString(font, Component.translatable("block.funkysenchants.modding_bench_block"), 8, 6, 0x404040, false);
        drawSlotFrame(g, ModdingBenchMenu.GEAR_X, ModdingBenchMenu.GEAR_Y);

        if (gear.isEmpty()) {
            Component hint = Component.literal("Place gear to upgrade");
            g.drawString(font, hint, (WIDTH - font.width(hint)) / 2, ModdingBenchMenu.GEAR_Y + 22, 0x404040, false);
        } else {
            int used = 0;
            int lowest = ModdingBenchMenu.GEAR_Y;
            for (int i = 0; i < slotCount; i++) {
                int sx = ModdingBenchMenu.modSlotX(i, slotCount), sy = ModdingBenchMenu.modSlotY(i, slotCount);
                lowest = Math.max(lowest, sy);
                drawSlotFrame(g, sx, sy);
                if (i < mods.size()) {
                    g.renderItem(mods.get(i), sx, sy);
                    used += ModPointSystem.drain(mods.get(i), i == reducedSlot ? 1 : 0);
                }
            }
            g.renderItem(gear, ModdingBenchMenu.GEAR_X, ModdingBenchMenu.GEAR_Y);
            for (int slot : boundSlots) {
                net.funky_nightshade.funkysenchants.gui.ModdingBenchScreen.drawBound(g,
                        ModdingBenchMenu.modSlotX(slot, slotCount), ModdingBenchMenu.modSlotY(slot, slotCount));
            }
            if (reducedSlot >= 0) {
                int sx = ModdingBenchMenu.modSlotX(reducedSlot, slotCount), sy = ModdingBenchMenu.modSlotY(reducedSlot, slotCount);
                g.pose().pushPose();
                g.pose().translate(0, 0, 300);
                drawXpOrb(g, sx + 16 - ORB_SIZE, sy);
                g.pose().popPose();
            }
            int capacity = ModPointSystem.capacity(gear);
            Component points = Component.translatable("gui.funkysenchants.points", used, capacity);
            int pointsY = (lowest + 17 + ModdingBenchMenu.INVENTORY_Y - 1 - font.lineHeight) / 2;
            drawXpText(g, font, points, (WIDTH - font.width(points)) / 2, pointsY, fullnessColor(used, capacity));
        }
        g.pose().popPose();

        // Tooltips for whatever's under the mouse, in the panel's own coordinates
        float localX = (mouseX - x) / scale, localY = (mouseY - y) / scale;
        ItemStack hovered = ItemStack.EMPTY;
        if (over(localX, localY, ModdingBenchMenu.GEAR_X, ModdingBenchMenu.GEAR_Y)) hovered = gear;
        for (int i = 0; i < mods.size() && i < slotCount; i++) {
            if (over(localX, localY, ModdingBenchMenu.modSlotX(i, slotCount), ModdingBenchMenu.modSlotY(i, slotCount))) {
                hovered = mods.get(i);
            }
        }
        if (!hovered.isEmpty()) context.setHoverTooltipComponents(Screen.getTooltipFromItem(Minecraft.getInstance(), hovered));
    }

    private static boolean over(float mx, float my, int slotX, int slotY) {
        return mx >= slotX && mx < slotX + 16 && my >= slotY && my < slotY + 16;
    }

    // As the bench draws them (see ModdingBenchScreen)
    private static void drawSlotFrame(GuiGraphics g, int x, int y) {
        int l = x - 1, t = y - 1;
        g.fill(l, t, l + 18, t + 18, 0xFF8B8B8B);
        g.fill(l, t, l + 17, t + 1, 0xFF373737);
        g.fill(l, t, l + 1, t + 17, 0xFF373737);
        g.fill(l + 1, t + 17, l + 18, t + 18, 0xFFFFFFFF);
        g.fill(l + 17, t + 1, l + 18, t + 18, 0xFFFFFFFF);
    }

    private static int fullnessColor(int used, int capacity) {
        float full = capacity > 0 ? Mth.clamp((float) used / capacity, 0.0F, 1.0F) : 1.0F;
        return Mth.hsvToRgb((1.0F - full) / 3.0F, 0.85F, 1.0F);
    }

    private static void drawXpText(GuiGraphics g, Font font, Component text, int x, int y, int color) {
        g.drawString(font, text, x + 1, y, 0x000000, false);
        g.drawString(font, text, x - 1, y, 0x000000, false);
        g.drawString(font, text, x, y + 1, 0x000000, false);
        g.drawString(font, text, x, y - 1, 0x000000, false);
        g.drawString(font, text, x, y, color, false);
    }

    private static void drawXpOrb(GuiGraphics g, int x, int y) {
        float time = (net.minecraft.Util.getMillis() % 10_000_000L) / 1000.0F;
        float red = (Mth.sin(time) + 1.0F) * 0.5F;
        float blue = (Mth.sin(time + 4.1887903F) + 1.0F) * 0.1F;
        g.setColor(red, 1.0F, blue, 1.0F);
        g.blit(XP_ORB_TEXTURE, x, y, ORB_SIZE, ORB_SIZE, 4, 4, 8, 8, 64, 64);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }
}
