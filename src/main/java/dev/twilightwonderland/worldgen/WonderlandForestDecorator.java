package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.decor.ScatteredPagesBlock;
import dev.twilightwonderland.decor.WonderlandDecorContent;
import dev.twilightwonderland.decor.ZeroClockPostBlock;
import dev.twilightwonderland.lake.WonderlandLakeContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import twilightforest.block.CritterBlock;
import twilightforest.block.FallenLeavesBlock;
import twilightforest.init.TFBlocks;
import twilightforest.util.LegacyLandmarkPlacements;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Restrained, Twilight-Forest-native post-decoration dressing for Wonderland's biomes.
 *
 * <p>Runs strictly AFTER native Twilight Forest biome decoration with deterministic per-chunk
 * seeded RNG so upstream TF decoration indices, landmarks, and {@code ForkLevel} isolation
 * remain 100% deterministic and intact.
 *
 * <p>Rather than plastering theme-park props over the woods, Wonderland preserves Twilight
 * Forest's quiet, overgrown woodland cadence and lets uncanny 00:00 / Alice / Ward-115 details
 * grow organically out of Twilight Forest's own vocabulary:
 * <ol>
 *   <li><b>Native Canopy &amp; Lantern Whispers</b>: Subtle Twilight leaf highlights and sparse
 *       chained lanterns beneath tree crowns.</li>
 *   <li><b>Trunk Roots &amp; Bioluminescence</b>: Moss collars, Mushglooms, Clovers, Fallen
 *       Leaves, bark Fireflies, and occasional Painted Roses or damp case pages tucked under roots.</li>
 *   <li><b>Sparse, Native-Material Micro-Anomalies (~14% of woodland chunks)</b>: Mossy Twilight
 *       Oak fallen logs with Firefly Jars or 00:00 Clock Posts, overgrown Canopy-wood tea
 *       clearings, mossy stone-brick remnant flagstones, and rare (~3%) half-buried Ward-115
 *       porcelain stage tears peeking through torn moss.</li>
 * </ol>
 */
public final class WonderlandForestDecorator {
    private static final long SALT = 0x4D41474943464F52L;

    public enum Profile {
        /** Core Wonderland woodlands (Forest, Dense Forest, Firefly Forest, Clearing, Oak Savannah). */
        MAGIC_WOODS,
        /** Enchanted Forest ("油彩花园"): luminous native canopy + white &amp; half-painted roses. */
        PAINTED_GARDEN,
        /** Mushroom Forests ("水烟孢子林"): cap-hung lanterns, mushglooms &amp; damp pages. */
        SPORE_WOODS,
        /** Spooky Forest ("六点钟茶席林"): cobweb drapery, overgrown canopy tea tables &amp; white candles. */
        TEA_WOODS,
        /** Winding streams &amp; small lakes: lily pads, shore mushglooms &amp; rare washed-up pages. */
        STREAM_RIBBON,
        /** Swamp / Fire Swamp ("胡椒浓汤厨房"): restrained shoreline mushglooms &amp; moody hanging glow. */
        SWAMP_KITCHEN,
        /** Dark Forest ("无名黑林"): sparse soul-lantern waypoints &amp; quiet floor mushglooms only. */
        NAMELESS_WOODS,
        /** Snowy Forest &amp; Glacier ("冬铃镜原"): sparse frosted soul lanterns &amp; rare snowbound pages. */
        WINTERBELL_MIRROR,
        /** Highlands &amp; Thornlands ("荆棘审庭"): rare scattered pages &amp; lone 00:00 posts. */
        BRIAR_COURT,
        /** Final Plateau ("纯白终城"): sparse Ward-115 tile leaks, white candles &amp; pages outside castle. */
        WHITE_CASTLE,
        /** Lake of Tears &amp; unrecognized biomes: untouched by land decorator. */
        NONE
    }

    private static final Map<ResourceLocation, Profile> BIOME_PROFILES = Map.ofEntries(
            tf("forest", Profile.MAGIC_WOODS),
            tf("dense_forest", Profile.MAGIC_WOODS),
            tf("firefly_forest", Profile.MAGIC_WOODS),
            tf("clearing", Profile.MAGIC_WOODS),
            tf("oak_savannah", Profile.MAGIC_WOODS),
            tf("enchanted_forest", Profile.PAINTED_GARDEN),
            tf("mushroom_forest", Profile.SPORE_WOODS),
            tf("dense_mushroom_forest", Profile.SPORE_WOODS),
            tf("spooky_forest", Profile.TEA_WOODS),
            tf("stream", Profile.STREAM_RIBBON),
            tf("lake", Profile.STREAM_RIBBON),
            tf("swamp", Profile.SWAMP_KITCHEN),
            tf("fire_swamp", Profile.SWAMP_KITCHEN),
            tf("dark_forest", Profile.NAMELESS_WOODS),
            tf("dark_forest_center", Profile.NAMELESS_WOODS),
            tf("snowy_forest", Profile.WINTERBELL_MIRROR),
            tf("glacier", Profile.WINTERBELL_MIRROR),
            tf("highlands", Profile.BRIAR_COURT),
            tf("thornlands", Profile.BRIAR_COURT),
            tf("final_plateau", Profile.WHITE_CASTLE)
    );

    private static Map.Entry<ResourceLocation, Profile> tf(String path, Profile profile) {
        return Map.entry(new ResourceLocation("twilightforest", path), profile);
    }

    public static Profile profileForBiome(@Nullable ResourceLocation biomeId) {
        if (biomeId == null) return Profile.NONE;
        return BIOME_PROFILES.getOrDefault(biomeId, Profile.NONE);
    }

    static void decorateChunk(WorldGenLevel level, ChunkAccess chunk, StructureManager structures,
                              int seaLevel, List<LakeOfTearsRegion> lakes, UniqueFinalRegion finalRegion) {
        ChunkPos cp = chunk.getPos();
        int midX = cp.getMiddleBlockX();
        int midZ = cp.getMiddleBlockZ();

        // Keep Lake of Tears basins (handled by AbyssalLakeDecorator) and TF landmarks untouched.
        for (LakeOfTearsRegion lake : lakes) {
            if (lake.contains(midX, midZ)) return;
        }
        if (LegacyLandmarkPlacements.blockNearLandmarkCenter(midX, midZ, 38)) return;

        Holder<Biome> centerBiome = level.getBiome(new BlockPos(midX, seaLevel, midZ));
        ResourceLocation biomeId = centerBiome.unwrapKey().map(ResourceKey::location).orElse(null);
        Profile profile = profileForBiome(biomeId);
        if (profile == Profile.NONE) return;

        double distToFinal = Math.hypot(midX - finalRegion.centerX(), midZ - finalRegion.centerZ());
        if (profile == Profile.WHITE_CASTLE) {
            if (distToFinal < 76.0D) return;
        } else if (distToFinal < 150.0D) {
            return;
        }

        boolean checkStructures = !chunk.getAllReferences().isEmpty();
        long worldSeed = level.getSeed();
        RandomSource rng = RandomSource.create(WonderlandStructureHelper.hash2D(worldSeed, cp.x, cp.z, SALT));

        switch (profile) {
            case MAGIC_WOODS -> {
                decorateCanopyAccents(level, cp, structures, checkStructures, seaLevel, rng, 6, false);
                if (rng.nextInt(2) == 0) {
                    decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                            1, false, false, false);
                }
                decorateTreeTrunks(level, cp, structures, checkStructures, seaLevel, rng, 3, true);
                decorateFloorPatches(level, cp, structures, checkStructures, seaLevel, rng, profile, 2);
                placeSparseWoodlandAnomaly(level, cp, structures, checkStructures, seaLevel, rng);
            }
            case PAINTED_GARDEN -> {
                decorateCanopyAccents(level, cp, structures, checkStructures, seaLevel, rng, 8, true);
                if (rng.nextInt(2) == 0) {
                    decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                            1, false, false, false);
                }
                decorateTreeTrunks(level, cp, structures, checkStructures, seaLevel, rng, 2, true);
                decorateFloorPatches(level, cp, structures, checkStructures, seaLevel, rng, profile, 2);
                int roll = rng.nextInt(16);
                if (roll == 0) {
                    tryPlaceFallenTwilightLog(level, cp, structures, checkStructures, seaLevel, rng, false);
                } else if (roll == 1) {
                    tryPlaceWeatheredFlagstoneRemnant(level, cp, structures, checkStructures, seaLevel, rng);
                } else if (roll == 2) {
                    tryPlaceSubtleWardTear(level, cp, structures, checkStructures, seaLevel, rng, false);
                }
            }
            case SPORE_WOODS -> {
                if (rng.nextInt(2) == 0) {
                    decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                            1, false, true, false);
                }
                decorateTreeTrunks(level, cp, structures, checkStructures, seaLevel, rng, 2, false);
                decorateFloorPatches(level, cp, structures, checkStructures, seaLevel, rng, profile, 2);
                if (rng.nextInt(24) == 0) {
                    tryPlaceSubtleWardTear(level, cp, structures, checkStructures, seaLevel, rng, false);
                }
            }
            case TEA_WOODS -> {
                if (rng.nextInt(2) == 0) {
                    decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                            1, rng.nextBoolean(), false, true);
                }
                decorateTreeTrunks(level, cp, structures, checkStructures, seaLevel, rng, 2, false);
                decorateFloorPatches(level, cp, structures, checkStructures, seaLevel, rng, profile, 2);
                int roll = rng.nextInt(20);
                if (roll < 2) {
                    tryPlaceMossyTeaClearing(level, cp, structures, checkStructures, seaLevel, rng, true);
                } else if (roll == 2) {
                    tryPlaceFallenTwilightLog(level, cp, structures, checkStructures, seaLevel, rng, true);
                } else if (roll == 3) {
                    tryPlaceSubtleWardTear(level, cp, structures, checkStructures, seaLevel, rng, false);
                }
            }
            case STREAM_RIBBON -> {
                decorateStreamRibbon(level, cp, structures, checkStructures, seaLevel, rng);
                if (rng.nextInt(3) == 0) {
                    decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                            1, false, false, false);
                }
            }
            case SWAMP_KITCHEN -> {
                decorateStreamRibbon(level, cp, structures, checkStructures, seaLevel, rng);
                if (rng.nextInt(4) == 0) {
                    decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                            1, false, false, false);
                }
            }
            case NAMELESS_WOODS -> {
                if (rng.nextInt(3) == 0) {
                    decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                            1, true, false, false);
                }
                decorateTreeTrunks(level, cp, structures, checkStructures, seaLevel, rng, 2, false);
                decorateFloorPatches(level, cp, structures, checkStructures, seaLevel, rng, profile, 1);
            }
            case WINTERBELL_MIRROR -> {
                if (rng.nextInt(3) == 0) {
                    decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                            1, true, false, false);
                }
                decorateWinterWhispers(level, cp, structures, checkStructures, seaLevel, rng);
            }
            case BRIAR_COURT -> decorateBriarCourt(level, cp, structures, checkStructures, seaLevel, rng);
            case WHITE_CASTLE -> decorateWhiteCastleApron(level, cp, structures, checkStructures, seaLevel, rng);
            case NONE -> {
                // Unreachable
            }
        }
    }

    /**
     * Rolls at most one restrained, Twilight-Forest-native micro-anomaly in ~15% of core woodland
     * chunks so players wander through genuine Twilight woods before stumbling onto something uncanny.
     */
    private static void placeSparseWoodlandAnomaly(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                                   boolean checkStructures, int seaLevel, RandomSource rng) {
        int roll = rng.nextInt(64);
        if (roll < 4) {
            // ~6.2%: Mossy Twilight Oak fallen log with a Firefly Jar or lone 00:00 Clock Post
            tryPlaceFallenTwilightLog(level, cp, structures, checkStructures, seaLevel, rng, false);
        } else if (roll < 6) {
            // ~3.1%: Overgrown Canopy-wood 06:00 tea clearing
            tryPlaceMossyTeaClearing(level, cp, structures, checkStructures, seaLevel, rng, false);
        } else if (roll < 8) {
            // ~3.1%: Rare half-buried Ward-115 porcelain stage tear beneath torn moss
            tryPlaceSubtleWardTear(level, cp, structures, checkStructures, seaLevel, rng, false);
        } else if (roll < 10) {
            // ~3.1%: Ancient mossy stone & weathered-calcite remnant flagstone corner
            tryPlaceWeatheredFlagstoneRemnant(level, cp, structures, checkStructures, seaLevel, rng);
        }
    }

    // -------------------------------------------------------------------------
    // 1. Canopy Layer: Subtle Native Twilight Accents & Sparse Chained Lanterns
    // -------------------------------------------------------------------------

    private static void decorateCanopyAccents(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                              boolean checkStructures, int seaLevel, RandomSource rng,
                                              int attempts, boolean paintedGarden) {
        int minX = cp.getMinBlockX();
        int minZ = cp.getMinBlockZ();
        for (int i = 0; i < attempts; i++) {
            int x = minX + 1 + rng.nextInt(14);
            int z = minZ + 1 + rng.nextInt(14);
            int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
            int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (topY < seaLevel + 3 || topY <= groundY + 2) continue;

            int sampleY = rng.nextBoolean()
                    ? topY
                    : Math.max(groundY + 3, topY - rng.nextInt(Math.max(1, Math.min(5, topY - groundY - 2))));
            BlockPos pos = new BlockPos(x, sampleY, z);
            if (isBlockedByStructure(structures, checkStructures, pos)) continue;

            BlockState orig = level.getBlockState(pos);
            if (!isReplaceableCanopyLeaf(orig)) continue;

            BlockState replacement = pickCanopyAccentLeaf(rng, paintedGarden, orig);
            level.setBlock(pos, replacement, Block.UPDATE_CLIENTS);

            if (rng.nextInt(3) == 0) {
                Direction dir = Direction.Plane.HORIZONTAL.getRandomDirection(rng);
                BlockPos adj = pos.relative(dir);
                if ((adj.getX() >> 4) == cp.x && (adj.getZ() >> 4) == cp.z) {
                    BlockState adjOrig = level.getBlockState(adj);
                    if (isReplaceableCanopyLeaf(adjOrig)) {
                        level.setBlock(adj, copyLeafState(replacement, adjOrig), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    private static boolean isReplaceableCanopyLeaf(BlockState state) {
        if (!(state.getBlock() instanceof LeavesBlock)) return false;
        return !state.is(TFBlocks.DARK_LEAVES.get())
                && !state.is(TFBlocks.HARDENED_DARK_LEAVES.get())
                && !state.is(TFBlocks.RAINBOW_OAK_LEAVES.get())
                && !state.is(TFBlocks.THORN_LEAVES.get())
                && !state.is(Blocks.FLOWERING_AZALEA_LEAVES);
    }

    private static BlockState pickCanopyAccentLeaf(RandomSource rng, boolean paintedGarden, BlockState orig) {
        Block chosen;
        int roll = rng.nextInt(100);
        if (paintedGarden) {
            chosen = roll < 65 ? TFBlocks.RAINBOW_OAK_LEAVES.get() : TFBlocks.TRANSFORMATION_LEAVES.get();
        } else if (roll < 65) {
            chosen = TFBlocks.TRANSFORMATION_LEAVES.get();
        } else if (roll < 88) {
            chosen = TFBlocks.SORTING_LEAVES.get();
        } else {
            chosen = Blocks.FLOWERING_AZALEA_LEAVES;
        }
        return copyLeafState(chosen.defaultBlockState(), orig);
    }

    private static BlockState copyLeafState(BlockState target, BlockState orig) {
        BlockState out = target;
        if (out.hasProperty(LeavesBlock.DISTANCE) && orig.hasProperty(LeavesBlock.DISTANCE)) {
            out = out.setValue(LeavesBlock.DISTANCE, orig.getValue(LeavesBlock.DISTANCE));
        }
        if (out.hasProperty(LeavesBlock.PERSISTENT) && orig.hasProperty(LeavesBlock.PERSISTENT)) {
            out = out.setValue(LeavesBlock.PERSISTENT, orig.getValue(LeavesBlock.PERSISTENT));
        }
        return out;
    }

    private static void decorateCanopyHangings(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                               boolean checkStructures, int seaLevel, RandomSource rng,
                                               int maxLanterns, boolean soulLantern, boolean allowMushroomCap,
                                               boolean spookyCobwebs) {
        int minX = cp.getMinBlockX();
        int minZ = cp.getMinBlockZ();
        int lanternsPlaced = 0;
        boolean placedCobweb = false;
        List<BlockPos> placedLights = new ArrayList<>(maxLanterns + 1);

        for (int i = 0; i < 16; i++) {
            if (lanternsPlaced >= maxLanterns && (!spookyCobwebs || placedCobweb)) break;
            int x = minX + 1 + rng.nextInt(14);
            int z = minZ + 1 + rng.nextInt(14);
            int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
            if (groundY < seaLevel - 1 || topY < groundY + 5) continue;

            BlockPos canopyPos = findCanopyUnderside(level, x, z, groundY + 4, topY, allowMushroomCap);
            if (canopyPos == null) continue;
            if (isBlockedByStructure(structures, checkStructures, canopyPos)) continue;

            int clearance = measureAirDown(level, canopyPos.below(), 7);
            if (clearance < 4) continue;

            BlockState ceiling = level.getBlockState(canopyPos);
            boolean ceilingIsLeaf = ceiling.is(BlockTags.LEAVES);

            if (lanternsPlaced < maxLanterns && farFromAll(canopyPos, placedLights, 25)) {
                int chainLen = clearance >= 6 ? (1 + rng.nextInt(2)) : 1;
                if (placeHangingLantern(level, canopyPos, chainLen, soulLantern, ceilingIsLeaf)) {
                    lanternsPlaced++;
                    placedLights.add(canopyPos);
                    continue;
                }
            }

            if (spookyCobwebs && !placedCobweb && rng.nextInt(3) == 0 && farFromAll(canopyPos, placedLights, 18)) {
                if (placeCobwebDrape(level, canopyPos, Math.min(2, clearance - 2))) {
                    placedCobweb = true;
                }
            }
        }
    }

    @Nullable
    private static BlockPos findCanopyUnderside(WorldGenLevel level, int x, int z, int minY, int maxY,
                                                boolean allowMushroomCap) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(x, maxY, z);
        for (int y = minY + 1; y <= maxY; y++) {
            cursor.setY(y);
            BlockState cur = level.getBlockState(cursor);
            boolean validCeiling = cur.is(BlockTags.LEAVES)
                    || cur.is(BlockTags.LOGS)
                    || (allowMushroomCap && isGiantMushroomCap(cur));
            if (!validCeiling) continue;

            cursor.setY(y - 1);
            if (level.getBlockState(cursor).isAir()) {
                return new BlockPos(x, y, z);
            }
        }
        return null;
    }

    private static boolean isGiantMushroomCap(BlockState state) {
        return state.is(Blocks.RED_MUSHROOM_BLOCK)
                || state.is(Blocks.BROWN_MUSHROOM_BLOCK)
                || state.is(TFBlocks.HUGE_MUSHGLOOM.get());
    }

    private static int measureAirDown(WorldGenLevel level, BlockPos start, int maxCheck) {
        int count = 0;
        BlockPos.MutableBlockPos cur = start.mutable();
        for (int i = 0; i < maxCheck; i++) {
            if (level.isOutsideBuildHeight(cur) || !level.getBlockState(cur).isAir()) break;
            count++;
            cur.move(Direction.DOWN);
        }
        return count;
    }

    private static boolean hasCanopySupportNeighbors(WorldGenLevel level, BlockPos pos) {
        BlockState above = level.getBlockState(pos.above());
        if (!above.is(BlockTags.LEAVES) && !above.is(BlockTags.LOGS) && !isGiantMushroomCap(above)) {
            return false;
        }
        int horizNeighbors = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState s = level.getBlockState(pos.relative(d));
            if (s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || isGiantMushroomCap(s)) {
                horizNeighbors++;
            }
        }
        return horizNeighbors >= 2;
    }

    private static boolean placeHangingLantern(WorldGenLevel level, BlockPos canopyPos, int chainLen,
                                               boolean soulLantern, boolean ceilingIsLeaf) {
        if (ceilingIsLeaf && !hasCanopySupportNeighbors(level, canopyPos)) return false;

        if (ceilingIsLeaf) {
            BlockState peg = soulLantern
                    ? Blocks.DARK_OAK_FENCE.defaultBlockState()
                    : TFBlocks.CANOPY_FENCE.get().defaultBlockState();
            level.setBlock(canopyPos, peg, Block.UPDATE_CLIENTS);
        }

        BlockState chain = Blocks.CHAIN.defaultBlockState().setValue(ChainBlock.AXIS, Direction.Axis.Y);
        BlockPos cur = canopyPos.below();
        for (int i = 0; i < chainLen; i++) {
            if (!level.getBlockState(cur).isAir()) return false;
            level.setBlock(cur, chain, Block.UPDATE_CLIENTS);
            cur = cur.below();
        }
        BlockState lantern = (soulLantern ? Blocks.SOUL_LANTERN : Blocks.LANTERN).defaultBlockState()
                .setValue(LanternBlock.HANGING, true);
        if (!level.getBlockState(cur).isAir() || !lantern.canSurvive(level, cur)) return false;
        level.setBlock(cur, lantern, Block.UPDATE_CLIENTS);
        return true;
    }

    private static boolean placeCobwebDrape(WorldGenLevel level, BlockPos canopyPos, int length) {
        for (int dy = 1; dy <= length; dy++) {
            BlockPos p = canopyPos.below(dy);
            if (!level.getBlockState(p).isAir()) break;
            level.setBlock(p, Blocks.COBWEB.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        return true;
    }

    // -------------------------------------------------------------------------
    // 2. Midground Layer: Native Twilight Roots, Bark Lichen & Fireflies
    // -------------------------------------------------------------------------

    private static void decorateTreeTrunks(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                           boolean checkStructures, int seaLevel, RandomSource rng,
                                           int maxTrunks, boolean allowFirefly) {
        int minX = cp.getMinBlockX();
        int minZ = cp.getMinBlockZ();
        int dressed = 0;
        boolean placedFirefly = false;

        for (int attempt = 0; attempt < 20 && dressed < maxTrunks; attempt++) {
            int x = minX + 2 + rng.nextInt(12);
            int z = minZ + 2 + rng.nextInt(12);
            int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (groundY < seaLevel) continue;

            BlockPos trunkPos = findTrunkBase(level, x, z, groundY);
            if (trunkPos == null) continue;
            if (isBlockedByStructure(structures, checkStructures, trunkPos)) continue;
            dressed++;

            // A) Native Twilight root collars with rare tucked-away Wonderland hints
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (rng.nextInt(3) != 0) continue;
                BlockPos side = trunkPos.relative(d);
                if (!level.getBlockState(side).isAir() && !level.getBlockState(side).canBeReplaced()) continue;
                BlockState floor = level.getBlockState(side.below());
                if (!isNaturalSoil(floor)) continue;

                int pick = rng.nextInt(18);
                BlockState collar;
                if (pick < 4) {
                    collar = Blocks.MOSS_CARPET.defaultBlockState();
                } else if (pick < 7) {
                    collar = TFBlocks.MUSHGLOOM.get().defaultBlockState();
                } else if (pick < 10) {
                    collar = TFBlocks.CLOVER_PATCH.get().defaultBlockState();
                } else if (pick < 14) {
                    collar = TFBlocks.FALLEN_LEAVES.get().defaultBlockState()
                            .setValue(FallenLeavesBlock.LAYERS, 1 + rng.nextInt(2));
                } else if (pick == 14) {
                    collar = WonderlandDecorContent.PAINTED_ROSE.get().defaultBlockState();
                } else if (pick == 15) {
                    placeScatteredPages(level, side, rng);
                    continue;
                } else {
                    collar = TFBlocks.FIDDLEHEAD.get().defaultBlockState();
                }
                placeIfSurvives(level, side, collar);
            }

            // B) Subtle Glow Lichen clinging to bark
            if (rng.nextInt(3) == 0) {
                Direction face = Direction.Plane.HORIZONTAL.getRandomDirection(rng);
                BlockPos bark = trunkPos.above(1 + rng.nextInt(3));
                if (level.getBlockState(bark).is(BlockTags.LOGS)) {
                    BlockPos attach = bark.relative(face);
                    if (level.getBlockState(attach).isAir()) {
                        BlockState lichen = Blocks.GLOW_LICHEN.defaultBlockState()
                                .setValue(MultifaceBlock.getFaceProperty(face.getOpposite()), true);
                        placeIfSurvives(level, attach, lichen);
                    }
                }
            }

            // C) Signature Twilight Forest Firefly on natural bark (capped to 1 per chunk)
            if (allowFirefly && !placedFirefly && rng.nextInt(5) == 0) {
                Direction face = Direction.Plane.HORIZONTAL.getRandomDirection(rng);
                BlockPos bark = trunkPos.above(2 + rng.nextInt(2));
                if (level.getBlockState(bark).is(BlockTags.LOGS)) {
                    BlockPos attach = bark.relative(face);
                    BlockState firefly = TFBlocks.FIREFLY.get().defaultBlockState()
                            .setValue(CritterBlock.FACING, face);
                    if (level.getBlockState(attach).isAir() && firefly.canSurvive(level, attach)) {
                        level.setBlock(attach, firefly, Block.UPDATE_CLIENTS);
                        placedFirefly = true;
                    }
                }
            }
        }
    }

    @Nullable
    private static BlockPos findTrunkBase(WorldGenLevel level, int x, int z, int topSolidY) {
        for (int y = topSolidY; y >= topSolidY - 8; y--) {
            BlockPos p = new BlockPos(x, y, z);
            BlockState s = level.getBlockState(p);
            if (!s.is(BlockTags.LOGS) && !s.is(Blocks.MUSHROOM_STEM) && !s.is(TFBlocks.HUGE_MUSHGLOOM_STEM.get())) {
                continue;
            }
            if (isNaturalSoil(level.getBlockState(p.below()))) {
                return p;
            }
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // 3. Restrained Woodland Floor Dressing
    // -------------------------------------------------------------------------

    private static void decorateFloorPatches(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                             boolean checkStructures, int seaLevel, RandomSource rng,
                                             Profile profile, int patchCount) {
        int minX = cp.getMinBlockX();
        int minZ = cp.getMinBlockZ();
        for (int p = 0; p < patchCount; p++) {
            int cx = minX + 3 + rng.nextInt(10);
            int cz = minZ + 3 + rng.nextInt(10);
            int centerY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
            if (centerY < seaLevel) continue;
            BlockPos centerPos = new BlockPos(cx, centerY, cz);
            if (isBlockedByStructure(structures, checkStructures, centerPos)) continue;

            int radius = 2;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx * dx + dz * dz > 5) continue;
                    int x = cx + dx;
                    int z = cz + dz;
                    if ((x >> 4) != cp.x || (z >> 4) != cp.z) continue;

                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    if (y < seaLevel || Math.abs(y - centerY) > 2) continue;

                    BlockPos groundPos = new BlockPos(x, y - 1, z);
                    BlockPos abovePos = new BlockPos(x, y, z);
                    BlockState soil = level.getBlockState(groundPos);
                    if (!isNaturalSoil(soil)) continue;
                    BlockState above = level.getBlockState(abovePos);
                    if (!isReplaceableFloorCover(above)) continue;

                    if (rng.nextInt(4) == 0 && (soil.is(Blocks.GRASS_BLOCK) || soil.is(Blocks.DIRT))) {
                        level.setBlock(groundPos, pickEnrichedSoil(profile, rng), Block.UPDATE_CLIENTS);
                    }

                    if (rng.nextInt(100) < floraChance(profile)) {
                        placeBiomeFlora(level, abovePos, profile, rng);
                    }
                }
            }
        }
    }

    private static BlockState pickEnrichedSoil(Profile profile, RandomSource rng) {
        return switch (profile) {
            case SPORE_WOODS, TEA_WOODS, NAMELESS_WOODS -> rng.nextBoolean()
                    ? Blocks.PODZOL.defaultBlockState()
                    : Blocks.COARSE_DIRT.defaultBlockState();
            default -> switch (rng.nextInt(3)) {
                case 0 -> Blocks.MOSS_BLOCK.defaultBlockState();
                case 1 -> Blocks.PODZOL.defaultBlockState();
                default -> Blocks.ROOTED_DIRT.defaultBlockState();
            };
        };
    }

    private static int floraChance(Profile profile) {
        return switch (profile) {
            case PAINTED_GARDEN -> 32;
            case MAGIC_WOODS -> 22;
            case SPORE_WOODS -> 24;
            case TEA_WOODS -> 20;
            case NAMELESS_WOODS -> 14;
            default -> 18;
        };
    }

    private static void placeBiomeFlora(WorldGenLevel level, BlockPos pos, Profile profile, RandomSource rng) {
        switch (profile) {
            case MAGIC_WOODS -> {
                int r = rng.nextInt(100);
                if (r < 5) {
                    placeScatteredPages(level, pos, rng);
                    return;
                }
                BlockState state;
                if (r < 14) {
                    state = WonderlandDecorContent.PAINTED_ROSE.get().defaultBlockState();
                } else if (r < 34) {
                    state = TFBlocks.MUSHGLOOM.get().defaultBlockState();
                } else if (r < 52) {
                    state = TFBlocks.CLOVER_PATCH.get().defaultBlockState();
                } else if (r < 68) {
                    state = TFBlocks.FALLEN_LEAVES.get().defaultBlockState()
                            .setValue(FallenLeavesBlock.LAYERS, 1 + rng.nextInt(2));
                } else if (r < 80) {
                    state = Blocks.LILY_OF_THE_VALLEY.defaultBlockState();
                } else if (r < 90) {
                    state = TFBlocks.FIDDLEHEAD.get().defaultBlockState();
                } else {
                    state = Blocks.BLUE_ORCHID.defaultBlockState();
                }
                placeIfSurvives(level, pos, state);
            }
            case PAINTED_GARDEN -> {
                int r = rng.nextInt(100);
                if (r < 6 && level.getBlockState(pos.above()).isAir()
                        && Blocks.ROSE_BUSH.defaultBlockState().canSurvive(level, pos)) {
                    DoublePlantBlock.placeAt(level, Blocks.ROSE_BUSH.defaultBlockState(), pos, Block.UPDATE_CLIENTS);
                    return;
                }
                if (r < 11) {
                    placeScatteredPages(level, pos, rng);
                    return;
                }
                BlockState state;
                if (r < 38) {
                    state = WonderlandDecorContent.PAINTED_ROSE.get().defaultBlockState();
                } else if (r < 60) {
                    state = Blocks.LILY_OF_THE_VALLEY.defaultBlockState();
                } else if (r < 76) {
                    state = Blocks.WHITE_TULIP.defaultBlockState();
                } else if (r < 90) {
                    state = TFBlocks.CLOVER_PATCH.get().defaultBlockState();
                } else {
                    state = Blocks.POPPY.defaultBlockState();
                }
                placeIfSurvives(level, pos, state);
            }
            case SPORE_WOODS -> {
                int r = rng.nextInt(100);
                if (r < 6) {
                    placeScatteredPages(level, pos, rng);
                    return;
                }
                BlockState state;
                if (r < 62) {
                    state = TFBlocks.MUSHGLOOM.get().defaultBlockState();
                } else if (r < 82) {
                    state = TFBlocks.MOSS_PATCH.get().defaultBlockState();
                } else {
                    state = Blocks.MOSS_CARPET.defaultBlockState();
                }
                placeIfSurvives(level, pos, state);
            }
            case TEA_WOODS -> {
                int r = rng.nextInt(100);
                if (r < 8) {
                    BlockState candles = Blocks.WHITE_CANDLE.defaultBlockState()
                            .setValue(CandleBlock.CANDLES, 1 + rng.nextInt(2))
                            .setValue(CandleBlock.LIT, true);
                    placeIfSurvives(level, pos, candles);
                    return;
                }
                if (r < 16) {
                    placeScatteredPages(level, pos, rng);
                    return;
                }
                BlockState state;
                if (r < 30) {
                    state = WonderlandDecorContent.PAINTED_ROSE.get().defaultBlockState();
                } else if (r < 44) {
                    state = Blocks.WITHER_ROSE.defaultBlockState();
                } else if (r < 78) {
                    state = TFBlocks.FALLEN_LEAVES.get().defaultBlockState()
                            .setValue(FallenLeavesBlock.LAYERS, 1 + rng.nextInt(2));
                } else {
                    state = Blocks.LILY_OF_THE_VALLEY.defaultBlockState();
                }
                placeIfSurvives(level, pos, state);
            }
            case NAMELESS_WOODS -> {
                int r = rng.nextInt(12);
                if (r == 0) {
                    placeScatteredPages(level, pos, rng);
                } else {
                    BlockState state = r < 5
                            ? TFBlocks.MUSHGLOOM.get().defaultBlockState()
                            : TFBlocks.FALLEN_LEAVES.get().defaultBlockState();
                    placeIfSurvives(level, pos, state);
                }
            }
            default -> {
                // No-op
            }
        }
    }

    private static void decorateStreamRibbon(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                             boolean checkStructures, int seaLevel, RandomSource rng) {
        int minX = cp.getMinBlockX();
        int minZ = cp.getMinBlockZ();
        boolean placedPage = false;
        for (int i = 0; i < 8; i++) {
            int x = minX + 1 + rng.nextInt(14);
            int z = minZ + 1 + rng.nextInt(14);
            BlockPos waterPos = new BlockPos(x, seaLevel - 1, z);
            BlockPos surfacePos = new BlockPos(x, seaLevel, z);
            if (isBlockedByStructure(structures, checkStructures, surfacePos)) continue;

            if (level.getFluidState(waterPos).is(FluidTags.WATER) && level.getBlockState(surfacePos).isAir()) {
                if (rng.nextInt(4) == 0) {
                    placeIfSurvives(level, surfacePos, Blocks.LILY_PAD.defaultBlockState());
                }
            } else if (level.getBlockState(surfacePos).isAir() && isNaturalSoil(level.getBlockState(waterPos))) {
                boolean nearWater = false;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    if (level.getFluidState(waterPos.relative(d)).is(FluidTags.WATER)) {
                        nearWater = true;
                        break;
                    }
                }
                if (nearWater) {
                    int pick = rng.nextInt(6);
                    if (pick == 0 && !placedPage) {
                        placeScatteredPages(level, surfacePos, rng);
                        placedPage = true;
                    } else if (pick == 1) {
                        placeIfSurvives(level, surfacePos, WonderlandDecorContent.PAINTED_ROSE.get().defaultBlockState());
                    } else if (pick < 4) {
                        placeIfSurvives(level, surfacePos, TFBlocks.MUSHGLOOM.get().defaultBlockState());
                    } else {
                        placeIfSurvives(level, surfacePos, Blocks.BLUE_ORCHID.defaultBlockState());
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 4. Sparse, Twilight-Native Micro-Anomalies (Single-Chunk Safe)
    // -------------------------------------------------------------------------

    /**
     * Places a 3–4 block mossy Twilight Oak fallen log crowned with a Twilight Firefly Jar or a
     * lone 00:00 Clock Post, with a single painted rose or damp page tucked at its roots.
     */
    private static void tryPlaceFallenTwilightLog(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                                  boolean checkStructures, int seaLevel, RandomSource rng,
                                                  boolean spooky) {
        boolean alongX = rng.nextBoolean();
        int len = 3 + rng.nextInt(2);
        int startX = cp.getMinBlockX() + 4 + rng.nextInt(6);
        int startZ = cp.getMinBlockZ() + 4 + rng.nextInt(6);
        int baseY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, startX, startZ);
        if (baseY < seaLevel) return;

        for (int i = 0; i < len; i++) {
            int x = startX + (alongX ? i : 0);
            int z = startZ + (alongX ? 0 : i);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (y != baseY) return;
            BlockPos p = new BlockPos(x, y, z);
            if (isBlockedByStructure(structures, checkStructures, p)) return;
            if (!isNaturalSoil(level.getBlockState(p.below()))) return;
            if (!isReplaceableFloorCover(level.getBlockState(p)) || !level.getBlockState(p.above()).isAir()) return;
        }

        BlockState log = (spooky ? TFBlocks.DARK_LOG.get() : TFBlocks.TWILIGHT_OAK_LOG.get()).defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
        int lampIndex = 1 + rng.nextInt(Math.max(1, len - 2));
        for (int i = 0; i < len; i++) {
            int x = startX + (alongX ? i : 0);
            int z = startZ + (alongX ? 0 : i);
            BlockPos p = new BlockPos(x, baseY, z);
            level.setBlock(p, log, Block.UPDATE_CLIENTS);
            if (i == lampIndex) {
                BlockState crown = rng.nextInt(3) == 0
                        ? WonderlandDecorContent.ZERO_CLOCK_POST.get().defaultBlockState()
                                .setValue(ZeroClockPostBlock.FACING, alongX ? Direction.SOUTH : Direction.EAST)
                        : TFBlocks.FIREFLY_JAR.get().defaultBlockState();
                level.setBlock(p.above(), crown, Block.UPDATE_CLIENTS);
            } else if (rng.nextBoolean()) {
                placeIfSurvives(level, p.above(), Blocks.MOSS_CARPET.defaultBlockState());
            }
        }

        // Single subtle storytelling clue nestled beside the log
        Direction side = alongX ? (rng.nextBoolean() ? Direction.NORTH : Direction.SOUTH)
                : (rng.nextBoolean() ? Direction.EAST : Direction.WEST);
        BlockPos flank = new BlockPos(startX + (alongX ? 1 : 0), baseY, startZ + (alongX ? 0 : 1)).relative(side);
        if ((flank.getX() >> 4) == cp.x && (flank.getZ() >> 4) == cp.z
                && isNaturalSoil(level.getBlockState(flank.below()))
                && isReplaceableFloorCover(level.getBlockState(flank))) {
            if (rng.nextBoolean()) {
                placeScatteredPages(level, flank, rng);
            } else {
                placeIfSurvives(level, flank, WonderlandDecorContent.PAINTED_ROSE.get().defaultBlockState());
            }
        }
    }

    /**
     * Places an intimate, overgrown 06:00 tea clearing built entirely from native Twilight Forest
     * Canopy timber, moss, and podzol—blending naturally into the twilight woods until noticed.
     */
    private static void tryPlaceMossyTeaClearing(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                                 boolean checkStructures, int seaLevel, RandomSource rng,
                                                 boolean spooky) {
        int cx = cp.getMinBlockX() + 5 + rng.nextInt(6);
        int cz = cp.getMinBlockZ() + 5 + rng.nextInt(6);
        int baseY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
        if (baseY < seaLevel) return;

        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) + Math.abs(dz) > 2) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx + dx, cz + dz);
                if (y != baseY) return;
                BlockPos p = new BlockPos(cx + dx, baseY, cz + dz);
                if (isBlockedByStructure(structures, checkStructures, p)) return;
                if (!isNaturalSoil(level.getBlockState(p.below()))) return;
                if (!isReplaceableFloorCover(level.getBlockState(p)) || !level.getBlockState(p.above()).isAir()) return;
            }
        }

        // Soft podzol & moss floor beneath the table
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) + Math.abs(dz) > 2) continue;
                BlockPos floor = new BlockPos(cx + dx, baseY - 1, cz + dz);
                level.setBlock(floor, ((dx + dz) & 1) == 0
                        ? Blocks.PODZOL.defaultBlockState()
                        : Blocks.MOSS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                level.setBlock(floor.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }

        // Small single-post Canopy timber table + mossy slab stools (native Twilight materials)
        BlockPos center = new BlockPos(cx, baseY, cz);
        level.setBlock(center, TFBlocks.CANOPY_FENCE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(center.above(), Blocks.MOSS_CARPET.defaultBlockState(), Block.UPDATE_CLIENTS);

        boolean alongX = rng.nextBoolean();
        BlockPos stoolA = alongX ? center.west() : center.north();
        BlockPos stoolB = alongX ? center.east() : center.south();
        level.setBlock(stoolA, TFBlocks.CANOPY_SLAB.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(stoolB, TFBlocks.CANOPY_SLAB.get().defaultBlockState(), Block.UPDATE_CLIENTS);

        // One Twilight stump holding white candles, Firefly Jar, or a quiet 00:00 Clock Post
        BlockPos stumpPos = alongX ? center.north() : center.east();
        level.setBlock(stumpPos, TFBlocks.CANOPY_LOG.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        BlockState topProp;
        if (spooky) {
            topProp = Blocks.WHITE_CANDLE.defaultBlockState()
                    .setValue(CandleBlock.CANDLES, 2).setValue(CandleBlock.LIT, true);
        } else if (rng.nextInt(3) == 0) {
            topProp = WonderlandDecorContent.ZERO_CLOCK_POST.get().defaultBlockState()
                    .setValue(ZeroClockPostBlock.FACING, alongX ? Direction.SOUTH : Direction.WEST);
        } else {
            topProp = TFBlocks.FIREFLY_JAR.get().defaultBlockState();
        }
        placeIfSurvives(level, stumpPos.above(), topProp);

        BlockPos pagePos = alongX ? center.south() : center.west();
        placeScatteredPages(level, pagePos, rng);
        BlockPos rosePos = stoolA.relative(alongX ? Direction.SOUTH : Direction.WEST);
        if ((rosePos.getX() >> 4) == cp.x && (rosePos.getZ() >> 4) == cp.z
                && isNaturalSoil(level.getBlockState(rosePos.below()))
                && isReplaceableFloorCover(level.getBlockState(rosePos))) {
            placeIfSurvives(level, rosePos, (spooky ? Blocks.WITHER_ROSE : WonderlandDecorContent.PAINTED_ROSE.get())
                    .defaultBlockState());
        }
    }

    /**
     * Tears open a small, half-overgrown 2×2 to 3×3 seam in the forest moss exposing sterile
     * Ward-115 porcelain tiles and a single {@code ward_drain_grate}—quiet and rare so discovering
     * it feels like catching the painted woodland canvas peeling back.
     */
    private static void tryPlaceSubtleWardTear(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                               boolean checkStructures, int seaLevel, RandomSource rng,
                                               boolean onPlateau) {
        int cx = cp.getMinBlockX() + 5 + rng.nextInt(6);
        int cz = cp.getMinBlockZ() + 5 + rng.nextInt(6);
        int centerY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
        if (centerY < seaLevel) return;

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx + dx, cz + dz);
                if (y < seaLevel || Math.abs(y - centerY) > 1) return;
                BlockPos sample = new BlockPos(cx + dx, y, cz + dz);
                if (isBlockedByStructure(structures, checkStructures, sample)) return;
                BlockState floor = level.getBlockState(sample.below());
                if (!onPlateau && !isNaturalSoil(floor)) return;
                if (onPlateau && !isPlateauGround(floor)) return;
            }
        }

        BlockState wardTile = WonderlandDecorContent.WARD_TILE.get().defaultBlockState();
        BlockState drain = WonderlandLakeContent.WARD_DRAIN_GRATE.get().defaultBlockState();
        boolean placedPage = false;

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int x = cx + dx;
                int z = cz + dz;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (Math.abs(y - centerY) > 1) continue;

                BlockPos floorPos = new BlockPos(x, y - 1, z);
                BlockPos topPos = new BlockPos(x, y, z);
                if (!isReplaceableFloorCover(level.getBlockState(topPos))) continue;

                if (dx == 0 && dz == 0) {
                    level.setBlock(floorPos, drain, Block.UPDATE_CLIENTS);
                    level.setBlock(topPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                } else if (Math.abs(dx) + Math.abs(dz) == 1 || rng.nextInt(3) == 0) {
                    level.setBlock(floorPos, wardTile, Block.UPDATE_CLIENTS);
                    level.setBlock(topPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    if (!placedPage && rng.nextInt(3) == 0) {
                        placeScatteredPages(level, topPos, rng);
                        placedPage = true;
                    } else if (!onPlateau && Math.abs(dx) + Math.abs(dz) == 2 && rng.nextBoolean()) {
                        // Half-cover outer corner tile with moss carpet so the forest looks peeled back
                        placeIfSurvives(level, topPos, Blocks.MOSS_CARPET.defaultBlockState());
                    }
                } else if (!onPlateau) {
                    level.setBlock(floorPos, Blocks.PODZOL.defaultBlockState(), Block.UPDATE_CLIENTS);
                    if (rng.nextInt(3) == 0) {
                        placeIfSurvives(level, topPos, TFBlocks.FALLEN_LEAVES.get().defaultBlockState());
                    }
                }
            }
        }
    }

    /**
     * Places a small, moss-swallowed 3×3 remnant of weathered Twilight stone bricks and muted
     * calcite checkerboard tiles—suggesting a sunken courtyard swallowed by the forest rather
     * than a bright quartz road grid.
     */
    private static void tryPlaceWeatheredFlagstoneRemnant(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                                          boolean checkStructures, int seaLevel, RandomSource rng) {
        int cx = cp.getMinBlockX() + 5 + rng.nextInt(6);
        int cz = cp.getMinBlockZ() + 5 + rng.nextInt(6);
        int centerY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
        if (centerY < seaLevel) return;

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx + dx, cz + dz);
                if (y < seaLevel || Math.abs(y - centerY) > 1) return;
                BlockPos sample = new BlockPos(cx + dx, y, cz + dz);
                if (isBlockedByStructure(structures, checkStructures, sample)) return;
                if (!isNaturalSoil(level.getBlockState(sample.below()))) return;
            }
        }

        boolean placedPost = false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (Math.abs(dx) == 1 && Math.abs(dz) == 1 && rng.nextBoolean()) continue;
                int x = cx + dx;
                int z = cz + dz;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (Math.abs(y - centerY) > 1) continue;

                BlockPos floorPos = new BlockPos(x, y - 1, z);
                BlockPos topPos = new BlockPos(x, y, z);
                if (!isReplaceableFloorCover(level.getBlockState(topPos))) continue;

                boolean light = ((dx + dz) & 1) == 0;
                BlockState tile = light
                        ? (rng.nextInt(3) == 0 ? Blocks.MOSSY_STONE_BRICKS : Blocks.CALCITE).defaultBlockState()
                        : (rng.nextBoolean() ? Blocks.MOSSY_COBBLESTONE : Blocks.DEEPSLATE_TILES).defaultBlockState();
                level.setBlock(floorPos, tile, Block.UPDATE_CLIENTS);
                level.setBlock(topPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);

                if (dx == 0 && dz == 0 && !placedPost && rng.nextInt(2) == 0 && level.getBlockState(topPos.above()).isAir()) {
                    BlockState post = WonderlandDecorContent.ZERO_CLOCK_POST.get().defaultBlockState()
                            .setValue(ZeroClockPostBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(rng));
                    placeIfSurvives(level, topPos, post);
                    placedPost = true;
                } else if (rng.nextInt(4) == 0) {
                    placeIfSurvives(level, topPos, Blocks.MOSS_CARPET.defaultBlockState());
                } else if (rng.nextInt(6) == 0) {
                    placeScatteredPages(level, topPos, rng);
                }
            }
        }
    }

    private static void decorateWinterWhispers(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                               boolean checkStructures, int seaLevel, RandomSource rng) {
        if (rng.nextInt(5) != 0) return;
        int x = cp.getMinBlockX() + 4 + rng.nextInt(8);
        int z = cp.getMinBlockZ() + 4 + rng.nextInt(8);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (y < seaLevel) return;
        BlockPos pos = new BlockPos(x, y, z);
        if (isBlockedByStructure(structures, checkStructures, pos)) return;
        if (!isSnowyGround(level.getBlockState(pos.below()))) return;
        if (!level.getBlockState(pos).isAir() && !level.getBlockState(pos).is(Blocks.SNOW)) return;

        if (rng.nextBoolean()) {
            placeScatteredPages(level, pos, rng);
        } else {
            BlockState candles = Blocks.WHITE_CANDLE.defaultBlockState()
                    .setValue(CandleBlock.CANDLES, 1 + rng.nextInt(2)).setValue(CandleBlock.LIT, true);
            placeIfSurvives(level, pos, candles);
        }
    }

    private static void decorateBriarCourt(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                           boolean checkStructures, int seaLevel, RandomSource rng) {
        if (rng.nextInt(3) != 0) return;
        int x = cp.getMinBlockX() + 3 + rng.nextInt(10);
        int z = cp.getMinBlockZ() + 3 + rng.nextInt(10);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (y < seaLevel) return;
        BlockPos pos = new BlockPos(x, y, z);
        if (isBlockedByStructure(structures, checkStructures, pos)) return;
        if (!level.getBlockState(pos).isAir()) return;

        BlockState ground = level.getBlockState(pos.below());
        if (isNaturalSoil(ground) || ground.is(TFBlocks.WEATHERED_DEADROCK.get())
                || ground.is(TFBlocks.CRACKED_DEADROCK.get())) {
            int r = rng.nextInt(6);
            if (r < 3) {
                placeScatteredPages(level, pos, rng);
            } else if (r < 5 && isNaturalSoil(ground)) {
                placeIfSurvives(level, pos, WonderlandDecorContent.PAINTED_ROSE.get().defaultBlockState());
            } else if (level.getBlockState(pos.above()).isAir()) {
                BlockState post = WonderlandDecorContent.ZERO_CLOCK_POST.get().defaultBlockState()
                        .setValue(ZeroClockPostBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(rng));
                placeIfSurvives(level, pos, post);
            }
        }
    }

    private static void decorateWhiteCastleApron(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                                 boolean checkStructures, int seaLevel, RandomSource rng) {
        if (rng.nextInt(5) == 0) {
            tryPlaceSubtleWardTear(level, cp, structures, checkStructures, seaLevel, rng, true);
        }

        int minX = cp.getMinBlockX();
        int minZ = cp.getMinBlockZ();
        for (int i = 0; i < 3; i++) {
            int x = minX + 2 + rng.nextInt(12);
            int z = minZ + 2 + rng.nextInt(12);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (y < seaLevel) continue;
            BlockPos pos = new BlockPos(x, y, z);
            if (isBlockedByStructure(structures, checkStructures, pos)) continue;
            if (!level.getBlockState(pos).isAir()) continue;
            BlockState ground = level.getBlockState(pos.below());
            if (!isPlateauGround(ground)) continue;

            int r = rng.nextInt(8);
            if (r < 3) {
                placeScatteredPages(level, pos, rng);
            } else if (r < 5) {
                BlockState candles = Blocks.WHITE_CANDLE.defaultBlockState()
                        .setValue(CandleBlock.CANDLES, 1 + rng.nextInt(2)).setValue(CandleBlock.LIT, true);
                placeIfSurvives(level, pos, candles);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static void placeScatteredPages(WorldGenLevel level, BlockPos pos, RandomSource rng) {
        BlockState pages = WonderlandDecorContent.SCATTERED_PAGES.get().defaultBlockState()
                .setValue(ScatteredPagesBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(rng));
        placeIfSurvives(level, pos, pages);
    }

    private static boolean isBlockedByStructure(StructureManager structures, boolean checkStructures, BlockPos pos) {
        return checkStructures && structures.hasAnyStructureAt(pos);
    }

    private static boolean isNaturalSoil(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK)
                || state.is(Blocks.DIRT)
                || state.is(Blocks.PODZOL)
                || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.ROOTED_DIRT)
                || state.is(Blocks.MOSS_BLOCK)
                || state.is(Blocks.MYCELIUM);
    }

    private static boolean isSnowyGround(BlockState state) {
        return state.is(Blocks.SNOW_BLOCK)
                || state.is(Blocks.GRASS_BLOCK)
                || state.is(Blocks.DIRT)
                || state.is(Blocks.PACKED_ICE)
                || state.is(Blocks.ICE);
    }

    private static boolean isPlateauGround(BlockState state) {
        return isNaturalSoil(state)
                || state.is(TFBlocks.DEADROCK.get())
                || state.is(TFBlocks.CRACKED_DEADROCK.get())
                || state.is(TFBlocks.WEATHERED_DEADROCK.get())
                || state.is(Blocks.STONE);
    }

    private static boolean isReplaceableFloorCover(BlockState state) {
        return state.isAir()
                || state.is(Blocks.GRASS)
                || state.is(Blocks.FERN)
                || state.is(TFBlocks.FALLEN_LEAVES.get());
    }

    private static boolean farFromAll(BlockPos candidate, List<BlockPos> existing, int minDistSq) {
        for (BlockPos p : existing) {
            int dx = candidate.getX() - p.getX();
            int dz = candidate.getZ() - p.getZ();
            if (dx * dx + dz * dz < minDistSq) return false;
        }
        return true;
    }

    private static void placeIfSurvives(WorldGenLevel level, BlockPos pos, BlockState state) {
        if (state.canSurvive(level, pos)) {
            level.setBlock(pos, state, Block.UPDATE_CLIENTS);
        }
    }

    private WonderlandForestDecorator() {}
}
