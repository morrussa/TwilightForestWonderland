package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NagaPressureTest {
    @Test void onlyBurstDamageArmsAResponseAndTheCooldownCannotBankAnotherBurst() {
        var pressure = new NagaPressure();
        pressure.hurt(0, 10, 120);
        pressure.hurt(60, 10, 120);
        pressure.hurt(61, 0, 120);
        assertFalse(pressure.ready(61));
        pressure.hurt(70, 4, 120);
        pressure.hurt(70, 3, 120);
        assertTrue(pressure.ready(70));
        assertFalse(pressure.ready(171));
        pressure.spent(80);
        pressure.hurt(799, 85, 120);
        pressure.hurt(800, 3, 120);
        assertFalse(pressure.ready(800));
        pressure.hurt(804, 14, 120);
        assertTrue(pressure.ready(804));
        assertEquals(200, NagaAction.SUBMERGED.duration);
    }

    private static NagaAirPath.Quarry quarry(boolean carryable,Vec3 guard) {
        var center = new Vec3(0,.75,18);
        return new NagaAirPath.Quarry(new NagaAirPath.Target(center,Vec3.ZERO,.5,true),
                new AABB(center,center).inflate(.5,.75,.5),center.add(0,-.75,0),center.add(0,.5,0),guard,carryable);
    }

    @Test void lowArcPrefersEarlierGrabsAndKeepsEvenTheUndergroundSpineContinuous() {
        var plans = NagaAirPath.ambushes(Vec3.ZERO,quarry(true,Vec3.ZERO),List.of(),(x,z)->0,(a,b)->true,true);
        var best = plans.get(0);
        assertTrue(best.damage() >= 75);
        assertTrue(best.contact() < 16);
        assertTrue(best.path().height() < 3);
        assertTrue(best.score() > plans.get(plans.size()-1).score());
        List<NagaCombat.PartPose> last = best.path().body(best.path().progress(0),12);
        for(int age=1;age<=NagaAction.AIR_HUNT.duration;age++){
            var points=best.path().body(best.path().progress(age),12);
            for(int i=1;i<points.size();i++)
                assertTrue(points.get(i).center().distanceTo(points.get(i-1).center())>2.1
                        &&points.get(i).center().distanceTo(points.get(i-1).center())<3.03,"Continuous chord at "+age);
            for(int i=0;i<points.size();i++)
                assertTrue(points.get(i).center().distanceTo(last.get(i).center())<3.8,"Discontinuous arc at "+age);
            last=points;
        }
    }

    @Test void noncarryableTargetsUseBothImpactsAndOccludedPlansAreDiscarded() {
        var big = quarry(false,Vec3.ZERO);
        var plans = NagaAirPath.ambushes(Vec3.ZERO,big,List.of(),(x,z)->0,(a,b)->true,true);
        assertEquals(60, plans.get(0).damage());
        assertTrue(plans.get(0).contact() >= 0);
        assertTrue(NagaAirPath.ambushes(Vec3.ZERO,big,List.of(),(x,z)->0,(a,b)->false,true).isEmpty());
        var front = new NagaAirPath(new Vec3(0,1.5,13),new Vec3(0,1.5,22),1.25,0,50);
        assertEquals(0,NagaAirPath.estimate(front,quarry(true,new Vec3(0,0,-1)),(a,b)->true).damage());
        var flank = new NagaAirPath(new Vec3(0,1.5,23),new Vec3(0,1.5,14),1.25,0,50);
        assertTrue(NagaAirPath.estimate(flank,quarry(true,new Vec3(0,0,-1)),(a,b)->true).damage() >= 70);
    }
}
