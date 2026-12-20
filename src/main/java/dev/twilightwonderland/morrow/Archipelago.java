package dev.twilightwonderland.morrow;

/** No global cache or exploration frontier. Cells own their entire silhouette, including at negative coordinates. */
public final class Archipelago {
    public static final int SPACING = 128;
    public static final int STREET = 160;
    public record Island(int x, int z, int y, int radius, int district, long salt) {}
    public record Column(int bottom, int top, boolean bridge) {
        public boolean empty() { return bottom >= top; }
    }
    private static final Column VOID = new Column(0, 0, false);

    static long mix(long seed, int x, int z) {
        long a = seed ^ x * 341873128712L ^ z * 132897987541L;
        a = (a ^ (a >>> 30)) * 0xbf58476d1ce4e5b9L;
        a = (a ^ (a >>> 27)) * 0x94d049bb133111ebL;
        return a ^ (a >>> 31);
    }

    public static Island island(long seed, int x, int z) {
        int u = Math.floorDiv(x + 64, SPACING), v = Math.floorDiv(z + 64, SPACING);
        int district = Math.abs(u) + Math.abs(v) > 1 ? -1
                : v < 0 ? 1 : u > 0 ? 2 : u < 0 ? 3 : v > 0 ? 4 : 0;
        long s = mix(seed, u, v);
        if (district >= 0) return new Island(u * SPACING, v * SPACING, STREET, 43, district, s);
        return new Island(u * SPACING + (int)(s & 31) - 16, v * SPACING + (int)((s >>> 5) & 31) - 16,
                104 + (int)((s >>> 10) & 127), 12 + (int)((s >>> 17) & 31), -1, s);
    }

    public static Column column(Island island, int x, int z) {
        int dx = x - island.x, dz = z - island.z;
        double r = Math.sqrt(dx * dx + dz * dz);
        double edge = island.radius + 2.2 * Math.sin(dx * .27 + (island.salt & 63))
                + 1.8 * Math.cos(dz * .38) + Math.sin((dx - dz) * .54);
        if (r > edge) {
            if (Math.min(Math.abs(x), Math.abs(z)) <= 3 && Math.max(Math.abs(x), Math.abs(z)) <= SPACING)
                return new Column(STREET - 3, STREET, true);
            return VOID;
        }
        double t = 1 - r / edge;
        int depth = 3 + (int)(island.radius * t * (1 + 0.32 * Math.sin(dx * .43) * Math.cos(dz * .29)))
                + (int)(mix(island.salt, x, z) & 3);
        return new Column(island.y - depth, island.y, false);
    }
    private Archipelago() {}
}
