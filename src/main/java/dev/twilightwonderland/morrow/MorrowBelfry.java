package dev.twilightwonderland.morrow;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;

import static dev.twilightwonderland.morrow.MorrowLandmarks.*;
import static dev.twilightwonderland.morrow.MorrowLandmarks.LIGHT;
import static dev.twilightwonderland.morrow.MorrowLandmarks.STONE;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** An open lantern tower. The movement hangs inside four buttresses, not inside a solid shaft. */
final class MorrowBelfry {
    static void build(Plot p) {
        p.disc(-1, 23, STONE, BLUE);
        p.avenues(0);
        // Cross the well on two intersecting glass bridges. The gaps between them are open to the sky below.
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
            int r = radial(x, z);
            if (r > 8) continue;
            if (r == 8) {
                p.set(x, -1, z, JADE);
                if (Math.min(Math.abs(x), Math.abs(z)) > 2) p.set(x, 0, z, STONE);
            } else {
                p.column(x, -64, -2, z, AIR);
                int lane = Math.min(Math.abs(x), Math.abs(z));
                p.set(x, -1, z, lane < 2 ? DAWN : lane == 2 ? BRASS : AIR);
                if (lane == 2 && Math.max(Math.abs(x), Math.abs(z)) > 2) p.set(x, 0, z, IVORY);
            }
        }
        for (Rotation turn : Rotation.values()) {
            Plot side = p.at(0, 0, 0, turn);
            facade(side);
            clock(side);
            side.lamp(5, 24);
            side.lamp(-5, 24);
            // Offset cables through the unglazed quadrants; pairs have unequal drops.
            int bottom = -84 - turn.ordinal() * 15;
            side.column(4, bottom + 10, 71, 4, CHAIN);
            side.column(5, bottom + 10, 71, 4, CHAIN);
            side.box(4, bottom, 4, 5, bottom + 9, 5, BLUE);
            for (int h : new int[]{bottom, bottom + 2, bottom + 7, bottom + 9}) {
                side.box(4, h, 4, 5, h, 5, h == bottom || h == bottom + 9 ? INK : BRASS);
            }
            side.box(4, 72, 4, 5, 72, 14, INK);
            side.box(4, 72, 4, 14, 72, 5, INK);
        }

        p.column(0, -112, -2, 0, BRASS);
        p.column(0, 6, 68, 0, BRASS);
        wheel(p, 0, -113, 0, 7, JADE, false);
        wheel(p, -4, 29, 3, 5, BRASS, false);
        wheel(p, 4, 35, 3, 4, JADE, false);
        wheel(p.at(0, 0, 0, Rotation.CLOCKWISE_90), 0, 55, 0, 8, BRASS, true);
        wheel(p, 0, 78, 0, 8, JADE, true);
        p.box(-14, 68, 0, 14, 68, 0, BLUE);
        p.box(0, 68, -14, 0, 68, 14, BLUE);
        p.box(-14, 29, 3, -4, 29, 3, INK);
        p.box(4, 35, 3, 14, 35, 3, INK);
        stairs(p);
        crown(p);
        brokenProcession(p);
        gate(p.at(0, 0, 36, Rotation.NONE));
    }

    /** The old processional gallery winds up the outside, stopping short of the clock faces. */
    private static void brokenProcession(Plot p) {
        for (int x = -29; x <= 29; x++) for (int z = -29; z <= 29; z++) {
            double radius = Math.hypot(x, z);
            if (radius < 21 || radius >= 29) continue;
            double turn = (Math.atan2(x, z) + Math.PI) / (2 * Math.PI);
            for (int lap = 0; lap < 2; lap++) {
                double sweep = lap + turn;
                int h = 7 + (int)Math.floor(sweep * 39);
                if (h > 70 || sweep < .12 || sweep > .64 && sweep < .705 || sweep > 1.29 && sweep < 1.34) continue;
                int bay = (int)Math.floor(sweep * 48);
                if (radius < 24 && Math.max(Math.abs(x), Math.abs(z)) < 18) continue;
                if (radius < 27) {
                    p.set(x, h, z, radius < 22 ? BLUE : IVORY);
                    p.set(x, h - 1, z, radius < 25 ? INK : CHAR);
                    if (bay % 4 == 0 && radius < 25) p.column(x, h - 4, h - 2, z, FLUTE);
                } else if (radius < 28) {
                    p.column(x, h - 2, h, z, STONE);
                    p.set(x, h + 1, z, bay % 4 == 0 ? GREEN : IVORY);
                    if (bay % 4 == 0) p.set(x, h + 2, z, STONE_CAP);
                    if (bay % 9 == 1) p.column(x, h - 5 - Math.floorMod(x + z, 5), h - 3, z, LEAF);
                } else p.set(x, h - 1, z, bay % 8 == 1 ? MARK : WOOD);
            }
        }
        for (Rotation rot : Rotation.values()) {
            Plot side = p.at(0, 0, 0, rot);
            for (int x : new int[]{-10, 10}) {
                side.column(x, 1, 62, 15, CHAR);
                for (int h : new int[]{19, 43, 67}) {
                    for (int z = 15; z <= 22; z++) {
                        int y = h - (22 - z) * (22 - z) / 5;
                        side.column(x, y, y + 2, z, IVORY);
                        side.set(x + 1, y, z, STONE);
                    }
                    side.box(x - 1, h, 15, x + 1, h, 22, IVORY);
                }
            }
        }
    }

    private static void gate(Plot p) {
        for (int s : new int[]{-1, 1}) {
            int x = s * 10;
            p.box(x - 2, -6, -2, x + 2, 1, 2, STONE);
            p.box(x - 1, 2, -1, x + 1, 18, 1, CHAR);
            p.column(x, 2, 19, 2, FLUTE);
            p.column(x + 2 * s, 1, 15, 0, FLUTE);
            p.set(x, 3, 2, GREEN);
            p.set(x, 16, 2, SEAL);
            p.box(x - 2, 18, -2, x + 2, 19, 2, IVORY);
            p.box(x - 1, 20, -1, x + 1, 21, 1, STONE);
            p.column(x, 22, 25, 0, FLUTE);
            p.set(x, 26, 0, LIGHT);
            p.set(x, 27, 0, LIGHTNING_ROD);
            for (int i = 0; i < 10; i++) {
                int h = 23 - i * i / 8;
                p.box(i * s, h, -1, i * s, h + 3, 1, CHAR);
                p.column(i * s, h + 1, h + 2, 2, IVORY);
                p.set(i * s, h + 3, 2, i % 4 == 0 ? GREEN : STONE_CAP);
                if (i == 6 || i == 7) p.column(i * s, h - 5 + s, h, 2, LEAF);
            }
        }
        p.set(0, 24, 3, SEAL);
        p.pendant(0, 22, 18, 0);
    }

    private static void facade(Plot p) {
        // Recessed ribs behind the arches. The lower chamber is dim and enclosed;
        // keep a tall entrance on each axis, open clockwork and a sunlit crown.
        for (int x = -13; x <= 13; x++) {
            int d = Math.abs(x);
            int sill = d <= 3 ? 11 - d * d / 3 : 0;
            for (int h = sill; h <= 42; h++) {
                boolean lancet = (d == 6 || d == 7 || d == 10) && (h > 3 && h < 14 || h > 24 && h < 38);
                boolean oculus = d <= 4 && h > 25 && h < 38 && d * d + (h - 32) * (h - 32) < 20;
                p.set(x, h, 14, lancet || oculus ? DAWN : d == 4 || d == 9 ? FLUTE
                        : h % 12 == 0 ? INK : h < 4 ? BLUE : STONE);
            }
            if (d == 4 || d == 9) {
                p.column(x, 0, 17, 16, FLUTE);
                p.set(x, 3, 16, MARK);
                p.set(x, 15, 16, SEAL);
            }
            if (d < 4) p.set(x, sill, 15, d == 0 ? SEAL : BRASS);
        }
        // Four piers flare into flying buttresses at the street, then slim into pinnacles.
        p.box(14, 0, 14, 16, 109, 16, STONE);
        p.column(16, 0, 117, 16, FLUTE);
        p.column(15, 0, 108, 17, BLUE);
        p.column(17, 0, 108, 15, BLUE);
        for (int i = 0; i < 7; i++) {
            p.box(14, 0, 18 + i, 16, 17 - 2 * i, 18 + i, STONE);
            p.set(15, 18 - 2 * i, 18 + i, JADE);
            p.set(14, 18 - 2 * i, 18 + i, facing(STONE_STEP, NORTH));
            p.set(16, 18 - 2 * i, 18 + i, facing(STONE_STEP, NORTH));
        }
        for (int h : new int[]{0, 19, 43, 67, 104, 109}) {
            p.box(13, h, 13, 17, h, 17, INK);
            p.box(13, h + 1, 13, 17, h + 1, 17, IVORY);
            p.set(15, h + 1, 18, SEAL);
            p.set(18, h + 1, 15, MARK);
        }
        for (int h : new int[]{19, 43, 67, 104}) {
            p.box(-14, h, 14, 14, h + 1, 16, STONE);
            p.box(-14, h, 17, 14, h, 17, JADE);
            p.set(0, h, 17, LIGHT);
            for (int s : new int[]{-1, 1}) {
                for (int i = 0; i < 13; i++) {
                    int level = h - 1 - i * i / 16;
                    p.column(s * (i + 1), level - 1, level, 15, IVORY);
                    p.set(s * (i + 1), level - 1, 16, GREEN);
                    p.set(s * (i + 1), level, 16, i == 6 ? MARK : BLUE);
                }
                p.column(12 * s, h - 18, h - 1, 15, FLUTE);
                p.pendant(9 * s, h - 7, h - 10, 15);
            }
        }
        p.column(16, 118, 121, 16, JADE);
        p.set(16, 122, 16, LIGHT);
        p.set(16, 123, 16, LIGHTNING_ROD);
    }

    private static void clock(Plot p) {
        for (int x = -15; x <= 15; x++) for (int v = -15; v <= 15; v++) {
            int r = radial(x, v);
            if (r > 15) continue;
            boolean breakInRing = x >= 5 && x <= 7 && v > 0;
            p.set(x, 86 + v, 16, r == 15 ? INK : r >= 13 ? JADE : r == 12 && !breakInRing ? BRASS : IVORY);
            if (r == 14 && !breakInRing) p.set(x, 86 + v, 17, GREEN);
        }
        for (int i = 0; i < 60; i++) {
            double a = i * Math.PI / 30;
            for (int d = i % 5 == 0 ? 9 : 11; d <= 11; d++) {
                p.set((int) Math.round(d * Math.sin(a)), 86 + (int) Math.round(d * Math.cos(a)), 17,
                        i % 15 == 0 ? LIGHT : INK);
            }
        }
        for (int i = 0; i <= 9; i++) p.set(i / 3, 86 + i, 18, BLUE);
        for (int i = 0; i <= 7; i++) p.set(-i, 86 + i / 2, 18, INK);
        p.set(0, 86, 19, SEAL);
    }

    private static void wheel(Plot p, int x, int y, int z, int radius, Block metal, boolean missing) {
        for (int u = -radius - 1; u <= radius + 1; u++) for (int v = -radius - 1; v <= radius + 1; v++) {
            int r = radial(u, v);
            if (r > radius + 1 || missing && r < 3) continue;
            int tooth = (int) Math.round(Math.atan2(u, v) * 16 / Math.PI);
            if (r == radius + 1 ? tooth % 2 == 0 : r >= radius - 1 || r <= 3 || u == 0 || v == 0 || Math.abs(u) == Math.abs(v)) {
                p.set(x + u, y + v, z, r == 3 ? MARK : metal);
            }
        }
    }

    // 21 treads per side, two blocks wide. Twelve blocks gained per side, one flat corner per turn.
    private static void stairs(Plot p) {
        Rotation turn = Rotation.NONE;
        for (int flight = 0; flight < 9; flight++) {
            Plot q = p.at(0, 12 * flight, 0, turn);
            q.box(-12, -1, 11, -11, -1, 12, IVORY);
            for (int i = 0; i < 21; i++) {
                int x = i - 10, h = i * 12 / 21;
                int next = (i + 1) * 12 / 21;
                q.box(x, h - 1, 11, x, h - 1, 12, i % 5 == 0 ? LIGHT : STONE);
                if (next > h) for (int z = 11; z <= 12; z++) q.set(x, h, z, facing(STONE_STEP, EAST));
                q.set(x, h - 1, 10, BLUE);
                q.set(x, h, 10, JADE);
            }
            turn = turn.getRotated(Rotation.COUNTERCLOCKWISE_90);
        }
        for (Rotation rot : Rotation.values()) {
            Plot q = p.at(0, 0, 0, rot);
            q.box(-13, 107, 10, 13, 107, 13, STONE);
            q.box(-9, 108, 9, 9, 108, 9, JADE);
        }
    }

    private static void crown(Plot p) {
        for (Rotation rot : Rotation.values()) {
            Plot q = p.at(0, 0, 0, rot);
            for (int x : new int[]{-11, -6, 6, 11}) {
                q.column(x, 108, 120, 13, FLUTE);
                q.set(x, 119, 14, LIGHT);
            }
            q.box(-14, 120, 13, 14, 121, 14, IVORY);
            for (int x = -12; x <= 12; x += 3) q.set(x, 120, 15, bracket(BLUE_STEP, NORTH));
            for (int i = 0; i <= 13; i++) {
                int w = 14 - i, h = 122 + i + Math.max(0, i - 8);
                q.box(-w, h, w, w, h + (i >= 8 ? 1 : 0), w, i % 3 == 0 ? GREEN : JADE);
                q.set(0, h, w, BRASS);
                q.set(w, h, w, IVORY);
            }
        }
        p.column(0, 140, 143, 0, BRASS);
        p.set(0, 144, 0, LIGHT);
        p.set(0, 145, 0, LIGHTNING_ROD);
    }
}
