package dev.twilightwonderland.morrow;

/** No global cache or exploration frontier. Cells own their entire silhouette, including at negative coordinates. */
public final class Archipelago {
    public static final int SPACING = 128;
    public static final int STREET = 160;
    static final int CLOUD_DECK = 116;
    public record Island(int x, int z, int y, int radius, int district, long salt) {}
    /** One cloud cell fits exactly four chunks on each axis, including its satellite. */
    record Drift(Island crag, Island chip, Island sunken) {}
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
        if (district >= 0) return new Island(u * SPACING, v * SPACING, STREET,
                switch (district) { case 1 -> 52; case 0, 2 -> 49; default -> 46; }, district, s);
        // The south-facing swing and lookout frame this single cell. A low residential
        // terrace keeps the next rank of distant spires visible above the rooftops.
        if (u == -1 && v == 1) {
            return new Island(-SPACING - 12 + (int)(s & 15), SPACING - 12 + (int)((s >>> 5) & 15),
                    132 + (int)((s >>> 10) & 7), 32 + (int)((s >>> 17) & 7), -1, s);
        }
        return new Island(u * SPACING + (int)(s & 15) - 8, v * SPACING + (int)((s >>> 5) & 15) - 8,
                104 + (int)((s >>> 10) & 127), 16 + (int)((s >>> 17) & 31), -1, s);
    }

    static int buildingHeight(Island island, long style) {
        int storeys = (int)((style >>> 3) & 7);
        if (Math.floorDiv(island.x + 64, SPACING) == -1 && Math.floorDiv(island.z + 64, SPACING) == 1)
            storeys %= 2; // 139 + 11 + 6 blocks of copper spire = 156, below street level.
        return 6 + 5 * storeys;
    }

    // Smooth fields in world coordinates, shared by the cliff strata and patches of windblown ash.
    static double field(long salt, int x, int z, int scale) {
        int u = Math.floorDiv(x, scale), v = Math.floorDiv(z, scale);
        double a = (x - u * scale) / (double) scale, b = (z - v * scale) / (double) scale;
        a *= a * (3 - 2 * a);
        b *= b * (3 - 2 * b);
        double north = (mix(salt, u, v) >> 40) * (1 - a) + (mix(salt, u + 1, v) >> 40) * a;
        double south = (mix(salt, u, v + 1) >> 40) * (1 - a) + (mix(salt, u + 1, v + 1) >> 40) * a;
        return (north * (1 - b) + south * b) / 8388608;
    }

    public static Column column(Island island, int x, int z) {
        int dx = x - island.x, dz = z - island.z;
        double r = Math.sqrt(dx * dx + dz * dz);
        boolean city = island.district >= 0;
        double folds = field(island.salt, x, z, 11), fracture = field(island.salt + 1, x, z, 4);
        double edge = island.radius + (city ? 7 : 5) * folds + 2.5 * fracture;
        if (r > edge) {
            if (Math.min(Math.abs(x), Math.abs(z)) <= 3 && Math.max(Math.abs(x), Math.abs(z)) <= SPACING) {
                int span = Math.abs(Math.max(Math.abs(x), Math.abs(z)) - 64);
                return new Column(STREET - 3 - span * span / 31, STREET, true);
            }
            return VOID;
        }
        double t = 1 - r / edge, ribs = field(island.salt + 2, x, z, 6);
        double skirt = Math.max(0, Math.min(1, (r - (city ? 35 : island.radius * .62)) / (city ? 10 : 6)));
        if (city) skirt *= Math.max(0, Math.min(1, (Math.min(Math.abs(dx), Math.abs(dz)) - 4) / 6.0));
        int rise = (int) Math.round(skirt * (6 * folds + 3 * ribs + 1.6 * fracture - 1));
        int depth = 6 + (int)(island.radius * (.52 * Math.sqrt(t) + .67 * t * t)
                + 10 * Math.abs(ribs) + 15 * Math.pow(Math.max(0, fracture), 3));
        return new Column(Math.max(5, island.y + Math.min(0, rise) - depth), island.y + rise, false);
    }

    static Drift drift(Island main, int x, int z) {
        int u = Math.floorDiv(x, 64), v = Math.floorDiv(z, 64);
        long s = mix(main.salt ^ 0x51ab191eL, u, v);
        int cx = u * 64 + 32, cz = v * 64 + 32;
        int sx = (s & 1) == 0 ? 1 : -1, sz = (s & 2) == 0 ? 1 : -1;
        int radius = 8 + (int)(s >>> 2 & 15);
        // Leave an open shaft round the hands, and a clear view up the northern avenue.
        int ox = main.district == 1 || main.district == 0 ? Integer.signum(cx - main.x) : sx;
        int oz = main.district == 1 ? Integer.signum(cz - main.z) : sz;
        int altitude = 216 + (int)(s >>> 8 & 63);
        if (main.district < 0) {
            altitude = Math.max(altitude, Math.min(296, main.y + 90));
            radius = Math.min(radius, (altitude - main.y - 40) / 2);
        }
        var crag = new Island(cx + 5 * ox, cz + 5 * oz, altitude, radius, -2, s);
        var chip = new Island(cx - 18 * ox, cz - 18 * oz, Math.min(298, altitude + 28),
                main.district == 1 ? 0 : 3 + (int)(s >>> 15 & 7), -2, ~s);
        var sunken = new Island(cx + 12 * Integer.signum(cx - main.x), cz + 12 * Integer.signum(cz - main.z),
                Math.min(main.y - 55, 59 + (int)(s >>> 20 & 31)),
                6 + (int)(s >>> 26 & 7), -2, s ^ 0x3765d1L);
        return new Drift(crag, chip, sunken);
    }

    static Column fragment(Island rock, int x, int z) {
        int dx = x - rock.x, dz = z - rock.z;
        int r = rock.radius;
        if (r == 0 || Math.max(Math.abs(dx), Math.abs(dz)) > r + 3) return VOID;
        double fault = field(rock.salt, x, z, 5), flutes = field(rock.salt + 1, x, z, 3);
        double edge = r + 2.25 * fault + 1.25 * flutes;
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d > edge) return VOID;
        double t = 1 - d / edge;
        int top = rock.y + (int)Math.round(Math.min(1, d / 4) * (3 * fault + 1.5 * flutes - 1));
        int depth = (int)(r * (.72 * Math.sqrt(t) + .45 * t + .5 * Math.abs(flutes))
                + 11 * Math.pow(Math.max(0, fault), 4));
        return new Column(top - depth - 2, top, false);
    }
    private Archipelago() {}
}
