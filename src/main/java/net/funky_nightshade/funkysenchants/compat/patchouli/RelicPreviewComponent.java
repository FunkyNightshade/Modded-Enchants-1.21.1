package net.funky_nightshade.funkysenchants.compat.patchouli;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.RelicPuzzle;
import net.funky_nightshade.funkysenchants.gui.RelicMenu;
import net.funky_nightshade.funkysenchants.gui.RelicScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * A common relic's puzzle in the guide, drawn by the relic screen itself (see {@link RelicScreen#renderPreview}) and
 * scaled to fit a page. Always the same puzzle, in one of three states: "unsolved" (scrambled, its lens in, a rusted
 * tile and a cobweb in the way), "wrong" (the path solved but the wrong lens in) or "solved" (solved with the right
 * lens). Or "example", with a tier ("common", "epic" or "legendary"): that tier's puzzle scrambled, the right lens in
 * each source. Named by class in the relic_preview template, so only Patchouli ever loads it.
 */
public class RelicPreviewComponent implements ICustomComponent {
    /** Picked for a puzzle whose path winds a little across the grid. */
    private static final long SEED = 20261217L;

    private String state = "unsolved";
    private String tier = "common";
    private float scale = 0.6F;

    private transient int x, y;
    private transient String shownState = "unsolved";
    private transient String shownTier = "common";
    private transient Player builtFor;
    private transient RelicScreen screen;

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
    }

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider registries) {
        shownState = lookup.apply(IVariable.wrap(state, registries)).asString();
        shownTier = lookup.apply(IVariable.wrap(tier, registries)).asString();
        if (shownTier.isEmpty()) shownTier = "common";
    }

    private static ItemStack lens(int gem) {
        String id = switch (gem) {
            case RelicPuzzle.DIAMOND -> "diamond_lens";
            case RelicPuzzle.AMETHYST -> "amethyst_lens";
            default -> "emerald_lens";
        };
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, id)));
    }

    /** The rotations that carry the beam to its target, changing as few tiles from the scrambled ones as it can. */
    private static List<Integer> solve(RelicPuzzle puzzle) {
        List<Integer> types = puzzle.types();
        List<Integer> start = puzzle.rotations();
        List<Integer> turnable = new ArrayList<>();
        for (int cell = 0; cell < types.size(); cell++) if (types.get(cell) != RelicPuzzle.SOURCE) turnable.add(cell);
        List<Integer> best = start;
        int bestChanges = Integer.MAX_VALUE;
        Integer[] rotations = start.toArray(new Integer[0]);
        int combinations = 1 << (2 * turnable.size());
        for (int code = 0; code < combinations; code++) {
            int changes = 0;
            for (int i = 0; i < turnable.size(); i++) {
                int rotation = (code >> (2 * i)) & 3;
                rotations[turnable.get(i)] = rotation;
                if (rotation != start.get(turnable.get(i))) changes++;
            }
            if (changes >= bestChanges) continue;
            RelicPuzzle.Beam beam = RelicPuzzle.traceAll(types, List.of(rotations)).get(0);
            if (beam.reached()) {
                best = List.of(rotations.clone());
                bestChanges = changes;
            }
        }
        return best;
    }

    private RelicScreen build(Player player) {
        int size = shownTier.equals("legendary") ? 5 : shownTier.equals("epic") ? 4 : 3;
        RelicPuzzle puzzle = RelicPuzzle.generate(RandomSource.create(SEED), size, size - 2);
        RelicMenu menu = new RelicMenu(0, player.getInventory(), puzzle, InteractionHand.MAIN_HAND);
        int cells = menu.cells();
        // The menu's synced values, in the order it adds them: rotations, the reward (4), the time left, rust, cobwebs
        int stuckAt = cells + 4 + 1, webbedAt = stuckAt + cells;

        RelicPuzzle.Beam scrambled = RelicPuzzle.traceAll(puzzle.types(), puzzle.rotations()).get(0);
        int target = -1;
        for (int cell = 0; cell < cells; cell++) if (puzzle.types().get(cell) == RelicPuzzle.TARGET) target = cell;
        int asks = puzzle.gem(target);

        if (shownState.equals("example")) {
            // Each source gets a lens one of the targets asks for, so every beam shows in a colour of its own puzzle
            List<Integer> asked = new ArrayList<>();
            for (int cell = 0; cell < cells; cell++) {
                if (puzzle.types().get(cell) == RelicPuzzle.TARGET) asked.add(puzzle.gem(cell));
            }
            for (int i = 0; i < menu.beams() && i < asked.size(); i++) menu.getSlot(i).set(lens(asked.get(i)));
        } else if (shownState.equals("unsolved")) {
            menu.getSlot(0).set(lens(asks));
            // A rusted tile and a cobwebbed one, on tiles the beam doesn't reach yet
            List<Integer> lit = scrambled.segments().stream().map(RelicPuzzle.Segment::cell).toList();
            List<Integer> free = new ArrayList<>();
            for (int cell = 0; cell < cells; cell++) {
                int type = puzzle.types().get(cell);
                if (type != RelicPuzzle.SOURCE && type != RelicPuzzle.TARGET && !lit.contains(cell)) free.add(cell);
            }
            if (!free.isEmpty()) menu.setData(stuckAt + free.get(0), 2);
            if (free.size() > 1) menu.setData(webbedAt + free.get(free.size() - 1), RelicMenu.WEB_BURN_TICKS);
        } else {
            List<Integer> solved = solve(puzzle);
            for (int cell = 0; cell < cells; cell++) menu.setData(cell, solved.get(cell));
            int gem = shownState.equals("wrong") ? asks % 3 + 1 : asks;
            menu.getSlot(0).set(lens(gem));
        }
        return new RelicScreen(menu, player.getInventory(), Component.translatable("item.funkysenchants." + shownTier + "_relic"));
    }

    @Override
    public void render(GuiGraphics g, IComponentRenderContext context, float pticks, int mouseX, int mouseY) {
        Player player = Minecraft.getInstance().player;
        if (player == null) return;
        if (screen == null || builtFor != player) {
            builtFor = player;
            screen = build(player);
        }
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.pose().translate(-RelicMenu.PANEL_X, -RelicMenu.PANEL_Y, 0);
        screen.renderPreview(g);
        g.pose().popPose();
    }
}
