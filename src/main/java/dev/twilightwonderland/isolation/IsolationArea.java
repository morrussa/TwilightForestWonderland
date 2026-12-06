package dev.twilightwonderland.isolation;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/** Stable logical cells; storage file boundaries are not used as deletion targets. */
public record IsolationArea(int x, int z) {
    public static final int SIDE = 32;
    public static IsolationArea at(BlockPos pos) { return atChunk(pos.getX() >> 4, pos.getZ() >> 4); }
    public static IsolationArea atChunk(int x, int z) {
        return new IsolationArea(Math.floorDiv(x + SIDE / 2, SIDE), Math.floorDiv(z + SIDE / 2, SIDE));
    }
    public int minX() { return x * SIDE - SIDE / 2; }
    public int minZ() { return z * SIDE - SIDE / 2; }
    public int maxX() { return minX() + SIDE - 1; }
    public int maxZ() { return minZ() + SIDE - 1; }
    public long key() { return ChunkPos.asLong(x, z); }
    public boolean contains(int cx, int cz) { return cx >= minX() && cx <= maxX() && cz >= minZ() && cz <= maxZ(); }
    public boolean near(BlockPos pos, int marginChunks) {
        return (pos.getX() >> 4) >= minX() - marginChunks && (pos.getX() >> 4) <= maxX() + marginChunks
                && (pos.getZ() >> 4) >= minZ() - marginChunks && (pos.getZ() >> 4) <= maxZ() + marginChunks;
    }
}
