package dev.twilightwonderland.combat.collision;

import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * One uninterrupted pose interval: linear center motion and shortest-arc quaternion interpolation.
 * Split animation curves at keyframes and discontinuities; do not sweep a teleport or a removed part.
 */
public record BoxMotion(OrientedBox from, OrientedBox to) {
    public BoxMotion {
        if (from == null || to == null || !from.halfSize().equals(to.halfSize())) {
            throw new IllegalArgumentException("A motion interval requires two boxes of identical size");
        }
    }

    public OrientedBox at(double fraction) {
        if (!Double.isFinite(fraction) || fraction < 0 || fraction > 1) {
            throw new IllegalArgumentException("Fraction must be in [0, 1]");
        }
        return new OrientedBox(from.center().lerp(to.center(), fraction), from.halfSize(),
                from.orientation().slerp(to.orientation(), fraction));
    }

    public double angularTravel() {
        Quaterniond a = from.orientation(), b = to.orientation();
        // atan2 remains accurate for very small rotations and handles q and -q identically.
        Quaterniond relative = a.conjugate().mul(b);
        double vectorLength = Math.sqrt(relative.x * relative.x + relative.y * relative.y + relative.z * relative.z);
        return 2 * Math.atan2(vectorLength, Math.abs(relative.w));
    }

    public boolean isTranslationOnly() {
        return angularTravel() == 0.0;
    }

    public Vector3d displacement() {
        return to.center().sub(from.center());
    }

    /** Maximum distance any point can move from the midpoint pose over this fraction of the interval. */
    double midpointMotionBound(double intervalWidth) {
        return displacement().length() * intervalWidth * 0.5
                + 2 * from.radius() * Math.sin(angularTravel() * intervalWidth * 0.25);
    }

    public BoxMotion subInterval(double start, double end) {
        if (start > end) throw new IllegalArgumentException("Reversed interval");
        return new BoxMotion(at(start), at(end));
    }
}
