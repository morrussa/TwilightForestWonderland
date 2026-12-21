package dev.twilightwonderland.morrow;

import static dev.twilightwonderland.morrow.Archipelago.*;

/** A continuous shelf cut by faults. All decisions are in world coordinates, not relative to the generating chunk. */
final class MorrowFrontier {
    enum Region { HEART, CHALK, ASHWOOD, VIADUCT, SEA }
    enum Road { NONE, BLUE, GOLD, STREET, TRAIL }
    record Span(Road road, boolean eastWest, int along, int lane, int height, boolean broken) {
        static final Span NONE = new Span(Road.NONE, false, 0, 0, 0, false);
        boolean present() { return road != Road.NONE; }
    }
    record Ground(Region region, Column column, Span span) {}
    record Haven(int x, int z, int y, int radius, long salt) {}

    private static final Column AIR = new Column(0, 0, false);
    private static final Ground SEA = new Ground(Region.SEA, AIR, Span.NONE);

    // Retain the original nine cells, including the low roofs seen from the swings.
    static boolean heart(int x, int z) {
        return x >= -192 && x < 192 && z >= -192 && z < 192;
    }

    private static double shelf(long seed, int x, int z) {
        return field(seed + 673, x, z, 448) + .38 * field(seed + 59, x, z, 151);
    }

    static Region region(long seed, int x, int z) {
        if (heart(x, z)) return Region.HEART;
        int distance = Math.max(Math.abs(x), Math.abs(z));
        int lane = Math.min(Math.abs(x), Math.abs(z));
        // Two axial walks out of the city and two old service lines. Let the hinterland take
        // over at an irregular shoreline rather than imposing a ring of identical islands.
        if (distance < 470 && lane < 100 + 31 * field(seed + 116, x, z, 71)) {
            if (x < -lane || z < -lane) return Region.VIADUCT;
            return x > z ? Region.CHALK : Region.ASHWOOD;
        }
        double level = shelf(seed, x, z);
        if (level < -.28) return Region.SEA;
        if (level < -.04) return Region.VIADUCT;
        return field(seed + 193, x, z, 240) + .28 * field(seed + 77, x, z, 94) < 0
                ? Region.ASHWOOD : Region.CHALK;
    }

    // A dark blue line climbs to a signal belfry, a yellow one descends to the old gate.
    // The other two streets cross the first fault on foot. No planned break on the way out.
    static Span span(long seed, Region region, int x, int z) {
        boolean alongX = Math.abs(x) > Math.abs(z);
        int t = alongX ? x : z, lane = alongX ? z : x;
        int n = Math.abs(t);
        if (n >= 156 && n <= 400 && Math.abs(lane) <= 3) {
            if (t < 0) {
                int rise = Math.min(12, Math.max(0, (n - 258) / 3));
                return new Span(alongX ? Road.GOLD : Road.BLUE, alongX, n, lane,
                        STREET + (alongX ? -rise : rise), n > 362 && n < 389);
            }
            if (n <= 331) return new Span(alongX ? Road.STREET : Road.TRAIL, alongX, n, lane, STREET, false);
        }
        if (region != Region.VIADUCT || n < 480) return Span.NONE;
        // Parallel remnants follow contour lines through the shallows, never through deep sea.
        boolean horizontal = (seed & 1) == 0;
        int cross = horizontal ? z : x;
        int row = Math.floorDiv(cross + 96, 192);
        long style = mix(seed + 471, row, 17);
        int side = cross - (row * 192 + (int)(style & 63) - 32);
        if (Math.abs(side) > 3) return Span.NONE;
        int along = horizontal ? x : z;
        int bay = Math.floorDiv(along, 48);
        boolean gap = (mix(style, bay, 29) & 3) == 0 && Math.floorMod(along, 48) > 9
                && Math.floorMod(along, 48) < 39;
        boolean blue = (style & 64) == 0;
        return new Span(blue ? Road.BLUE : Road.GOLD, horizontal, along, side, STREET + (blue ? 12 : -12), gap);
    }

    static Ground ground(long seed, int x, int z) {
        Region kind = region(seed, x, z);
        Span road = span(seed, kind, x, z);
        if (road.present() && !road.broken()) {
            int dist = Math.abs(Math.floorMod(road.along(), 48) - 24);
            int depth = 3 + (Math.abs(road.lane()) == 3 ? dist * dist / 32 : 0);
            return new Ground(kind, new Column(road.height() - depth, road.height(), true), road);
        }
        if (kind == Region.SEA) {
            Haven haven = haven(seed, x, z);
            if (haven == null) return SEA;
            double d = Math.hypot(x - haven.x(), z - haven.z());
            double edge = haven.radius() + 2 * field(haven.salt(), x, z, 6);
            if (d >= edge) return SEA;
            return new Ground(kind, new Column(haven.y() - 4 - (int)((edge - d) * 1.6), haven.y(), false), road);
        }
        if (kind == Region.VIADUCT) {
            // A pier survives even where the span on either side of it has fallen.
            if (road.present() && Math.floorMod(road.along(), 24) <= 1 && Math.abs(road.lane()) >= 2)
                return new Ground(kind, new Column(road.height() - 46, road.height() - 5, true), road);
            return new Ground(kind, AIR, road);
        }
        double coarse = field(seed + 121, x, z, 46);
        double broken = field(seed + 491, x, z, 12);
        double coast = shelf(seed, x, z) + .16 * coarse + .07 * broken;
        int distance = Math.max(Math.abs(x), Math.abs(z));
        double apron = Math.max(0, 1 - Math.min(Math.hypot(x - 339, z), Math.hypot(x, z - 339)) / 114);
        double fault = Math.abs(field(seed + 511, x, z, 101) + .15 * coarse + .04 * broken);
        double land = Math.min(Math.max(coast, apron * 1.8 - .35), fault - .066 + apron * .23);
        land = Math.min(land, (distance - 222) / 80.0 + .24 * coarse);
        if (land <= 0) return new Ground(kind, AIR, road);
        double relief = Math.min(1, land * 5);
        int rise = kind == Region.ASHWOOD ? (int)Math.round((6 * coarse + 2 * broken)
                * Math.min(1, Math.abs(x) / 14.0)) : 0;
        int bottom = STREET - 8 - (int)(37 * Math.sqrt(relief) + 12 * Math.abs(broken) + 16 * Math.abs(coarse));
        return new Ground(kind, new Column(bottom, STREET + rise, false), road);
    }

    // At most one tiny remnant in a 256-square, and only well inside a large cloud bank.
    static Haven haven(long seed, int x, int z) {
        int u = Math.floorDiv(x, 256), v = Math.floorDiv(z, 256);
        long s = mix(seed + 783, u, v);
        if ((s & 3) != 0) return null;
        int cx = u * 256 + 64 + (int)(s >>> 5 & 127), cz = v * 256 + 64 + (int)(s >>> 13 & 127);
        if (Math.max(Math.abs(x - cx), Math.abs(z - cz)) > 20
                || Math.max(Math.abs(cx), Math.abs(cz)) < 544 || shelf(seed, cx, cz) > -.58) return null;
        return new Haven(cx, cz, 128 + (int)(s >>> 26 & 63), 10 + (int)(s >>> 22 & 7), s);
    }

    private MorrowFrontier() {}
}
