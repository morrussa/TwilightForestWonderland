package dev.twilightwonderland.lake;

import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Arrays;

/** One lane of a scene-local, time-major movement buffer. No entity or world references. */
final class WatchTrail {
    static final int TICKS = 100;
    static final double MAX_STEP_SQR = 4 * 4;
    private static final double IDLE_SQR = 1.0E-5;
    private static final int WINDOW = TICKS + 1; // Current sample plus 100 steps back.
    private static final int WIDTH = 16;
    private static final int SIZE = WINDOW * WIDTH;

    /** A playback owns its lane until release; it cannot be overwritten by a new recording. */
    static final class Pool {
        private static final int CAPACITY = 256;
        private final ArrayDeque<WatchTrail> free = new ArrayDeque<>();
        private int allocated;

        @Nullable WatchTrail acquire() {
            if (free.isEmpty()) {
                if (allocated == CAPACITY) return null;
                Page page = new Page();
                for (int lane = 0; lane < WIDTH; lane++) free.addLast(new WatchTrail(page, lane));
                allocated += WIDTH;
            }
            return free.removeFirst();
        }

        void release(WatchTrail trail) {
            trail.length = 0;
            free.addFirst(trail);
        }
    }

    /** A page of entirely stationary targets needs just the latest pose in row zero. */
    private static final class Page {
        double[] x = new double[WIDTH], y = new double[WIDTH], z = new double[WIDTH];
        float[] yaw = new float[WIDTH], pitch = new float[WIDTH];
        float[] head = new float[WIDTH], body = new float[WIDTH], fall = new float[WIDTH];
        boolean[] grounded = new boolean[WIDTH];

        void expand() {
            if (x.length == SIZE) return;
            x = Arrays.copyOf(x, SIZE);
            y = Arrays.copyOf(y, SIZE);
            z = Arrays.copyOf(z, SIZE);
            yaw = Arrays.copyOf(yaw, SIZE);
            pitch = Arrays.copyOf(pitch, SIZE);
            head = Arrays.copyOf(head, SIZE);
            body = Arrays.copyOf(body, SIZE);
            fall = Arrays.copyOf(fall, SIZE);
            grounded = Arrays.copyOf(grounded, SIZE);
        }

        double distanceSqr(int a, int b) {
            double dx = x[a] - x[b], dy = y[a] - y[b], dz = z[a] - z[b];
            return dx * dx + dy * dy + dz * dz;
        }
    }

    private final Page page;
    private final int lane;
    private int lastTick, latest, length, stationaryTicks;
    private double[] velocity; // Only projectiles need velocity on release.

    private WatchTrail(Page page, int lane) {
        this.page = page;
        this.lane = lane;
    }

    boolean seen(int tick) {
        return length != 0 && lastTick == tick;
    }

    boolean idle() {
        return length == 1;
    }

    void record(int tick, Vec3 pos, @Nullable Vec3 motion, float yaw, float pitch, float head,
                float body, boolean grounded, float fallDistance) {
        if (seen(tick)) return;
        if (length != 0) {
            double step = pos.distanceToSqr(page.x[latest], page.y[latest], page.z[latest]);
            if (tick != lastTick + 1 || step > MAX_STEP_SQR) {
                length = 0;
            } else if (step == 0) {
                // Only collapse exact duplicates at the idle end. A pause inside a trip costs real ticks.
                if (idle() || ++stationaryTicks >= TICKS) length = 0;
            } else {
                stationaryTicks = 0;
            }
        }
        if (length == 0) {
            latest = lane;
            stationaryTicks = 0;
        } else {
            if (length == 1) page.expand();
            latest += WIDTH;
            if (latest >= SIZE) latest -= SIZE;
        }
        lastTick = tick;
        length = Math.min(length + 1, WINDOW);
        page.x[latest] = pos.x;
        page.y[latest] = pos.y;
        page.z[latest] = pos.z;
        page.yaw[latest] = yaw;
        page.pitch[latest] = pitch;
        page.head[latest] = head;
        page.body[latest] = body;
        page.grounded[latest] = grounded;
        page.fall[latest] = fallDistance;
        if (motion != null) {
            if (velocity == null) velocity = new double[3 * WINDOW];
            int v = 3 * (latest / WIDTH);
            velocity[v] = motion.x;
            velocity[v + 1] = motion.y;
            velocity[v + 2] = motion.z;
        }
    }

    private int index(int age) {
        int i = latest - age * WIDTH;
        return i < 0 ? i + SIZE : i;
    }

    private double distanceSqr(Vec3 now, int age) {
        int i = index(age);
        return now.distanceToSqr(page.x[i], page.y[i], page.z[i]);
    }

    /** Trim idle ends, not intermediate pauses or return trips. A blocked cast leaves the lane intact. */
    @Nullable Cursor reverse(Vec3 now) {
        if (length == 0 || distanceSqr(now, 0) > MAX_STEP_SQR) return null;
        int start = 0;
        while (start < length && distanceSqr(now, start) <= IDLE_SQR) start++;
        int end = Math.min(length, start + TICKS);
        while (end > start + 1 && page.distanceSqr(index(end - 1), index(end - 2)) <= IDLE_SQR) end--;
        for (int age = start; age < end; age++) {
            if (distanceSqr(now, age) >= 0.01) return new Cursor(start, end);
        }
        return null;
    }

    final class Cursor {
        private int age;
        private final int end;

        private Cursor(int start, int end) {
            this.age = start;
            this.end = end;
        }

        int remaining() { return end - age; }
        void advance() { age++; }
        float yaw() { return page.yaw[index(age)]; }
        float pitch() { return page.pitch[index(age)]; }
        float head() { return page.head[index(age)]; }
        float body() { return page.body[index(age)]; }
        boolean grounded() { return page.grounded[index(age)]; }
        float fallDistance() { return page.fall[index(age)]; }

        Vec3 position() {
            int i = index(age);
            return new Vec3(page.x[i], page.y[i], page.z[i]);
        }

        Vec3 reversedLastVelocity() {
            int v = 3 * (index(age - 1) / WIDTH);
            return new Vec3(-velocity[v], -velocity[v + 1], -velocity[v + 2]);
        }

        /** The packet must outlive this cursor and any subsequent reuse of the lane. */
        double[] coordinates() {
            double[] xyz = new double[remaining() * 3];
            int out = 0;
            for (int a = age; a < end; a++) {
                int i = index(a);
                xyz[out++] = page.x[i];
                xyz[out++] = page.y[i];
                xyz[out++] = page.z[i];
            }
            return xyz;
        }
    }
}
