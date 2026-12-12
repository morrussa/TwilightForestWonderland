package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.lake.AbyssalBellLanternBlock;
import dev.twilightwonderland.lake.TearCrystalClusterBlock;
import dev.twilightwonderland.lake.WonderlandLakeContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import twilightforest.init.TFBiomes;

import java.util.List;

/**
 * Post-decoration underwater biosphere & Abyssal Chasm dressing for Wonderland's Lake of Tears
 * and natural Twilight Lakes:
 * - Pale Lace Kelp forests swaying on terraced shelves (stopping safely beneath surface boats).
 * - Abyssal Tear Vents perched on hydrothermal blackstone chimneys emitting glowing bubble plumes.
 * - Bioluminescent Tear Crystal Clusters sprouting on floors and vertical Abyssal Chasm cliff faces.
 * - Surface-to-seabed chained Abyssal Bell Lantern buoys acting as unmistakable dive hooks.
 */
final class AbyssalLakeDecorator {
    private static final long SALT = 0x4142595353444543L;

    static void decorateChunk(WorldGenLevel level, ChunkAccess chunk, int seaLevel, List<LakeOfTearsRegion> lakes) {
        ChunkPos cp = chunk.getPos();
        int minX = cp.getMinBlockX();
        int minZ = cp.getMinBlockZ();
        int midX = cp.getMiddleBlockX();
        int midZ = cp.getMiddleBlockZ();

        LakeOfTearsRegion tearLake = null;
        for (LakeOfTearsRegion lake : lakes) {
            if (Math.hypot(midX - lake.centerX(), midZ - lake.centerZ()) <= LakeOfTearsRegion.MAX_RADIUS + 8) {
                tearLake = lake;
                break;
            }
        }

        Holder<Biome> centerBiome = level.getBiome(new BlockPos(midX, seaLevel, midZ));
        boolean inTearLake = tearLake != null && centerBiome.is(LakeOfTearsRegion.BIOME);
        boolean inNaturalLake = !inTearLake && (centerBiome.is(TFBiomes.LAKE) || centerBiome.is(TFBiomes.STREAM));
        if (!inTearLake && !inNaturalLake) return;

        RandomSource rng = RandomSource.create(WonderlandStructureHelper.hash2D(level.getSeed(), cp.x, cp.z, SALT));

        if (inTearLake) {
            double centerDist = Math.hypot(midX - tearLake.centerX(), midZ - tearLake.centerZ());
            // Leave the central landmark envelope clean for the Lighthouse Crypt / Sunken Sanctum
            if (centerDist < 26.0D) return;

            double normR = tearLake.normalizedRadius(midX, midZ);
            if (normR >= 0.92D) return;

            placePaleLaceKelpForest(level, cp, seaLevel, rng, normR < 0.56D ? 5 : 10);
            placeAbyssalTearVents(level, cp, seaLevel, rng, normR < 0.56D ? 2 : 1);
            placeTearCrystalVeins(level, cp, seaLevel, rng, normR < 0.56D ? 7 : 4);
            // Sparse chained bell-lantern buoys along the chasm drop-off & mid terrace (surface visual pull!)
            if (normR >= 0.34D && normR <= 0.80D && rng.nextInt(11) == 0) {
                placeChainedLanternBuoy(level, cp, seaLevel, rng, tearLake);
            }
        } else {
            // Ordinary Wonderland Twilight Lakes get light tasteful Pale Lace Kelp & occasional Tear Crystals
            placePaleLaceKelpForest(level, cp, seaLevel, rng, 3);
            placeTearCrystalVeins(level, cp, seaLevel, rng, 2);
        }
    }

    private static void placePaleLaceKelpForest(WorldGenLevel level, ChunkPos cp, int seaLevel,
                                                RandomSource rng, int stalks) {
        BlockState stem = WonderlandLakeContent.PALE_LACE_KELP_PLANT.get().defaultBlockState();
        BlockState head = WonderlandLakeContent.PALE_LACE_KELP.get().defaultBlockState();
        for (int i = 0; i < stalks; i++) {
            int x = cp.getMinBlockX() + 1 + rng.nextInt(14);
            int z = cp.getMinBlockZ() + 1 + rng.nextInt(14);
            int floorY = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
            int waterDepth = seaLevel - floorY;
            if (waterDepth < 5) continue;

            BlockPos soilPos = new BlockPos(x, floorY - 1, z);
            BlockState soil = level.getBlockState(soilPos);
            if (!soil.isSolid() || soil.is(Blocks.MAGMA_BLOCK) || soil.is(WonderlandLakeContent.TEAR_VENT.get())) {
                continue;
            }

            // Keep top at least 2 blocks below surface so paper boats glide unobstructed
            int maxLen = Math.min(12, waterDepth - 2);
            int len = 3 + rng.nextInt(Math.max(1, maxLen - 2));
            int placed = 0;
            for (int dy = 0; dy < len; dy++) {
                BlockPos p = new BlockPos(x, floorY + dy, z);
                if (!level.getBlockState(p).is(Blocks.WATER)) break;
                placed = dy + 1;
            }
            if (placed < 2) continue;

            for (int dy = 0; dy < placed - 1; dy++) {
                level.setBlock(new BlockPos(x, floorY + dy, z), stem, Block.UPDATE_CLIENTS);
            }
            level.setBlock(new BlockPos(x, floorY + placed - 1, z), head, Block.UPDATE_CLIENTS);
        }
    }

    private static void placeAbyssalTearVents(WorldGenLevel level, ChunkPos cp, int seaLevel,
                                              RandomSource rng, int attempts) {
        BlockState vent = WonderlandLakeContent.TEAR_VENT.get().defaultBlockState();
        BlockState basalt = Blocks.SMOOTH_BASALT.defaultBlockState();
        BlockState blackstone = Blocks.BLACKSTONE.defaultBlockState();
        for (int i = 0; i < attempts; i++) {
            if (rng.nextInt(3) != 0) continue;
            int x = cp.getMinBlockX() + 2 + rng.nextInt(12);
            int z = cp.getMinBlockZ() + 2 + rng.nextInt(12);
            int floorY = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
            int depth = seaLevel - floorY;
            if (depth < 10) continue;

            BlockPos base = new BlockPos(x, floorY, z);
            if (!level.getBlockState(base).is(Blocks.WATER) || !level.getBlockState(base.above()).is(Blocks.WATER)) {
                continue;
            }
            if (!level.getBlockState(base.below()).isSolid()) continue;

            // Small hydrothermal basalt/blackstone mound around the glowing vent chimney
            int chimneyH = depth >= 18 ? 1 + rng.nextInt(2) : 1;
            for (int dy = 0; dy < chimneyH; dy++) {
                level.setBlock(base.above(dy), (dy == 0 ? blackstone : basalt), Block.UPDATE_CLIENTS);
            }
            level.setBlock(base.above(chimneyH), vent, Block.UPDATE_CLIENTS);
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos skirt = base.relative(d);
                if (level.getBlockState(skirt).is(Blocks.WATER) && level.getBlockState(skirt.below()).isSolid()) {
                    level.setBlock(skirt, rng.nextBoolean() ? blackstone : basalt, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static void placeTearCrystalVeins(WorldGenLevel level, ChunkPos cp, int seaLevel,
                                              RandomSource rng, int attempts) {
        BlockState baseCluster = WonderlandLakeContent.TEAR_CRYSTAL_CLUSTER.get().defaultBlockState()
                .setValue(TearCrystalClusterBlock.WATERLOGGED, true);
        for (int i = 0; i < attempts; i++) {
            int x = cp.getMinBlockX() + 1 + rng.nextInt(14);
            int z = cp.getMinBlockZ() + 1 + rng.nextInt(14);
            int floorY = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
            int depth = seaLevel - floorY;
            if (depth < 7) continue;

            // 1. Floor-mounted crystal cluster
            BlockPos pos = new BlockPos(x, floorY, z);
            if (level.getBlockState(pos).is(Blocks.WATER)
                    && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
                level.setBlock(pos, baseCluster.setValue(TearCrystalClusterBlock.FACING, Direction.UP), Block.UPDATE_CLIENTS);
                continue;
            }

            // 2. Cliff-wall crystal cluster jutting horizontally out of Abyssal Chasm ledges!
            int wallY = floorY + 1 + rng.nextInt(Math.max(1, Math.min(8, depth - 3)));
            BlockPos wallPos = new BlockPos(x, wallY, z);
            if (!level.getBlockState(wallPos).is(Blocks.WATER)) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos support = wallPos.relative(d.getOpposite());
                if (level.getBlockState(support).isFaceSturdy(level, support, d)) {
                    level.setBlock(wallPos, baseCluster.setValue(TearCrystalClusterBlock.FACING, d), Block.UPDATE_CLIENTS);
                    break;
                }
            }
        }
    }

    /**
     * Places a weathered dark-oak mooring buoy post breaking the lake surface, with a long iron chain
     * descending straight down to a glowing Abyssal Bell Lantern hovering above the chasm floor.
     */
    private static void placeChainedLanternBuoy(WorldGenLevel level, ChunkPos cp, int seaLevel,
                                                RandomSource rng, LakeOfTearsRegion lake) {
        int x = cp.getMinBlockX() + 4 + rng.nextInt(8);
        int z = cp.getMinBlockZ() + 4 + rng.nextInt(8);
        if (Math.abs(z - (lake.centerZ() + 28)) <= 2) return;
        int floorY = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
        int depth = seaLevel - floorY;
        if (depth < 11) return;

        BlockPos surfacePos = new BlockPos(x, seaLevel, z);
        if (!level.getBlockState(surfacePos).isAir() || !level.getFluidState(surfacePos.below()).is(FluidTags.WATER)) {
            return;
        }
        // Slender weathered mooring buoy post breaking the surface (waterlogged beneath!) + hanging iron chain
        level.setBlock(surfacePos, Blocks.DARK_OAK_FENCE.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(surfacePos.below(), Blocks.DARK_OAK_FENCE.defaultBlockState()
                .setValue(net.minecraft.world.level.block.FenceBlock.WATERLOGGED, true), Block.UPDATE_CLIENTS);

        int lanternY = floorY + 3;
        BlockState chainState = Blocks.CHAIN.defaultBlockState()
                .setValue(ChainBlock.AXIS, Direction.Axis.Y)
                .setValue(ChainBlock.WATERLOGGED, true);
        for (int y = seaLevel - 2; y > lanternY; y--) {
            BlockPos p = new BlockPos(x, y, z);
            if (!level.getBlockState(p).is(Blocks.WATER)) return;
            level.setBlock(p, chainState, Block.UPDATE_CLIENTS);
        }
        BlockPos lanternPos = new BlockPos(x, lanternY, z);
        if (level.getBlockState(lanternPos).is(Blocks.WATER)) {
            level.setBlock(lanternPos, WonderlandLakeContent.ABYSSAL_BELL_LANTERN.get().defaultBlockState()
                    .setValue(AbyssalBellLanternBlock.HANGING, true)
                    .setValue(AbyssalBellLanternBlock.WATERLOGGED, true), Block.UPDATE_CLIENTS);
        }
    }

    private AbyssalLakeDecorator() {}
}
