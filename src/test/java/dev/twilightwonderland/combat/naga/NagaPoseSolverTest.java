package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.joml.Quaterniond;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class NagaPoseSolverTest {
    @Test void groundConstraintKeepsLinksAboveFloorWithoutMovingTheAttackHead() {
        for (var action : new NagaAction[]{NagaAction.IDLE, NagaAction.BITE}) {
            var wanted = NagaMotions.worldPoses(action, .4, 12, Vec3.ZERO, 0);
            double[] floor = new double[wanted.size()];
            Arrays.fill(floor, 2.9);
            floor[0] = Double.NEGATIVE_INFINITY;
            var solved = NagaPoseSolver.solve(wanted, List.of(), floor);
            connected(solved);
            assertEquals(wanted.get(0).center(), solved.get(0).center());
            for (int part = 1; part < solved.size(); part++)
                assertTrue(solved.get(part).center().y >= floor[part] - 1e-7,
                        action + " part=" + part + " poses=" + solved);
        }
    }

    private static void connected(List<NagaCombat.PartPose> pose) {
        for(int i=1;i<pose.size();i++) {
            assertEquals(NagaPoseSolver.LINK_LENGTH,pose.get(i).center().distanceTo(pose.get(i-1).center()),1e-7);
            if(i>1) {
                Vec3 a=pose.get(i-1).center().subtract(pose.get(i-2).center()).normalize();
                Vec3 b=pose.get(i).center().subtract(pose.get(i-1).center()).normalize();
                assertTrue(a.dot(b)>=Math.cos(NagaPoseSolver.MAX_BEND)-1e-8);
            }
        }
    }
    @Test void everySourceFrameAndInterpolatedFrameHasFixedLengthAndBoundedBend() {
        for(var action:new NagaAction[]{NagaAction.BURROW_VERTICAL,NagaAction.BURROW_DIAGONAL,NagaAction.BURROW_TURN}) {
            for(int count:new int[]{2,7,12}) {
                List<NagaCombat.PartPose> previous=List.of();
                for(int tick=0;tick<=action.duration;tick++) {
                    var next=NagaPoseSolver.solve(NagaBurrowMotions.sample(action,tick,count),
                            tick==NagaBurrow.LOCK||tick==NagaBurrow.EMERGE?List.of():previous);
                    connected(next);
                    for(int i=2;i<next.size();i++)
                        assertTrue(next.get(0).center().distanceTo(next.get(i).center())>=NagaPoseSolver.HEAD_CLEARANCE-1e-7,
                                action+" head overlap at "+tick+" part "+i);
                    if(!previous.isEmpty() && tick!=NagaBurrow.LOCK && tick!=NagaBurrow.EMERGE)for(int i=0;i<next.size();i++){
                        double angle=2*Math.acos(Math.min(1,Math.abs(NagaPoseSolver.orientation(previous.get(i))
                                .dot(NagaPoseSolver.orientation(next.get(i))))));
                        assertTrue(angle<Math.toRadians(18.01),action+" angular jump at "+tick+" part "+i);
                    }
                    if(!previous.isEmpty())for(double f:new double[]{.25,.5,.75}) {
                        connected(NagaPoseSolver.interpolateChain(previous,next,f,next.size()));
                        if(tick!=NagaBurrow.EMERGE)assertTrue(next.get(0).center().distanceTo(previous.get(0).center())<=4.00001);
                    }
                    previous=next;
                }
            }
        }
    }
    @Test void clipBoundaryTransformsAreContinuous() {
        for(var action:new NagaAction[]{NagaAction.BURROW_VERTICAL,NagaAction.BURROW_DIAGONAL,NagaAction.BURROW_TURN})
            for(double boundary:new double[]{NagaBurrow.LAUNCH,NagaBurrow.LAND,
                    NagaBurrow.PEAK,action.duration-NagaBurrow.SETTLE,action.duration}) {
                var left=NagaBurrowMotions.sample(action,boundary-0.00001,12);
                var right=NagaBurrowMotions.sample(action,boundary+0.00001,12);
                for(int i=0;i<left.size();i++)
                    assertTrue(left.get(i).center().distanceTo(right.get(i).center())<.001,action+" boundary "+boundary+" part "+i);
            }
    }
    @Test void undergroundTurnHasNoExposedPartsAndLaunchNeckFollowsBelowHead() {
        for(var action:new NagaAction[]{NagaAction.BURROW_VERTICAL,NagaAction.BURROW_DIAGONAL,NagaAction.BURROW_TURN}) {
            List<NagaCombat.PartPose> previous=List.of();
            for(int tick=0;tick<=NagaBurrow.LAUNCH+16;tick++) {
                var source=NagaBurrowMotions.sample(action,tick,12);
                if(tick==NagaBurrow.LOCK) {
                    for(int i=0;i<source.size();i++) {
                        assertTrue(NagaDimensions.box(previous.get(i),i,false).boundsMax().y<-.1);
                        assertTrue(NagaDimensions.box(source.get(i),i,false).boundsMax().y<-.1);
                    }
                }
                var pose=NagaPoseSolver.solve(source,tick==NagaBurrow.LOCK?List.of():previous);
                if(tick>=NagaBurrow.LAUNCH) {
                    assertTrue(pose.get(0).center().y>pose.get(1).center().y+1,"Head must lead out of the ground");
                    assertTrue(pose.get(0).center().y>pose.get(12).center().y+12,"The tail must trail, not ride above the head");
                }
                previous=pose;
            }
        }
    }
    @Test void quaternionInterpolationHandlesVerticalPitchWithoutAnExtraSpin() {
        var a=new NagaCombat.PartPose(Vec3.ZERO,179,89.9F,179);
        var b=new NagaCombat.PartPose(Vec3.ZERO,-179,90.1F,-179);
        var midpoint=a.lerp(b,.5);
        Quaterniond expected=NagaPoseSolver.orientation(a).slerp(NagaPoseSolver.orientation(b),.5);
        assertEquals(1,Math.abs(expected.dot(NagaPoseSolver.orientation(midpoint))),1e-6);
    }
    @Test void packetBurstsUseTheServerClockAndSeverDoesNotRegrowBufferedTail() {
        var timeline=new NagaPoseTimeline();
        for(int tick=100;tick<=105;tick++) {
            List<NagaCombat.PartPose> parts=new ArrayList<>();
            for(int i=0;i<13;i++)parts.add(new NagaCombat.PartPose(new Vec3(tick,0,-i*4),0,0));
            timeline.accept(new NagaPoseTimeline.Frame(tick,1,NagaAction.BITE,tick-100,parts),tick-100);
        }
        assertEquals(103.5,timeline.sample(5.5).poses().get(0).center().x,1e-7);
        var cut=timeline.sample(5.5).poses().subList(0,5);
        timeline.accept(new NagaPoseTimeline.Frame(106,2,NagaAction.STAGGER,0,cut),6);
        assertEquals(5,timeline.sample(6).poses().size());
        timeline.accept(new NagaPoseTimeline.Frame(103,1,NagaAction.BITE,3,cut),6);
        assertEquals(5,timeline.sample(6.5).poses().size());
    }
    @Test void missedRenderFramesDoNotLeaveTheLeapBehindItsImpactClock() {
        var timeline=new NagaPoseTimeline();
        for(int tick=100;tick<=103;tick++)
            timeline.accept(new NagaPoseTimeline.Frame(tick,1,NagaAction.BURROW_DIAGONAL,tick-100,
                    List.of(new NagaCombat.PartPose(new Vec3(tick,0,0),0,0))),tick-100);
        assertEquals(101,timeline.sample(3).poses().get(0).center().x,1e-6);
        for(int tick=104;tick<=111;tick++)
            timeline.accept(new NagaPoseTimeline.Frame(tick,1,NagaAction.BURROW_DIAGONAL,tick-100,
                    List.of(new NagaCombat.PartPose(new Vec3(tick,0,0),0,0))),tick-100);
        assertEquals(109,timeline.sample(11).poses().get(0).center().x,1e-6);
        timeline.sample(10);
        assertEquals(109.5,timeline.sample(11.5).poses().get(0).center().x,1e-6,
                "A passenger's partial=0 query must not rewind the display clock");
    }
    @Test void slowerClientSimulationCannotAccumulateAnOldAirbornePose() {
        var timeline=new NagaPoseTimeline();
        for(int tick=0;tick<80;tick++) {
            int client=tick/2;
            timeline.accept(new NagaPoseTimeline.Frame(100+tick,1,NagaAction.BURROW_DIAGONAL,tick,
                    List.of(new NagaCombat.PartPose(new Vec3(tick,0,0),0,0))),client);
            var frame=timeline.sample(client+.5);
            assertTrue(tick-frame.age()<=4.0001,"A slow client must not display a fifteen-tick-old leap");
        }
    }
}
