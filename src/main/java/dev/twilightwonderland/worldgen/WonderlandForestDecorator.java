package dev.twilightwonderland.worldgen;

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
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.PinkPetalsBlock;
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
 * Post-decoration Magic Forest dressing for Wonderland's land biomes.
 *
 * <p>Runs strictly AFTER native Twilight Forest biome decoration with deterministic per-chunk
 * seeded RNG so upstream TF decoration indices, landmarks, and {@code ForkLevel} isolation
 * remain 100% deterministic and intact.
 *
 * <p>Adds three vertical layers of visual depth matching Wonderland's storybook aesthetic:
 * <ol>
 *   <li><b>Canopy Layer</b>: Hanging warm lanterns on timber pegs &amp; chains, moss-embedded Spore
 *       Blossoms, glowing Cave Vine curtains, and subtle blossom/rainbow canopy highlights.</li>
 *   <li><b>Midground Trunk Layer</b>: Mossy root collars, bioluminescent Glow Lichen bark veining,
 *       and rare Fireflies on natural trunks.</li>
 *   <li><b>Forest Floor &amp; Micro-Glades</b>: Bioluminescent Mushglooms, pink petals, woodland
 *       wildflowers, biome-themed accents (Painted Garden roses, Spore Woods amethyst, Tea Woods
 *       candles, Stream lily pads), plus Fairy Rings and Mossy Fallen Lantern Logs.</li>
 * </ol>
 */
public final class WonderlandForestDecorator {
    private static final long SALT = 0x4D41474943464F52L;

    public enum Profile {
        /** Core enchanted woodlands (Forest, Dense Forest, Firefly Forest, Clearing, Oak Savannah). */
        MAGIC_WOODS,
        /** Enchanted Forest ("油彩花园"): rainbow canopy + red/white painted rose beds. */
        PAINTED_GARDEN,
        /** Mushroom Forests ("水烟孢子林"): cap-hung lanterns, mushglooms, amethyst & spore knots. */
        SPORE_WOODS,
        /** Spooky Forest ("六点钟茶席林"): cobweb drapery, hanging lanterns, white candles & wither roses. */
        TEA_WOODS,
        /** Winding streams & small lakes: lily pads, shore mushglooms, overhanging glowing vines. */
        STREAM_RIBBON,
        /** Swamp / Fire Swamp: restrained moody lily pads & dim hanging glow. */
        SWAMP_KITCHEN,
        /** Dark Forest ("无名黑林"): restrained soul-lantern waypoints & faint floor mushglooms only. */
        NAMELESS_WOODS,
        /** Snowy Forest ("冬铃镜原"): frosty hanging soul lanterns & crystalline amethyst outcrops. */
        WINTERBELL_MIRROR,
        /** Highlands, Thornlands, Final Plateau, Glacier, Lake of Tears, Underground: untouched. */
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
            tf("dark_forest", Profile.NAMELESS_WOODS),
            tf("dark_forest_center", Profile.NAMELESS_WOODS),
            tf("snowy_forest", Profile.WINTERBELL_MIRROR)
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
        if (Math.hypot(midX - finalRegion.centerX(), midZ - finalRegion.centerZ()) < 160.0D) return;

        Holder<Biome> centerBiome = level.getBiome(new BlockPos(midX, seaLevel, midZ));
        ResourceLocation biomeId = centerBiome.unwrapKey().map(ResourceKey::location).orElse(null);
        Profile profile = profileForBiome(biomeId);
        if (profile == Profile.NONE) return;

        boolean checkStructures = !chunk.getAllReferences().isEmpty();
        RandomSource rng = RandomSource.create(WonderlandStructureHelper.hash2D(level.getSeed(), cp.x, cp.z, SALT));

        switch (profile) {
            case MAGIC_WOODS -> {
                decorateCanopyBlossoms(level, cp, structures, checkStructures, seaLevel, rng, 42, false);
                decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                        3 + rng.nextInt(2), 1 + rng.nextInt(2), 2 + rng.nextInt(2), false, false, false);
                decorateTreeTrunks(level, cp, structures, checkStructures, seaLevel, rng, 4, true);
                decorateFloorPatches(level, cp, structures, checkStructures, seaLevel, rng, profile, 3);
                if (rng.nextInt(5) == 0) {
                    tryPlaceFairyRing(level, cp, structures, checkStructures, seaLevel, rng, false);
                } else if (rng.nextInt(6) == 0) {
                    tryPlaceFallenLanternLog(level, cp, structures, checkStructures, seaLevel, rng, false);
                }
            }
            case PAINTED_GARDEN -> {
                decorateCanopyBlossoms(level, cp, structures, checkStructures, seaLevel, rng, 14, true);
                decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                        2 + rng.nextInt(2), 2, 2, false, false, false);
                decorateTreeTrunks(level, cp, structures, checkStructures, seaLevel, rng, 3, true);
                decorateFloorPatches(level, cp, structures, checkStructures, seaLevel, rng, profile, 4);
                if (rng.nextInt(4) == 0) {
                    tryPlaceFairyRing(level, cp, structures, checkStructures, seaLevel, rng, true);
                }
            }
            case SPORE_WOODS -> {
                decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                        2, 1 + rng.nextInt(2), 1 + rng.nextInt(2), false, true, false);
                decorateTreeTrunks(level, cp, structures, checkStructures, seaLevel, rng, 3, false);
                decorateFloorPatches(level, cp, structures, checkStructures, seaLevel, rng, profile, 3);
                if (rng.nextInt(5) == 0) {
                    tryPlaceFairyRing(level, cp, structures, checkStructures, seaLevel, rng, false);
                }
            }
            case TEA_WOODS -> {
                decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                        1 + rng.nextInt(2), 0, 1, rng.nextBoolean(), false, true);
                decorateTreeTrunks(level, cp, structures, checkStructures, seaLevel, rng, 2, false);
                decorateFloorPatches(level, cp, structures, checkStructures, seaLevel, rng, profile, 3);
                if (rng.nextInt(7) == 0) {
                    tryPlaceFallenLanternLog(level, cp, structures, checkStructures, seaLevel, rng, true);
                }
            }
            case STREAM_RIBBON -> {
                decorateStreamRibbon(level, cp, structures, checkStructures, seaLevel, rng);
                decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                        1, 1, 2, false, false, false);
            }
            case SWAMP_KITCHEN -> {
                decorateStreamRibbon(level, cp, structures, checkStructures, seaLevel, rng);
                decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                        rng.nextInt(2), 0, 2, false, false, false);
            }
            case NAMELESS_WOODS -> {
                // Restrained waypoints only: preserve Dark Forest's claustrophobic progression identity.
                if (rng.nextInt(2) == 0) {
                    decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                            1, 0, 0, true, false, false);
                }
                decorateTreeTrunks(level, cp, structures, checkStructures, seaLevel, rng, 2, false);
                decorateFloorPatches(level, cp, structures, checkStructures, seaLevel, rng, profile, 1);
            }
            case WINTERBELL_MIRROR -> {
                if (rng.nextInt(2) == 0) {
                    decorateCanopyHangings(level, cp, structures, checkStructures, seaLevel, rng,
                            1, 0, 0, true, false, false);
                }
                decorateFloorPatches(level, cp, structures, checkStructures, seaLevel, rng, profile, 2);
            }
            case NONE -> {
                // Unreachable
            }
        }
    }

    // -------------------------------------------------------------------------
    // 1. Canopy Layer: Blossom Accents, Hanging Lanterns, Spore Blossoms, Vines
    // -------------------------------------------------------------------------

    /**
     * Sprinkles small, organic clusters of flowering azalea, cherry (with native falling petals!),
     * rainbow oak, and transformation leaves into natural woodland canopies, inheriting DISTANCE
     * and PERSISTENT flags so trees decay cleanly when felled.
     */
    private static void decorateCanopyBlossoms(WorldGenLevel level, ChunkPos cp, StructureManager structures,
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

            // Sample either the sunlit crown edge or lower canopy rim for multi-height depth
            int sampleY = rng.nextBoolean()
                    ? topY
                    : Math.max(groundY + 3, topY - rng.nextInt(Math.max(1, Math.min(5, topY - groundY - 2))));
            BlockPos pos = new BlockPos(x, sampleY, z);
            if (isBlockedByStructure(structures, checkStructures, pos)) continue;

            BlockState orig = level.getBlockState(pos);
            if (!isReplaceableCanopyLeaf(orig)) continue;

            BlockState replacement = pickBlossomLeaf(rng, paintedGarden, orig);
            level.setBlock(pos, replacement, Block.UPDATE_CLIENTS);

            // Expand into a delicate 2–3 block blossom tuft along the canopy edge
            int extra = rng.nextInt(3);
            for (int e = 0; e < extra; e++) {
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
                && !state.is(Blocks.CHERRY_LEAVES)
                && !state.is(Blocks.FLOWERING_AZALEA_LEAVES);
    }

    private static BlockState pickBlossomLeaf(RandomSource rng, boolean paintedGarden, BlockState orig) {
        Block chosen;
        int roll = rng.nextInt(100);
        if (paintedGarden) {
            chosen = roll < 55 ? Blocks.CHERRY_LEAVES : Blocks.FLOWERING_AZALEA_LEAVES;
        } else if (roll < 46) {
            chosen = Blocks.FLOWERING_AZALEA_LEAVES;
        } else if (roll < 70) {
            chosen = Blocks.CHERRY_LEAVES;
        } else if (roll < 88) {
            chosen = TFBlocks.RAINBOW_OAK_LEAVES.get();
        } else {
            chosen = TFBlocks.TRANSFORMATION_LEAVES.get();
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

    /**
     * Suspends spaced warm/soul lanterns, moss-embedded Spore Blossoms, glowing Cave Vine curtains,
     * and spooky cobwebs cleanly beneath tree canopies and giant mushroom caps.
     */
    private static void decorateCanopyHangings(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                               boolean checkStructures, int seaLevel, RandomSource rng,
                                               int maxLanterns, int maxSporeBlossoms, int maxGlowVines,
                                               boolean soulLantern, boolean allowMushroomCap, boolean spookyCobwebs) {
        int minX = cp.getMinBlockX();
        int minZ = cp.getMinBlockZ();
        int lanternsPlaced = 0;
        int sporesPlaced = 0;
        int vinesPlaced = 0;
        List<BlockPos> placedLights = new ArrayList<>(maxLanterns + maxSporeBlossoms);

        int scanAttempts = 22;
        for (int i = 0; i < scanAttempts; i++) {
            if (lanternsPlaced >= maxLanterns && sporesPlaced >= maxSporeBlossoms && vinesPlaced >= maxGlowVines) {
                break;
            }
            int x = minX + 1 + rng.nextInt(14);
            int z = minZ + 1 + rng.nextInt(14);
            int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
            if (groundY < seaLevel - 1 || topY < groundY + 5) continue;

            BlockPos canopyPos = findCanopyUnderside(level, x, z, groundY + 4, topY, allowMushroomCap);
            if (canopyPos == null) continue;
            if (isBlockedByStructure(structures, checkStructures, canopyPos)) continue;

            // Ensure generous walking headroom beneath the ceiling so nothing blocks players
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

            if (sporesPlaced < maxSporeBlossoms && farFromAll(canopyPos, placedLights, 20)) {
                if (placeSporeBlossom(level, canopyPos, ceilingIsLeaf)) {
                    sporesPlaced++;
                    placedLights.add(canopyPos);
                    continue;
                }
            }

            if (vinesPlaced < maxGlowVines) {
                int vineLen = Math.min(clearance - 2, 2 + rng.nextInt(2));
                if (spookyCobwebs && rng.nextInt(2) == 0) {
                    if (placeCobwebDrape(level, canopyPos, Math.min(2, vineLen))) {
                        vinesPlaced++;
                    }
                } else if (placeGlowBerryVine(level, canopyPos, vineLen, ceilingIsLeaf, rng)) {
                    vinesPlaced++;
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

    /**
     * Ensures any hidden canopy anchor (fence peg or moss knot) is covered from above AND flanked
     * by canopy foliage/wood so anchors never poke visibly out of thin 1-block-thick tree roofs.
     */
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

        // Tuck a timber fence peg into the canopy leaf slot so the chain anchors organically to wood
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

    private static boolean placeSporeBlossom(WorldGenLevel level, BlockPos canopyPos, boolean ceilingIsLeaf) {
        if (ceilingIsLeaf) {
            if (!hasCanopySupportNeighbors(level, canopyPos)) return false;
            level.setBlock(canopyPos, Blocks.MOSS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        BlockPos below = canopyPos.below();
        BlockState spore = Blocks.SPORE_BLOSSOM.defaultBlockState();
        if (!level.getBlockState(below).isAir() || !spore.canSurvive(level, below)) return false;
        level.setBlock(below, spore, Block.UPDATE_CLIENTS);
        return true;
    }

    private static boolean placeGlowBerryVine(WorldGenLevel level, BlockPos canopyPos, int length,
                                              boolean ceilingIsLeaf, RandomSource rng) {
        if (length < 2) return false;
        if (ceilingIsLeaf) {
            if (!hasCanopySupportNeighbors(level, canopyPos)) return false;
            level.setBlock(canopyPos, Blocks.MOSS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        } else if (!level.getBlockState(canopyPos).isFaceSturdy(level, canopyPos, Direction.DOWN)) {
            return false;
        }

        for (int dy = 1; dy <= length; dy++) {
            BlockPos p = canopyPos.below(dy);
            if (!level.getBlockState(p).isAir()) break;
            boolean tip = (dy == length) || !level.getBlockState(p.below()).isAir();
            boolean berries = tip || rng.nextInt(3) == 0;
            BlockState vine = (tip ? Blocks.CAVE_VINES : Blocks.CAVE_VINES_PLANT).defaultBlockState()
                    .setValue(CaveVines.BERRIES, berries);
            if (!vine.canSurvive(level, p)) break;
            level.setBlock(p, vine, Block.UPDATE_CLIENTS);
            if (tip) break;
        }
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
    // 2. Midground Layer: Mossy Tree Roots, Bioluminescent Bark Lichen, Fireflies
    // -------------------------------------------------------------------------

    private static void decorateTreeTrunks(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                           boolean checkStructures, int seaLevel, RandomSource rng,
                                           int maxTrunks, boolean allowFirefly) {
        int minX = cp.getMinBlockX();
        int minZ = cp.getMinBlockZ();
        int dressed = 0;
        boolean placedFirefly = false;

        for (int attempt = 0; attempt < 26 && dressed < maxTrunks; attempt++) {
            int x = minX + 2 + rng.nextInt(12);
            int z = minZ + 2 + rng.nextInt(12);
            int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (groundY < seaLevel) continue;

            // Locate a vertical natural trunk rising from earth
            BlockPos trunkPos = findTrunkBase(level, x, z, groundY);
            if (trunkPos == null) continue;
            if (isBlockedByStructure(structures, checkStructures, trunkPos)) continue;
            dressed++;

            // A) Mossy root collar & mushglooms nestled against base of trunk
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (rng.nextInt(2) != 0) continue;
                BlockPos side = trunkPos.relative(d);
                if (!level.getBlockState(side).isAir() && !level.getBlockState(side).canBeReplaced()) continue;
                BlockState floor = level.getBlockState(side.below());
                if (!isNaturalSoil(floor)) continue;

                int pick = rng.nextInt(10);
                BlockState collar;
                if (pick < 3) {
                    collar = Blocks.MOSS_CARPET.defaultBlockState();
                } else if (pick < 5) {
                    collar = TFBlocks.MUSHGLOOM.get().defaultBlockState();
                } else if (pick < 7) {
                    collar = TFBlocks.CLOVER_PATCH.get().defaultBlockState();
                } else if (pick < 9) {
                    collar = TFBlocks.FALLEN_LEAVES.get().defaultBlockState()
                            .setValue(FallenLeavesBlock.LAYERS, 1 + rng.nextInt(2));
                } else {
                    collar = Blocks.FERN.defaultBlockState();
                }
                if (collar.canSurvive(level, side)) {
                    level.setBlock(side, collar, Block.UPDATE_CLIENTS);
                }
            }

            // B) Soft Glow Lichen veining clinging to bark at y + 1 .. y + 3
            int lichenAttempts = 1 + rng.nextInt(2);
            for (int l = 0; l < lichenAttempts; l++) {
                Direction face = Direction.Plane.HORIZONTAL.getRandomDirection(rng);
                BlockPos bark = trunkPos.above(1 + rng.nextInt(3));
                if (!level.getBlockState(bark).is(BlockTags.LOGS)) continue;
                BlockPos attach = bark.relative(face);
                if (!level.getBlockState(attach).isAir()) continue;
                BlockState lichen = Blocks.GLOW_LICHEN.defaultBlockState()
                        .setValue(MultifaceBlock.getFaceProperty(face.getOpposite()), true);
                if (lichen.canSurvive(level, attach)) {
                    level.setBlock(attach, lichen, Block.UPDATE_CLIENTS);
                }
            }

            // C) Very sparse glowing Firefly on bark (capped at max 1 per 2 chunks to stay BE-light!)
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
    // 3. Forest Floor Patches & Biome-Specific Botanical / Magical Dressing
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

            if (profile == Profile.WINTERBELL_MIRROR) {
                decorateWinterOutcrop(level, cp, cx, cz, seaLevel, rng);
                continue;
            }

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

                    // Enrich soil organically (moss, podzol, rooted dirt, or subtle red paint flecks in Painted Garden)
                    if (rng.nextInt(3) == 0 && (soil.is(Blocks.GRASS_BLOCK) || soil.is(Blocks.DIRT))) {
                        BlockState enriched = pickEnrichedSoil(profile, rng);
                        level.setBlock(groundPos, enriched, Block.UPDATE_CLIENTS);
                    }

                    // Dress flora above the enriched soil
                    if (rng.nextInt(100) < floraChance(profile)) {
                        placeBiomeFlora(level, abovePos, profile, rng);
                    }
                }
            }
        }
    }

    private static BlockState pickEnrichedSoil(Profile profile, RandomSource rng) {
        return switch (profile) {
            case PAINTED_GARDEN -> rng.nextInt(8) == 0
                    ? Blocks.RED_TERRACOTTA.defaultBlockState()
                    : (rng.nextBoolean() ? Blocks.MOSS_BLOCK.defaultBlockState() : Blocks.PODZOL.defaultBlockState());
            case SPORE_WOODS -> rng.nextBoolean()
                    ? Blocks.PODZOL.defaultBlockState()
                    : Blocks.MOSS_BLOCK.defaultBlockState();
            case TEA_WOODS -> rng.nextBoolean()
                    ? Blocks.PODZOL.defaultBlockState()
                    : Blocks.COARSE_DIRT.defaultBlockState();
            case NAMELESS_WOODS -> Blocks.PODZOL.defaultBlockState();
            default -> switch (rng.nextInt(3)) {
                case 0 -> Blocks.MOSS_BLOCK.defaultBlockState();
                case 1 -> Blocks.PODZOL.defaultBlockState();
                default -> Blocks.ROOTED_DIRT.defaultBlockState();
            };
        };
    }

    private static int floraChance(Profile profile) {
        return switch (profile) {
            case PAINTED_GARDEN -> 58;
            case MAGIC_WOODS -> 46;
            case SPORE_WOODS -> 42;
            case TEA_WOODS -> 34;
            case NAMELESS_WOODS -> 22;
            default -> 30;
        };
    }

    private static void placeBiomeFlora(WorldGenLevel level, BlockPos pos, Profile profile, RandomSource rng) {
        switch (profile) {
            case MAGIC_WOODS -> {
                int r = rng.nextInt(100);
                BlockState state;
                if (r < 22) {
                    state = TFBlocks.MUSHGLOOM.get().defaultBlockState();
                } else if (r < 42) {
                    state = Blocks.PINK_PETALS.defaultBlockState()
                            .setValue(PinkPetalsBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(rng))
                            .setValue(PinkPetalsBlock.AMOUNT, 1 + rng.nextInt(3));
                } else if (r < 54) {
                    state = Blocks.LILY_OF_THE_VALLEY.defaultBlockState();
                } else if (r < 64) {
                    state = Blocks.AZURE_BLUET.defaultBlockState();
                } else if (r < 72) {
                    state = Blocks.ALLIUM.defaultBlockState();
                } else if (r < 78) {
                    state = Blocks.BLUE_ORCHID.defaultBlockState();
                } else if (r < 85) {
                    state = TFBlocks.CLOVER_PATCH.get().defaultBlockState();
                } else if (r < 91) {
                    state = TFBlocks.MAYAPPLE.get().defaultBlockState();
                } else if (r < 96) {
                    state = Blocks.MOSS_CARPET.defaultBlockState();
                } else {
                    state = Blocks.FLOWERING_AZALEA.defaultBlockState();
                }
                placeIfSurvives(level, pos, state);
            }
            case PAINTED_GARDEN -> {
                int r = rng.nextInt(100);
                if (r < 12 && level.getBlockState(pos.above()).isAir()
                        && Blocks.ROSE_BUSH.defaultBlockState().canSurvive(level, pos)) {
                    DoublePlantBlock.placeAt(level, Blocks.ROSE_BUSH.defaultBlockState(), pos, Block.UPDATE_CLIENTS);
                    return;
                }
                BlockState state;
                if (r < 34) {
                    state = Blocks.LILY_OF_THE_VALLEY.defaultBlockState();
                } else if (r < 52) {
                    state = Blocks.WHITE_TULIP.defaultBlockState();
                } else if (r < 68) {
                    state = Blocks.POPPY.defaultBlockState();
                } else if (r < 80) {
                    state = Blocks.RED_TULIP.defaultBlockState();
                } else if (r < 92) {
                    state = Blocks.PINK_PETALS.defaultBlockState()
                            .setValue(PinkPetalsBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(rng))
                            .setValue(PinkPetalsBlock.AMOUNT, 2 + rng.nextInt(3));
                } else {
                    state = TFBlocks.MUSHGLOOM.get().defaultBlockState();
                }
                placeIfSurvives(level, pos, state);
            }
            case SPORE_WOODS -> {
                int r = rng.nextInt(100);
                if (r < 16) {
                    // Crystalline amethyst growth sprouting out of a mossy stone base
                    BlockPos base = pos.below();
                    level.setBlock(base, Blocks.MOSS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                    BlockState crystal = (rng.nextBoolean() ? Blocks.AMETHYST_CLUSTER : Blocks.LARGE_AMETHYST_BUD)
                            .defaultBlockState().setValue(AmethystClusterBlock.FACING, Direction.UP);
                    placeIfSurvives(level, pos, crystal);
                    return;
                }
                BlockState state;
                if (r < 52) {
                    state = TFBlocks.MUSHGLOOM.get().defaultBlockState();
                } else if (r < 68) {
                    state = Blocks.ALLIUM.defaultBlockState();
                } else if (r < 82) {
                    state = TFBlocks.MOSS_PATCH.get().defaultBlockState();
                } else {
                    state = Blocks.MOSS_CARPET.defaultBlockState();
                }
                placeIfSurvives(level, pos, state);
            }
            case TEA_WOODS -> {
                int r = rng.nextInt(100);
                if (r < 14) {
                    // Solitary lit white candles on a mossy stone step
                    level.setBlock(pos.below(), Blocks.MOSSY_STONE_BRICKS.defaultBlockState(), Block.UPDATE_CLIENTS);
                    BlockState candles = Blocks.WHITE_CANDLE.defaultBlockState()
                            .setValue(CandleBlock.CANDLES, 1 + rng.nextInt(3))
                            .setValue(CandleBlock.LIT, true);
                    placeIfSurvives(level, pos, candles);
                    return;
                }
                BlockState state;
                if (r < 34) {
                    state = Blocks.LILY_OF_THE_VALLEY.defaultBlockState();
                } else if (r < 50) {
                    state = Blocks.WITHER_ROSE.defaultBlockState();
                } else if (r < 75) {
                    state = TFBlocks.FALLEN_LEAVES.get().defaultBlockState()
                            .setValue(FallenLeavesBlock.LAYERS, 1 + rng.nextInt(2));
                } else {
                    state = TFBlocks.MUSHGLOOM.get().defaultBlockState();
                }
                placeIfSurvives(level, pos, state);
            }
            case NAMELESS_WOODS -> {
                BlockState state = rng.nextInt(3) == 0
                        ? TFBlocks.MUSHGLOOM.get().defaultBlockState()
                        : Blocks.MOSS_CARPET.defaultBlockState();
                placeIfSurvives(level, pos, state);
            }
            default -> {
                // No-op
            }
        }
    }

    private static void decorateWinterOutcrop(WorldGenLevel level, ChunkPos cp, int cx, int cz,
                                              int seaLevel, RandomSource rng) {
        if (rng.nextInt(3) != 0) return;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
        if (y < seaLevel) return;
        BlockPos pos = new BlockPos(cx, y, cz);
        BlockPos below = pos.below();
        BlockState ground = level.getBlockState(below);
        if (!ground.is(Blocks.SNOW_BLOCK) && !ground.is(Blocks.GRASS_BLOCK) && !ground.is(Blocks.DIRT)
                && !ground.is(Blocks.PACKED_ICE)) {
            return;
        }
        if (!level.getBlockState(pos).isAir() && !level.getBlockState(pos).is(Blocks.SNOW)) return;
        level.setBlock(below, Blocks.PACKED_ICE.defaultBlockState(), Block.UPDATE_CLIENTS);
        BlockState crystal = (rng.nextBoolean() ? Blocks.AMETHYST_CLUSTER : Blocks.LARGE_AMETHYST_BUD)
                .defaultBlockState().setValue(AmethystClusterBlock.FACING, Direction.UP);
        placeIfSurvives(level, pos, crystal);
    }

    private static void decorateStreamRibbon(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                             boolean checkStructures, int seaLevel, RandomSource rng) {
        int minX = cp.getMinBlockX();
        int minZ = cp.getMinBlockZ();
        for (int i = 0; i < 10; i++) {
            int x = minX + 1 + rng.nextInt(14);
            int z = minZ + 1 + rng.nextInt(14);
            BlockPos waterPos = new BlockPos(x, seaLevel - 1, z);
            BlockPos surfacePos = new BlockPos(x, seaLevel, z);
            if (isBlockedByStructure(structures, checkStructures, surfacePos)) continue;

            if (level.getFluidState(waterPos).is(FluidTags.WATER) && level.getBlockState(surfacePos).isAir()) {
                if (rng.nextInt(3) == 0) {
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
                    BlockState bankFlora = rng.nextBoolean()
                            ? TFBlocks.MUSHGLOOM.get().defaultBlockState()
                            : Blocks.BLUE_ORCHID.defaultBlockState();
                    placeIfSurvives(level, surfacePos, bankFlora);
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 4. Single-Chunk Storybook Micro-Glades (Fairy Rings & Fallen Lantern Logs)
    // -------------------------------------------------------------------------

    /**
     * Places a 5–7 block diameter Fairy Ring of Mushglooms, white lilies, and pink petals around a
     * glowing centerpiece (Firefly Jar plinth, candle stump, or a rare Ward-115 white tile leak).
     */
    private static void tryPlaceFairyRing(WorldGenLevel level, ChunkPos cp, StructureManager structures,
                                          boolean checkStructures, int seaLevel, RandomSource rng,
                                          boolean paintedGarden) {
        int cx = cp.getMinBlockX() + 5 + rng.nextInt(6);
        int cz = cp.getMinBlockZ() + 5 + rng.nextInt(6);
        int centerY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
        if (centerY < seaLevel) return;

        // Require gentle dry terrain across the ring footprint (all strictly inside this single chunk!)
        for (int dx = -3; dx <= 3; dx += 3) {
            for (int dz = -3; dz <= 3; dz += 3) {
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx + dx, cz + dz);
                if (y < seaLevel || Math.abs(y - centerY) > 1) return;
                BlockPos sample = new BlockPos(cx + dx, y, cz + dz);
                if (isBlockedByStructure(structures, checkStructures, sample)) return;
                if (!isNaturalSoil(level.getBlockState(sample.below()))) return;
            }
        }

        // Ring perimeter (8 organic offsets around radius ~2.6)
        int[][] ringOffsets = {
                {-3, 0}, {3, 0}, {0, -3}, {0, 3},
                {-2, -2}, {2, -2}, {-2, 2}, {2, 2},
                {-3, 1}, {1, -3}
        };
        for (int i = 0; i < ringOffsets.length; i++) {
            if (i >= 8 && rng.nextBoolean()) continue;
            int rx = cx + ringOffsets[i][0];
            int rz = cz + ringOffsets[i][1];
            int ry = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, rx, rz);
            if (Math.abs(ry - centerY) > 1) continue;

            BlockPos ground = new BlockPos(rx, ry - 1, rz);
            BlockPos top = new BlockPos(rx, ry, rz);
            if (!isNaturalSoil(level.getBlockState(ground))) continue;
            if (!isReplaceableFloorCover(level.getBlockState(top))) continue;

            level.setBlock(ground, rng.nextBoolean()
                    ? Blocks.MOSS_BLOCK.defaultBlockState()
                    : Blocks.PODZOL.defaultBlockState(), Block.UPDATE_CLIENTS);

            BlockState accent;
            int pick = (i + rng.nextInt(3)) % 5;
            if (paintedGarden && pick == 1) {
                accent = Blocks.POPPY.defaultBlockState();
            } else {
                accent = switch (pick) {
                    case 0, 2 -> TFBlocks.MUSHGLOOM.get().defaultBlockState();
                    case 1 -> Blocks.LILY_OF_THE_VALLEY.defaultBlockState();
                    case 3 -> Blocks.PINK_PETALS.defaultBlockState()
                            .setValue(PinkPetalsBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(rng))
                            .setValue(PinkPetalsBlock.AMOUNT, 2 + rng.nextInt(3));
                    default -> Blocks.RED_MUSHROOM.defaultBlockState();
                };
            }
            placeIfSurvives(level, top, accent);
        }

        // Centerpiece at (cx, centerY, cz)
        BlockPos centerFloor = new BlockPos(cx, centerY - 1, cz);
        BlockPos centerTop = new BlockPos(cx, centerY, cz);
        if (!isReplaceableFloorCover(level.getBlockState(centerTop))
                || !level.getBlockState(centerTop.above()).isAir()) {
            return;
        }

        int variant = rng.nextInt(10);
        if (variant < 5) {
            // Variant A: Mossy stone pedestal cradling a glowing Twilight Firefly Jar at the heart of the ring
            level.setBlock(centerFloor, Blocks.MOSS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(centerTop, Blocks.MOSSY_COBBLESTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(centerTop.above(), TFBlocks.FIREFLY_JAR.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (rng.nextBoolean()) continue;
                BlockPos skirt = centerTop.relative(d);
                if (isReplaceableFloorCover(level.getBlockState(skirt))
                        && level.getBlockState(skirt.below()).isFaceSturdy(level, skirt.below(), Direction.UP)) {
                    placeIfSurvives(level, skirt, rng.nextBoolean()
                            ? Blocks.MOSS_CARPET.defaultBlockState()
                            : TFBlocks.CLOVER_PATCH.get().defaultBlockState());
                }
            }
        } else if (variant < 8) {
            // Variant B: Weathered canopy stump with lit white storybook candles
            level.setBlock(centerFloor, Blocks.MOSS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(centerTop, TFBlocks.CANOPY_LOG.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            BlockState candles = Blocks.WHITE_CANDLE.defaultBlockState()
                    .setValue(CandleBlock.CANDLES, 2 + rng.nextInt(2))
                    .setValue(CandleBlock.LIT, true);
            placeIfSurvives(level, centerTop.above(), candles);
        } else {
            // Variant C (20% Wonderland whisper): Torn moss revealing a single sterile Ward-115 quartz tile
            level.setBlock(centerFloor, Blocks.QUARTZ_BRICKS.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(centerTop, TFBlocks.FIREFLY_JAR.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            BlockPos side = centerTop.east();
            if (isReplaceableFloorCover(level.getBlockState(side)) && isNaturalSoil(level.getBlockState(side.below()))) {
                level.setBlock(side.below(), Blocks.CALCITE.defaultBlockState(), Block.UPDATE_CLIENTS);
                placeIfSurvives(level, side, Blocks.MOSS_CARPET.defaultBlockState());
            }
        }
    }

    /**
     * Places a 3–4 block mossy fallen woodland log crowned with Mushglooms and a glowing Firefly Jar
     * or lantern, nestled strictly inside the current chunk on level ground.
     */
    private static void tryPlaceFallenLanternLog(WorldGenLevel level, ChunkPos cp, StructureManager structures,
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

        BlockState log = (spooky ? Blocks.DARK_OAK_LOG : TFBlocks.TWILIGHT_OAK_LOG.get()).defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
        int lampIndex = 1 + rng.nextInt(Math.max(1, len - 2));
        for (int i = 0; i < len; i++) {
            int x = startX + (alongX ? i : 0);
            int z = startZ + (alongX ? 0 : i);
            BlockPos p = new BlockPos(x, baseY, z);
            level.setBlock(p, log, Block.UPDATE_CLIENTS);
            if (i == lampIndex) {
                BlockState lamp = spooky
                        ? Blocks.LANTERN.defaultBlockState()
                        : TFBlocks.FIREFLY_JAR.get().defaultBlockState();
                level.setBlock(p.above(), lamp, Block.UPDATE_CLIENTS);
            } else if (rng.nextBoolean()) {
                placeIfSurvives(level, p.above(), Blocks.MOSS_CARPET.defaultBlockState());
            }
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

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
