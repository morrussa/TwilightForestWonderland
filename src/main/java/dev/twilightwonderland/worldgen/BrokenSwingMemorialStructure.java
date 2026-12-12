package dev.twilightwonderland.worldgen;

import com.mojang.serialization.Codec;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.decor.WonderlandDecorContent;
import dev.twilightwonderland.decor.WonderlandSwingBlock;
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
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.VineBlock;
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
import twilightforest.block.FallenLeavesBlock;
import twilightforest.block.WroughtIronFenceBlock;
import twilightforest.init.TFBiomes;
import twilightforest.init.TFBlocks;
import twilightforest.util.LegacyLandmarkPlacements;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.Optional;

/**
 * Broken-Chain Swing & Scraped Memorial ("断链秋千与刮名小碑"):
 * A hushed dark-fairy-tale woodland glade containing an overgrown timber-and-stone swing
 * whose right chain has snapped—leaving one end of the plank dangling and the other fallen
 * into the leaves beside a torn patch of white Ward-115 tile—and a wrought-iron corner
 * memorial with a scraped-name gravestone ("A. L."), lit white candles, wither rose,
 * and a hidden keepsake barrel under a mossy fallen log.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BrokenSwingMemorialStructure extends Structure {
    public static final ResourceLocation ID = new ResourceLocation(TwilightWonderland.MOD_ID, "broken_swing_memorial");
    public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, ID);
    public static final ResourceLocation LOOT_TABLE = new ResourceLocation(TwilightWonderland.MOD_ID, "chests/broken_swing_memorial");

    private static final Codec<BrokenSwingMemorialStructure> CODEC = simpleCodec(BrokenSwingMemorialStructure::new);
    private static final StructureType<BrokenSwingMemorialStructure> TYPE = () -> CODEC;
    private static final StructurePieceType PIECE_TYPE = MemorialPiece::new;

    private static final long GRID_SALT = 0x5357494E474D454DL;
    public static final int CELL_CHUNKS = 11;
    private static final int EPITAPH_VARIANTS = 3;

    public record Site(ChunkPos chunk, Direction facing, int variant, boolean nearFinalCastle) {}

    private BrokenSwingMemorialStructure(StructureSettings settings) {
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

    /**
     * Deterministically selects candidate chunks on a 11x11-chunk grid (~176-block cells),
     * keeping clear of Twilight Forest landmark centers, the Lake of Tears, and the Final Plateau.
     */
    @Nullable
    public static Site candidateForChunk(WonderlandChunkGenerator generator, ChunkPos chunk, long seed) {
        int cellX = Math.floorDiv(chunk.x, CELL_CHUNKS);
        int cellZ = Math.floorDiv(chunk.z, CELL_CHUNKS);
        long hash = WonderlandStructureHelper.hash2D(seed, cellX, cellZ, GRID_SALT);
        // Roughly 65% of eligible forest cells host a memorial glade.
        if (Math.floorMod(hash, 100) >= 65) return null;

        int pickX = cellX * CELL_CHUNKS + 2 + (int) Math.floorMod(hash >>> 8, CELL_CHUNKS - 4);
        int pickZ = cellZ * CELL_CHUNKS + 2 + (int) Math.floorMod(hash >>> 16, CELL_CHUNKS - 4);
        if (chunk.x != pickX || chunk.z != pickZ) return null;

        int bx = chunk.getMiddleBlockX();
        int bz = chunk.getMiddleBlockZ();
        if (LegacyLandmarkPlacements.blockNearLandmarkCenter(bx, bz, 44)) return null;

        for (LakeOfTearsRegion lake : generator.lakesOfTears()) {
            if (Math.hypot(bx - lake.centerX(), bz - lake.centerZ()) < LakeOfTearsRegion.MAX_RADIUS + 40) {
                return null;
            }
        }

        UniqueFinalRegion finalRegion = generator.finalRegion();
        double finalDist = Math.hypot(bx - finalRegion.centerX(), bz - finalRegion.centerZ());
        if (finalDist < 220) return null;

        Direction[] dirs = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
        Direction facing = dirs[(int) Math.floorMod(hash >>> 24, dirs.length)];
        int variant = (int) Math.floorMod(hash >>> 32, EPITAPH_VARIANTS);
        boolean nearFinalCastle = finalDist < 720;
        return new Site(chunk, facing, variant, nearFinalCastle);
    }

    public static boolean isEligibleBiome(Holder<Biome> biome) {
        return biome.is(TFBiomes.FOREST)
                || biome.is(TFBiomes.DENSE_FOREST)
                || biome.is(TFBiomes.FIREFLY_FOREST)
                || biome.is(TFBiomes.CLEARING)
                || biome.is(TFBiomes.OAK_SAVANNAH)
                || biome.is(TFBiomes.SPOOKY_FOREST)
                || biome.is(TFBiomes.ENCHANTED_FOREST);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        if (!(context.chunkGenerator() instanceof WonderlandChunkGenerator generator)) return Optional.empty();
        Site site = candidateForChunk(generator, context.chunkPos(), context.seed());
        if (site == null) return Optional.empty();

        int cx = context.chunkPos().getMiddleBlockX();
        int cz = context.chunkPos().getMiddleBlockZ();
        int seaLevel = generator.getSeaLevel();

        Holder<Biome> biome = context.biomeSource().getNoiseBiome(
                QuartPos.fromBlock(cx), QuartPos.fromBlock(seaLevel), QuartPos.fromBlock(cz),
                context.randomState().sampler());
        if (!isEligibleBiome(biome)) return Optional.empty();

        // Sample terrain height across the glade footprint to reject waterlogged basins and cliffs.
        int[] samples = {
                surfaceY(context, generator, cx, cz),
                surfaceY(context, generator, cx - 4, cz - 4),
                surfaceY(context, generator, cx + 4, cz - 4),
                surfaceY(context, generator, cx - 4, cz + 4),
                surfaceY(context, generator, cx + 4, cz + 4)
        };
        int minH = samples[0], maxH = samples[0];
        for (int h : samples) {
            if (h < minH) minH = h;
            if (h > maxH) maxH = h;
        }
        if (minH < seaLevel || maxH > seaLevel + 24 || (maxH - minH) > 4) {
            return Optional.empty();
        }
        Arrays.sort(samples);
        int groundY = samples[2]; // median keeps the glade nestled naturally into gentle slopes
        BlockPos anchor = new BlockPos(cx, groundY, cz);
        int minY = Math.max(context.heightAccessor().getMinBuildHeight(), groundY - 12);
        return Optional.of(new GenerationStub(anchor, pieces ->
                pieces.addPiece(new MemorialPiece(anchor, site.facing(), site.variant(), site.nearFinalCastle(), minY))));
    }

    private static int surfaceY(GenerationContext context, ChunkGenerator generator, int x, int z) {
        return generator.getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
                context.heightAccessor(), context.randomState());
    }

    /**
     * Multi-chunk safe procedural piece for the Broken-Chain Swing & Scraped Memorial glade.
     */
    public static final class MemorialPiece extends StructurePiece {
        private final BlockPos anchor;
        private final Direction facing;
        private final int variant;
        private final boolean nearFinalCastle;

        public MemorialPiece(BlockPos anchor, Direction facing, int variant, boolean nearFinalCastle, int minY) {
            super(PIECE_TYPE, 0, buildBounds(anchor, facing, minY));
            this.anchor = anchor.immutable();
            this.facing = facing;
            this.variant = variant;
            this.nearFinalCastle = nearFinalCastle;
        }

        public MemorialPiece(StructurePieceSerializationContext context, CompoundTag tag) {
            super(PIECE_TYPE, tag);
            this.anchor = BlockPos.of(tag.getLong("Anchor"));
            Direction parsed = Direction.from2DDataValue(tag.getInt("Facing"));
            this.facing = parsed.getAxis().isHorizontal() ? parsed : Direction.SOUTH;
            this.variant = Math.floorMod(tag.getInt("Variant"), EPITAPH_VARIANTS);
            this.nearFinalCastle = tag.getBoolean("NearFinalCastle");
        }

        private static BoundingBox buildBounds(BlockPos anchor, Direction facing, int minY) {
            int down = Math.max(10, anchor.getY() - minY);
            return WonderlandStructureHelper.rotatedBounds(anchor, facing, -6, -down, -6, 6, 10, 6);
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            tag.putLong("Anchor", anchor.asLong());
            tag.putInt("Facing", facing.get2DDataValue());
            tag.putInt("Variant", variant);
            tag.putBoolean("NearFinalCastle", nearFinalCastle);
        }

        public BlockPos anchor() {
            return anchor;
        }

        public Direction facing() {
            return facing;
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                                RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos pivot) {
            place(level, anchor, facing, variant, nearFinalCastle, clip);
        }

        /**
         * Places the complete Broken-Chain Swing & Scraped Memorial glade clipped to {@code clip}.
         */
        public static void place(WorldGenLevel level, BlockPos anchor, Direction facing,
                                 int variant, boolean nearFinalCastle, BoundingBox clip) {
            long detSeed = WonderlandStructureHelper.hash2D(anchor.asLong(), variant, facing.get2DDataValue(), 0x5A1C3511L);
            RandomSource det = RandomSource.create(detSeed);

            BlockState darkLogY = TFBlocks.DARK_LOG.get().defaultBlockState();
            BlockState darkLogX = darkLogY.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
            BlockState fallenLogZ = Blocks.DARK_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
            BlockState canopySlabTop = TFBlocks.CANOPY_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
            BlockState canopySlabBottom = TFBlocks.CANOPY_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
            BlockState spruceTrapBottom = Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.BOTTOM);
            BlockState darkOakSlabBottom = Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
            BlockState chainY = Blocks.CHAIN.defaultBlockState().setValue(ChainBlock.AXIS, Direction.Axis.Y);
            BlockState chainX = Blocks.CHAIN.defaultBlockState().setValue(ChainBlock.AXIS, Direction.Axis.X);

            // 1. Organic woodland clearing dome (keeps surrounding twilight trees framing the glade)
            for (int x = -5; x <= 5; x++) {
                for (int z = -5; z <= 5; z++) {
                    double r = Math.hypot(x, z);
                    if (r > 5.8D) continue;
                    // Foundation skirt beneath groundY (y = 0) so slopes never leave floating ledges
                    WonderlandStructureHelper.fillDownward(level, clip, anchor, facing, x, -1, z, 10,
                            (r <= 3.6D && ((x + z) & 1) == 0)
                                    ? Blocks.MOSSY_COBBLESTONE.defaultBlockState()
                                    : Blocks.DIRT.defaultBlockState());

                    // Clear tree trunks/canopy/tall grass in a rounded glade dome
                    int domeTop = r <= 3.4D ? 8 : (r <= 4.6D ? 6 : 4);
                    for (int y = 1; y <= domeTop; y++) {
                        BlockPos wp = WonderlandStructureHelper.worldPos(anchor, facing, x, y, z);
                        if (!clip.isInside(wp) || level.isOutsideBuildHeight(wp)) continue;
                        BlockState existing = level.getBlockState(wp);
                        if (WonderlandStructureHelper.isSoftVegetationOrTree(existing)
                                || existing.is(Blocks.GRASS_BLOCK) || existing.is(Blocks.DIRT)) {
                            level.setBlock(wp, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }

                    // Ground surface composition at y = 0
                    BlockState ground = pickGladeFloor(detSeed, x, z, r, nearFinalCastle);
                    set(level, clip, anchor, facing, x, 0, z, ground);
                }
            }

            // 2. Centerpiece A: The Broken-Chain Timber & Stone Swing (z = -1, x = -3 .. 3, y = 1 .. 5)
            // Grounded mossy-stone plinths under both sturdy dark-wood uprights
            set(level, clip, anchor, facing, -2, 0, -1, Blocks.MOSSY_STONE_BRICKS.defaultBlockState());
            set(level, clip, anchor, facing, 2, 0, -1, Blocks.MOSSY_STONE_BRICKS.defaultBlockState());

            // Side stabilizing dark-oak timber braces at base (authentic A-frame garden swing silhouette)
            set(level, clip, anchor, facing, -3, 1, -1, Blocks.DARK_OAK_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.EAST));
            set(level, clip, anchor, facing, 3, 1, -1, Blocks.DARK_OAK_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.WEST));

            // Left & right weathered timber uprights (y = 1 .. 4)
            for (int y = 1; y <= 4; y++) {
                set(level, clip, anchor, facing, -2, y, -1, darkLogY);
                set(level, clip, anchor, facing, 2, y, -1, darkLogY);
            }
            // Under-beam rear timber brackets
            set(level, clip, anchor, facing, -2, 4, -2, Blocks.DARK_OAK_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.SOUTH).setValue(StairBlock.HALF, Half.TOP));
            set(level, clip, anchor, facing, 2, 4, -2, Blocks.DARK_OAK_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.SOUTH).setValue(StairBlock.HALF, Half.TOP));

            // Top crossbeam (y = 5, x = -3 .. 3, z = -1) with cohesive dark-oak & mossy cap
            for (int bx = -3; bx <= 3; bx++) {
                set(level, clip, anchor, facing, bx, 5, -1, darkLogX);
            }
            set(level, clip, anchor, facing, -2, 6, -1, darkOakSlabBottom);
            set(level, clip, anchor, facing, -1, 6, -1, Blocks.MOSS_CARPET.defaultBlockState());
            set(level, clip, anchor, facing, 0, 6, -1, darkOakSlabBottom);
            set(level, clip, anchor, facing, 1, 6, -1, Blocks.MOSS_CARPET.defaultBlockState());
            set(level, clip, anchor, facing, 2, 6, -1, darkOakSlabBottom);
            // Draping vines & roots from the weathered beam
            set(level, clip, anchor, facing, -2, 4, 0, Blocks.VINE.defaultBlockState().setValue(VineBlock.NORTH, true));
            set(level, clip, anchor, facing, -2, 3, 0, Blocks.VINE.defaultBlockState().setValue(VineBlock.NORTH, true));
            set(level, clip, anchor, facing, -1, 4, -1, Blocks.HANGING_ROOTS.defaultBlockState());

            // Warm storybook lantern hanging off the left beam overhang (-3, y = 4 -> 3)
            set(level, clip, anchor, facing, -3, 4, -1, chainY);
            set(level, clip, anchor, facing, -3, 3, -1, Blocks.LANTERN.defaultBlockState()
                    .setValue(LanternBlock.HANGING, true));

            // --- THE BROKEN-CHAIN WONDERLAND SWING BLOCK ---
            // Centered beneath the crossbeam (beamHeight = 4): left chain hangs intact, right chain is snapped,
            // plank tilts 22.5° downward; repairable with a Chain and rideable once fixed!
            set(level, clip, anchor, facing, 0, 1, -1, WonderlandDecorContent.WONDERLAND_SWING.get().defaultBlockState()
                    .setValue(WonderlandSwingBlock.FACING, Direction.SOUTH)
                    .setValue(WonderlandSwingBlock.BROKEN, true));
            // Snapped iron chain resting horizontally on the ground right below the dropped right edge
            set(level, clip, anchor, facing, 1, 1, -1, chainX);

            // 3. Centerpiece B: Scraped-Name Gravestone & Broken Wrought-Iron Enclosure (x = 1..4, z = 1..4)
            // Gothic Twilight Forest wrought-iron corner fence wrapping the back-right of the grave (broken gap on west)
            set(level, clip, anchor, facing, 4, 1, 2,
                    WonderlandStructureHelper.wroughtIronFence(WroughtIronFenceBlock.PostState.CAPPED, false, true, false, false));
            set(level, clip, anchor, facing, 4, 1, 3,
                    WonderlandStructureHelper.wroughtIronFence(WroughtIronFenceBlock.PostState.NONE, true, true, false, false));
            set(level, clip, anchor, facing, 4, 1, 4,
                    WonderlandStructureHelper.wroughtIronFence(WroughtIronFenceBlock.PostState.CAPPED, true, false, false, true));
            set(level, clip, anchor, facing, 3, 1, 4,
                    WonderlandStructureHelper.wroughtIronFence(WroughtIronFenceBlock.PostState.NONE, false, false, true, true));
            set(level, clip, anchor, facing, 2, 1, 4,
                    WonderlandStructureHelper.wroughtIronFence(WroughtIronFenceBlock.PostState.CAPPED, false, false, true, false));

            // Gravestone mound & offering stone step (x = 2..3, z = 1..3)
            set(level, clip, anchor, facing, 3, 0, 3, Blocks.MOSSY_STONE_BRICKS.defaultBlockState());
            set(level, clip, anchor, facing, 2, 0, 3, Blocks.CRACKED_STONE_BRICKS.defaultBlockState());
            set(level, clip, anchor, facing, 3, 0, 2, Blocks.COARSE_DIRT.defaultBlockState());
            set(level, clip, anchor, facing, 2, 0, 2, Blocks.MOSSY_STONE_BRICKS.defaultBlockState());

            // Tapered gothic headstone stele at (3, y=1..3, 3) facing inward toward the glade (-Z / north)
            set(level, clip, anchor, facing, 3, 1, 3, Blocks.POLISHED_DEEPSLATE.defaultBlockState());
            set(level, clip, anchor, facing, 3, 2, 3, Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState());
            set(level, clip, anchor, facing, 3, 3, 3, Blocks.COBBLED_DEEPSLATE_WALL.defaultBlockState());
            // Flanking low mossy memorial curbstone
            set(level, clip, anchor, facing, 2, 1, 3, Blocks.MOSSY_STONE_BRICK_SLAB.defaultBlockState()
                    .setValue(SlabBlock.TYPE, SlabType.BOTTOM));

            // High-contrast waxed scraped-name gravestone plaque mounted on the front face of the stele (3, 1, 2)
            Component[] epitaph = epitaphLines(variant);
            WonderlandStructureHelper.placeWaxedSign(
                    level, clip, anchor, facing, 3, 1, 2,
                    Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.NORTH),
                    DyeColor.WHITE, false,
                    epitaph[0], epitaph[1], epitaph[2], epitaph[3]);

            // Offering step: flickering lit white candles + stark dark-fairy-tale floral contrast (Wither Rose + Lily of the Valley)
            set(level, clip, anchor, facing, 2, 1, 2, Blocks.WHITE_CANDLE.defaultBlockState()
                    .setValue(CandleBlock.CANDLES, 2).setValue(CandleBlock.LIT, true));
            set(level, clip, anchor, facing, 3, 0, 1, Blocks.PODZOL.defaultBlockState());
            set(level, clip, anchor, facing, 3, 1, 1, Blocks.WITHER_ROSE.defaultBlockState());
            set(level, clip, anchor, facing, 1, 0, 3, Blocks.MOSS_BLOCK.defaultBlockState());
            set(level, clip, anchor, facing, 1, 1, 3, Blocks.LILY_OF_THE_VALLEY.defaultBlockState());

            // 4. Opposite Corner: Mossy Fallen Dark-Oak Log, Mushgloom & Hidden Keepsake Barrel (x = -4..-2, z = 1..3)
            set(level, clip, anchor, facing, -3, 1, 1, fallenLogZ);
            set(level, clip, anchor, facing, -3, 1, 2, fallenLogZ);
            set(level, clip, anchor, facing, -3, 1, 3, fallenLogZ);
            set(level, clip, anchor, facing, -3, 2, 1, Blocks.MOSS_CARPET.defaultBlockState());
            set(level, clip, anchor, facing, -3, 2, 2, TFBlocks.POTTED_MUSHGLOOM.get().defaultBlockState());
            set(level, clip, anchor, facing, -3, 2, 3, TFBlocks.FIREFLY_JAR.get().defaultBlockState());
            set(level, clip, anchor, facing, -4, 0, 2, Blocks.MOSS_BLOCK.defaultBlockState());
            setIfReplaceable(level, clip, anchor, facing, -4, 1, 2, TFBlocks.MUSHGLOOM.get().defaultBlockState());

            // Half-tucked keepsake barrel (LootTable -> Cheshire Cat low-SEN guidance + sedatives / treats / Folio II)
            WonderlandStructureHelper.placeLootContainer(
                    level, clip, anchor, facing, -2, 1, 3,
                    Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.NORTH),
                    LOOT_TABLE, det.nextLong());
            set(level, clip, anchor, facing, -2, 2, 3, Blocks.MOSS_CARPET.defaultBlockState());

            // 5. Storybook Woodland Dressing (Fallen Leaves, Clover/Moss Patches, White Flowers, Ferns)
            BlockState fallen1 = TFBlocks.FALLEN_LEAVES.get().defaultBlockState().setValue(FallenLeavesBlock.LAYERS, 1);
            BlockState fallen2 = TFBlocks.FALLEN_LEAVES.get().defaultBlockState().setValue(FallenLeavesBlock.LAYERS, 2);
            setIfReplaceable(level, clip, anchor, facing, -1, 1, 1, fallen2);
            setIfReplaceable(level, clip, anchor, facing, 0, 1, 1, fallen1);
            setIfReplaceable(level, clip, anchor, facing, -2, 1, 0, fallen1);
            setIfReplaceable(level, clip, anchor, facing, 2, 1, 0, fallen2);
            setIfReplaceable(level, clip, anchor, facing, -1, 1, -3, TFBlocks.CLOVER_PATCH.get().defaultBlockState());
            setIfReplaceable(level, clip, anchor, facing, 1, 1, -3, TFBlocks.MOSS_PATCH.get().defaultBlockState());
            setIfReplaceable(level, clip, anchor, facing, -4, 1, -1, Blocks.WHITE_TULIP.defaultBlockState());
            setIfReplaceable(level, clip, anchor, facing, -4, 1, 0, TFBlocks.FIDDLEHEAD.get().defaultBlockState());
            setIfReplaceable(level, clip, anchor, facing, 4, 1, 0, Blocks.LILY_OF_THE_VALLEY.defaultBlockState());
            setIfReplaceable(level, clip, anchor, facing, 0, 1, 3, TFBlocks.MAYAPPLE.get().defaultBlockState());
            setIfReplaceable(level, clip, anchor, facing, -1, 1, 4, Blocks.FERN.defaultBlockState());
            // Torn moss carpet partially concealing the Ward-115 white tile under the fallen swing seat
            setIfReplaceable(level, clip, anchor, facing, 0, 1, 0, Blocks.MOSS_CARPET.defaultBlockState());
        }

        private static BlockState pickGladeFloor(long seed, int x, int z, double radius, boolean nearFinalCastle) {
            // Subtle torn-reality Ward-115 white tile peeking right beneath where the snapped swing fell
            if ((x == 0 && z == 0) || (x == 1 && z == -1)) {
                return (x == 0) ? Blocks.QUARTZ_BRICKS.defaultBlockState() : Blocks.CALCITE.defaultBlockState();
            }
            if (nearFinalCastle && ((x == -1 && z == 2) || (x == 2 && z == -2))) {
                return Blocks.SMOOTH_QUARTZ.defaultBlockState();
            }
            int h = Math.floorMod((int) WonderlandStructureHelper.hash2D(seed, x, z, 73L), 10);
            if (radius <= 2.6D) {
                return switch (h) {
                    case 0, 1, 2 -> Blocks.PODZOL.defaultBlockState();
                    case 3, 4 -> Blocks.COARSE_DIRT.defaultBlockState();
                    case 5, 6 -> Blocks.MOSS_BLOCK.defaultBlockState();
                    case 7 -> Blocks.MUD.defaultBlockState();
                    default -> Blocks.GRASS_BLOCK.defaultBlockState();
                };
            }
            return switch (h) {
                case 0, 1 -> Blocks.PODZOL.defaultBlockState();
                case 2, 3 -> Blocks.MOSS_BLOCK.defaultBlockState();
                case 4 -> Blocks.COARSE_DIRT.defaultBlockState();
                default -> Blocks.GRASS_BLOCK.defaultBlockState();
            };
        }

        private static Component[] epitaphLines(int variant) {
            int idx = Math.floorMod(variant, EPITAPH_VARIANTS);
            return new Component[] {
                    Component.translatable("sign.twilight_wonderland.memorial." + idx + ".line1"),
                    Component.translatable("sign.twilight_wonderland.memorial." + idx + ".line2"),
                    Component.translatable("sign.twilight_wonderland.memorial." + idx + ".line3"),
                    Component.translatable("sign.twilight_wonderland.memorial." + idx + ".line4")
            };
        }

        private static void set(WorldGenLevel level, BoundingBox clip, BlockPos anchor, Direction facing,
                                int x, int y, int z, BlockState state) {
            WonderlandStructureHelper.setBlock(level, clip, anchor, facing, x, y, z, state);
        }

        private static void setIfReplaceable(WorldGenLevel level, BoundingBox clip, BlockPos anchor, Direction facing,
                                             int x, int y, int z, BlockState state) {
            WonderlandStructureHelper.setBlockIfReplaceable(level, clip, anchor, facing, x, y, z, state);
        }
    }
}
