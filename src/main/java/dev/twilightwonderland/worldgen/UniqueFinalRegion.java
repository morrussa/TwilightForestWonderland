package dev.twilightwonderland.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import twilightforest.init.TFBiomes;
import twilightforest.util.LegacyLandmarkPlacements;
import twilightforest.world.components.layer.vanillalegacy.Area;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** An immutable layout selected from an individual biome source's companion layer. */
public record UniqueFinalRegion(int coreX, int coreZ, ChunkPos castleChunk) {
    private static final long SALT = 0x574F4E4445524C31L;
    public static final int CORE_TO_BLOCK_SCALE = 256;
    // Six zooms, stabilization and thorn-border expansion stay within this conservative envelope.
    public static final int REGION_ENVELOPE = 1200;

    public static UniqueFinalRegion select(long seed, Area upstreamCompanionLayer) {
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
        return new UniqueFinalRegion(core.getX(), core.getZ(), new ChunkPos(landmark));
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
        return LegacyLandmarkPlacements.getNearestCenterXZ(castleChunk.x, castleChunk.z, 128);
    }

    public ResourceKey<Biome> filterCore(int x, int z, ResourceKey<Biome> original) {
        return original.equals(TFBiomes.FINAL_PLATEAU) && (x != coreX || z != coreZ)
                ? TFBiomes.HIGHLANDS : original;
    }
}
