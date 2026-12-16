package net.funky_nightshade.funkysenchants;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;
import java.util.Optional;

/**
 * Debug command for testing the outpost basement:
 * {@code /funkysenchants testoutpost [pos] [radius]} wipes a square around {@code pos} (default: where it is run,
 * radius 80; from 48 below to 32 above it) to air, removes every entity there but players, and places a fresh
 * outpost at {@code pos} as {@code /place jigsaw} would (but a different one each time), standing alone in the air. A 5x5 glass platform goes
 * {@value #PLATFORM_HEIGHT} blocks above {@code pos}, with a command block and button in its middle set to run it again
 * for the same spot (the old platform is cleared and rebuilt in the same tick, so whoever stands on it stays put).
 * Operators only.
 */
public final class TestOutpostCommand {
    private static final int DEFAULT_RADIUS = 80;
    /** How far below and above {@code pos} the area reaches: deep enough for the basement and its hallways. */
    private static final int DEPTH = 48, HEIGHT = 32;
    /**
     * The outpost's jigsaw depth, as the pack's pillager_outpost.json sets it: base plate 0, basement entrance 1, the
     * eight basement levels 2 to 9, and 10 for what fills the last level's rooms.
     */
    private static final int JIGSAW_DEPTH = 10;
    /** The platform: this far above {@code pos} (clear of the 21-tall tower), 5x5. */
    private static final int PLATFORM_HEIGHT = 26, PLATFORM_RADIUS = 2;

    private TestOutpostCommand() {}

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(FunkysEnchants.MODID)
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("testoutpost")
                        .executes(context -> run(context, BlockPos.containing(context.getSource().getPosition()), DEFAULT_RADIUS))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(context -> run(context, BlockPosArgument.getBlockPos(context, "pos"), DEFAULT_RADIUS))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(8, 160))
                                        .executes(context -> run(context, BlockPosArgument.getBlockPos(context, "pos"),
                                                IntegerArgumentType.getInteger(context, "radius")))))));
    }

    private static int run(CommandContext<CommandSourceStack> context, BlockPos center, int radius) {
        CommandSourceStack source = context.getSource();
        ServerLevel level = source.getLevel();
        int minY = Math.max(level.getMinBuildHeight(), center.getY() - DEPTH);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, center.getY() + HEIGHT);
        BlockState air = Blocks.AIR.defaultBlockState();

        // 1. Empty the area: the outpost then stands alone in the air, its basement and hallways in plain view.
        //    No neighbour or shape updates, so nothing falls or flows while it is emptied.
        int changed = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = center.getX() - radius; x <= center.getX() + radius; x++) {
            for (int z = center.getZ() - radius; z <= center.getZ() + radius; z++) {
                for (int y = minY; y <= maxY; y++) {
                    pos.set(x, y, z);
                    if (!level.getBlockState(pos).isAir()) {
                        level.setBlock(pos, air, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                        changed++;
                    }
                }
            }
        }

        // 2. Everything left from the last run (prisoners, pillagers, drops), players aside
        AABB box = new AABB(center.getX() - radius, minY, center.getZ() - radius,
                center.getX() + radius + 1, maxY + 1, center.getZ() + radius + 1);
        List<Entity> entities = level.getEntities((Entity) null, box, entity -> !(entity instanceof Player));
        entities.forEach(Entity::discard);

        int blocks = changed, removed = entities.size();
        source.sendSuccess(() -> Component.literal("Cleared " + blocks + " blocks and " + removed
                + " entities; placing an outpost at " + center.toShortString()), true);

        // 3. A new outpost. Not /place jigsaw: that seeds from the world seed and the chunk, so the same spot
        //    always gives the very same outpost. This is the same placement with a fresh seed every time.
        boolean placed = placeOutpost(level, center);
        if (!placed) source.sendFailure(Component.literal("The outpost could not be placed"));

        // 4. A glass platform above the tower (it is 21 tall), with the button for the next run in its middle
        int platformY = Math.min(maxY - 1, center.getY() + PLATFORM_HEIGHT);
        for (int x = -PLATFORM_RADIUS; x <= PLATFORM_RADIUS; x++)
            for (int z = -PLATFORM_RADIUS; z <= PLATFORM_RADIUS; z++)
                level.setBlock(pos.set(center.getX() + x, platformY, center.getZ() + z),
                        Blocks.GLASS.defaultBlockState(), Block.UPDATE_ALL);
        BlockPos blockPos = new BlockPos(center.getX(), platformY, center.getZ());
        level.setBlock(blockPos, Blocks.COMMAND_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        if (level.getBlockEntity(blockPos) instanceof CommandBlockEntity commandBlock) {
            commandBlock.getCommandBlock().setCommand(FunkysEnchants.MODID + " testoutpost "
                    + center.getX() + " " + center.getY() + " " + center.getZ() + " " + radius);
            commandBlock.setChanged();
        }
        level.setBlock(blockPos.above(), Blocks.STONE_BUTTON.defaultBlockState()
                .setValue(ButtonBlock.FACE, AttachFace.FLOOR), Block.UPDATE_ALL);
        return placed ? 1 : 0;
    }

    /** {@link JigsawPlacement#generateJigsaw}, but with a random seed instead of the world's. */
    private static boolean placeOutpost(ServerLevel level, BlockPos center) {
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        Holder<StructureTemplatePool> pool = level.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL)
                .getHolder(ResourceKey.create(Registries.TEMPLATE_POOL,
                        ResourceLocation.withDefaultNamespace("pillager_outpost/base_plates")))
                .orElse(null);
        if (pool == null) return false;
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(level.getRandom().nextLong()));
        Structure.GenerationContext context = new Structure.GenerationContext(level.registryAccess(), generator,
                generator.getBiomeSource(), level.getChunkSource().randomState(), level.getStructureManager(),
                random, level.getSeed(), new ChunkPos(center), level, biome -> true);
        Optional<Structure.GenerationStub> stub = JigsawPlacement.addPieces(context, pool,
                Optional.of(ResourceLocation.withDefaultNamespace("plate_entry")), JIGSAW_DEPTH, center, false,
                Optional.empty(), 128, PoolAliasLookup.EMPTY, JigsawStructure.DEFAULT_DIMENSION_PADDING,
                JigsawStructure.DEFAULT_LIQUID_SETTINGS);
        if (stub.isEmpty()) return false;
        for (StructurePiece piece : stub.get().getPiecesBuilder().build().pieces())
            if (piece instanceof PoolElementStructurePiece poolPiece)
                poolPiece.place(level, level.structureManager(), generator, level.getRandom(),
                        BoundingBox.infinite(), center, false);
        return true;
    }
}
