package dev.twilightwonderland.combat.collision;

/** Attack time is measured in seconds, from the same timeline used to sample the pose. */
public record AttackWindow(double start, double end) {
    public AttackWindow {
        if (!Double.isFinite(start) || !Double.isFinite(end) || start < 0 || end <= start) {
            throw new IllegalArgumentException("Attack window must have a positive finite duration");
        }
    }

    /**
     * Clip a single uninterrupted pose interval to the active window. End is exclusive.
     * The caller owns attack cancellation; never pass an interval across a cancelled attack.
     */
    public BoxSweep.Result trace(double previousTime, double currentTime, BoxMotion attack, BoxMotion target) {
        if (!Double.isFinite(previousTime) || !Double.isFinite(currentTime)
                || previousTime < 0 || currentTime <= previousTime) {
            throw new IllegalArgumentException("Timeline must advance");
        }
        double overlapStart = Math.max(start, previousTime);
        double overlapEnd = Math.min(Math.nextDown(end), currentTime);
        if (overlapEnd < overlapStart) {
            return new BoxSweep.Result(BoxSweep.Status.MISS, Double.NaN, 0);
        }
        double span = currentTime - previousTime;
        double from = (overlapStart - previousTime) / span;
        double to = (overlapEnd - previousTime) / span;
        BoxSweep.Result result = BoxSweep.trace(attack.subInterval(from, to), target.subInterval(from, to));
        return new BoxSweep.Result(result.status(),
                result.isConfirmedHit() ? from + (to - from) * result.fraction() : Double.NaN, result.evaluations());
    }
}
