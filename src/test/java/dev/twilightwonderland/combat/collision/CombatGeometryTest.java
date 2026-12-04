package dev.twilightwonderland.combat.collision;

import org.joml.Quaterniond;
import org.joml.Matrix3d;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CombatGeometryTest {
    private static OrientedBox box(double x, double y, double z, double hx, double hy, double hz) {
        return new OrientedBox(new Vector3d(x, y, z), new Vector3d(hx, hy, hz), new Quaterniond());
    }

    private static BoxMotion stationary(OrientedBox box) {
        return new BoxMotion(box, box);
    }

    @Test
    void diagonalTailDoesNotHitEmptyCornersOfItsEnclosingBox() {
        OrientedBox tail = new OrientedBox(new Vector3d(), new Vector3d(3, 0.25, 0.25),
                new Quaterniond().rotationY(Math.PI / 4));
        OrientedBox victim = box(2, 0, 2, 0.1, 0.1, 0.1);
        assertTrue(OrientedBox.axisAligned(tail.boundsMin(), tail.boundsMax()).intersects(victim));
        assertFalse(tail.intersects(victim));
        assertTrue(tail.intersects(box(1, 0, -1, 0.1, 0.1, 0.1)));
    }

    @Test
    void finiteRaysHitTheRotatedPartAndMissEmptySpace() {
        OrientedBox tail = new OrientedBox(new Vector3d(), new Vector3d(3, 0.25, 0.25),
                new Quaterniond().rotationY(Math.PI / 4));
        assertTrue(tail.raycast(new Vector3d(2, -2, 2), new Vector3d(2, 2, 2)).isEmpty());
        assertEquals(0.4375, tail.raycast(new Vector3d(0, -2, 0), new Vector3d(0, 2, 0)).orElseThrow(), 1.0e-9);
        assertTrue(tail.raycast(new Vector3d(0, -2, 0), new Vector3d(0, -1, 0)).isEmpty());
        assertEquals(0, tail.raycast(new Vector3d(), new Vector3d(0, 3, 0)).orElseThrow());
    }

    @Test
    void skewPartsSeparatedOnlyAlongAnEdgeCrossProductDoNotCollide() {
        // Both sets of face normals overlap: the nine edge axes must also be tested.
        Quaterniond first = new Quaterniond().setFromNormalized(new Matrix3d(
                -0.3238872422511729, -0.6528587685165903, 0.6847426397398745,
                -0.9039749580636743, 0, -0.4275854010531446,
                0.27915287836722835, -0.7574796554172274, -0.5901679778912868));
        Quaterniond second = new Quaterniond().setFromNormalized(new Matrix3d(
                0.6699870644007081, 0.20399341564380002, -0.713795502864579,
                0.7291274041506244, 0, 0.6843779865809334,
                0.13960860307407133, -0.9789722602678668, -0.1487371896121833));
        OrientedBox a = new OrientedBox(new Vector3d(), new Vector3d(2, 0.1, 0.1), first);
        OrientedBox b = new OrientedBox(new Vector3d(-0.0030285734683275223, -0.19198047649115324, 0.6416404545307159),
                new Vector3d(2, 0.1, 0.1), second);
        Vector3d delta = b.center().sub(a.center());
        Vector3d[] axes = a.separatingAxes(b);
        for (int i = 0; i < 6; i++) {
            assertTrue(Math.abs(delta.dot(axes[i])) <= a.projectionRadius(axes[i]) + b.projectionRadius(axes[i]));
        }
        assertFalse(a.intersects(b));
        assertFalse(b.intersects(a));
    }

    @Test
    void fastBiteHitsBetweenTicksWithoutInflatingTheWholePath() {
        BoxMotion bite = new BoxMotion(box(-5, 1, 0, 0.25, 0.25, 0.25), box(5, 1, 0, 0.25, 0.25, 0.25));
        BoxMotion player = stationary(box(0, 1, 0, 0.3, 0.9, 0.3));
        assertFalse(bite.from().intersects(player.from()));
        assertFalse(bite.to().intersects(player.to()));
        BoxSweep.Result result = BoxSweep.trace(bite, player);
        assertEquals(BoxSweep.Status.HIT, result.status());
        assertEquals(0.445, result.fraction(), 1.0e-7);
        assertEquals(BoxSweep.Status.MISS, BoxSweep.trace(bite, stationary(box(0, 1, 2, 0.3, 0.9, 0.3))).status());
    }

    @Test
    void movingVictimsAreSampledAtTheSameTimeAsTheAttack() {
        BoxMotion bite = new BoxMotion(box(-5, 0, 0, 0.1, 0.1, 0.1), box(5, 0, 0, 0.1, 0.1, 0.1));
        // The paths cross spatially at the origin, but at very different times.
        BoxMotion escaped = new BoxMotion(box(0, 0, -1, 0.1, 0.1, 0.1), box(0, 0, 9, 0.1, 0.1, 0.1));
        assertEquals(BoxSweep.Status.MISS, BoxSweep.trace(bite, escaped).status());
        BoxMotion simultaneous = new BoxMotion(box(0, 0, -5, 0.1, 0.1, 0.1), box(0, 0, 5, 0.1, 0.1, 0.1));
        assertEquals(BoxSweep.Status.HIT, BoxSweep.trace(bite, simultaneous).status());
    }

    @Test
    void rotatingTailFindsIntermediateContactAndKeepsHeight() {
        OrientedBox start = new OrientedBox(new Vector3d(), new Vector3d(3, 0.15, 0.15),
                new Quaterniond().rotationY(-Math.PI / 4));
        OrientedBox end = new OrientedBox(new Vector3d(), new Vector3d(3, 0.15, 0.15),
                new Quaterniond().rotationY(Math.PI / 4));
        BoxMotion motion = new BoxMotion(start, end);
        OrientedBox player = box(2.5, 0, 0, 0.15, 0.15, 0.15);
        assertFalse(start.intersects(player));
        assertFalse(end.intersects(player));
        BoxSweep.Result result = BoxSweep.trace(motion, stationary(player));
        assertEquals(BoxSweep.Status.HIT, result.status());
        assertTrue(motion.at(result.fraction()).intersects(player));
        assertEquals(BoxSweep.Status.MISS,
                BoxSweep.trace(motion, stationary(box(2.5, 3, 0, 0.15, 0.15, 0.15))).status());
    }

    @Test
    void exhaustedRotationBudgetDoesNotTurnBroadPhaseOverlapIntoDamage() {
        BoxMotion motion = new BoxMotion(
                new OrientedBox(new Vector3d(), new Vector3d(3, 0.1, 0.1), new Quaterniond().rotationY(-Math.PI / 4)),
                new OrientedBox(new Vector3d(), new Vector3d(3, 0.1, 0.1), new Quaterniond().rotationY(Math.PI / 4)));
        BoxSweep.Result result = BoxSweep.trace(motion, stationary(box(0, 0, 2.2, 0.1, 0.1, 0.1)),
                new BoxSweep.Budget(3, 8));
        assertEquals(BoxSweep.Status.UNRESOLVED, result.status());
        assertFalse(result.isConfirmedHit());
    }

    @Test
    void damageIsRestrictedToTheActivePartOfTheTimeline() {
        BoxMotion lunge = new BoxMotion(box(-5, 0, 0, 0.2, 0.2, 0.2), box(5, 0, 0, 0.2, 0.2, 0.2));
        BoxMotion player = stationary(box(0, 0, 0, 0.3, 0.9, 0.3));
        assertEquals(BoxSweep.Status.MISS, new AttackWindow(0.7, 0.9).trace(0, 1, lunge, player).status());
        assertEquals(BoxSweep.Status.HIT, new AttackWindow(0.4, 0.6).trace(0, 1, lunge, player).status());
        assertEquals(BoxSweep.Status.MISS, new AttackWindow(0.4, 0.6).trace(0.6, 1, lunge, player).status());
    }

    @Test
    void oneAttackSharesContactDeduplicationAcrossAllBodyPartsAndCancelsImmediately() {
        AttackContacts contacts = new AttackContacts();
        UUID player = UUID.randomUUID(), teammate = UUID.randomUUID();
        assertTrue(contacts.resolve("tail_sweep", player));
        assertFalse(contacts.resolve("tail_sweep", player));
        assertTrue(contacts.resolve("tail_sweep", teammate));
        assertTrue(contacts.resolve("second_lunge", player));
        contacts.cancel();
        assertFalse(contacts.resolve("second_lunge", teammate));
    }

    @Test
    void raysKeepTheirNearestPartIdentityAndPassThroughBodyGaps() {
        BodyHitboxes parts = new BodyHitboxes(List.of(
                new BodyHitboxes.Part("head", box(0, 1, 0, 1, 1, 1)),
                new BodyHitboxes.Part("body_1", box(0, 1, 4, 1, 1, 1))));
        assertEquals("head", parts.raycast(new Vector3d(0, 1, -5), new Vector3d(0, 1, 8)).orElseThrow().partId());
        assertEquals("body_1", parts.raycast(new Vector3d(0, 1, 8), new Vector3d(0, 1, -5)).orElseThrow().partId());
        assertTrue(parts.raycast(new Vector3d(-5, 1, 2), new Vector3d(5, 1, 2)).isEmpty());
        assertTrue(new BodyHitboxes(List.of()).raycast(new Vector3d(), new Vector3d(0, 1, 8)).isEmpty());
    }

    @Test
    void emptyCoilCenterDoesNotBecomeOneLargeHurtBox() {
        BodyHitboxes ring = new BodyHitboxes(List.of(
                new BodyHitboxes.Part("north", box(0, 1, 4, 3, 1, 0.75)),
                new BodyHitboxes.Part("south", box(0, 1, -4, 3, 1, 0.75)),
                new BodyHitboxes.Part("east", box(4, 1, 0, 0.75, 1, 3)),
                new BodyHitboxes.Part("west", box(-4, 1, 0, 0.75, 1, 3))));
        assertFalse(ring.intersects(box(0, 1, 0, 0.3, 0.9, 0.3)));
        assertTrue(ring.intersects(box(4, 1, 0, 0.3, 0.9, 0.3)));
    }

    @Test
    void badInputsCannotProduceNaNHitboxesAndStoredGeometryIsImmutable() {
        assertThrows(IllegalArgumentException.class, () ->
                box(Double.NaN, 0, 0, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () ->
                box(0, 0, 0, 1, 0, 1));
        assertThrows(IllegalArgumentException.class, () ->
                new OrientedBox(new Vector3d(), new Vector3d(1), new Quaterniond(0, 0, 0, 0)));
        OrientedBox a = box(0, 0, 0, 1, 1, 1);
        a.center().set(100, 100, 100);
        assertTrue(a.intersects(box(0, 0, 0, 0.1, 0.1, 0.1)));
        assertThrows(IllegalArgumentException.class, () ->
                new BoxMotion(a, box(0, 0, 0, 2, 1, 1)));
    }
}
