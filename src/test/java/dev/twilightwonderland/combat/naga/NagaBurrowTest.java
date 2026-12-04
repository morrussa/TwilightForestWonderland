package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NagaBurrowTest {
    @Test void allThreeArcsReachTheLockedTargetAndLand() {
        for (var action : new NagaAction[]{NagaAction.BURROW_VERTICAL, NagaAction.BURROW_DIAGONAL, NagaAction.BURROW_TURN}) {
            Vec3 origin = new Vec3(10, 64, 20), target = origin.add(10, 23, 4), landing = origin.add(14, 0, 6);
            var plan = new NagaBurrow.Plan(origin, target, landing, action);
            assertTrue(plan.anchor(NagaBurrow.LAUNCH).distanceTo(origin) < 0.001);
            assertTrue(plan.head(NagaBurrowMotions.peakTick(action)).distanceTo(target.add(0, 0.5, 0)) < 0.01);
            assertTrue(plan.anchor(NagaBurrow.LAND).distanceTo(landing) < 0.001);
            for (double tick = NagaBurrow.LAUNCH; tick <= action.duration; tick += 0.25) {
                Vec3 point = plan.head(tick);
                assertTrue(Double.isFinite(point.length()));
                var parts=plan.poses(tick,12);
                assertEquals(13,parts.size());
            }
            assertFalse(action.active(32));
            assertFalse(action.active(NagaBurrow.LAND));
        }
    }
    @Test void sourceDiveDisappearsUndergroundAndTurnIsNotAnInventedFullSpin() {
        var buried=NagaBurrowMotions.sample(NagaAction.BURROW_VERTICAL,NagaBurrow.LOCK,12);
        assertTrue(buried.stream().allMatch(p->p.center().y<0));
        for(int tick=NagaBurrow.LAUNCH;tick<=NagaBurrow.LAND;tick++) {
            float roll=NagaBurrowMotions.sample(NagaAction.BURROW_TURN,tick,12).get(0).roll();
            assertTrue(Float.isFinite(roll)&&Math.abs(roll)<=180);
        }
    }
    @Test void reachGateAccountsForBothStandingAndBitingHeightAndShortBody() {
        assertTrue(NagaBurrow.reachHeight(12) > 8);
        assertTrue(NagaBurrow.reachHeight(3) < NagaBurrow.reachHeight(12));
        assertEquals(NagaAction.BURROW_DIAGONAL, NagaBurrow.choose(3, 0));
        assertEquals(NagaAction.BURROW_DIAGONAL, NagaBurrow.choose(18, 0));
        assertEquals(NagaAction.BURROW_TURN, NagaBurrow.choose(18, 1));
    }
    @Test void digEntryHasNoWorldTranslationOrRotationForAnyHeading() {
        for(float yaw:new float[]{0,45,90,179,-179,-90}) {
            var start=NagaBurrowMotions.rest(new Vec3(123,70,-91),yaw,12);
            var first=NagaBurrowMotions.enter(start,0,12);
            for(int i=0;i<start.size();i++){
                assertEquals(start.get(i).center(),first.get(i).center());
                assertEquals(1,Math.abs(NagaPoseSolver.orientation(start.get(i))
                        .dot(NagaPoseSolver.orientation(first.get(i)))),1e-8);
            }
            var next=NagaBurrowMotions.enter(start,0.0001,12);
            for(int i=0;i<start.size();i++)assertTrue(next.get(i).center().distanceTo(start.get(i).center())<.001);
        }
    }
    @Test void apexVelocityIsContinuousAndDescentAcceleratesIntoContact() {
        for(var action:new NagaAction[]{NagaAction.BURROW_VERTICAL,NagaAction.BURROW_DIAGONAL,NagaAction.BURROW_TURN}) {
            var plan=new NagaBurrow.Plan(Vec3.ZERO,new Vec3(0,24,0),new Vec3(0,0,14),action,90);
            double dt=.001;
            Vec3 incoming=plan.head(NagaBurrow.PEAK).subtract(plan.head(NagaBurrow.PEAK-dt)).scale(1/dt);
            Vec3 outgoing=plan.head(NagaBurrow.PEAK+dt).subtract(plan.head(NagaBurrow.PEAK)).scale(1/dt);
            assertTrue(incoming.distanceTo(outgoing)<.001,"No velocity discontinuity at the crest");
            assertTrue(incoming.horizontalDistance()>.2,"A directly overhead target still needs a turning tangent");
            double early=plan.head(NagaBurrow.PEAK+3).y-plan.head(NagaBurrow.PEAK+4).y;
            double impact=plan.head(NagaBurrow.LAND-1).y-plan.head(NagaBurrow.LAND).y;
            assertTrue(impact>early*3,"A slam accelerates down instead of easing to a floating stop");
            var launch=plan.poses(NagaBurrow.LAUNCH,12);
            assertTrue(launch.get(12).center().subtract(launch.get(0).center()).horizontalDistance()>5,
                    "The launch must not start as a vertical rod");
        }
    }
    @Test void impactContinuesIntoGroundThenUsesSourceEmergenceToStandUp() {
        var plan=new NagaBurrow.Plan(Vec3.ZERO,new Vec3(12,24,0),new Vec3(24,0,0),NagaAction.BURROW_DIAGONAL);
        assertTrue(plan.head(NagaBurrow.LAND+8).y<0,"The head dives through the impact point");
        var buried=plan.poses(NagaBurrow.EMERGE,12);
        for(var p:buried)assertTrue(p.center().y<-3,"The whole body must follow into the shaft");
        var end=NagaBurrowMotions.recover(plan,NagaBurrow.END,12);
        var rest=NagaBurrowMotions.rest(plan.landing(),plan.yaw(),12);
        for(int i=0;i<rest.size();i++)assertTrue(end.get(i).center().distanceTo(rest.get(i).center())<1e-6);
        assertTrue(end.get(0).center().y>6,"Recovery must return to an alert raised head, not a dead-looking sprawl");
    }
}
