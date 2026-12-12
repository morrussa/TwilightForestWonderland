package dev.twilightwonderland.worldgen;

import com.mojang.serialization.Codec;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.boat.BoatEntities;
import dev.twilightwonderland.boat.PaperBoat;
import dev.twilightwonderland.boat.PaperBoatColors;
import dev.twilightwonderland.decor.TearReedsBlock;
import dev.twilightwonderland.decor.WonderlandDecorContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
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
import net.minecraft.world.phys.AABB;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;
import twilightforest.block.BanisterBlock;
import twilightforest.enums.BanisterShape;
import twilightforest.init.TFBiomes;
import twilightforest.init.TFBlocks;
import twilightforest.util.LegacyLandmarkPlacements;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * Stranded Paper-Boat Jetty ("岸边搁浅的纸船栈桥"):
 * A weathered Twilight Forest timber dock jutting out from the shores of the Lake of Tears
 * (four guaranteed shoreline docks pointing toward the central lighthouse) and occasionally
 * along Wonderland's quiet streams and natural lakes.
 *
 * <p>Built purely from Minecraft + Twilight Forest blocks alongside real folded {@link PaperBoat}
 * entities moored and beached beside the planks, with subtle faded-ribbon and Ward-115 floor-tile
 * leaks embedded in the wet bank.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class PaperBoatJettyStructure extends Structure {
    public static final ResourceLocation ID = new ResourceLocation(TwilightWonderland.MOD_ID, "paper_boat_jetty");
    public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, ID);
    public static final ResourceLocation LOOT_TABLE = new ResourceLocation(TwilightWonderland.MOD_ID, "chests/paper_boat_jetty");

    private static final Codec<PaperBoatJettyStructure> CODEC = simpleCodec(PaperBoatJettyStructure::new);
    private static final StructureType<PaperBoatJettyStructure> TYPE = () -> CODEC;
    private static final StructurePieceType PIECE_TYPE = JettyPiece::new;

    private static final long LAKE_SHORE_SALT = 0x50415045524A4554L;
    private static final long WILD_GRID_SALT = 0x4A4554545957494CL;
    private static final int WILD_CELL_CHUNKS = 14;
    private static final int LAKE_SHORE_COUNT = 4;

    public record Site(ChunkPos chunk, int targetX, int targetZ, Direction waterFacing, int variant, boolean lakeOfTears) {}

    private PaperBoatJettyStructure(StructureSettings settings) {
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
     * Computes four deterministic shoreline jetty sites ringing the Lake of Tears, each anchored
     * on the dry bank just outside the lake mask and pointing inward toward the lighthouse.
     */
    public static List<Site> lakeShoreSites(LakeOfTearsRegion lake, long seed) {
        long lakeSalt = LAKE_SHORE_SALT ^ WonderlandStructureHelper.hash2D(seed, lake.centerChunk().x, lake.centerChunk().z, 0x4C414B454A455431L);
        Random random = new Random(seed ^ lakeSalt);
        double baseAngle = random.nextDouble() * Math.PI * 2.0D;
        List<Site> sites = new ArrayList<>(LAKE_SHORE_COUNT);
        for (int i = 0; i < LAKE_SHORE_COUNT; i++) {
            double sectorBase = baseAngle + i * (Math.PI / 2.0D) + (random.nextDouble() - 0.5D) * 0.32D;
            Site chosen = null;
            for (int attempt = 0; attempt < 9 && chosen == null; attempt++) {
                double nudge = attempt == 0 ? 0.0D : ((attempt + 1) / 2) * 0.14D * (attempt % 2 == 0 ? 1.0D : -1.0D);
                double angle = sectorBase + nudge;
                int shoreRadius = findShoreRadius(lake, angle);
                int sx = lake.centerX() + (int) Math.round(Math.cos(angle) * shoreRadius);
                int sz = lake.centerZ() + (int) Math.round(Math.sin(angle) * shoreRadius);
                if (LegacyLandmarkPlacements.blockNearLandmarkCenter(sx, sz, 36)) continue;
                Direction inward = cardinalToward(lake.centerX() - sx, lake.centerZ() - sz);
                ChunkPos chunk = new ChunkPos(sx >> 4, sz >> 4);
                boolean duplicateChunk = sites.stream().anyMatch(existing -> existing.chunk().equals(chunk));
                if (duplicateChunk) continue;
                chosen = new Site(chunk, sx, sz, inward, i, true);
            }
            if (chosen != null) sites.add(chosen);
        }
        return sites;
    }

    /**
     * Checks whether this chunk hosts a Lake of Tears shoreline jetty or a sparse wild riverbank jetty.
     */
    @Nullable
    public static Site candidateForChunk(WonderlandChunkGenerator generator, ChunkPos chunk, long seed) {
        int midX = chunk.getMiddleBlockX();
        int midZ = chunk.getMiddleBlockZ();
        for (LakeOfTearsRegion lake : generator.lakesOfTears()) {
            double lakeDist = Math.hypot(midX - lake.centerX(), midZ - lake.centerZ());
            if (lakeDist > LakeOfTearsRegion.MAX_RADIUS + 64) continue;
            for (Site site : lakeShoreSites(lake, seed)) {
                if (site.chunk().equals(chunk)) return site;
            }
            // Keep each Lake of Tears perimeter exclusively for its dedicated shore jetties.
            if (lakeDist < LakeOfTearsRegion.MAX_RADIUS + 48) return null;
        }

        int cellX = Math.floorDiv(chunk.x, WILD_CELL_CHUNKS);
        int cellZ = Math.floorDiv(chunk.z, WILD_CELL_CHUNKS);
        long hash = WonderlandStructureHelper.hash2D(seed, cellX, cellZ, WILD_GRID_SALT);
        // Activate ~60% of 14x14-chunk cells to scan for a valid stream/lake shore.
        if (Math.floorMod(hash, 10) >= 6) return null;

        int pickX = cellX * WILD_CELL_CHUNKS + 2 + (int) Math.floorMod(hash >>> 8, WILD_CELL_CHUNKS - 4);
        int pickZ = cellZ * WILD_CELL_CHUNKS + 2 + (int) Math.floorMod(hash >>> 16, WILD_CELL_CHUNKS - 4);
        if (chunk.x != pickX || chunk.z != pickZ) return null;

        int bx = chunk.getMiddleBlockX();
        int bz = chunk.getMiddleBlockZ();
        if (LegacyLandmarkPlacements.blockNearLandmarkCenter(bx, bz, 44)) return null;

        UniqueFinalRegion finalRegion = generator.finalRegion();
        if (Math.hypot(bx - finalRegion.centerX(), bz - finalRegion.centerZ()) < 260) return null;

        int variant = (int) Math.floorMod(hash >>> 24, 4);
        return new Site(chunk, bx, bz, Direction.SOUTH, variant, false);
    }

    private static int findShoreRadius(LakeOfTearsRegion lake, double angle) {
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        int lastWet = LakeOfTearsRegion.MIN_RADIUS;
        for (int r = LakeOfTearsRegion.MIN_RADIUS - 8; r <= LakeOfTearsRegion.MAX_RADIUS + 12; r++) {
            int x = lake.centerX() + (int) Math.round(cos * r);
            int z = lake.centerZ() + (int) Math.round(sin * r);
            if (lake.contains(x, z)) {
                lastWet = r;
            } else if (r > lastWet + 1) {
                return lastWet + 2;
            }
        }
        return lastWet + 2;
    }

    private static Direction cardinalToward(int dx, int dz) {
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0 ? Direction.EAST : Direction.WEST;
        }
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        if (!(context.chunkGenerator() instanceof WonderlandChunkGenerator generator)) return Optional.empty();
        Site site = candidateForChunk(generator, context.chunkPos(), context.seed());
        if (site == null) return Optional.empty();

        int seaLevel = generator.getSeaLevel();
        Optional<Anchor> resolved = site.lakeOfTears()
                ? snapLakeShoreAnchor(context, generator, site, seaLevel)
                : snapWildShoreAnchor(context, generator, site, seaLevel);
        if (resolved.isEmpty()) return Optional.empty();

        Anchor anchor = resolved.get();
        int minY = Math.max(context.heightAccessor().getMinBuildHeight(), seaLevel - 20);
        return Optional.of(new GenerationStub(anchor.pos(), pieces ->
                pieces.addPiece(new JettyPiece(anchor.pos(), anchor.facing(), site.variant(), site.lakeOfTears(), minY))));
    }

    private record Anchor(BlockPos pos, Direction facing) {}

    private static Optional<Anchor> snapLakeShoreAnchor(GenerationContext context, WonderlandChunkGenerator generator,
                                                        Site site, int seaLevel) {
        Direction facing = site.waterFacing();
        int stepX = facing.getStepX();
        int stepZ = facing.getStepZ();

        // Scan along the inward axis to pinpoint a gentle dry-bank -> open-water transition.
        int bestOffset = Integer.MIN_VALUE;
        for (int offset = -20; offset <= 20; offset++) {
            int x = site.targetX() + stepX * offset;
            int z = site.targetZ() + stepZ * offset;
            int backFloor = floorHeight(context, generator, x - stepX * 4, z - stepZ * 4);
            int lipFloor = floorHeight(context, generator, x - stepX, z - stepZ);
            int frontWater = floorHeight(context, generator, x + stepX * 2, z + stepZ * 2);
            int farWater = floorHeight(context, generator, x + stepX * 8, z + stepZ * 8);
            if (backFloor >= seaLevel - 1 && backFloor <= seaLevel + 3
                    && lipFloor >= seaLevel - 2 && lipFloor <= seaLevel + 1
                    && frontWater <= seaLevel - 2
                    && farWater <= seaLevel - 3) {
                bestOffset = offset;
                break;
            }
        }
        if (bestOffset == Integer.MIN_VALUE) {
            // Secondary scan: relax back slope slightly, still keep the waterline right at local z = 0..1.
            for (int offset = -20; offset <= 20; offset++) {
                int x = site.targetX() + stepX * offset;
                int z = site.targetZ() + stepZ * offset;
                int lipFloor = floorHeight(context, generator, x - stepX, z - stepZ);
                int frontWater = floorHeight(context, generator, x + stepX * 2, z + stepZ * 2);
                if (lipFloor >= seaLevel - 2 && frontWater <= seaLevel - 2) {
                    bestOffset = offset;
                    break;
                }
            }
        }
        if (bestOffset == Integer.MIN_VALUE) {
            bestOffset = 0;
        }
        BlockPos pos = new BlockPos(site.targetX() + stepX * bestOffset, seaLevel, site.targetZ() + stepZ * bestOffset);
        return Optional.of(new Anchor(pos, facing));
    }

    private static Optional<Anchor> snapWildShoreAnchor(GenerationContext context, WonderlandChunkGenerator generator,
                                                        Site site, int seaLevel) {
        // Require a genuine stream or natural lake biome near this cell candidate.
        boolean nearWaterBiome = false;
        for (int dx = -16; dx <= 16 && !nearWaterBiome; dx += 8) {
            for (int dz = -16; dz <= 16 && !nearWaterBiome; dz += 8) {
                Holder<Biome> biome = context.biomeSource().getNoiseBiome(
                        QuartPos.fromBlock(site.targetX() + dx),
                        QuartPos.fromBlock(seaLevel),
                        QuartPos.fromBlock(site.targetZ() + dz),
                        context.randomState().sampler());
                if (biome.is(TFBiomes.LAKE) || biome.is(TFBiomes.STREAM)) {
                    nearWaterBiome = true;
                }
            }
        }
        if (!nearWaterBiome) return Optional.empty();

        // Reject hostile progression biomes on the shore bank itself.
        Holder<Biome> centerBiome = context.biomeSource().getNoiseBiome(
                QuartPos.fromBlock(site.targetX()),
                QuartPos.fromBlock(seaLevel),
                QuartPos.fromBlock(site.targetZ()),
                context.randomState().sampler());
        if (isDisallowedShoreBiome(centerBiome)) return Optional.empty();

        Direction[] dirs = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        for (int i = 0; i < dirs.length; i++) {
            Direction facing = dirs[(site.variant() + i) % dirs.length];
            int stepX = facing.getStepX();
            int stepZ = facing.getStepZ();
            for (int offset = -12; offset <= 12; offset += 2) {
                int x = site.targetX() + stepX * offset;
                int z = site.targetZ() + stepZ * offset;
                int bank = floorHeight(context, generator, x - stepX * 3, z - stepZ * 3);
                int lip = floorHeight(context, generator, x - stepX, z - stepZ);
                int midWater = floorHeight(context, generator, x + stepX * 3, z + stepZ * 3);
                int tipWater = floorHeight(context, generator, x + stepX * 8, z + stepZ * 8);
                if (bank >= seaLevel && bank <= seaLevel + 4
                        && lip >= seaLevel - 1 && lip <= seaLevel + 2
                        && midWater <= seaLevel - 2
                        && tipWater <= seaLevel - 2) {
                    return Optional.of(new Anchor(new BlockPos(x, seaLevel, z), facing));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean isDisallowedShoreBiome(Holder<Biome> biome) {
        return biome.is(TFBiomes.FINAL_PLATEAU)
                || biome.is(TFBiomes.THORNLANDS)
                || biome.is(TFBiomes.HIGHLANDS)
                || biome.is(TFBiomes.FIRE_SWAMP)
                || biome.is(TFBiomes.GLACIER)
                || biome.is(TFBiomes.DARK_FOREST)
                || biome.is(TFBiomes.DARK_FOREST_CENTER);
    }

    private static int floorHeight(GenerationContext context, ChunkGenerator generator, int x, int z) {
        return generator.getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
                context.heightAccessor(), context.randomState());
    }

    /**
     * Multi-chunk safe procedural piece for the Stranded Paper-Boat Jetty.
     */
    public static final class JettyPiece extends StructurePiece {
        private final BlockPos anchor;
        private final Direction facing;
        private final int variant;
        private final boolean lakeOfTears;

        public JettyPiece(BlockPos anchor, Direction facing, int variant, boolean lakeOfTears, int minY) {
            super(PIECE_TYPE, 0, buildBounds(anchor, facing, minY));
            this.anchor = anchor.immutable();
            this.facing = facing;
            this.variant = variant;
            this.lakeOfTears = lakeOfTears;
        }

        public JettyPiece(StructurePieceSerializationContext context, CompoundTag tag) {
            super(PIECE_TYPE, tag);
            this.anchor = BlockPos.of(tag.getLong("Anchor"));
            Direction parsed = Direction.from2DDataValue(tag.getInt("Facing"));
            this.facing = parsed.getAxis().isHorizontal() ? parsed : Direction.SOUTH;
            this.variant = tag.getInt("Variant");
            this.lakeOfTears = tag.getBoolean("LakeOfTears");
        }

        private static BoundingBox buildBounds(BlockPos anchor, Direction facing, int minY) {
            int down = Math.max(16, anchor.getY() - minY);
            return WonderlandStructureHelper.rotatedBounds(anchor, facing, -6, -down, -8, 6, 10, 12);
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            tag.putLong("Anchor", anchor.asLong());
            tag.putInt("Facing", facing.get2DDataValue());
            tag.putInt("Variant", variant);
            tag.putBoolean("LakeOfTears", lakeOfTears);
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
            place(level, anchor, facing, variant, lakeOfTears, clip);
        }

        /**
         * Places the complete Stranded Paper-Boat Jetty clipped to {@code clip}.
         * Deterministic per anchor coordinate so multi-chunk generation is 100% consistent.
         */
        public static void place(WorldGenLevel level, BlockPos anchor, Direction facing,
                                 int variant, boolean lakeOfTears, BoundingBox clip) {
            long detSeed = WonderlandStructureHelper.hash2D(anchor.asLong(), variant, facing.get2DDataValue(), 0x7A11E77EL);
            RandomSource det = RandomSource.create(detSeed);

            BlockState pilingLogY = Blocks.SPRUCE_LOG.defaultBlockState();
            BlockState pilingLogZ = pilingLogY.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
            BlockState pilingLogX = pilingLogY.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
            BlockState strippedSpruceY = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
            BlockState darkOakLogY = Blocks.DARK_OAK_LOG.defaultBlockState();
            BlockState canopyPlanks = TFBlocks.CANOPY_PLANKS.get().defaultBlockState();
            BlockState sprucePlanks = Blocks.SPRUCE_PLANKS.defaultBlockState();
            BlockState canopySlabTop = TFBlocks.CANOPY_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
            BlockState spruceSlabTop = Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
            BlockState canopySlabBottom = TFBlocks.CANOPY_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
            BlockState spruceTrapTop = Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP);
            BlockState unlitCampfire = Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false);

            // 1. Carve an open terraced shore cove & clear hillside overhangs so no floating dirt or grass remains
            for (int z = -7; z <= 11; z++) {
                for (int x = -5; x <= 5; x++) {
                    boolean innerCut = Math.abs(x) <= 4 && z >= -6 && z <= 10;
                    int clearStartY = innerCut ? 0 : 2;
                    int clearTopY = innerCut ? 8 : 6;
                    for (int y = clearStartY; y <= clearTopY; y++) {
                        BlockPos wp = WonderlandStructureHelper.worldPos(anchor, facing, x, y, z);
                        if (!clip.isInside(wp) || level.isOutsideBuildHeight(wp)) continue;
                        BlockState cur = level.getBlockState(wp);
                        if (cur.isAir()) continue;
                        boolean earthen = cur.is(Blocks.GRASS_BLOCK) || cur.is(Blocks.DIRT)
                                || cur.is(Blocks.COARSE_DIRT) || cur.is(Blocks.PODZOL)
                                || cur.is(Blocks.SAND) || cur.is(Blocks.GRAVEL) || cur.is(Blocks.CLAY)
                                || cur.is(Blocks.STONE) || cur.is(Blocks.MOSS_BLOCK);
                        if (WonderlandStructureHelper.isSoftVegetationOrTree(cur) || (innerCut && earthen)) {
                            level.setBlock(wp, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                    // Strip any detached grass/flowers just above the carved rim so nothing hovers in midair
                    for (int y = clearTopY + 1; y <= clearTopY + 2; y++) {
                        BlockPos wp = WonderlandStructureHelper.worldPos(anchor, facing, x, y, z);
                        if (!clip.isInside(wp) || level.isOutsideBuildHeight(wp)) continue;
                        BlockState cur = level.getBlockState(wp);
                        if (WonderlandStructureHelper.isSoftVegetationOrTree(cur) && !cur.isAir()) {
                            level.setBlock(wp, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }

            // Ensure calm, open navigable water directly beneath the pier and beside both moored paper boats (z = 1..10)
            for (int z = 1; z <= 10; z++) {
                for (int x = -4; x <= 4; x++) {
                    if (z == 1 && Math.abs(x) >= 3) continue; // taper cove corners naturally into shore
                    for (int wy = -2; wy <= -1; wy++) {
                        BlockPos waterPos = WonderlandStructureHelper.worldPos(anchor, facing, x, wy, z);
                        if (!clip.isInside(waterPos) || level.isOutsideBuildHeight(waterPos)) continue;
                        level.setBlock(waterPos, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }

            // 2. Damp mossy shore approach (z = -6 .. -1) with subtle Ward-115 hospital tile leak
            for (int z = -6; z <= -1; z++) {
                for (int x = -4; x <= 4; x++) {
                    double dist = Math.hypot(x * 0.85, (z + 3.0) * 0.72);
                    if (dist > 4.0) continue;
                    BlockPos floorPos = WonderlandStructureHelper.worldPos(anchor, facing, x, -1, z);
                    if (!clip.isInside(floorPos) || level.isOutsideBuildHeight(floorPos)) continue;
                    WonderlandStructureHelper.fillDownward(level, clip, anchor, facing, x, -2, z, 8,
                            Blocks.DIRT.defaultBlockState());

                    BlockState bankTile;
                    if ((x == 0 && z == -2) || (x == -1 && z == -3)) {
                        // Subtle Ward-115 white tile peeking from wet mud where the dock begins
                        bankTile = (x == 0) ? Blocks.QUARTZ_BRICKS.defaultBlockState() : Blocks.CALCITE.defaultBlockState();
                    } else if (Math.abs(x) <= 1 && z >= -4) {
                        int r = Math.floorMod((int) WonderlandStructureHelper.hash2D(detSeed, x, z, 11L), 5);
                        bankTile = switch (r) {
                            case 0 -> Blocks.MOSSY_COBBLESTONE.defaultBlockState();
                            case 1 -> Blocks.COARSE_DIRT.defaultBlockState();
                            case 2 -> Blocks.PODZOL.defaultBlockState();
                            case 3 -> Blocks.MUD.defaultBlockState();
                            default -> Blocks.TUFF.defaultBlockState();
                        };
                    } else {
                        int r = Math.floorMod((int) WonderlandStructureHelper.hash2D(detSeed, x, z, 19L), 4);
                        bankTile = r == 0 ? Blocks.MOSS_BLOCK.defaultBlockState()
                                : (r == 1 ? Blocks.PODZOL.defaultBlockState()
                                : (r == 2 ? Blocks.MUD.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState()));
                    }
                    level.setBlock(floorPos, bankTile, Block.UPDATE_CLIENTS);
                }
            }
            // Shore stepping slab leading up onto the pier deck (z = -1, x = -1..1)
            set(level, clip, anchor, facing, -1, 0, -1, canopySlabBottom);
            set(level, clip, anchor, facing, 0, 0, -1, canopySlabBottom);
            set(level, clip, anchor, facing, 1, 0, -1, Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));

            // Natural shore foliage: fallen leaves, moss patches, lilies, woodland ferns, and swaying Tear Reeds
            set(level, clip, anchor, facing, -1, 0, -3, Blocks.MOSS_CARPET.defaultBlockState());
            setIfReplaceable(level, clip, anchor, facing, 2, 0, -3, Blocks.LILY_OF_THE_VALLEY.defaultBlockState());
            setIfReplaceable(level, clip, anchor, facing, -2, 0, -4, Blocks.FERN.defaultBlockState());
            setIfReplaceable(level, clip, anchor, facing, 2, 0, -4, TFBlocks.FALLEN_LEAVES.get().defaultBlockState());
            setIfReplaceable(level, clip, anchor, facing, 0, 0, -5, TFBlocks.MOSS_PATCH.get().defaultBlockState());
            setIfReplaceable(level, clip, anchor, facing, -3, 0, -2, TFBlocks.FIDDLEHEAD.get().defaultBlockState());
            setIfReplaceable(level, clip, anchor, facing, 3, 0, -2, TFBlocks.MAYAPPLE.get().defaultBlockState());

            // Lush waterlogged Tear Reeds framing the shallow cove flanks beside the jetty & paper boats
            int[][] reedSpots = {
                    {-4, 0, 3}, {-3, 1, 3}, {-4, 1, 2}, {-4, 2, 3},
                    {4, 0, 3},  {3, 1, 2},  {4, 1, 3},  {4, 2, 2}
            };
            for (int[] rs : reedSpots) {
                placeReedClusterStalk(level, clip, anchor, facing, rs[0], rs[1], rs[2]);
            }

            // 3. Structural underwater pilings driven straight down to solid lakebed
            int[][] pilings = {
                    {-2, -1}, {2, -1},
                    {-2, 2}, {2, 2},
                    {-2, 5}, {2, 5},
                    {-2, 8}, {2, 8},
                    {3, 4} // mooring post for the low paper-boat step
            };
            for (int[] p : pilings) {
                BlockState pilingMat = ((p[0] + p[1]) & 1) == 0 ? pilingLogY : strippedSpruceY;
                WonderlandStructureHelper.fillDownward(level, clip, anchor, facing, p[0], -1, p[1], 22, pilingMat);
                set(level, clip, anchor, facing, p[0], 0, p[1], pilingMat);
            }
            // Distant broken submerged piling sticking out of dark water ahead of the ruined pier tip
            WonderlandStructureHelper.fillDownward(level, clip, anchor, facing, 1, -1, 11, 22, darkOakLogY);
            set(level, clip, anchor, facing, 1, 0, 11, strippedSpruceY);
            set(level, clip, anchor, facing, 1, 1, 11, Blocks.MOSS_CARPET.defaultBlockState());

            // 4. Main weathered boardwalk deck (z = 0 .. 8, x = -1 .. 1) + pier head (z = 7 .. 8, x = -2 .. 2)
            for (int z = 0; z <= 8; z++) {
                int minX = (z >= 7) ? -2 : -1;
                int maxX = (z >= 7) ? 2 : 1;
                for (int x = minX; x <= maxX; x++) {
                    // Leave a small authentic weathered gap near z=5 on one edge (still comfortably walkable!)
                    if (z == 5 && x == 1) continue;
                    // Keep corner pilings as logs
                    if (Math.abs(x) == 2 && z == 8) continue;

                    int h = Math.floorMod((int) WonderlandStructureHelper.hash2D(detSeed, x, z, 31L), 7);
                    BlockState plank = switch (h) {
                        case 0, 1 -> canopyPlanks;
                        case 2 -> sprucePlanks;
                        case 3, 4 -> canopySlabTop;
                        case 5 -> spruceSlabTop;
                        default -> spruceTrapTop;
                    };
                    set(level, clip, anchor, facing, x, 0, z, plank);
                }
            }
            // Rotted jagged tip (z = 9)
            set(level, clip, anchor, facing, -1, 0, 9, canopySlabTop);
            set(level, clip, anchor, facing, 0, 0, 9, spruceTrapTop);
            set(level, clip, anchor, facing, -2, 0, 9, Blocks.SPRUCE_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.NORTH).setValue(StairBlock.HALF, Half.TOP));

            // Under-deck horizontal crossbeams & knee-braces so the dock reads cleanly from water level
            for (int bz : new int[]{2, 5, 8}) {
                set(level, clip, anchor, facing, -1, -1, bz, Blocks.SPRUCE_STAIRS.defaultBlockState()
                        .setValue(StairBlock.FACING, Direction.WEST).setValue(StairBlock.HALF, Half.TOP));
                set(level, clip, anchor, facing, 1, -1, bz, Blocks.SPRUCE_STAIRS.defaultBlockState()
                        .setValue(StairBlock.FACING, Direction.EAST).setValue(StairBlock.HALF, Half.TOP));
            }
            set(level, clip, anchor, facing, 0, -1, 8, pilingLogX);

            // 5. Low water-level boarding step on the east side (x = 2, z = 3..4) right next to the floating PaperBoat
            set(level, clip, anchor, facing, 2, 0, 3, unlitCampfire.setValue(CampfireBlock.FACING, Direction.EAST));
            set(level, clip, anchor, facing, 2, 0, 4, unlitCampfire.setValue(CampfireBlock.FACING, Direction.EAST));
            set(level, clip, anchor, facing, 2, -1, 3, pilingLogZ);
            set(level, clip, anchor, facing, 2, -1, 4, pilingLogZ);
            // Slim mooring bollard at (3, 4) with a subtle iron chain tie-off
            set(level, clip, anchor, facing, 3, 1, 4,
                    WonderlandStructureHelper.fence(Blocks.SPRUCE_FENCE, false, false, false, false));

            // 6. Shore Entry Gate / Hanging Lantern Crane (z = -1)
            // Left tall timber post with overhanging lantern arm
            set(level, clip, anchor, facing, -2, 1, -1, darkOakLogY);
            set(level, clip, anchor, facing, -2, 2, -1, darkOakLogY);
            set(level, clip, anchor, facing, -2, 3, -1, darkOakLogY);
            set(level, clip, anchor, facing, -2, 4, -1, Blocks.SPRUCE_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.WEST));
            set(level, clip, anchor, facing, -1, 3, -1,
                    WonderlandStructureHelper.fence(TFBlocks.CANOPY_FENCE.get(), false, false, false, true));
            set(level, clip, anchor, facing, -1, 2, -1, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));

            // Right entry mooring post with hanging faded blue banner ribbon + waxed dock sign facing incoming travelers (-Z)
            set(level, clip, anchor, facing, 2, 1, -1, darkOakLogY);
            set(level, clip, anchor, facing, 2, 2, -1, strippedSpruceY);
            set(level, clip, anchor, facing, 2, 3, -1, Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
            set(level, clip, anchor, facing, 3, 2, -1, Blocks.LIGHT_BLUE_WALL_BANNER.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.WallBannerBlock.FACING, Direction.EAST));
            WonderlandStructureHelper.placeWaxedSign(
                    level, clip, anchor, facing, 2, 2, -2,
                    Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.NORTH),
                    DyeColor.WHITE, false,
                    Component.translatable("sign.twilight_wonderland.jetty.line1"),
                    Component.translatable("sign.twilight_wonderland.jetty.line2"),
                    Component.translatable("sign.twilight_wonderland.jetty.line3"),
                    Component.translatable("sign.twilight_wonderland.jetty.line4"));

            // Shore supply barrel (LootTable -> Cheshire Cat guidance + folded paper boat / sedative / folio)
            WonderlandStructureHelper.placeLootContainer(
                    level, clip, anchor, facing, -2, 0, -2,
                    Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP),
                    LOOT_TABLE, det.nextLong());
            set(level, clip, anchor, facing, -2, 1, -2, TFBlocks.POTTED_MUSHGLOOM.get().defaultBlockState());

            // 7. Asymmetric weathered pier railings (Twilight Forest Banisters & Fences, deliberately broken)
            set(level, clip, anchor, facing, -2, 1, 2, pilingLogY);
            set(level, clip, anchor, facing, -2, 2, 2, Blocks.MOSS_CARPET.defaultBlockState());
            set(level, clip, anchor, facing, -2, 1, 5, pilingLogY);
            set(level, clip, anchor, facing, -2, 2, 5, TFBlocks.FIREFLY_JAR.get().defaultBlockState());
            set(level, clip, anchor, facing, -1, 1, 0,
                    TFBlocks.CANOPY_BANISTER.get().defaultBlockState()
                            .setValue(BanisterBlock.FACING, Direction.WEST)
                            .setValue(BanisterBlock.SHAPE, BanisterShape.TALL));
            set(level, clip, anchor, facing, -1, 1, 1,
                    TFBlocks.CANOPY_BANISTER.get().defaultBlockState()
                            .setValue(BanisterBlock.FACING, Direction.WEST)
                            .setValue(BanisterBlock.SHAPE, BanisterShape.TALL));
            set(level, clip, anchor, facing, -1, 1, 3,
                    TFBlocks.CANOPY_BANISTER.get().defaultBlockState()
                            .setValue(BanisterBlock.FACING, Direction.WEST)
                            .setValue(BanisterBlock.SHAPE, BanisterShape.SHORT));
            set(level, clip, anchor, facing, 1, 1, 0,
                    TFBlocks.CANOPY_BANISTER.get().defaultBlockState()
                            .setValue(BanisterBlock.FACING, Direction.EAST)
                            .setValue(BanisterBlock.SHAPE, BanisterShape.TALL));
            set(level, clip, anchor, facing, 1, 1, 1,
                    TFBlocks.CANOPY_BANISTER.get().defaultBlockState()
                            .setValue(BanisterBlock.FACING, Direction.EAST)
                            .setValue(BanisterBlock.SHAPE, BanisterShape.SHORT));

            // 8. Pier Head (z = 8): Tall eerie soul-lantern beacon + solitary empty stool & lit white candles
            set(level, clip, anchor, facing, -2, 1, 8, darkOakLogY);
            set(level, clip, anchor, facing, -2, 2, 8,
                    WonderlandStructureHelper.fence(TFBlocks.CANOPY_FENCE.get(), false, false, false, false));
            set(level, clip, anchor, facing, -2, 3, 8,
                    WonderlandStructureHelper.fence(TFBlocks.CANOPY_FENCE.get(), false, false, false, false));
            set(level, clip, anchor, facing, -2, 4, 8,
                    WonderlandStructureHelper.fence(TFBlocks.CANOPY_FENCE.get(), false, true, false, false));
            set(level, clip, anchor, facing, -2, 4, 9,
                    WonderlandStructureHelper.fence(TFBlocks.CANOPY_FENCE.get(), true, false, false, false));
            set(level, clip, anchor, facing, -2, 3, 9, Blocks.CHAIN.defaultBlockState().setValue(ChainBlock.AXIS, Direction.Axis.Y));
            set(level, clip, anchor, facing, -2, 2, 9,
                    (lakeOfTears ? Blocks.SOUL_LANTERN : Blocks.LANTERN).defaultBlockState()
                            .setValue(LanternBlock.HANGING, true));

            // Opposite corner: abandoned wooden stool + two lit white candles as if someone just slipped into the lake
            set(level, clip, anchor, facing, 2, 1, 8, darkOakLogY);
            set(level, clip, anchor, facing, 2, 2, 8, Blocks.WHITE_CANDLE.defaultBlockState()
                    .setValue(CandleBlock.CANDLES, 2).setValue(CandleBlock.LIT, true));
            set(level, clip, anchor, facing, 1, 1, 7, Blocks.SPRUCE_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.NORTH));

            // 9. Subtle sunken "broken mirror & white tile" memory under the shallow pier edge (y = -3)
            BlockPos mirrorPos = WonderlandStructureHelper.worldPos(anchor, facing, 0, -2, 3);
            if (clip.isInside(mirrorPos) && !level.isOutsideBuildHeight(mirrorPos)
                    && level.getBlockState(mirrorPos).isSolid()) {
                level.setBlock(mirrorPos, Blocks.QUARTZ_BRICKS.defaultBlockState(), Block.UPDATE_CLIENTS);
            }

            // 10. Spawn 2 real folded PaperBoat entities cleanly in the open cove water beside the pier
            int mainBoatColor = (variant % 2 == 0) ? DyeColor.LIGHT_BLUE.getId() : PaperBoatColors.UNDYED;
            int strandedBoatColor = (variant % 2 == 0) ? PaperBoatColors.UNDYED : DyeColor.LIGHT_GRAY.getId();
            spawnPaperBoat(level, clip, anchor, facing, 3.35D, 0.05D, 2.75D, 152.0F, mainBoatColor);
            spawnPaperBoat(level, clip, anchor, facing, -3.15D, 0.05D, 3.65D, 28.0F, strandedBoatColor);
        }

        private static void spawnPaperBoat(WorldGenLevel level, BoundingBox clip, BlockPos anchor, Direction facing,
                                           double localX, double localY, double localZ,
                                           float canonicalYaw, int paperColor) {
            double wx = WonderlandStructureHelper.worldX(anchor, facing, localX, localZ);
            double wy = anchor.getY() + localY;
            double wz = WonderlandStructureHelper.worldZ(anchor, facing, localX, localZ);
            BlockPos blockPos = BlockPos.containing(wx, wy, wz);
            if (!clip.isInside(blockPos) || level.isOutsideBuildHeight(blockPos)) return;

            if (level instanceof ServerLevel serverLevel) {
                AABB check = new AABB(wx - 1.25D, wy - 1.5D, wz - 1.25D, wx + 1.25D, wy + 1.5D, wz + 1.25D);
                if (!serverLevel.getEntitiesOfClass(PaperBoat.class, check).isEmpty()) return;
            }
            PaperBoat boat = BoatEntities.PAPER_BOAT.get().create(level.getLevel());
            if (boat == null) return;
            float yaw = WonderlandStructureHelper.rotateYaw(facing, canonicalYaw);
            boat.moveTo(wx, wy, wz, yaw, 0.0F);
            boat.setYRot(yaw);
            boat.setPaperColor(paperColor);
            level.addFreshEntity(boat);
        }

        private static void placeReedClusterStalk(WorldGenLevel level, BoundingBox clip, BlockPos anchor, Direction facing,
                                                  int lx, int lz, int height) {
            BlockPos base = WonderlandStructureHelper.worldPos(anchor, facing, lx, -1, lz);
            if (!clip.isInside(base) || level.isOutsideBuildHeight(base)) return;
            // Ensure solid muddy footing directly below the shallow waterlogged reed stalk
            BlockPos soil = base.below();
            if (!level.isOutsideBuildHeight(soil)) {
                level.setBlock(soil, Blocks.MUD.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            for (int dy = 0; dy < height; dy++) {
                BlockPos p = base.above(dy);
                if (!clip.isInside(p) || level.isOutsideBuildHeight(p)) continue;
                TearReedsBlock.ReedPart part = dy == 0 ? TearReedsBlock.ReedPart.BOTTOM
                        : (dy == height - 1 ? TearReedsBlock.ReedPart.TOP : TearReedsBlock.ReedPart.MIDDLE);
                level.setBlock(p, WonderlandDecorContent.TEAR_REEDS.get().defaultBlockState()
                        .setValue(TearReedsBlock.PART, part)
                        .setValue(TearReedsBlock.WATERLOGGED, dy == 0), Block.UPDATE_CLIENTS);
            }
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
