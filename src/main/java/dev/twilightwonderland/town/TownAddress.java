package dev.twilightwonderland.town;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.Vec3;

/** Coordinates are feet positions relative to the entrance floor, not sea level.
 * A landing is shared by two flights. Its street always continues straight ahead. */
public enum TownAddress implements StringRepresentable {
    FLORIST("florist", 1, -2, 15, 0, -4, 21),
    APOTHECARY("apothecary", 2, 6, 25, 1, 4, 21),
    COLLECTOR("collector", 3, 6, 29, 2, -4, 27),
    BAKER("baker", 4, 6, 27, 0, 4, 25),
    TAILOR("tailor", 6, 6, 28, 1, -4, 25),
    POSTMASTER("postmaster", 7, 6, 25, 2, 4, 27),
    GROWER("grower", 8, 6, 26, 0, 4, 23);

    public static final int CYCLE = 7200;
    public enum Activity { WORK, PORCH, VISIT, TEA, SHELTER }
    private final String id;
    private final int floor;
    private final int wave;
    private final BlockPos shop;
    private final BlockPos porch;
    private final BlockPos guest;
    private final BlockPos tea;

    TownAddress(String id, int floor, int across, int depth, int wave, int teaX, int teaZ) {
        this.id = id;
        this.floor = floor;
        this.wave = wave;
        // The flower stall faces the forest; the cottages all face their bridges.
        shop = street(floor, across, floor == 1 ? depth : depth + 2);
        porch = floor == 1 ? street(floor, 5, 17) : street(floor, across, depth - 6);
        guest = floor == 1 ? street(floor, 1, 15) : street(floor, across, depth - 3);
        tea = new BlockPos(teaX, 46, teaZ);
    }

    @Override public String getSerializedName() { return id; }
    public String key() { return "entity.twilight_wonderland.capfolk." + id; }
    public int floor() { return floor; }
    public BlockPos shop() { return shop; }
    public BlockPos chair() { return new BlockPos(tea.getX() < 0 ? -2 : 2, 46, tea.getZ()); }
    public Direction facing() { return floor == 1 ? Direction.SOUTH : direction(floor).getOpposite(); }

    public static TownAddress byId(String name) {
        for (var address : values()) if (address.id.equals(name)) return address;
        return FLORIST;
    }

    public Activity activity(long gameTime, boolean raining) {
        if (raining) return Activity.SHELTER;
        // The sun in Wonderland is fixed. Three staggered shifts keep shops staffed during tea.
        int t = Math.floorMod(gameTime + (long) wave * (CYCLE / 3), CYCLE);
        if (t < 3000) return Activity.WORK;
        if (t < 3800) return Activity.PORCH;
        if (t < 5100) return Activity.VISIT;
        return Activity.TEA;
    }

    public BlockPos destination(Activity activity) {
        return switch (activity) {
            case WORK, SHELTER -> shop;
            case PORCH -> porch;
            case VISIT -> {
                var neighbour = switch (this) {
                    case FLORIST, BAKER -> COLLECTOR;
                    case COLLECTOR -> APOTHECARY;
                    case APOTHECARY -> FLORIST;
                    case TAILOR -> BAKER;
                    case GROWER -> POSTMASTER;
                    case POSTMASTER -> TAILOR;
                };
                // All neighbours are on their work shift when visited. Two callers share VIII.
                yield this == FLORIST ? neighbour.guest.east() : neighbour.guest;
            }
            case TEA -> tea;
        };
    }

    private static Direction direction(int floor) {
        return switch (floor % 4) {
            case 1 -> Direction.SOUTH;
            case 2 -> Direction.EAST;
            case 3 -> Direction.NORTH;
            default -> Direction.WEST;
        };
    }

    private static BlockPos street(int floor, int across, int depth) {
        var side = direction(floor);
        return new BlockPos(0, floor * 9 + 1, 0).relative(side, depth)
                .relative(side.getCounterClockWise(), across);
    }

    /** Keep individual paths short, even between streets almost directly above one another. */
    public static BlockPos waypoint(BlockPos anchor, Vec3 feet, BlockPos destination) {
        double h = feet.y - anchor.getY() - 1;
        int floor = destination.getY() / 9;
        int here = Math.max(0, Math.min(10, (int) Math.round(h / 9)));
        double x = feet.x - anchor.getX() - .5, z = feet.z - anchor.getZ() - .5;
        boolean inStairs = Math.abs(x) < 8 && Math.abs(z) < 8;
        // The vanilla path smoother will cut diagonally across the open trapdoors used
        // for chair backs. Turn on the clear boards beyond the last row, in both directions.
        if (here == 5 && (!inStairs || Math.abs(h - 45) <= .75)) {
            if (floor == 5 && (destination.getX() < 0 || destination.getZ() >= 29)) {
                if (x > 0 && z < 28.7) return anchor.offset(5, 46, 30);
                if (destination.getZ() < 29 && x > -4) return anchor.offset(-5, 46, 30);
            } else if (floor != 5 && !inStairs) {
                if (x < 0 && z < 28.7) return anchor.offset(-5, 46, 30);
                if (x < 4 && z >= 28.7) return anchor.offset(5, 46, 30);
            }
        }
        if (inStairs) {
            if (h < floor * 9 - .75) here = Math.max(1, (int) Math.floor((h + .75) / 9) + 1);
            else if (h > floor * 9 + .75) here = Math.min(10, (int) Math.ceil((h - .75) / 9) - 1);
            else return anchor.offset(destination);
        } else if (floor == here) {
            return anchor.offset(destination);
        }
        return anchor.offset(street(here, 6, 6));
    }
}
