package dev.twilightwonderland.combat.collision;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.OptionalDouble;

/**
 * Immutable combat geometry in world blocks. Independent of rendering and entity damage.
 * All fifteen SAT axes are tested; the enclosing AABB is only a broad-phase shape.
 */
public final class OrientedBox {
    static final double EPSILON = 1.0e-9;
    private final Vector3d center;
    private final Vector3d halfSize;
    private final Quaterniond orientation;
    private final Vector3d[] axes;

    public OrientedBox(Vector3dc center, Vector3dc halfSize, Quaterniondc orientation) {
        requireFinite(center);
        requireFinite(halfSize);
        if (halfSize.x() <= 0 || halfSize.y() <= 0 || halfSize.z() <= 0) {
            throw new IllegalArgumentException("Omit disabled boxes instead of giving them zero or negative size");
        }
        double lengthSquared = orientation.lengthSquared();
        if (!Double.isFinite(lengthSquared) || lengthSquared < 1.0e-20) {
            throw new IllegalArgumentException("Orientation must be a finite, nonzero quaternion");
        }
        this.center = new Vector3d(center);
        this.halfSize = new Vector3d(halfSize);
        this.orientation = new Quaterniond(orientation).normalize();
        this.axes = new Vector3d[] {
                this.orientation.transform(new Vector3d(1, 0, 0)),
                this.orientation.transform(new Vector3d(0, 1, 0)),
                this.orientation.transform(new Vector3d(0, 0, 1))
        };
    }

    public static OrientedBox axisAligned(Vector3dc min, Vector3dc max) {
        requireFinite(min);
        requireFinite(max);
        return new OrientedBox(new Vector3d(min).lerp(max, 0.5),
                new Vector3d(max).sub(min).mul(0.5), new Quaterniond());
    }

    public Vector3d center() {
        return new Vector3d(center);
    }

    public Vector3d halfSize() {
        return new Vector3d(halfSize);
    }

    public Quaterniond orientation() {
        return new Quaterniond(orientation);
    }

    public double radius() {
        return halfSize.length();
    }

    public Vector3d boundsMin() {
        return new Vector3d(center).sub(worldHalfSize());
    }

    public Vector3d boundsMax() {
        return new Vector3d(center).add(worldHalfSize());
    }

    private Vector3d worldHalfSize() {
        return new Vector3d(
                projectionRadius(new Vector3d(1, 0, 0)),
                projectionRadius(new Vector3d(0, 1, 0)),
                projectionRadius(new Vector3d(0, 0, 1)));
    }

    public OrientedBox inflated(double distance) {
        if (!Double.isFinite(distance) || distance < 0) {
            throw new IllegalArgumentException("Inflation must be finite and nonnegative");
        }
        return new OrientedBox(center, new Vector3d(halfSize).add(distance, distance, distance), orientation);
    }

    public boolean intersects(OrientedBox other) {
        Vector3d separation = new Vector3d(other.center).sub(center);
        for (Vector3d axis : separatingAxes(other)) {
            if (axis.lengthSquared() < 1.0e-20) continue;
            double tolerance = EPSILON * axis.length();
            if (Math.abs(separation.dot(axis)) > projectionRadius(axis) + other.projectionRadius(axis) + tolerance) {
                return false;
            }
        }
        return true;
    }

    /** Nearest intersection fraction along the finite segment, including a start inside the box. */
    public OptionalDouble raycast(Vector3dc from, Vector3dc to) {
        requireFinite(from);
        requireFinite(to);
        Vector3d relative = new Vector3d(from).sub(center);
        Vector3d direction = new Vector3d(to).sub(from);
        double enter = 0, exit = 1;
        for (int i = 0; i < 3; i++) {
            double p = relative.dot(axes[i]);
            double v = direction.dot(axes[i]);
            double extent = halfSize.get(i);
            if (Math.abs(v) < 1.0e-15) {
                if (Math.abs(p) > extent + EPSILON) return OptionalDouble.empty();
            } else {
                double first = (-extent - p) / v;
                double last = (extent - p) / v;
                enter = Math.max(enter, Math.min(first, last));
                exit = Math.min(exit, Math.max(first, last));
                if (enter > exit) return OptionalDouble.empty();
            }
        }
        return OptionalDouble.of(enter);
    }

    double projectionRadius(Vector3dc axis) {
        return halfSize.x * Math.abs(axis.dot(axes[0]))
                + halfSize.y * Math.abs(axis.dot(axes[1]))
                + halfSize.z * Math.abs(axis.dot(axes[2]));
    }

    Vector3d[] separatingAxes(OrientedBox other) {
        Vector3d[] result = new Vector3d[15];
        for (int i = 0; i < 3; i++) {
            result[i] = new Vector3d(axes[i]);
            result[i + 3] = new Vector3d(other.axes[i]);
            for (int j = 0; j < 3; j++) {
                result[6 + i * 3 + j] = axes[i].cross(other.axes[j], new Vector3d());
            }
        }
        return result;
    }

    static void requireFinite(Vector3dc value) {
        if (!Double.isFinite(value.x()) || !Double.isFinite(value.y()) || !Double.isFinite(value.z())) {
            throw new IllegalArgumentException("Coordinates must be finite");
        }
    }
}
