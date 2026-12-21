package dev.twilightwonderland.morrow;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import java.util.function.BiConsumer;

import static dev.twilightwonderland.morrow.Archipelago.*;
import static dev.twilightwonderland.morrow.MorrowFrontier.*;
import static dev.twilightwonderland.morrow.MorrowLandmarks.*;

/** One biome decoration pass per chunk. Replay overlapping plots in world order, clipping every write. */
final class MorrowScenery extends Feature<NoneFeatureConfiguration> {
    static final ResourceLocation ID = Morrow.ID.withSuffix("_scenery");

    MorrowScenery() { super(NoneFeatureConfiguration.CODEC); }

    static Block surface(long seed, int x, int z, Ground ground) {
        if (ground.region() == Region.CHALK) {
            int lane = Math.min(Math.abs(Math.floorMod(x + 12, 24) - 12),
                    Math.abs(Math.floorMod(z + 12, 24) - 12));
            if (lane <= 2) return lane == 2 ? BLUE : (mix(seed, x, z) & 15) == 0 ? ASH : STONE;
        }
        double ash = field(seed + 431, x, z, 7) + .42 * field(seed + 7, x, z, 3);
        if (ground.region() == Region.ASHWOOD && Math.abs(x) <= 2 && ash > .05) return STONE;
        return ash < (ground.region() == Region.ASHWOOD ? .6 : .05) ? ASH
                : ash > .69 ? Blocks.DIORITE : Blocks.CALCITE;
    }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        if (!(context.chunkGenerator() instanceof MorrowGenerator)) return false;
        var level = context.level();
        var chunk = new ChunkPos(context.origin());
        long seed = MorrowGenerator.seed(level.getLevel().getChunkSource().randomState());
        int minX = chunk.getMinBlockX(), minZ = chunk.getMinBlockZ();
        BiConsumer<BlockPos, BlockState> put = (at, state) -> {
            if (ChunkPos.asLong(at) == chunk.toLong()) level.setBlock(at, state, 2);
        };
        if (heart(minX, minZ)) {
            var island = island(seed, minX, minZ);
            MorrowGrove.decorate(put, chunk, island, drift(island, minX, minZ));
            for (int x = minX; x < minX + 16; x++) for (int z = minZ; z < minZ + 16; z++) {
                var span = span(seed, Region.HEART, x, z);
                if (span.present()) MorrowViaduct.deck(put, x, z, span);
            }
            return true;
        }

        // Cache only this chunk's 256 columns. A whole gable should not recalculate its fault per block.
        Ground[] columns = new Ground[256];
        for (int x = minX; x < minX + 16; x++) for (int z = minZ; z < minZ + 16; z++) {
            Ground g = ground(seed, x, z);
            columns[index(x, z)] = g;
            if (g.span().present()) MorrowViaduct.deck(put, x, z, g.span());
            if (g.column().empty() || g.column().bridge() || (mix(seed + 15, x, z) & 7) != 0) continue;
            BlockPos at = new BlockPos(x, g.column().top(), z);
            if (level.getBlockState(at.below()).is(ASH) && level.isEmptyBlock(at))
                put.accept(at, GRASS.defaultBlockState());
        }
        BiConsumer<BlockPos, BlockState> streets = (at, state) -> {
            if (ChunkPos.asLong(at) != chunk.toLong()) return;
            Ground g = columns[index(at.getX(), at.getZ())];
            if (g.region() == Region.CHALK && !g.column().empty() && !g.column().bridge()) put.accept(at, state);
        };
        for (int u = Math.floorDiv(minX, 24); u <= Math.floorDiv(minX + 15, 24); u++)
            for (int v = Math.floorDiv(minZ, 24); v <= Math.floorDiv(minZ + 15, 24); v++)
                block(seed, streets, u, v);
        woods(seed, chunk, put);
        // A tiny house, or just the bench that stood outside it, in an otherwise empty sky.
        var remnant = haven(seed, minX + 8, minZ + 8);
        if (remnant != null) {
            Plot p = new Plot(put, remnant.x(), remnant.y(), remnant.z(), Rotation.NONE);
            if ((remnant.salt() & 4) != 0) MorrowQuarter.tenement(p, remnant.salt());
            else {
                MorrowGrove.tree(p.at(3, 0, -2, Rotation.NONE), remnant.salt(), 12, true);
                for (int i = -2; i <= 2; i++) p.set(i, 0, 2, facing(Blocks.SPRUCE_STAIRS, Direction.NORTH));
                p.lamp(-4, 2);
            }
        }
        MorrowViaduct.termini(put, chunk);
        return true;
    }

    private static int index(int x, int z) { return (x & 15) * 16 + (z & 15); }

    private static void block(long seed, BiConsumer<BlockPos, BlockState> streets, int u, int v) {
        int x = u * 24 + 12, z = v * 24 + 12;
        if (region(seed, x, z) != Region.CHALK) return;
        long s = mix(seed + 273, u, v);
        Plot p = new Plot(streets, x, STREET, z, Rotation.values()[(int)(s & 3)]);
        if ((s & 28) == 0) {
            p.disc(-1, 8, ASH, STONE);
            p.box(-1, -1, -9, 1, -1, 9, IVORY);
            for (int a : new int[]{-5, 5}) {
                MorrowGrove.tree(p.at(a, 0, -3, Rotation.NONE), s + a, 10, true);
                for (int j = -2; j <= 2; j++) p.set(a + j, 0, 4, facing(Blocks.BIRCH_STAIRS, Direction.NORTH));
            }
            p.lamp(8, 8);
            return;
        }
        // The front doors face the same street. A shared wash yard backs onto the next lane.
        MorrowQuarter.tenement(p.at(-5, 0, 4, Rotation.NONE), s);
        if ((s & 16) != 0) MorrowQuarter.tenement(p.at(5, 0, 4, Rotation.NONE), ~s);
        else {
            p.box(1, -1, 0, 8, -1, 7, WOOD);
            p.column(1, 0, 4, 0, CHAR);
            p.column(8, 0, 2, 7, CHAR);
            p.box(1, 4, 0, 8, 4, 0, WOOD);
            p.set(7, 0, 1, Blocks.CAULDRON);
        }
        p.box(-9, 0, -8, -2, 0, -8, STONE);
        p.box(2, 0, -8, 9, 0, -8, STONE);
        p.box(-8, 0, -7, -8, 0, -2, LEAF);
        p.lamp(-9, -8);
        if ((s & 32) != 0) {
            for (int a : new int[]{-6, 6}) p.column(a, 0, 4, -4, CHAR);
            var line = Blocks.CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
            for (int i = -5; i <= 5; i++) p.set(i, 4, -4, line);
            for (int a : new int[]{-3, 0, 3}) p.set(a, 3, -4, a == 0 ? Blocks.GRAY_WOOL : Blocks.WHITE_WOOL);
        }
    }

    private static void woods(long seed, ChunkPos chunk, BiConsumer<BlockPos, BlockState> put) {
        // Jitter anchors; always replay the same neighbours, even on the far side of a chunk edge.
        for (int u = Math.floorDiv(chunk.getMinBlockX() - 9, 11); u <= Math.floorDiv(chunk.getMaxBlockX() + 9, 11); u++) {
            for (int v = Math.floorDiv(chunk.getMinBlockZ() - 9, 11); v <= Math.floorDiv(chunk.getMaxBlockZ() + 9, 11); v++) {
                long s = mix(seed + 319, u, v);
                int x = u * 11 + 2 + (int)(s & 7), z = v * 11 + 2 + (int)(s >>> 5 & 7);
                if (Math.abs(x) < 11 || !MorrowGrove.near(chunk, x, z, 9) || region(seed, x, z) != Region.ASHWOOD) continue;
                var col = ground(seed, x, z).column();
                if (col.empty() || col.bridge() || Math.max(Math.abs(x), Math.abs(z)) < 202) continue;
                int h = 13 + (int)(s >>> 10 & 15);
                Plot p = new Plot(put, x, col.top(), z, Rotation.values()[(int)(s >>> 18 & 3)]);
                switch ((int)(s >>> 13 & 31)) {
                    case 0 -> {
                        p.column(-5, -4, 6, 0, FLUTE);
                        p.column(5, -4, 3, 0, FLUTE);
                        p.box(-5, -1, 0, 5, 1, 0, STONE);
                        MorrowBelfry.wheel(p, 0, 1, 1, 5, BRASS, true);
                    }
                    case 1, 2, 3 -> {
                        for (int i = 0; i < 7; i++) {
                            p.column(i, i / 2 - 1, i / 2, 0, Blocks.BONE_BLOCK);
                            if (i % 2 == 0) p.set(i, i / 2 + 1, 0, Blocks.POINTED_DRIPSTONE);
                        }
                    }
                    default -> {
                        MorrowGrove.tree(p, s, h, (s & 32) == 0);
                        if (h >= 21) {
                            p.column(0, 0, h - 3, 0, Blocks.BONE_BLOCK);
                            p.column(0, -3, h / 2, 1, Blocks.BONE_BLOCK);
                            p.column(-1, -3, h / 3, 0, Blocks.BONE_BLOCK);
                        }
                    }
                }
            }
        }
    }
}
