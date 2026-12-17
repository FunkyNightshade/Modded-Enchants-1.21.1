package net.funky_nightshade.funkysenchants.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Outpost basement rules the template pools can't express:
 * <ul>
 *   <li>Prisons, workshops and miniboss rooms are one of a kind: once a structure has one, later openings leave it out
 *       of their choices (storage rooms may repeat).</li>
 *   <li>The simple cap is only a fallback: it's tried after everything else, so it fits where the alcove cap won't.</li>
 *   <li>A T-section or cross never caps a branch on purpose; its branches get a cap only when nothing else fits.</li>
 * </ul>
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement$Placer")
public abstract class JigsawPlacerMixin {
    @Unique
    private static final List<String> funkysenchants$UNIQUE_ROOMS = List.of("prison", "workshop", "miniboss");

    @Shadow @Final private List<? super PoolElementStructurePiece> pieces;

    @Unique
    private static boolean funkysenchants$isBasement(String element, String piece) {
        return element.contains(FunkysEnchants.MODID + ":pillager_outpost/hallway/") && element.contains(piece);
    }

    /** The simple cap goes last, after every other choice from the same pool. */
    @ModifyExpressionValue(method = "tryPlacingChildren", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/pools/StructureTemplatePool;getShuffledTemplates(Lnet/minecraft/util/RandomSource;)Ljava/util/List;"))
    private List<StructurePoolElement> funkysenchants$simpleCapLast(List<StructurePoolElement> choices) {
        List<StructurePoolElement> first = new ArrayList<>(choices.size()), last = new ArrayList<>();
        for (StructurePoolElement e : choices) (funkysenchants$isBasement(e.toString(), "/cap_simple]") ? last : first).add(e);
        if (last.isEmpty()) return choices;
        first.addAll(last);
        return first;
    }

    /** A branching hallway's own pool (not the fallback) never offers a cap. */
    @ModifyExpressionValue(method = "tryPlacingChildren", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/level/levelgen/structure/pools/StructureTemplatePool;getShuffledTemplates(Lnet/minecraft/util/RandomSource;)Ljava/util/List;"))
    private List<StructurePoolElement> funkysenchants$noCapsOffBranches(List<StructurePoolElement> choices,
                                                                        @Local(argsOnly = true) PoolElementStructurePiece parent) {
        String from = parent.getElement().toString();
        if (!funkysenchants$isBasement(from, "/t_section_") && !funkysenchants$isBasement(from, "/cross]")) return choices;
        return choices.stream().filter(e -> !funkysenchants$isBasement(e.toString(), "/cap")).toList();
    }

    /** The room an element places, or null if it isn't one of the unique rooms. */
    @Unique
    private static String funkysenchants$room(StructurePoolElement element) {
        String s = element.toString();
        if (!s.contains(FunkysEnchants.MODID + ":pillager_outpost/hallway/")) return null;
        for (String room : funkysenchants$UNIQUE_ROOMS) if (s.contains("/hallway/" + room + "]")) return room;
        return null;
    }

    @ModifyExpressionValue(method = "tryPlacingChildren", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/pools/StructureTemplatePool;getShuffledTemplates(Lnet/minecraft/util/RandomSource;)Ljava/util/List;"))
    private List<StructurePoolElement> funkysenchants$skipPlacedRooms(List<StructurePoolElement> choices) {
        if (choices.stream().noneMatch(e -> funkysenchants$room(e) != null)) return choices;
        Set<String> placed = new HashSet<>();
        for (Object piece : pieces) {
            if (piece instanceof PoolElementStructurePiece p) {
                String room = funkysenchants$room(p.getElement());
                if (room != null) placed.add(room);
            }
        }
        if (placed.isEmpty()) return choices;
        List<StructurePoolElement> left = new ArrayList<>(choices.size());
        for (StructurePoolElement e : choices) {
            String room = funkysenchants$room(e);
            if (room == null || !placed.contains(room)) left.add(e);
        }
        return left;
    }
}
