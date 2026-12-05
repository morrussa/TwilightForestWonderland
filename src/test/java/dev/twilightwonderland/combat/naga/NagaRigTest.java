package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class NagaRigTest {
    private static List<NagaCombat.PartPose> rest(int count, float yaw) {
        return NagaRig.idle(Vec3.ZERO, yaw, count, 0, (x,z)->0);
    }
    @Test void wholeBodyMovesHaveContinuousSupportedEndpoints() {
        for (var action : NagaAction.values()) {
            if (action == NagaAction.IDLE||action==NagaAction.OBSERVE||action==NagaAction.BURROW
                    ||action==NagaAction.SUBMERGED||action==NagaAction.AIR_HUNT||action==NagaAction.EMERGE) continue;
            for (int count : new int[]{3,6,12}) {
                if (action == NagaAction.TAIL && count < 8 || action == NagaAction.SCATTER && count < 6) continue;
                var initial = rest(count, 0); var previous = initial;
                for (int tick = 1; tick <= action.duration; tick++) {
                    var pose = NagaRig.action(initial, action, tick, 0, Vec3.ZERO, 1, (x,z)->0);
                    String at = action+" count="+count+" tick="+tick;
                    assertEquals(count+1, pose.size(), at);
                    double lowest = Double.POSITIVE_INFINITY;
                    for (int i = 0; i < pose.size(); i++) {
                        double bottom = NagaDimensions.box(pose.get(i),i,false).boundsMin().y;
                        lowest = Math.min(lowest,bottom);
                        assertTrue(bottom >= -.025,at+" penetrates floor part="+i+" bottom="+bottom);
                        assertTrue(previous.get(i).center().distanceTo(pose.get(i).center()) <= NagaSourceMotion.maximumStep(action,count),
                                at+" exceeds source velocity budget part="+i);
                        if (i > 0) assertTrue(pose.get(i).center().distanceTo(pose.get(i-1).center()) <= 4.5,at+" separated links");
                    }
                    assertTrue(lowest < .4,at+" floats above ground");
                    previous = pose;
                }
                Vec3 delta = NagaSourceMotion.endOffset(action);
                if(action==NagaAction.TAIL)continue;
                var ending = NagaRig.idle(delta,NagaSourceMotion.endYaw(action),count,0,(x,z)->0);
                for (int i = 0; i < ending.size(); i++)
                    assertEquals(0,ending.get(i).center().distanceTo(previous.get(i).center()),1e-5,action+" endpoint");
            }
        }
    }
    @Test void biteAndRoarUseTheRearSpineAndNeverAddAFakeLunge() {
        for (var action : new NagaAction[]{NagaAction.BITE,NagaAction.ROAR}) {
            var first = NagaSourceMotion.frame(action,0);
            double rearTravel = 0;
            for (int i = 1; i <= action.duration; i++)
                for (int part = 5; part < 13; part++)
                    rearTravel = Math.max(rearTravel,first.points().get(part).distanceTo(NagaSourceMotion.frame(action,i).points().get(part)));
            assertTrue(rearTravel > .5,action+" has a frozen rear");
        }
        for (int tick = 0; tick <= NagaAction.BITE.duration; tick++)
            assertTrue(NagaSourceMotion.frame(NagaAction.BITE,tick).root().horizontalDistance() < .4,"Bite root slides");
    }
    @Test void nativeRecoveryContinuesForwardAndDoubleBiteHasTwoSeparateWindows() {
        var before = NagaSourceMotion.frame(NagaAction.BITE,48);
        var recovered = NagaSourceMotion.frame(NagaAction.BITE,76);
        assertTrue(before.points().get(0).distanceTo(recovered.points().get(0)) > 2);
        assertEquals(1,NagaAction.DOUBLE_BITE.strike(32));
        assertEquals(0,NagaAction.DOUBLE_BITE.strike(51));
        assertEquals(2,NagaAction.DOUBLE_BITE.strike(63));
    }
    @Test void sourceLocomotionActuallyTransfersWeightAndAdvancesItsRoot() {
        var move = NagaSourceMotion.frame(NagaAction.ADVANCE,NagaAction.ADVANCE.duration);
        assertTrue(move.root().z > 8);
        assertTrue(NagaSourceMotion.frame(NagaAction.RETREAT,74).root().z < -8);
        assertTrue(NagaSourceMotion.frame(NagaAction.STRAFE_RIGHT,74).root().x > 15);
        assertTrue(NagaSourceMotion.frame(NagaAction.STRAFE_LEFT,74).root().x < -15);
        assertTrue(NagaSourceMotion.frame(NagaAction.CHARGE,90).root().z > 18);
    }
    @Test void sourceMotionAdaptsToHeadingWithoutSplicingTheShoulder() {
        var initial = rest(12,0);
        for (float yaw : new float[]{-25,25}) {
            var previous = initial;
            for (double tick = 0; tick <= NagaAction.BITE.duration; tick += .5) {
                var pose = NagaRig.action(initial,NagaAction.BITE,tick,yaw,Vec3.ZERO,1,(x,z)->0);
                for (int i = 1; i < pose.size(); i++) assertTrue(pose.get(i).center().distanceTo(pose.get(i-1).center()) < 4.5);
                for (int i = 0; i < pose.size(); i++) assertTrue(previous.get(i).center().distanceTo(pose.get(i).center()) < 3,
                        "heading="+yaw+" tick="+tick+" part="+i+" step="+previous.get(i).center().distanceTo(pose.get(i).center()));
                previous = pose;
            }
        }
    }
    @Test void unloadedGroundCannotInventAContact() {
        assertTrue(NagaRig.idle(Vec3.ZERO,0,12,0,(x,z)->Double.NaN).isEmpty());
    }
    @Test void acousticEventsRemainInTheOpenJawPhase() {
        for (var action : new NagaAction[]{NagaAction.ROAR,NagaAction.RESONATE})
            assertTrue(NagaRig.jaw(action,action.eventTick()) > 30,action+" sound releases with a closed jaw");
    }
    @Test void renderedAndSweptRotationsPreserveTheContactArcBetweenTicks() {
        var initial=rest(12,0);
        for (var action:new NagaAction[]{NagaAction.BITE,NagaAction.TAIL,NagaAction.CHARGE}) {
            var previous=initial;
            for(int tick=1;tick<=action.duration;tick++){
                var next=NagaRig.action(initial,action,tick,0,Vec3.ZERO,1,(x,z)->0);
                for(double t:new double[]{.25,.5,.75}){
                    var mixed=NagaCombat.interpolate(previous,next,t);
                    for(int i=0;i<mixed.size();i++)
                        assertTrue(NagaDimensions.box(mixed.get(i),i,false).boundsMin().y>=-.001,
                                "Visual/contact interpolation clips floor: "+action+" tick="+tick+" part="+i);
                }
                previous=next;
            }
        }
    }
    @Test void tailKeepsItsNewHeadingInsteadOfDraggingTheHeadBackwards(){
        var initial=rest(12,0);
        int end=NagaSourceMotion.sourceEnd(NagaAction.TAIL);
        var nativeEnd=NagaRig.action(initial,NagaAction.TAIL,end,0,Vec3.ZERO,1,(x,z)->0);
        var actualEnd=NagaRig.action(initial,NagaAction.TAIL,NagaAction.TAIL.duration,0,Vec3.ZERO,1,(x,z)->0);
        for(int i=0;i<13;i++)assertEquals(nativeEnd.get(i),actualEnd.get(i),"Tail exit must preserve the native end pose");
        assertTrue(Math.abs(actualEnd.get(0).yaw())>140,"Native tail ends facing backwards");
    }
    @Test void nativeTurnsEndInANewHeadingAndAnatomyChangesDuringTheStep(){
        for(var action:new NagaAction[]{NagaAction.TURN_LEFT,NagaAction.TURN_RIGHT}){
            float yaw=NagaSourceMotion.endYaw(action);
            assertTrue(Math.abs(yaw)>130&&Math.abs(yaw)<140,"Turn needs a real net direction change");
            assertEquals(action==NagaAction.TURN_LEFT,yaw<0);
            var first=NagaSourceMotion.frame(action,8);
            double spread=first.points().get(0).distanceTo(first.points().get(7));
            double changed=0;
            for(int tick=20;tick<132;tick++)
                changed=Math.max(changed,Math.abs(NagaSourceMotion.frame(action,tick).points().get(0)
                        .distanceTo(NagaSourceMotion.frame(action,tick).points().get(7))-spread));
            assertTrue(changed>2,"Turning a rigid idle pose cannot satisfy this test");
        }
    }
    @Test void observationDoesNotRotateTheSnake(){
        var first=rest(12,0);
        var observed=NagaRig.observe(first,20,0,Vec3.ZERO,(x,z)->0);
        assertEquals(first.get(0).yaw(),observed.get(0).yaw(),1e-5);
        for(int i=0;i<first.size();i++)
            assertTrue(first.get(i).center().distanceTo(observed.get(i).center())<.4,"Observation only breathes");
    }
}
