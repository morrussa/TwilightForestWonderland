package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import twilightforest.init.TFBiomes;
import twilightforest.world.components.layer.vanillalegacy.Area;
import twilightforest.world.registration.biomes.BiomeMaker;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

/** Deterministic lake and lighthouse coordinates for one Wonderland biome source. */
public record LakeOfTearsRegion(ChunkPos centerChunk, double bayPhase, double capePhase, double shorePhase) {
    public static final ResourceKey<Biome> BIOME = ResourceKey.create(Registries.BIOME,
            new ResourceLocation(TwilightWonderland.MOD_ID, "lake_of_tears"));
    public static final int MIN_RADIUS = 196;
    public static final int MAX_RADIUS = 240;
    private static final int MID_RADIUS = 218;
    private static final int SURFACE_PADDING = 16;
    private static final int SHORE_CLEARANCE = 32;
    private static final int PLATEAU_CLEARANCE = UniqueFinalRegion.REGION_ENVELOPE + MAX_RADIUS + SHORE_CLEARANCE;
    private static final int CANDIDATE_STEP_CHUNKS = 4;
    private static final long SALT = 0x4C414B454F465431L;

    public static LakeOfTearsRegion select(long seed, Area natural, UniqueFinalRegion finalRegion) {
        Random random = new Random(seed ^ SALT);
        double bay = random.nextDouble() * 2 * Math.PI;
        double cape = random.nextDouble() * 2 * Math.PI;
        double shore = random.nextDouble() * 2 * Math.PI;
        int inner = 512;
        for (int outer : new int[]{4096, 8192, 16384}) {
            var candidates = new ArrayList<ChunkPos>();
            int chunkRadius = outer / 16;
            for (int cx = -chunkRadius; cx <= chunkRadius; cx += CANDIDATE_STEP_CHUNKS) {
                for (int cz = -chunkRadius; cz <= chunkRadius; cz += CANDIDATE_STEP_CHUNKS) {
                    ChunkPos chunk = new ChunkPos(cx, cz);
                    int x = chunk.getMiddleBlockX(), z = chunk.getMiddleBlockZ();
                    int distanceSquared = x * x + z * z;
                    if (distanceSquared < inner * inner || distanceSquared > outer * outer) continue;
                    int dx = x - finalRegion.centerX(), dz = z - finalRegion.centerZ();
                    if (dx * dx + dz * dz >= PLATEAU_CLEARANCE * PLATEAU_CLEARANCE) candidates.add(chunk);
                }
            }
            Collections.shuffle(candidates, random);
            for (ChunkPos chunk : candidates) {
                var lake = new LakeOfTearsRegion(chunk, bay, cape, shore);
                int x = QuartPos.fromBlock(lake.centerX()), z = QuartPos.fromBlock(lake.centerZ());
                if (isNaturalLake(natural, x, z) && lake.hasClearShore(natural, 8) && lake.hasClearShore(natural, 1)) {
                    return lake;
                }
            }
            inner = outer;
        }
        throw new IllegalStateException("No natural lake with room for the Lake of Tears; unsupported biome layer configuration");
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
        // Vary the radius by angle: coves and headlands without cutting holes in the main lake.
        double angle = Math.atan2(dz, dx);
        double radius = MID_RADIUS + padding + 12 * Math.cos(3 * angle + bayPhase)
                + 6 * Math.cos(5 * angle + capePhase) + 4 * Math.cos(9 * angle + shorePhase);
        return squared <= radius * radius;
    }
}
