package dev.twilightwonderland.worldgen;

import com.mojang.serialization.Codec;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.lake.AbyssalBellLanternBlock;
import dev.twilightwonderland.lake.TearCrystalClusterBlock;
import dev.twilightwonderland.lake.WardDrainGrateBlock;
import dev.twilightwonderland.lake.WonderlandLakeContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;
import twilightforest.init.TFBiomes;
import twilightforest.init.TFBlocks;
import twilightforest.util.LegacyLandmarkPlacements;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * Phase 1 Underwater Micro-POIs ("沉没水底箱庭"):
 * Generates across BOTH natural Wonderland Twilight Lakes ({@code twilightforest:lake}) and the
 * terraced shelves of every Lake of Tears (6 guaranteed terrace sites per Lake of Tears).
 *
 * <p>Three handcrafted dark-fairytale sunken variants:
 * <ol>
 *   <li><b>Variant 0 — Sunken Timber Skiff ("沉没木舟打捞点")</b>: A broken wooden boat resting on the
 *       lakebed with a rising iron chain buoy, Tear Crystal growth, and a salvage barrel.</li>
 *   <li><b>Variant 1 — Drowned Six-O'Clock Tea Table ("溺水六点钟茶席")</b>: Weighted banquet table and
 *       chairs around a bubbling Tear Vent teapot (natural oxygen refill) and hidden barrel.</li>
 *   <li><b>Variant 2 — Ward-115 Submerged Tile Alcove ("115号水底瓷砖暗格")</b>: Sterile white hospital
 *       tiles leaking through seabed mud with a pry-open Drain Grate AND a 1x1 Mushroom-Shrunk crawl
 *       pipe leading into a dry air-pocket hidden vault below.</li>
 * </ol>
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SunkenLakePoiStructure extends Structure {
    public static final ResourceLocation ID = new ResourceLocation(TwilightWonderland.MOD_ID, "sunken_lake_poi");
    public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, ID);
    public static final ResourceLocation LOOT_SALVAGE = new ResourceLocation(TwilightWonderland.MOD_ID, "chests/sunken_lake_salvage");
    public static final ResourceLocation LOOT_TEA = new ResourceLocation(TwilightWonderland.MOD_ID, "chests/sunken_tea_table");
    public static final ResourceLocation LOOT_WARD = new ResourceLocation(TwilightWonderland.MOD_ID, "chests/sunken_ward_cache");

    private static final Codec<SunkenLakePoiStructure> CODEC = simpleCodec(SunkenLakePoiStructure::new);
    private static final StructureType<SunkenLakePoiStructure> TYPE = () -> CODEC;
    private static final StructurePieceType PIECE_TYPE = SunkenPoiPiece::new;

    private static final long LAKE_RING_SALT = 0x53554E4B454E504FL;
    private static final long WILD_GRID_SALT = 0x57494C4453554E4BL;
    private static final int WILD_CELL_CHUNKS = 10;
    private static final int LAKE_RING_COUNT = 6;

    public record Site(ChunkPos chunk, int targetX, int targetZ, Direction facing, int variant, boolean lakeOfTears) {}

    private SunkenLakePoiStructure(StructureSettings settings) {
        super(settings);
    }

    @SubscribeEvent
    public static void registerCodecs(RegisterEvent event) {
        event.register(Registries.STRUCTURE_TYPE, ID, () -> TYPE);
        event.register(Registries.STRUCTURE_PIECE, ID, () -> PIECE_TYPE);
    }

    @Override
    public StructureType<?> type() {
        return TYPE;
    }

    /** Computes 6 deterministic mid-terrace underwater POI sites ringing a Lake of Tears. */
    public static List<Site> lakeTerraceSites(LakeOfTearsRegion lake, long seed) {
        long lakeSalt = LAKE_RING_SALT ^ WonderlandStructureHelper.hash2D(seed, lake.centerChunk().x, lake.centerChunk().z, 0x5445525241434531L);
        Random random = new Random(seed ^ lakeSalt);
        double baseAngle = random.nextDouble() * Math.PI * 2.0D;
        Direction[] dirs = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        List<Site> sites = new ArrayList<>(LAKE_RING_COUNT);
        for (int i = 0; i < LAKE_RING_COUNT; i++) {
            double angle = baseAngle + i * (Math.PI * 2.0D / LAKE_RING_COUNT) + (random.nextDouble() - 0.5D) * 0.25D;
            double normRadius = 0.62D + random.nextDouble() * 0.14D;
            double r = lake.boundaryRadius(angle) * normRadius;
            int sx = lake.centerX() + (int) Math.round(Math.cos(angle) * r);
            int sz = lake.centerZ() + (int) Math.round(Math.sin(angle) * r);
            // Keep clear of the z = centerZ + 28 continuous-water verification corridor
            if (Math.abs(sz - (lake.centerZ() + 28)) <= 10) {
                sz += (sz >= lake.centerZ() + 28 ? 14 : -14);
            }
            ChunkPos chunk = new ChunkPos(sx >> 4, sz >> 4);
            if (sites.stream().anyMatch(existing -> existing.chunk().equals(chunk))) continue;
            Direction facing = dirs[random.nextInt(dirs.length)];
            int variant = i % 3;
            sites.add(new Site(chunk, sx, sz, facing, variant, true));
        }
        return sites;
    }

    @Nullable
    public static Site candidateForChunk(WonderlandChunkGenerator generator, ChunkPos chunk, long seed) {
        int midX = chunk.getMiddleBlockX();
        int midZ = chunk.getMiddleBlockZ();
        for (LakeOfTearsRegion lake : generator.lakesOfTears()) {
            double dist = Math.hypot(midX - lake.centerX(), midZ - lake.centerZ());
            if (dist > LakeOfTearsRegion.MAX_RADIUS + 32) continue;
            for (Site site : lakeTerraceSites(lake, seed)) {
                if (site.chunk().equals(chunk)) return site;
            }
            if (dist < LakeOfTearsRegion.MAX_RADIUS + 24) return null;
        }

        // Sparse wild sites across ordinary Wonderland Twilight Lakes
        int cellX = Math.floorDiv(chunk.x, WILD_CELL_CHUNKS);
        int cellZ = Math.floorDiv(chunk.z, WILD_CELL_CHUNKS);
        long hash = WonderlandStructureHelper.hash2D(seed, cellX, cellZ, WILD_GRID_SALT);
        if (Math.floorMod(hash, 100) >= 65) return null;

        int pickX = cellX * WILD_CELL_CHUNKS + 2 + (int) Math.floorMod(hash >>> 8, WILD_CELL_CHUNKS - 4);
        int pickZ = cellZ * WILD_CELL_CHUNKS + 2 + (int) Math.floorMod(hash >>> 16, WILD_CELL_CHUNKS - 4);
        if (chunk.x != pickX || chunk.z != pickZ) return null;

        if (LegacyLandmarkPlacements.blockNearLandmarkCenter(midX, midZ, 36)) return null;
        UniqueFinalRegion finalRegion = generator.finalRegion();
        if (Math.hypot(midX - finalRegion.centerX(), midZ - finalRegion.centerZ()) < 260) return null;

        Direction[] dirs = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        Direction facing = dirs[(int) Math.floorMod(hash >>> 24, 4)];
        int variant = (int) Math.floorMod(hash >>> 28, 3);
        return new Site(chunk, midX, midZ, facing, variant, false);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        if (!(context.chunkGenerator() instanceof WonderlandChunkGenerator generator)) return Optional.empty();
        Site site = candidateForChunk(generator, context.chunkPos(), context.seed());
        if (site == null) return Optional.empty();

        int seaLevel = generator.getSeaLevel();
        int x = site.targetX();
        int z = site.targetZ();
        if (!site.lakeOfTears()) {
            Holder<Biome> biome = context.biomeSource().getNoiseBiome(
                    QuartPos.fromBlock(x), QuartPos.fromBlock(seaLevel), QuartPos.fromBlock(z),
                    context.randomState().sampler());
            if (!biome.is(TFBiomes.LAKE)) return Optional.empty();
        }

        int floorY;
        if (site.lakeOfTears()) {
            LakeOfTearsRegion lake = findContainingLake(generator, x, z);
            if (lake == null) return Optional.empty();
            int minFloorY = context.heightAccessor().getMinBuildHeight() + 6;
            floorY = AbyssalLakeSculptor.computeTargetFloorY(
                    context.seed(), seaLevel, minFloorY, lake, x, z,
                    lake.normalizedRadius(x, z), Math.hypot(x - lake.centerX(), z - lake.centerZ()));
        } else {
            floorY = generator.getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
                    context.heightAccessor(), context.randomState());
        }

        // Require at least 4 blocks of water overhead so the ruin is genuinely submerged
        if (seaLevel - floorY < 4) return Optional.empty();
        // Keep enough vertical space below for Variant 2's dry underground cache room
        int minSafeY = context.heightAccessor().getMinBuildHeight() + 6;
        if (site.variant() == 2 && floorY - 5 < minSafeY) {
            floorY = minSafeY + 5;
        }
        BlockPos surfacePos = new BlockPos(x, seaLevel, z);
        BlockPos anchor = new BlockPos(x, floorY, z);
        return Optional.of(new GenerationStub(surfacePos, pieces ->
                pieces.addPiece(new SunkenPoiPiece(anchor, site.facing(), site.variant(), seaLevel))));
    }

    @Nullable
    private static LakeOfTearsRegion findContainingLake(WonderlandChunkGenerator generator, int x, int z) {
        for (LakeOfTearsRegion lake : generator.lakesOfTears()) {
            if (lake.contains(x, z)) return lake;
        }
        return null;
    }

    public static final class SunkenPoiPiece extends StructurePiece {
        private final BlockPos anchor;
        private final Direction facing;
        private final int variant;
        private final int seaLevel;

        public SunkenPoiPiece(BlockPos anchor, Direction facing, int variant, int seaLevel) {
            super(PIECE_TYPE, 0, buildBounds(anchor, facing, seaLevel));
            this.anchor = anchor.immutable();
            this.facing = facing;
            this.variant = Math.floorMod(variant, 3);
            this.seaLevel = seaLevel;
        }

        public SunkenPoiPiece(StructurePieceSerializationContext context, CompoundTag tag) {
            super(PIECE_TYPE, tag);
            this.anchor = BlockPos.of(tag.getLong("Anchor"));
            Direction parsed = Direction.from2DDataValue(tag.getInt("Facing"));
            this.facing = parsed.getAxis().isHorizontal() ? parsed : Direction.SOUTH;
            this.variant = Math.floorMod(tag.getInt("Variant"), 3);
            this.seaLevel = tag.getInt("SeaLevel");
        }

        private static BoundingBox buildBounds(BlockPos anchor, Direction facing, int seaLevel) {
            int top = Math.max(8, (seaLevel - anchor.getY()) + 2);
            return WonderlandStructureHelper.rotatedBounds(anchor, facing, -6, -6, -6, 6, top, 6);
        }

        public BlockPos anchor() {
            return anchor;
        }

        public Direction facing() {
            return facing;
        }

        public int variant() {
            return variant;
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            tag.putLong("Anchor", anchor.asLong());
            tag.putInt("Facing", facing.get2DDataValue());
            tag.putInt("Variant", variant);
            tag.putInt("SeaLevel", seaLevel);
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                                RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos pivot) {
            long detSeed = WonderlandStructureHelper.hash2D(anchor.asLong(), variant, facing.get2DDataValue(), 0x53504F49313135L);
            RandomSource det = RandomSource.create(detSeed);
            switch (variant) {
                case 0 -> buildSunkenSkiff(level, clip, det);
                case 1 -> buildDrownedTeaTable(level, clip, det);
                default -> buildWardDrainAlcove(level, clip, det);
            }
        }

        /** Variant 0: Sunken wooden skiff wreck + rising iron marker chain + Tear Crystals + salvage barrel. */
        private void buildSunkenSkiff(WorldGenLevel level, BoundingBox clip, RandomSource det) {
            BlockState water = Blocks.WATER.defaultBlockState();
            BlockState oakPlanks = Blocks.OAK_PLANKS.defaultBlockState();
            BlockState sprucePlanks = Blocks.SPRUCE_PLANKS.defaultBlockState();
            BlockState mossyCobble = Blocks.MOSSY_COBBLESTONE.defaultBlockState();
            BlockState mud = Blocks.MUD.defaultBlockState();
            BlockState oakStairN = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH).setValue(StairBlock.WATERLOGGED, true);
            BlockState oakStairS = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH).setValue(StairBlock.WATERLOGGED, true);
            BlockState oakStairE = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST).setValue(StairBlock.WATERLOGGED, true);
            BlockState oakStairW = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST).setValue(StairBlock.WATERLOGGED, true);
            BlockState oakSlab = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM).setValue(SlabBlock.WATERLOGGED, true);

            // Level seabed pad & clear water interior
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    if (x * x + z * z > 18) continue;
                    WonderlandStructureHelper.fillDownward(level, clip, anchor, facing, x, -1, z, 6, mud);
                    set(level, clip, x, -1, z, det.nextInt(3) == 0 ? mossyCobble : mud);
                    for (int y = 0; y <= 4; y++) {
                        set(level, clip, x, y, z, water);
                    }
                }
            }

            // Broken keel & ribs of the sunken wooden boat (z = -3..3, x = -2..2)
            for (int z = -2; z <= 2; z++) {
                set(level, clip, 0, 0, z, z % 2 == 0 ? oakPlanks : sprucePlanks);
                set(level, clip, -1, 0, z, oakSlab);
                set(level, clip, 1, 0, z, oakSlab);
                if (z != 0) {
                    set(level, clip, -2, 1, z, oakStairE);
                    set(level, clip, 2, 1, z, oakStairW);
                }
            }
            // Bow & stern pointing upward slightly as if nose-dived into the silt
            set(level, clip, 0, 1, -3, oakStairS);
            set(level, clip, -1, 1, -3, oakSlab);
            set(level, clip, 1, 1, -3, oakSlab);
            set(level, clip, 0, 1, 3, oakStairN);
            set(level, clip, 0, 2, 3, oakSlab);

            // Snapped mast stump with rising mooring chain & Abyssal Bell Lantern
            set(level, clip, 0, 1, -1, Blocks.SPRUCE_FENCE.defaultBlockState().setValue(net.minecraft.world.level.block.FenceBlock.WATERLOGGED, true));
            set(level, clip, 0, 2, -1, Blocks.SPRUCE_FENCE.defaultBlockState().setValue(net.minecraft.world.level.block.FenceBlock.WATERLOGGED, true));
            set(level, clip, 0, 3, -1, WonderlandLakeContent.ABYSSAL_BELL_LANTERN.get().defaultBlockState()
                    .setValue(AbyssalBellLanternBlock.HANGING, false)
                    .setValue(AbyssalBellLanternBlock.WATERLOGGED, true));

            // Visual hook: vertical iron chain climbing from bow toward the surface (stopping 2 blocks below surface)
            int maxChainY = Math.max(4, (seaLevel - anchor.getY()) - 2);
            BlockState wetChain = Blocks.CHAIN.defaultBlockState()
                    .setValue(ChainBlock.AXIS, Direction.Axis.Y)
                    .setValue(ChainBlock.WATERLOGGED, true);
            for (int y = 2; y <= maxChainY; y++) {
                set(level, clip, 0, y, 3, wetChain);
            }

            // Glowing Tear Crystal Clusters encrusted onto the drowned timbers
            BlockState crystalUp = WonderlandLakeContent.TEAR_CRYSTAL_CLUSTER.get().defaultBlockState()
                    .setValue(TearCrystalClusterBlock.FACING, Direction.UP)
                    .setValue(TearCrystalClusterBlock.WATERLOGGED, true);
            set(level, clip, -2, 2, -2, crystalUp);
            set(level, clip, 2, 2, 2, crystalUp);
            set(level, clip, -3, 0, 1, crystalUp);

            // Salvage barrel wedged inside the hull + waxed wooden warning plaque
            WonderlandStructureHelper.placeLootContainer(level, clip, anchor, facing,
                    0, 1, 1, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP),
                    LOOT_SALVAGE, det.nextLong());
            WonderlandStructureHelper.placeWaxedSign(level, clip, anchor, facing,
                    0, 1, 2, Blocks.DARK_OAK_WALL_SIGN.defaultBlockState()
                            .setValue(WallSignBlock.FACING, Direction.SOUTH)
                            .setValue(WallSignBlock.WATERLOGGED, true),
                    DyeColor.LIGHT_BLUE, true,
                    Component.translatable("sign.twilight_wonderland.sunken_skiff.1"),
                    Component.translatable("sign.twilight_wonderland.sunken_skiff.2"),
                    Component.translatable("sign.twilight_wonderland.sunken_skiff.3"),
                    Component.translatable("sign.twilight_wonderland.sunken_skiff.4"));
        }

        /** Variant 1: Drowned Six-O'Clock Tea Table around a bubbling Tear Vent teapot (natural air spot!). */
        private void buildDrownedTeaTable(WorldGenLevel level, BoundingBox clip, RandomSource det) {
            BlockState water = Blocks.WATER.defaultBlockState();
            BlockState mud = Blocks.MUD.defaultBlockState();
            BlockState tuff = Blocks.TUFF.defaultBlockState();
            BlockState darkFence = Blocks.DARK_OAK_FENCE.defaultBlockState().setValue(net.minecraft.world.level.block.FenceBlock.WATERLOGGED, true);
            BlockState canopySlabTop = TFBlocks.CANOPY_SLAB.get().defaultBlockState()
                    .setValue(SlabBlock.TYPE, SlabType.TOP).setValue(SlabBlock.WATERLOGGED, true);

            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    if (x * x + z * z > 18) continue;
                    WonderlandStructureHelper.fillDownward(level, clip, anchor, facing, x, -1, z, 6, mud);
                    // Subtle checkerboard tea-room carpet tiles peeking out of the silt
                    BlockState floor = (Math.abs(x) <= 2 && Math.abs(z) <= 2)
                            ? (((x + z) & 1) == 0 ? Blocks.CALCITE.defaultBlockState() : Blocks.COBBLED_DEEPSLATE.defaultBlockState())
                            : (det.nextInt(3) == 0 ? tuff : mud);
                    set(level, clip, x, -1, z, floor);
                    for (int y = 0; y <= 4; y++) {
                        set(level, clip, x, y, z, water);
                    }
                }
            }

            // Bubbling Abyssal Tear Vent right under the center teapot -> continuous oxygen plume!
            set(level, clip, 0, -1, 0, WonderlandLakeContent.TEAR_VENT.get().defaultBlockState());

            // Long drowned banquet table (x = -1..1, z = -2..2)
            set(level, clip, -1, 0, -2, darkFence);
            set(level, clip, 1, 0, -2, darkFence);
            set(level, clip, -1, 0, 2, darkFence);
            set(level, clip, 1, 0, 2, darkFence);
            for (int x = -1; x <= 1; x++) {
                for (int z = -2; z <= 2; z++) {
                    if (x == 0 && z == 0) continue; // Keep vent plume open right through the table center!
                    set(level, clip, x, 1, z, canopySlabTop);
                }
            }
            // Abyssal Bell Lantern centerpiece & white tablecloth cups
            set(level, clip, 0, 2, -1, WonderlandLakeContent.ABYSSAL_BELL_LANTERN.get().defaultBlockState()
                    .setValue(AbyssalBellLanternBlock.HANGING, false)
                    .setValue(AbyssalBellLanternBlock.WATERLOGGED, true));
            set(level, clip, 1, 2, 1, Blocks.FLOWER_POT.defaultBlockState());
            set(level, clip, -1, 2, 1, WonderlandLakeContent.TEAR_CRYSTAL_CLUSTER.get().defaultBlockState()
                    .setValue(TearCrystalClusterBlock.FACING, Direction.UP)
                    .setValue(TearCrystalClusterBlock.WATERLOGGED, true));

            // Four stone-weighted banquet chairs facing the table
            set(level, clip, -3, 0, -1, Blocks.DARK_OAK_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.WEST).setValue(StairBlock.WATERLOGGED, true));
            set(level, clip, -3, 0, 1, Blocks.DARK_OAK_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.WEST).setValue(StairBlock.WATERLOGGED, true));
            set(level, clip, 3, 0, -1, Blocks.DARK_OAK_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.EAST).setValue(StairBlock.WATERLOGGED, true));
            set(level, clip, 3, 0, 1, Blocks.DARK_OAK_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.EAST).setValue(StairBlock.WATERLOGGED, true));

            // Swaying Pale Lace Kelp flanking the corners
            int[][] kelpSpots = {{-3, -3}, {3, -3}, {-3, 3}, {3, 3}};
            for (int[] k : kelpSpots) {
                set(level, clip, k[0], 0, k[1], WonderlandLakeContent.PALE_LACE_KELP_PLANT.get().defaultBlockState());
                set(level, clip, k[0], 1, k[1], WonderlandLakeContent.PALE_LACE_KELP_PLANT.get().defaultBlockState());
                set(level, clip, k[0], 2, k[1], WonderlandLakeContent.PALE_LACE_KELP.get().defaultBlockState());
            }

            // Hidden tea-service barrel tucked beneath the south end of the table
            WonderlandStructureHelper.placeLootContainer(level, clip, anchor, facing,
                    0, 0, 2, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.SOUTH),
                    LOOT_TEA, det.nextLong());
        }

        /**
         * Variant 2: Ward-115 Submerged Tile Alcove — white hospital tile patch on the lakebed,
         * pry-open Ward Drain Grate AND a 1x1 Mushroom-Shrunk crawl pipe leading into a dry air-bell vault!
         */
        private void buildWardDrainAlcove(WorldGenLevel level, BoundingBox clip, RandomSource det) {
            BlockState water = Blocks.WATER.defaultBlockState();
            BlockState quartz = Blocks.QUARTZ_BRICKS.defaultBlockState();
            BlockState calcite = Blocks.CALCITE.defaultBlockState();
            BlockState deepslate = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
            BlockState air = Blocks.AIR.defaultBlockState();

            // 1. Subterranean dry air-pocket hidden chamber beneath the lakebed (y = -5..-2, x = -2..2, z = -2..2)
            for (int x = -3; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    for (int y = -5; y <= -1; y++) {
                        boolean shell = Math.abs(x) == 3 || Math.abs(z) == 3 || y == -5 || y == -1;
                        if (shell) {
                            BlockState mat = (y == -1)
                                    ? (((x + z) & 1) == 0 ? quartz : calcite)
                                    : (y == -5 ? quartz : deepslate);
                            set(level, clip, x, y, z, mat);
                        } else {
                            // Trapped dry air-bell pocket underneath the sunken hospital floor!
                            set(level, clip, x, y, z, air);
                        }
                    }
                }
            }

            // Clear water directly over the hospital tile pad so it shines through the dark water
            for (int x = -3; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    set(level, clip, x, 0, z, water);
                    set(level, clip, x, 1, z, water);
                }
            }

            // Central pry-open Ward-115 Drain Grate (y = -1) dropping straight into the dry chamber
            set(level, clip, 0, -1, 0, WonderlandLakeContent.WARD_DRAIN_GRATE.get().defaultBlockState()
                    .setValue(WardDrainGrateBlock.OPEN, false)
                    .setValue(WardDrainGrateBlock.WATERLOGGED, true));

            // 1x1 Mushroom-Shrunk side bypass pipe on the south wall (z = 3, x = 0, y = -3)
            set(level, clip, 0, -3, 3, water);
            set(level, clip, 0, -3, 4, water);
            set(level, clip, 0, -2, 4, water);
            set(level, clip, 0, -1, 4, water);
            set(level, clip, 0, -4, 4, quartz);
            // Frame the crawl duct opening with Tear Crystals so observant divers spot the secret pipe
            set(level, clip, -1, 0, 3, WonderlandLakeContent.TEAR_CRYSTAL_CLUSTER.get().defaultBlockState()
                    .setValue(TearCrystalClusterBlock.FACING, Direction.UP)
                    .setValue(TearCrystalClusterBlock.WATERLOGGED, true));
            set(level, clip, 1, 0, 3, WonderlandLakeContent.TEAR_CRYSTAL_CLUSTER.get().defaultBlockState()
                    .setValue(TearCrystalClusterBlock.FACING, Direction.UP)
                    .setValue(TearCrystalClusterBlock.WATERLOGGED, true));

            // Surface-visible corner Bell Lantern so players notice the anomalous white tile glow from above
            set(level, clip, -2, 0, -2, WonderlandLakeContent.ABYSSAL_BELL_LANTERN.get().defaultBlockState()
                    .setValue(AbyssalBellLanternBlock.HANGING, false)
                    .setValue(AbyssalBellLanternBlock.WATERLOGGED, true));

            // Interior lighting, loot barrel & Ward-115 clinical plaque inside the dry air-bell room
            set(level, clip, 0, -2, -2, WonderlandLakeContent.ABYSSAL_BELL_LANTERN.get().defaultBlockState()
                    .setValue(AbyssalBellLanternBlock.HANGING, true)
                    .setValue(AbyssalBellLanternBlock.WATERLOGGED, false));
            WonderlandStructureHelper.placeLootContainer(level, clip, anchor, facing,
                    0, -4, -2, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP),
                    LOOT_WARD, det.nextLong());
            WonderlandStructureHelper.placeWaxedSign(level, clip, anchor, facing,
                    -2, -3, 0, Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.EAST),
                    DyeColor.LIGHT_BLUE, true,
                    Component.translatable("sign.twilight_wonderland.sunken_ward.1"),
                    Component.translatable("sign.twilight_wonderland.sunken_ward.2"),
                    Component.translatable("sign.twilight_wonderland.sunken_ward.3"),
                    Component.translatable("sign.twilight_wonderland.sunken_ward.4"));
        }

        private void set(WorldGenLevel level, BoundingBox clip, int x, int y, int z, BlockState state) {
            WonderlandStructureHelper.setBlock(level, clip, anchor, facing, x, y, z, state);
        }
    }
}
