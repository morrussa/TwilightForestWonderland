package dev.twilightwonderland.morrow;

import com.mojang.serialization.Codec;
import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MorrowGenerator extends ChunkGenerator {
    private static final Codec<MorrowGenerator> CODEC = Biome.CODEC.fieldOf("biome")
            .xmap(MorrowGenerator::new, generator -> generator.biome).codec();
    private final Holder<Biome> biome;
    // Only the five fixed story islands use blueprints. Never cache procedural frontier chunks.
    private final java.util.Map<Integer, java.util.Map<Long, java.util.Map<BlockPos, BlockState>>> plans =
            new java.util.concurrent.ConcurrentHashMap<>();

    private void landmarks(WorldGenLevel level, ChunkPos pos, Archipelago.Island island) {
        var plan = plans.computeIfAbsent(island.district(), district -> {
            var byChunk = new java.util.HashMap<Long, java.util.Map<BlockPos, BlockState>>();
            MorrowLandmarks.build((at, state) ->
                    byChunk.computeIfAbsent(ChunkPos.asLong(at), ignored -> new java.util.LinkedHashMap<>())
                            .put(at.immutable(), state), district, island.x(), island.y(), island.z());
            return byChunk;
        });
        var blocks = plan.get(pos.toLong());
        if (blocks != null) blocks.forEach((at, state) -> level.setBlock(at, state, 2));
    }

    public MorrowGenerator(Holder<Biome> biome) {
        super(new FixedBiomeSource(biome));
        this.biome = biome;
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.CHUNK_GENERATOR, Morrow.ID, () -> CODEC);
    }

    @Override protected Codec<? extends ChunkGenerator> codec() { return CODEC; }
    @Override public int getMinY() { return 0; }
    @Override public int getGenDepth() { return 320; }
    @Override public int getSeaLevel() { return 0; }
    @Override public void spawnOriginalMobs(WorldGenRegion region) {}
    @Override public void buildSurface(WorldGenRegion region, StructureManager manager, RandomState random, ChunkAccess chunk) {}
    @Override public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes,
                                       StructureManager manager, ChunkAccess chunk, GenerationStep.Carving step) {}
    @Override public void addDebugScreenInfo(List<String> lines, RandomState state, BlockPos pos) {
        lines.add("00:01 / " + Archipelago.island(seed(state), pos.getX(), pos.getZ()));
    }

    private static long seed(RandomState state) {
        return state.getOrCreateRandomFactory(Morrow.ID).at(0, 0, 0).nextLong();
    }

    private static BlockState material(Archipelago.Column column, int x, int y, int z) {
        int depth = column.top() - y;
        if (column.bridge()) {
            if (depth == 1) return (Math.min(Math.abs(x), Math.abs(z)) == 3 ? Blocks.WAXED_OXIDIZED_CUT_COPPER
                    : Blocks.QUARTZ_BRICKS).defaultBlockState();
            return (depth == 2 ? Blocks.POLISHED_ANDESITE : Blocks.DEEPSLATE_TILES).defaultBlockState();
        }
        if (depth == 1) {
            int d = Math.min(Math.abs(x), Math.abs(z));
            if (d <= 3) return (d == 3 ? Blocks.WAXED_WEATHERED_CUT_COPPER : Blocks.QUARTZ_BRICKS).defaultBlockState();
            if (Math.floorMod(x, 7) == 0 || Math.floorMod(z, 7) == 0) return Blocks.POLISHED_DIORITE.defaultBlockState();
            return Blocks.SMOOTH_QUARTZ.defaultBlockState();
        }
        if (depth < 5) return (depth == 3 ? Blocks.WAXED_WEATHERED_COPPER : Blocks.CALCITE).defaultBlockState();
        int layer = Math.floorMod(y + Math.floorDiv(x, 4) + Math.floorDiv(z, 5), 13);
        return (layer == 0 ? Blocks.TUFF : layer < 5 ? Blocks.ANDESITE : Blocks.DIORITE).defaultBlockState();
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Executor executor, Blender blender, RandomState state,
                                                         StructureManager manager, ChunkAccess chunk) {
        var pos = chunk.getPos();
        var island = Archipelago.island(seed(state), pos.getMinBlockX(), pos.getMinBlockZ());
        var cursor = new BlockPos.MutableBlockPos();
        for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
            for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                var column = Archipelago.column(island, x, z);
                for (int y = column.bottom(); y < column.top(); y++)
                    chunk.setBlockState(cursor.set(x, y, z), material(column, x, y, z), false);
            }
        }
        return CompletableFuture.completedFuture(chunk);
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor height, RandomState state) {
        return Archipelago.column(Archipelago.island(seed(state), x, z), x, z).top();
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor height, RandomState state) {
        var column = Archipelago.column(Archipelago.island(seed(state), x, z), x, z);
        BlockState[] blocks = new BlockState[getGenDepth()];
        Arrays.fill(blocks, Blocks.AIR.defaultBlockState());
        for (int y = column.bottom(); y < column.top(); y++) blocks[y] = material(column, x, y, z);
        return new NoiseColumn(getMinY(), blocks);
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager manager) {
        ChunkPos pos = chunk.getPos();
        var state = level.getLevel().getChunkSource().randomState();
        var island = Archipelago.island(seed(state), pos.getMinBlockX(), pos.getMinBlockZ());
        if (island.district() >= 0) landmarks(level, pos, island);
        if (pos.equals(new ChunkPos(Handover.DESK))) Handover.place(level);
        if (pos.equals(new ChunkPos(MorrowTravel.RETURN))) {
            level.setBlock(MorrowTravel.RETURN, twilightforest.init.TFBlocks.HUGE_STALK.get().defaultBlockState(), 2);
        }
        for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
            for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                var column = Archipelago.column(island, x, z);
                if (column.bridge() && Math.min(Math.abs(x), Math.abs(z)) == 3) {
                    int n = Math.max(Math.abs(x), Math.abs(z));
                    level.setBlock(new BlockPos(x, 160, z), (n % 8 == 0 ? Blocks.QUARTZ_PILLAR : Blocks.DIORITE_WALL).defaultBlockState(), 2);
                    if (n % 8 == 0) level.setBlock(new BlockPos(x, 161, z), Blocks.SEA_LANTERN.defaultBlockState(), 2);
                }
                if (island.district() < 0 && !column.empty()) skyline(level, island, x, z);
            }
        }
    }

    private static void skyline(WorldGenLevel level, Archipelago.Island island, int x, int z) {
        int dx = x - island.x(), dz = z - island.z();
        int u = Math.floorDiv(dx + 7, 15), v = Math.floorDiv(dz + 7, 15);
        if (Math.hypot(u * 15, v * 15) + 10 > island.radius()) return;
        long style = Archipelago.mix(island.salt(), u, v);
        int a = Math.abs(dx - u * 15), b = Math.abs(dz - v * 15);
        int radius = (int)(3 + (style & 3));
        int d = Math.max(a, b);
        if (d > radius + 1) return;
        int height = 6 + 5 * (int)((style >>> 3) & 7);
        boolean tower = (style & 64) != 0;
        boolean pillar = d == radius && Math.min(a, b) == radius;
        for (int h = 0; h <= height + radius; h++) {
            Block block;
            if (h > height) {
                if (!tower || d != radius - (h - height)) continue;
                block = Blocks.WAXED_OXIDIZED_CUT_COPPER;
            } else if (h == height || h == height - 1 && d == radius + 1) {
                block = h == height ? Blocks.WAXED_WEATHERED_CUT_COPPER : Blocks.QUARTZ_BRICKS;
            } else if (pillar) block = Blocks.QUARTZ_PILLAR;
            else if (d == radius && Math.min(a, b) <= 1 && h <= 3) continue;
            else if (d == radius && h % 5 == 0) block = Blocks.POLISHED_ANDESITE;
            else if (d == radius && !tower) block = h % 5 <= 2 ? Blocks.LIGHT_BLUE_STAINED_GLASS : Blocks.CALCITE;
            else if (d < radius && !tower && h % 5 == 0 && h > 0) block = Blocks.BIRCH_PLANKS;
            else continue;
            level.setBlock(new BlockPos(x, island.y() + h, z), block.defaultBlockState(), 2);
        }
    }
}
