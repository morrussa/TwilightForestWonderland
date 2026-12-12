package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class NagaMotionControlTest {
    @Test void steadyFlightPredictionReachesTheActualFutureTarget() {
        var target = NagaAirPathTest.quarry(new Vec3(0, 13, 18), new Vec3(.3, 0, 0));
        var path = NagaAirPathTest.best(target);
        boolean contact = false;
        for (int tick = 0; tick < path.flightTicks(); tick++) {
            Vec3 future = target.motion().center().add(target.motion().velocity().scale(Math.min(48,18+tick)));
            Vec3 before = path.mouth((tick-1.0)/path.flightTicks()), after=path.mouth(tick/(double)path.flightTicks());
            contact |= NagaAirPath.sweptMouth(before, after, new AABB(future, future).inflate(.5, .7, .5));
        }
        assertTrue(contact, "A constant lateral velocity must not be systematically under-led");
    }

    @Test void steeringKeepsTheFlownTrailAndLandingAndClosesBeforeContact() {
        var path = new NagaAirPath(Vec3.ZERO, new Vec3(0, 0, 32), 14, 0, 44);
        var target = new NagaAirPath.Target(path.mouth(.45).add(3,0,0), Vec3.ZERO);
        var steered = path.steer(.18, target, 15);
        assertNotSame(path, steered);
        for (double t = -.5; t <= .18; t += .01) assertEquals(path.at(t), steered.at(t));
        assertEquals(path.at(1), steered.at(1));
        assertTrue(steered.at(.45).x > path.at(.45).x);
        assertSame(steered, steered.steer(.4, target, 15), "Late dodges must remain effective");
        var before = path.body(.18, 12);
        var after = steered.body(.18, 12);
        for (int i = 0; i < before.size(); i++) {
            assertEquals(before.get(i).center(), after.get(i).center());
            assertEquals(before.get(i).yaw(), after.get(i).yaw(), .1);
            assertEquals(before.get(i).pitch(), after.get(i).pitch(), .1);
        }
    }

    @Test void crawlingUncoilsAndFollowsCornersWithoutStretchingOrResetting() {
        var stance = NagaRig.spawn(Vec3.ZERO, 0, 12, 1, (x,z) -> 0);
        var crawl = new NagaCrawl(stance, 0);
        var poses = stance;
        for (int tick = 0; tick < 180; tick++) {
            float yaw = tick < 100 ? 0 : Math.min(90, (tick - 100) * 2);
            var step = crawl.probe(yaw, .43, poses, (x,z) -> 0);
            assertNotNull(step);
            for (int part = 0; part < poses.size(); part++) {
                assertTrue(step.poses().get(part).center().distanceTo(poses.get(part).center()) < 1.3, "No entry/loop snap");
                if (part > 0) assertTrue(step.poses().get(part).center().distanceTo(step.poses().get(part-1).center()) < 4.5);
            }
            crawl.commit(step); poses = step.poses();
        }
        assertTrue(poses.get(0).center().distanceTo(stance.get(0).center()) > 45);
        assertTrue(poses.get(12).center().distanceTo(stance.get(12).center()) > 30, "The tail must follow, not keep recoiling");
    }

    @Test void aTightCoilUnloadsInPlaceInsteadOfSendingAKinkDownTheTrail() {
        NagaRig.Surface ground = (x,z) -> 0;
        for (float heading : new float[]{0, 60, 180}) {
            var poses = NagaRig.spawn(Vec3.ZERO, heading, 12, 1, ground);
            var crawl = new NagaCrawl(poses, heading);
            Vec3 start = poses.get(0).center();
            double tightest = 1;
            String tightestAt = "";
            for (int tick = 1; tick <= 128; tick++) {
                float yaw = heading + Math.min(35, tick * 1.75F);
                var step = crawl.probe(yaw, .43, poses, ground);
                assertNotNull(step);
                var next = step.poses();
                for (int part = 0; part < next.size(); part++) {
                    String at = "yaw=" + heading + " tick=" + tick + " part=" + part;
                    assertTrue(next.get(part).center().distanceTo(poses.get(part).center()) < 1.35, at + " snapped");
                    if (part > 0)
                        assertTrue(next.get(part).center().distanceTo(next.get(part - 1).center()) <= 3.8, at + " stretched");
                    if (part <= 0 || part >= next.size() - 1 || tick < 10) continue;
                    Vec3 before = next.get(part - 1).center().subtract(next.get(part).center()).multiply(1, 0, 1).normalize();
                    Vec3 after = next.get(part).center().subtract(next.get(part + 1).center()).multiply(1, 0, 1).normalize();
                    double bend = before.dot(after);
                    if (bend < tightest) { tightest = bend; tightestAt = at; }
                }
                crawl.commit(step);
                poses = next;
            }
            assertTrue(tightest > -.26, tightestAt + " folded back onto itself, dot=" + tightest);
            assertTrue(poses.get(12).center().subtract(start).dot(NagaRig.forward(heading + 35)) > 12);
        }
    }

    @Test void travellingBitesLoadTheRearAndSettleBackIntoOneSupportedSpine() {
        NagaRig.Surface ground=(x,z)->0;
        var poses=NagaRig.spawn(Vec3.ZERO,0,12,1,ground);
        var crawl=new NagaCrawl(poses,0);
        for(int tick=0;tick<125;tick++){
            var move=crawl.probe(tick<110?0:2*(tick-110),.43,poses,ground);
            assertNotNull(move);crawl.commit(move);poses=move.poses();
        }
        assertTrue(poses.stream().mapToDouble(p->p.center().x).max().orElseThrow()
                -poses.stream().mapToDouble(p->p.center().x).min().orElseThrow()>2,"Flat travel must show an S across the spine");
        for(var action:new NagaAction[]{NagaAction.BITE,NagaAction.DOUBLE_BITE}){
            var previous=poses;
            float yaw=crawl.yaw();
            double rear=0;
            Vec3 aim=poses.get(0).center().add(NagaRig.forward(yaw+12).scale(7));
            for(int age=1;age<=action.duration;age++){
                var next=NagaRig.stanceAction(poses,action,age,yaw,ground,aim);
                double lowest=Double.MAX_VALUE;
                for(int i=0;i<next.size();i++){
                    var part=next.get(i);
                    lowest=Math.min(lowest,NagaDimensions.box(part,i,false).boundsMin().y);
                    assertTrue(part.center().distanceTo(previous.get(i).center())<3.4,action+" discontinuity at "+age+" part "+i);
                    if(i>0)assertTrue(part.center().distanceTo(next.get(i-1).center())<3.8,action+" split spine at "+age);
                }
                assertTrue(lowest>=0&&lowest<.2,action+" needs a grounded belly");
                assertTrue(next.get(0).center().y-next.get(1).center().y<2.8,"Head detached from loading neck");
                rear=Math.max(rear,next.get(10).center().distanceTo(poses.get(10).center()));
                previous=next;
            }
            assertTrue(rear>1.6,"Rear must share the travelling bite's force");
            assertEquals(poses,previous);
        }
    }

    @Test void anchoredRearBiteKeepsHeadStrikeWhileConstrainingTailDisplacement() {
        NagaRig.Surface ground = (x, z) -> 0;
        var poses = NagaRig.spawn(Vec3.ZERO, 0, 12, 1, ground);
        var crawl = new NagaCrawl(poses, 0);
        for (int tick = 0; tick < 120; tick++) {
            var move = crawl.probe(0, .43, poses, ground);
            assertNotNull(move);
            crawl.commit(move);
            poses = move.poses();
        }
        float yaw = crawl.yaw();
        Vec3 aim = poses.get(0).center().add(NagaRig.forward(yaw + 10).scale(6.5));
        double fullRear = 0, anchoredRear = 0, anchoredHead = 0;
        var previous = poses;
        for (int age = 1; age <= NagaAction.BITE.duration; age++) {
            var full = NagaRig.stanceAction(poses, NagaAction.BITE, age, yaw, ground, aim, 1.0, 1.0);
            var anchored = NagaRig.stanceAction(poses, NagaAction.BITE, age, yaw, ground, aim, 1.0, 0.18);
            fullRear = Math.max(fullRear, full.get(10).center().distanceTo(poses.get(10).center()));
            anchoredRear = Math.max(anchoredRear, anchored.get(10).center().distanceTo(poses.get(10).center()));
            anchoredHead = Math.max(anchoredHead, anchored.get(0).center().distanceTo(poses.get(0).center()));
            for (int i = 0; i < anchored.size(); i++) {
                assertTrue(anchored.get(i).center().distanceTo(previous.get(i).center()) < 3.4);
                if (i > 0) assertTrue(anchored.get(i).center().distanceTo(anchored.get(i - 1).center()) < 3.8);
            }
            previous = anchored;
        }
        assertTrue(anchoredHead > 2.0, "Anchored bite must still deliver a real head lunge");
        assertTrue(anchoredRear < fullRear * 0.45, "Anchored rear must stay tucked compared to open-ground lunge");
    }
}
