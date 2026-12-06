package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NagaAirPathTest {
    static NagaAirPath.Quarry quarry(Vec3 feet, Vec3 velocity) {
        Vec3 center=feet.add(0,.7,0);
        return new NagaAirPath.Quarry(new NagaAirPath.Target(center,velocity),new AABB(center,center).inflate(.5,.7,.5),
                feet,feet.add(0,1.2,0),Vec3.ZERO,true);
    }

    static NagaAirPath best(NagaAirPath.Quarry target) {
        return NagaAirPath.ambushes(Vec3.ZERO,target,List.of(),(x,z)->0,(a,b)->true,false).get(0).path();
    }

    @Test void targetHeightSelectsAnInterceptRatherThanOneFixedApex() {
        for (double height : new double[]{5,10,29}) {
            var target=quarry(new Vec3(0,height,18),new Vec3(.08,0,0));
            var path=best(target);
            assertTrue(path.rise()>=5&&path.rise()<=30);
            assertEquals(height,path.rise(),2.8,"Rise is measured from the surface, not the buried pose");
            assertTrue(NagaAirPath.estimate(path,target,(a,b)->true).contact()>=0);
            for(int age=0;age<=NagaAction.AIR_HUNT.duration;age++){
                double t=path.progress(age);
                var body=path.body(t,12);
                assertEquals(path.mouth(t),NagaRoar.mouth(body.get(0)),"Collision must use the rendered mouth");
                for(int p=1;p<body.size();p++){
                    double chord=body.get(p).center().distanceTo(body.get(p-1).center());
                    assertTrue(chord>1.9&&chord<3.06,"The connected spine must follow the arc: "+chord);
                }
            }
        }
        var tooHigh=quarry(new Vec3(0,35,18),Vec3.ZERO);
        assertTrue(NagaAirPath.ambushes(Vec3.ZERO,tooHigh,List.of(),(x,z)->0,(a,b)->true,false).isEmpty());
    }

    @Test void snakeBreaksOutBendsAcrossTheCrestAndDivesWithoutATangentSeam() {
        var path=new NagaAirPath(new Vec3(0,1.5,0),new Vec3(0,1.5,28),9,3.7,44);
        assertTrue(path.at(.23).y>path.at(.05).y+4);
        assertEquals(path.at(.34).y,path.at(.57).y,1e-7,"The crest leads into a sweep, not a ballistic peak");
        assertTrue(path.at(.34).x-path.at(.69).x>3,"The neck bends across the forward path");
        assertTrue(path.at(.71).y>path.at(.96).y+4);
        for(double join:new double[]{0,1}){
            Vec3 in=path.at(join).subtract(path.at(join-.002)).normalize();
            Vec3 out=path.at(join+.002).subtract(path.at(join)).normalize();
            assertTrue(in.dot(out)>.999,"No hinge at the soil line: "+join);
        }
    }

    @Test void occludedOrUnsupportedTargetsDoNotProduceAnArc() {
        var target=quarry(new Vec3(0,12,14),Vec3.ZERO);
        assertTrue(NagaAirPath.ambushes(Vec3.ZERO,target,List.of(),(x,z)->0,(a,b)->false,false).isEmpty());
        assertTrue(NagaAirPath.ambushes(Vec3.ZERO,target,List.of(),(x,z)->Double.NaN,(a,b)->true,false).isEmpty());
        assertTrue(NagaAirPath.ambushes(Vec3.ZERO,quarry(new Vec3(0,0,18),Vec3.ZERO),List.of(),(x,z)->0,(a,b)->true,false).isEmpty());
    }

    @Test void mouthSweepCannotTunnelThroughSeveralTargets() {
        Vec3 from=new Vec3(0,8,0),to=new Vec3(0,10,12);
        for(int z:new int[]{2,5,9})assertTrue(NagaAirPath.sweptMouth(from,to,new AABB(-.3,8,z-.3,.3,11,z+.3)));
        assertFalse(NagaAirPath.sweptMouth(from,to,new AABB(5,8,2,6,10,3)));
    }

    @Test void heavyGroundBurstDoesNotPredictMovementThroughTheWholeWarning() {
        Vec3 center = new Vec3(0,2,18), burst = new Vec3(0,0,-.55);
        var heavy = new NagaAirPath.Target(center,burst,12);
        assertEquals(11.4,heavy.predicted(42).z,1e-6);
        assertEquals(heavy.predicted(18),heavy.predicted(52));
        assertTrue(new NagaAirPath.Target(center,burst).predicted(42).z<0);
    }

    @Test void slamMeasuresTheBodyEdgeButDoesNotHitAFlyerAboveTheImpact() {
        var at=new Vec3(0,.35,0);
        assertTrue(NagaAirPath.slamReaches(at,new AABB(3,0,-2,8,5,2),0));
        assertFalse(NagaAirPath.slamReaches(at,new AABB(5,0,-2,10,5,2),0));
        assertFalse(NagaAirPath.slamReaches(at,new AABB(-1,5,-1,1,8,1),5));
    }

    @Test void onlySustainedFlightOverridesRepetitionAndCooldown() {
        var memory=new NagaAirMemory();var tactics=new NagaTactics();
        for(int i=0;i<15;i++)memory.tick(true);
        assertFalse(memory.persistent());
        tactics.started(NagaAction.BURROW);
        assertEquals(NagaAction.IDLE,tactics.choose(EnumSet.of(NagaAction.BURROW),15,false,false,.5,memory));
        for(int i=0;i<100;i++)memory.tick(true);
        assertTrue(memory.persistent());
        assertEquals(NagaAction.BURROW,tactics.choose(EnumSet.of(NagaAction.BURROW),15,false,false,.5,memory));
        for(int i=0;i<25;i++)memory.tick(false);
        assertFalse(memory.persistent());
    }

    @Test void fanOpensBeforeAttackAndClosesGradually() {
        double open=.12;
        for(int i=0;i<20;i++)open=NagaTailFan.step(open,NagaAction.TAIL,i);
        assertEquals(1,open,1e-6);
        assertNotEquals(0,NagaTailFan.rattle(NagaAction.TAIL,21,open));
        double after=NagaTailFan.step(open,NagaAction.IDLE,0);
        assertTrue(after>.9,"Closing cannot snap");
        for(int i=0;i<25;i++)after=NagaTailFan.step(after,NagaAction.IDLE,0);
        assertEquals(.12,after,1e-6);
    }
}
