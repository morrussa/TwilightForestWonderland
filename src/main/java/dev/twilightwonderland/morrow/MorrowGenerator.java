package dev.twilightwonderland.morrow;

import com.mojang.serialization.Codec;
import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;

import static dev.twilightwonderland.morrow.MorrowLandmarks.*;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MorrowGenerator extends ChunkGenerator {
    private static final Codec<MorrowGenerator> CODEC = MorrowBiomes.FIELDS
            .xmap(MorrowGenerator::new, generator -> generator.biomes).codec();
    private final MorrowBiomes biomes;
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

    private MorrowGenerator(MorrowBiomes biomes) {
        super(biomes);
        this.biomes = biomes;
    }

    @Override public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState random, long seed) {
        biomes.setSeed(seed(random));
        return super.createState(sets, random, seed);
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.CHUNK_GENERATOR, Morrow.ID, () -> CODEC);
        event.register(Registries.BIOME_SOURCE, Morrow.ID, () -> MorrowBiomes.CODEC);
        event.register(Registries.FEATURE, MorrowScenery.ID, MorrowScenery::new);
    }

    @Override protected Codec<? extends ChunkGenerator> codec() { return CODEC; }
    @Override public int getMinY() { return 0; }
    @Override public int getGenDepth() { return 320; }
    @Override public int getSeaLevel() { return 0; }
    @Override public void spawnOriginalMobs(WorldGenRegion region) {}
    @Override public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes,
                                       StructureManager manager, ChunkAccess chunk, GenerationStep.Carving step) {}
    @Override public void addDebugScreenInfo(List<String> lines, RandomState state, BlockPos pos) {
        lines.add("00:01 / " + MorrowFrontier.region(seed(state), pos.getX(), pos.getZ()));
    }

    static long seed(RandomState state) {
        return state.getOrCreateRandomFactory(Morrow.ID).at(0, 0, 0).nextLong();
    }

    private static BlockState material(Archipelago.Island island, Archipelago.Column column, int x, int y, int z) {
        int depth = column.top() - y;
        if (depth == 1) {
            int lane = Math.min(Math.abs(x), Math.abs(z));
            int along = Math.max(Math.abs(x), Math.abs(z));
            if (island.district() >= 0 && lane <= 3 && along <= Archipelago.SPACING) {
                return paving(lane, Math.min(along, Archipelago.SPACING - along), x, z).defaultBlockState();
            }
            double wear = Archipelago.field(island.salt() + 43, x, z, 7)
                    + .48 * Archipelago.field(island.salt(), x, z, 3);
            int dx = x - island.x(), dz = z - island.z();
            boolean inner = island.district() != -2 && dx * dx + dz * dz < 32 * 32;
            return (wear > .73 ? Blocks.DIORITE : wear > .32 ? Blocks.CALCITE : wear < -.72 ? Blocks.TUFF
                    : wear < (inner ? -.16 : .19) ? ASH : inner ? IVORY : Blocks.CALCITE).defaultBlockState();
        }
        if (column.bridge()) {
            if (depth != 2) return (y == column.bottom() ? INK : STONE).defaultBlockState();
            Direction.Axis axis = Math.abs(x) > Math.abs(z) ? Direction.Axis.X : Direction.Axis.Z;
            return FLUTE.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
        }
        int seam = Math.floorMod(y + Math.floorDiv(x + z, 6) + Math.floorDiv(z - x, 9), 17);
        boolean dark = depth > 15 && y < column.bottom() + 7;
        return (dark ? seam < 6 ? Blocks.BASALT : Blocks.TUFF
                : seam == 0 ? Blocks.ANDESITE : seam < 5 ? Blocks.DIORITE
                : seam < 8 ? IVORY : Blocks.CALCITE).defaultBlockState();
    }

    // Sampling, chunk filling and the base height queries see the same disjoint layers of air and rock.
    private record Terrain(long seed, Archipelago.Island main, Archipelago.Drift drift) {
        static Terrain at(long seed, int x, int z) {
            if (!MorrowFrontier.heart(x, z)) return new Terrain(seed, null, null);
            var main = Archipelago.island(seed, x, z);
            return new Terrain(seed, main, Archipelago.drift(main, x, z));
        }

        int sample(int x, int z, BiConsumer<Integer, BlockState> sink) {
            if (main == null) {
                var ground = MorrowFrontier.ground(seed, x, z);
                var column = ground.column();
                if (sink != null) for (int y = column.bottom(); y < column.top(); y++) {
                    int depth = column.top() - y;
                    Block block = column.bridge() ? depth == 1 ? STONE : depth == 2 ? FLUTE : INK
                            : depth == 1 ? MorrowScenery.surface(seed, x, z, ground)
                            : y < column.bottom() + 5 ? Blocks.BASALT
                            : Math.floorMod(y + Math.floorDiv(x + z, 7), 14) < 4 ? Blocks.DIORITE : Blocks.CALCITE;
                    sink.accept(y, block.defaultBlockState());
                }
                return column.top();
            }
            var core = Archipelago.column(main, x, z);
            if (core.empty() && MorrowFrontier.span(seed, MorrowFrontier.Region.HEART, x, z).present()) {
                core = new Archipelago.Column(Archipelago.STREET - 3, Archipelago.STREET, true);
            }
            int top = layer(main, core, x, z, sink);
            top = Math.max(top, layer(drift.sunken(), Archipelago.fragment(drift.sunken(), x, z), x, z, sink));
            top = Math.max(top, layer(drift.crag(), Archipelago.fragment(drift.crag(), x, z), x, z, sink));
            return Math.max(top, layer(drift.chip(), Archipelago.fragment(drift.chip(), x, z), x, z, sink));
        }

        private static int layer(Archipelago.Island island, Archipelago.Column col, int x, int z,
                                 BiConsumer<Integer, BlockState> sink) {
            if (sink != null) for (int y = col.bottom(); y < col.top(); y++) {
                sink.accept(y, material(island, col, x, y, z));
            }
            return col.top();
        }
    }

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structures, RandomState random, ChunkAccess chunk) {
        var pos = chunk.getPos();
        if (MorrowFrontier.heart(pos.getMinBlockX(), pos.getMinBlockZ())) return;
        long seed = seed(random);
        var cursor = new BlockPos.MutableBlockPos();
        for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
            for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                var g = MorrowFrontier.ground(seed, x, z);
                var col = g.column();
                if (col.empty() || col.bridge()) continue;
                if (MorrowScenery.surface(seed, x, z, g) != ASH) continue;
                int layers = 1 + (int)(Archipelago.mix(seed + 19, x, z) & 1);
                for (int i = 1; i <= layers; i++)
                    chunk.setBlockState(cursor.set(x, col.top() - 1 - i, z), Blocks.TUFF.defaultBlockState(), false);
            }
        }
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Executor executor, Blender blender, RandomState state,
                                                         StructureManager manager, ChunkAccess chunk) {
        var pos = chunk.getPos();
        var terrain = Terrain.at(seed(state), pos.getMinBlockX(), pos.getMinBlockZ());
        var cursor = new BlockPos.MutableBlockPos();
        BiConsumer<Integer, BlockState> put = (y, block) -> chunk.setBlockState(cursor.setY(y), block, false);
        for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
            for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                cursor.set(x, 0, z);
                terrain.sample(x, z, put);
            }
        }
        return CompletableFuture.completedFuture(chunk);
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor height, RandomState state) {
        return Terrain.at(seed(state), x, z).sample(x, z, null);
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor height, RandomState state) {
        BlockState[] blocks = new BlockState[getGenDepth()];
        Arrays.fill(blocks, Blocks.AIR.defaultBlockState());
        Terrain.at(seed(state), x, z).sample(x, z, (y, block) -> blocks[y] = block);
        return new NoiseColumn(getMinY(), blocks);
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager manager) {
        super.applyBiomeDecoration(level, chunk, manager);
        ChunkPos pos = chunk.getPos();
        if (!MorrowFrontier.heart(pos.getMinBlockX(), pos.getMinBlockZ())) return;
        var state = level.getLevel().getChunkSource().randomState();
        var terrain = Terrain.at(seed(state), pos.getMinBlockX(), pos.getMinBlockZ());
        var island = terrain.main();
        if (island.district() >= 0) landmarks(level, pos, island);
        if (pos.equals(new ChunkPos(Handover.DESK))) Handover.place(level);
        if (pos.equals(new ChunkPos(MorrowTravel.RETURN))) {
            level.setBlock(MorrowTravel.RETURN, twilightforest.init.TFBlocks.HUGE_STALK.get().defaultBlockState(), 2);
        }
        for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
            for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                var column = Archipelago.column(island, x, z);
                if (wayHome(x, z)) {
                    level.setBlock(new BlockPos(x, Archipelago.STREET - 1, z),
                            Blocks.SMOOTH_QUARTZ.defaultBlockState(), 2);
                }
                if (column.bridge() && Math.min(Math.abs(x), Math.abs(z)) == 3) {
                    int n = Math.max(Math.abs(x), Math.abs(z));
                    var rail = new BlockPos(x, Archipelago.STREET, z);
                    level.setBlock(rail, (n % 8 == 0 ? FLUTE : STONE_CAP).defaultBlockState(), 2);
                    if (n % 8 == 0) level.setBlock(rail.above(), (n % 16 == 0 ? LIGHT : SEAL).defaultBlockState(), 2);
                }
                if (column.empty() || column.bridge()) continue;
                if (island.district() < 0) skyline(level, island, x, z, column.top());
                long scatter = Archipelago.mix(island.salt() + 9, x, z);
                if ((scatter & 7) == 0 && Math.min(Math.abs(x - island.x()), Math.abs(z - island.z())) > 3) {
                    BlockPos ground = new BlockPos(x, column.top() - 1, z);
                    if (level.getBlockState(ground).is(ASH) && level.isEmptyBlock(ground.above()))
                        level.setBlock(ground.above(), GRASS.defaultBlockState(), 2);
                }
            }
        }
    }

    private static void skyline(WorldGenLevel level, Archipelago.Island island, int x, int z, int surface) {
        int dx = x - island.x(), dz = z - island.z();
        int u = Math.floorDiv(dx + 7, 15), v = Math.floorDiv(dz + 7, 15);
        if (Math.hypot(u * 15, v * 15) + 10 > island.radius()) return;
        long style = Archipelago.mix(island.salt(), u, v);
        int a = Math.abs(dx - u * 15), b = Math.abs(dz - v * 15);
        int radius = (int)(3 + (style & 3));
        int d = Math.max(a, b);
        if (d > radius + 1) return;
        int height = Archipelago.buildingHeight(island, style);
        boolean tower = (style & 64) != 0;
        boolean ruin = (style & 384) == 0;
        int bay = Math.min(a, b);
        Block roof = (style & 4) == 0 ? JADE : BLUE;
        if (d <= radius) {
            for (int y = Math.min(surface, island.y() - 1); y < Math.max(surface, island.y()); y++)
                level.setBlock(new BlockPos(x, y, z), (y >= island.y() ? Blocks.AIR : STONE).defaultBlockState(), 2);
        }
        for (int h = 0; h <= height + radius; h++) {
            if (ruin && h > 3 + a + b + ((style >> 11) & 3) && dx - u * 15 < 2) break;
            Block block;
            if (h > height) {
                if (!tower || d != radius - (h - height)) continue;
                block = d == 0 ? LIGHT : bay == d ? GREEN : roof;
            } else if (h == height || h == height - 1 && d == radius + 1) {
                block = h == height ? roof : bay == radius + 1 ? MARK : STONE_CAP;
            } else if (d == radius && bay == radius) {
                block = h == 0 ? INK : h == height - 1 ? SEAL : tower ? FLUTE : CHAR;
            } else if (d == radius && bay <= 1 && h <= 3) continue;
            else if (d == radius && h % 5 == 0) block = bay == 0 && h == 5 ? SEAL : CHAR;
            // Open belfries alternate with inhabited bays; the vertical ribs bind storeys together.
            else if (d == radius && bay == radius - 1) block = tower ? IVORY : STONE;
            else if (d == radius && !tower) {
                boolean mullion = (bay & 1) == (style >>> 7 & 1);
                block = h % 5 == 4 ? WOOD : mullion ? IVORY : DAWN;
            }
            else if (d < radius && !tower && h % 5 == 0 && h > 0) block = WOOD;
            else continue;
            level.setBlock(new BlockPos(x, island.y() + h, z), block.defaultBlockState(), 2);
        }
    }
}
