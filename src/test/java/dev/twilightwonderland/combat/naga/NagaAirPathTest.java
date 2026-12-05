package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class NagaAirPathTest {
    @Test void pathSearchPredictsAerialInterceptionAndKeepsTheWholeChainConnected(){
        var target=new NagaAirPath.Target(new Vec3(0,14,18),new Vec3(.08,0,0),.6,true);
        var path=NagaAirPath.select(Vec3.ZERO,List.of(target),(x,z)->0,p->true,2).orElseThrow();
        assertEquals(1.5,path.start().y);
        assertEquals(1.5,path.end().y);
        double closest=100;
        for(int i=0;i<=path.flightTicks();i++){
            closest=Math.min(closest,path.at(i/(double)path.flightTicks()).distanceTo(target.center().add(target.velocity().scale(18+i))));
            var body=path.body(i/(double)path.flightTicks(),12);
            for(int p=1;p<13;p++){
                double chord=body.get(p).center().distanceTo(body.get(p-1).center());
                assertTrue(chord>2&&chord<3.03,"Arc distance may compress the chord at bends, never separate it: "+chord);
            }
        }
        assertTrue(closest<2.5,"The selected diagonal must intercept predicted movement");
    }
    @Test void wormLeapBreaksOutGlidesAndDivesWithoutATangentSeam(){
        var path=new NagaAirPath(new Vec3(0,1.5,0),new Vec3(0,1.5,28),9,2,44);
        assertTrue(path.at(.23).y>path.at(.05).y+4);
        assertEquals(path.at(.34).y,path.at(.57).y,1e-7,"The crest is a forward glide, not a ballistic peak");
        assertTrue(path.at(.71).y>path.at(.96).y+4);
        for(double join:new double[]{0,1}){
            Vec3 in=path.at(join).subtract(path.at(join-.002)).normalize();
            Vec3 out=path.at(join+.002).subtract(path.at(join)).normalize();
            assertTrue(in.dot(out)>.999,"No hinge at the soil line: "+join);
        }
    }
    @Test void blockedOrUnsupportedLaunchesAreRejected(){
        var target=new NagaAirPath.Target(new Vec3(0,12,14),Vec3.ZERO,.5,true);
        assertTrue(NagaAirPath.select(Vec3.ZERO,List.of(target),(x,z)->0,p->false,0).isEmpty());
        assertTrue(NagaAirPath.select(Vec3.ZERO,List.of(target),(x,z)->Double.NaN,p->true,0).isEmpty());
    }
    @Test void pathSearchRejectsLandingsWithoutRoomForTheRecoveryCoil(){
        var target=new NagaAirPath.Target(new Vec3(0,12,14),Vec3.ZERO,.5,true);
        assertTrue(NagaAirPath.select(Vec3.ZERO,List.of(target),(x,z)->0,p->true,0,p->false).isEmpty(),
                "A clear mouth path cannot override unsupported recovery");
        var alternative=NagaAirPath.select(Vec3.ZERO,List.of(target),(x,z)->0,p->true,0,p->p.end().z<20).orElseThrow();
        assertTrue(alternative.end().z<20,"Select a supported alternative instead of the highest-scoring unsafe landing");
    }
    @Test void mouthSweepCannotTunnelThroughSeveralTargets(){
        Vec3 from=new Vec3(0,8,0),to=new Vec3(0,10,12);
        for(int z:new int[]{2,5,9})assertTrue(NagaAirPath.sweptMouth(from,to,new AABB(-.3,8,z-.3,.3,11,z+.3)));
        assertFalse(NagaAirPath.sweptMouth(from,to,new AABB(5,8,2,6,10,3)));
    }
    @Test void aBeautifulArcThatMissesThePrimaryIsNotAnAttackPlan(){
        var groundTarget=new NagaAirPath.Target(new Vec3(0,.7,18),Vec3.ZERO,.3,true);
        assertTrue(NagaAirPath.select(Vec3.ZERO,List.of(groundTarget),(x,z)->0,p->true,1).isEmpty(),
                "Do not repeatedly jump over a ground target just because the path is clear");
    }
    @Test void onlySustainedFlightOverridesRepetitionAndCooldown(){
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
    @Test void fanOpensBeforeAttackAndClosesGradually(){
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
