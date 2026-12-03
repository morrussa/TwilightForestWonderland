package dev.twilightwonderland.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import twilightforest.init.TFBiomes;
import twilightforest.init.TFDimensionSettings;
import twilightforest.util.LegacyLandmarkPlacements;
import twilightforest.world.components.layer.KeyBiomesLayer;
import twilightforest.world.components.layer.vanillalegacy.Area;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Version 1 of the layout. Its result depends only on the seed, never on chunk load order.
 * Do not change these constants for existing worlds without a migration plan.
 */
public record UniqueFinalRegion(int coreX, int coreZ, ChunkPos castleChunk) {
    private static final long SALT = 0x574F4E4445524C31L;
    public static final int CORE_TO_BLOCK_SCALE = 256;
    // Six zooms, stabilization and thorn-border expansion stay within this conservative envelope.
    public static final int REGION_ENVELOPE = 1200;
    private static volatile Selection cached;

    public static synchronized UniqueFinalRegion forSeed(long seed) {
        if (cached != null && cached.seed == seed) return cached.region;
        if (seed != TFDimensionSettings.seed) {
            throw new IllegalStateException("Final-region selection must use Twilight Forest's active world seed");
        }
        // Call the upstream algorithm instead of duplicating its random placement math.
        KeyBiomesLayer upstream = new KeyBiomesLayer(List.of(
                TFBiomes.GLACIER, TFBiomes.FIRE_SWAMP, TFBiomes.DARK_FOREST_CENTER, TFBiomes.FINAL_PLATEAU));
        return select(seed, (x, z) -> upstream.applyPixel(null, (px, pz) -> TFBiomes.FOREST, x, z));
    }

    public static synchronized UniqueFinalRegion select(long seed, Area upstreamCompanionLayer) {
        if (cached != null && cached.seed == seed) return cached.region;
        List<BlockPos> candidates = new ArrayList<>();
        for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) {
            int radiusSquared = x * x + z * z;
            if (radiusSquared >= 16 && radiusSquared <= 100
                    && upstreamCompanionLayer.getBiome(x, z).equals(TFBiomes.FINAL_PLATEAU)) {
                candidates.add(new BlockPos(x, 0, z));
            }
        }
        if (candidates.isEmpty()) {
            throw new IllegalStateException("No natural final plateau core near the origin; unsupported biome layer configuration");
        }
        BlockPos core = candidates.get(new Random(seed ^ SALT).nextInt(candidates.size()));
        BlockPos landmark = LegacyLandmarkPlacements.getNearestCenterXZ(core.getX() * 16, core.getZ() * 16);
        UniqueFinalRegion region = new UniqueFinalRegion(core.getX(), core.getZ(), new ChunkPos(landmark));
        cached = new Selection(seed, region);
        return region;
    }

    public int centerX() {
        return coreX * CORE_TO_BLOCK_SCALE;
    }

    public int centerZ() {
        return coreZ * CORE_TO_BLOCK_SCALE;
    }

    public boolean isCastleChunk(int x, int z) {
        return castleChunk.x == x && castleChunk.z == z;
    }

    public BlockPos castleLocation() {
        return new BlockPos(centerX(), 128, centerZ());
    }

    public ResourceKey<Biome> filterCore(int x, int z, ResourceKey<Biome> original) {
        return original.equals(TFBiomes.FINAL_PLATEAU) && (x != coreX || z != coreZ)
                ? TFBiomes.HIGHLANDS : original;
    }

    private record Selection(long seed, UniqueFinalRegion region) {
    }
}
