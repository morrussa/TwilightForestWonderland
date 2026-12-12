package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Rotation;
import org.jetbrains.annotations.Nullable;
import twilightforest.init.TFBiomes;
import twilightforest.world.components.layer.vanillalegacy.Area;
import twilightforest.world.registration.biomes.BiomeMaker;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Deterministic Lake of Tears basin and optional lighthouse metadata for one Wonderland biome source.
 * Multiple Lakes of Tears generate across Wonderland; each lake probabilistically decides whether a
 * lighthouse stands at its center (with at least one lighthouse guaranteed, and not all lakes having one)
 * and probabilistically selects one of the three lighthouse styles.
 */
public record LakeOfTearsRegion(
        ChunkPos centerChunk,
        double bayPhase,
        double capePhase,
        double shorePhase,
        boolean hasLighthouse,
        @Nullable LakeLighthouseStructure.Style lighthouseStyle,
        Rotation lighthouseRotation
) {
    public static final ResourceKey<Biome> BIOME = ResourceKey.create(Registries.BIOME,
            new ResourceLocation(TwilightWonderland.MOD_ID, "lake_of_tears"));
    public static final int MIN_RADIUS = 268;
    public static final int MAX_RADIUS = 332;
    public static final int MIN_LAKE_SEPARATION = 1152;
    public static final int TARGET_LAKE_COUNT = 10;
    public static final double LIGHTHOUSE_CHANCE = 0.45D;

    private static final int MID_RADIUS = 300;
    private static final int SURFACE_PADDING = 16;
    private static final int SHORE_CLEARANCE = 32;
    private static final int PLATEAU_CLEARANCE = UniqueFinalRegion.REGION_ENVELOPE + MAX_RADIUS + SHORE_CLEARANCE;
    private static final int CANDIDATE_STEP_CHUNKS = 4;
    private static final int OUTER_RING_CHECK_LIMIT = 4000;
    private static final long SALT = 0x4C414B454F465431L;

    public LakeOfTearsRegion(ChunkPos centerChunk, double bayPhase, double capePhase, double shorePhase) {
        this(centerChunk, bayPhase, capePhase, shorePhase, true, LakeLighthouseStructure.Style.GOTHIC, Rotation.NONE);
    }

    /** Selects the primary Lake of Tears (the closest one that hosts a lighthouse). */
    public static LakeOfTearsRegion select(long seed, Area natural, UniqueFinalRegion finalRegion) {
        return primaryLighthouseLake(selectAll(seed, natural, finalRegion));
    }

    /** Returns the closest Lake of Tears that hosts a lighthouse (guaranteed to exist in any non-empty layout). */
    public static LakeOfTearsRegion primaryLighthouseLake(List<LakeOfTearsRegion> lakes) {
        for (LakeOfTearsRegion lake : lakes) {
            if (lake.hasLighthouse()) return lake;
        }
        return lakes.get(0);
    }

    /**
     * Deterministically selects multiple well-separated Lakes of Tears across Wonderland,
     * assigning probabilistic lighthouse presence (at least one guaranteed, and not all when >= 2 lakes)
     * and probabilistic architectural styles across the three lighthouse designs.
     */
    public static List<LakeOfTearsRegion> selectAll(long seed, Area natural, UniqueFinalRegion finalRegion) {
        Random random = new Random(seed ^ SALT);
        var found = new ArrayList<LakeOfTearsRegion>(TARGET_LAKE_COUNT);

        // Ring specs: {outerRadiusBlocks, cumulativeTargetCount, maxCandidateChecks (0 = unlimited)}
        int[][] rings = {
                {3584, 4, 0},
                {7168, 8, OUTER_RING_CHECK_LIMIT},
                {11264, TARGET_LAKE_COUNT, OUTER_RING_CHECK_LIMIT},
                {16384, 2, 0}
        };

        int inner = 512;
        for (int[] ring : rings) {
            int outer = ring[0];
            int target = ring[1];
            int checkLimit = ring[2];
            if (found.size() >= target) {
                inner = outer;
                continue;
            }
            var candidates = new ArrayList<ChunkPos>();
            int chunkRadius = outer / 16;
            long innerSq = (long) inner * inner;
            long outerSq = (long) outer * outer;
            long plateauSq = (long) PLATEAU_CLEARANCE * PLATEAU_CLEARANCE;
            for (int cx = -chunkRadius; cx <= chunkRadius; cx += CANDIDATE_STEP_CHUNKS) {
                for (int cz = -chunkRadius; cz <= chunkRadius; cz += CANDIDATE_STEP_CHUNKS) {
                    ChunkPos chunk = new ChunkPos(cx, cz);
                    int x = chunk.getMiddleBlockX(), z = chunk.getMiddleBlockZ();
                    long distanceSquared = (long) x * x + (long) z * z;
                    if (distanceSquared < innerSq || distanceSquared > outerSq) continue;
                    long dx = x - finalRegion.centerX(), dz = z - finalRegion.centerZ();
                    if (dx * dx + dz * dz >= plateauSq) candidates.add(chunk);
                }
            }
            Collections.shuffle(candidates, random);

            int checked = 0;
            for (ChunkPos chunk : candidates) {
                if (found.size() >= target) break;
                if (checkLimit > 0 && found.size() >= 2 && checked >= checkLimit) break;
                checked++;

                int bx = chunk.getMiddleBlockX(), bz = chunk.getMiddleBlockZ();
                if (!farEnoughFromExisting(bx, bz, found)) continue;

                int qx = QuartPos.fromBlock(bx), qz = QuartPos.fromBlock(bz);
                if (!isNaturalLake(natural, qx, qz)) continue;

                double bay = random.nextDouble() * 2 * Math.PI;
                double cape = random.nextDouble() * 2 * Math.PI;
                double shore = random.nextDouble() * 2 * Math.PI;
                var candidate = new LakeOfTearsRegion(chunk, bay, cape, shore, false, null, Rotation.NONE);
                if (candidate.hasClearShore(natural, 8) && candidate.hasClearShore(natural, 1)) {
                    found.add(candidate);
                }
            }
            inner = outer;
        }

        if (found.isEmpty()) {
            throw new IllegalStateException("No natural lake with room for the Lake of Tears; unsupported biome layer configuration");
        }

        // Order closest to origin first so primary/near lakes are easily reachable during survival exploration.
        found.sort(Comparator.comparingLong(lake -> (long) lake.centerX() * lake.centerX() + (long) lake.centerZ() * lake.centerZ()));

        // Probabilistically decide which Lakes of Tears hold a lighthouse at their center.
        int n = found.size();
        boolean[] flags = new boolean[n];
        int lighthouseCount = 0;
        for (int i = 0; i < n; i++) {
            flags[i] = random.nextDouble() < LIGHTHOUSE_CHANCE;
            if (flags[i]) lighthouseCount++;
        }
        // Guarantee at least one lighthouse exists per Wonderland dimension (prefer closer half).
        if (lighthouseCount == 0) {
            int pick = random.nextInt(Math.max(1, (n + 1) / 2));
            flags[pick] = true;
            lighthouseCount = 1;
        }
        // Guarantee not all Lakes of Tears have a lighthouse when multiple basins exist.
        if (n >= 2 && lighthouseCount == n) {
            int drop = random.nextInt(n);
            flags[drop] = false;
        }

        LakeLighthouseStructure.Style[] styles = LakeLighthouseStructure.Style.values();
        Rotation[] rotations = Rotation.values();
        var finalized = new ArrayList<LakeOfTearsRegion>(n);
        for (int i = 0; i < n; i++) {
            LakeOfTearsRegion raw = found.get(i);
            if (flags[i]) {
                LakeLighthouseStructure.Style style = styles[random.nextInt(styles.length)];
                Rotation rotation = rotations[random.nextInt(rotations.length)];
                finalized.add(new LakeOfTearsRegion(
                        raw.centerChunk(), raw.bayPhase(), raw.capePhase(), raw.shorePhase(),
                        true, style, rotation));
            } else {
                finalized.add(raw);
            }
        }
        return Collections.unmodifiableList(finalized);
    }

    private static boolean farEnoughFromExisting(int bx, int bz, List<LakeOfTearsRegion> existing) {
        long minSq = (long) MIN_LAKE_SEPARATION * MIN_LAKE_SEPARATION;
        for (LakeOfTearsRegion other : existing) {
            long dx = bx - other.centerX();
            long dz = bz - other.centerZ();
            if (dx * dx + dz * dz < minSq) return false;
        }
        return true;
    }

    private static boolean isNaturalLake(Area natural, int x, int z) {
        // Start from the interior of an existing lake rather than a tiny edge left by the zoom layers.
        return natural.getBiome(x, z).equals(TFBiomes.LAKE)
                && natural.getBiome(x - 4, z).equals(TFBiomes.LAKE) && natural.getBiome(x + 4, z).equals(TFBiomes.LAKE)
                && natural.getBiome(x, z - 4).equals(TFBiomes.LAKE) && natural.getBiome(x, z + 4).equals(TFBiomes.LAKE);
    }

    private boolean hasClearShore(Area natural, int quartStep) {
        int radius = QuartPos.fromBlock(MAX_RADIUS + SHORE_CLEARANCE);
        int x = QuartPos.fromBlock(centerX()), z = QuartPos.fromBlock(centerZ());
        for (int dx = -radius; dx <= radius; dx += quartStep) {
            for (int dz = -radius; dz <= radius; dz += quartStep) {
                if (containsOffset(QuartPos.toBlock(dx), QuartPos.toBlock(dz), SHORE_CLEARANCE)
                        && isPriority(natural.getBiome(x + dx, z + dz))) return false;
            }
        }
        return true;
    }

    private static boolean isPriority(ResourceKey<Biome> biome) {
        return biome.equals(TFBiomes.THORNLANDS) || biome.equals(TFBiomes.DENSE_MUSHROOM_FOREST)
                || BiomeMaker.BIOME_FEATURES_SETS.containsKey(biome);
    }

    ResourceKey<Biome> paint(int quartX, int quartZ, ResourceKey<Biome> natural) {
        return contains(QuartPos.toBlock(quartX), QuartPos.toBlock(quartZ)) && !isPriority(natural) ? BIOME : natural;
    }

    static ResourceKey<Biome> paintAll(List<LakeOfTearsRegion> lakes, int quartX, int quartZ, ResourceKey<Biome> natural) {
        if (isPriority(natural)) return natural;
        int bx = QuartPos.toBlock(quartX);
        int bz = QuartPos.toBlock(quartZ);
        for (LakeOfTearsRegion lake : lakes) {
            if (lake.contains(bx, bz)) return BIOME;
        }
        return natural;
    }

    public int centerX() {
        return centerChunk.getMiddleBlockX();
    }

    public int centerZ() {
        return centerChunk.getMiddleBlockZ();
    }

    public BlockPos centerAt(int y) {
        return new BlockPos(centerX(), y, centerZ());
    }

    public boolean contains(int blockX, int blockZ) {
        return containsOffset(blockX - centerX(), blockZ - centerZ(), 0);
    }

    /** Exact organic shoreline radius at the given polar angle (radians). */
    public double boundaryRadius(double angle) {
        return MID_RADIUS + 18.0D * Math.cos(3.0D * angle + bayPhase)
                + 9.0D * Math.cos(5.0D * angle + capePhase)
                + 5.0D * Math.cos(9.0D * angle + shorePhase);
    }

    /** Normalized radial position: 0.0 at center, 1.0 at organic shoreline edge, >1.0 outside. */
    public double normalizedRadius(int blockX, int blockZ) {
        int dx = blockX - centerX();
        int dz = blockZ - centerZ();
        double dist = Math.hypot(dx, dz);
        if (dist < 1e-4D) return 0.0D;
        return dist / boundaryRadius(Math.atan2(dz, dx));
    }

    boolean reachesChunk(ChunkPos chunk) {
        // Include the shore's first blending cells, not an entire square of unrelated terrain.
        return containsOffset(chunk.getMiddleBlockX() - centerX(), chunk.getMiddleBlockZ() - centerZ(), SURFACE_PADDING);
    }

    private boolean containsOffset(int dx, int dz, int padding) {
        int max = MAX_RADIUS + padding;
        if (Math.abs(dx) > max || Math.abs(dz) > max) return false;
        int squared = dx * dx + dz * dz;
        int min = MIN_RADIUS + padding;
        if (squared > max * max) return false;
        if (squared <= min * min) return true;
        // Vary the radius by angle: sweeping coves and headlands without cutting holes in the main lake.
        double radius = boundaryRadius(Math.atan2(dz, dx)) + padding;
        return squared <= radius * radius;
    }
}
