package dev.twilightwonderland.client;

import dev.twilightwonderland.bond.BondScene;
import dev.twilightwonderland.client.firstperson.BondSceneView;
import dev.twilightwonderland.client.hatter.MadHatterTeaTimeline;
import dev.twilightwonderland.client.lake.PastRabbitEmbraceTimeline;
import dev.twilightwonderland.lake.PastRabbitDialogue;
import dev.twilightwonderland.lake.PastRabbitNetwork;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CinematicTimelinesTest {

    @Test
    void cupChangesHandsAndTurnsExactlyOnceBeforeSheDrinks() {
        float turn = 0, level = 1;
        Vec3 mouth = new Vec3(0, 1.365, 0.221);
        Vec3 palm = new Vec3(-0.035, 1.1, 0.41);
        for (int i = 0; i <= MadHatterTeaTimeline.DURATION_TICKS * 5; i++) {
            float t = i / 100F;
            var pose = MadHatterTeaTimeline.sample(t, false);
            assertTrue(pose.turn() <= turn && pose.turn() >= -180);
            assertTrue(pose.teaLevel() <= level && pose.teaLevel() > 0 && pose.teaLevel() < MadHatterTeaTimeline.HEIGHT);
            assertEquals(0, pose.chill());
            if (pose.transfer() == 1) {
                assertTrue(pose.cup(palm, mouth).distanceTo(palm) < MadHatterTeaTimeline.MAX_SEAT_ADJUSTMENT + 1e-6);
            }
            if (pose.turn() < 0 && pose.turn() > -180) assertEquals(1, pose.transfer());
            if (pose.tilt() < 0) {
                assertEquals(-180, pose.turn());
                assertEquals(0, pose.hand());
                assertEquals(1, pose.lift());
            }
            turn = pose.turn();
            level = pose.teaLevel();
        }
        assertEquals(-180, turn);
        assertEquals(1, MadHatterTeaTimeline.sample(1.08F, false).hand());
        assertEquals(1, MadHatterTeaTimeline.sample(4.6F, false).hand());
        assertEquals(-10, MadHatterTeaTimeline.sample(3.5F, false).tilt());
        assertEquals(1, MadHatterTeaTimeline.sample(3.94F, true).chill());
        assertEquals(0, MadHatterTeaTimeline.sample(MadHatterTeaTimeline.DURATION_SEC, true).hand());
    }

    @Test
    void sheReceivesTheHandBeforeGuidingItAndReleasesAfterTheSecondBeat() {
        var caught = PastRabbitEmbraceTimeline.sample(1.42F, false);
        assertEquals(1, caught.hand());
        assertEquals(0, caught.guide());
        for (float beat : new float[]{PastRabbitEmbraceTimeline.FIRST, PastRabbitEmbraceTimeline.SECOND}) {
            var pose = PastRabbitEmbraceTimeline.sample(beat, false);
            assertEquals(1, pose.guide());
            assertTrue(pose.pulse() > 0.7);
            Vec3 offset = pose.wrist(Vec3.ZERO, Vec3.ZERO);
            assertTrue(offset.y < 0 && offset.z > 0 && offset.length() < 0.115);
        }
        assertEquals(0, PastRabbitEmbraceTimeline.sample(2.95F, false).pulse());
        assertEquals(0, PastRabbitEmbraceTimeline.sample(PastRabbitEmbraceTimeline.ECHO, false).pulse());
        assertTrue(PastRabbitEmbraceTimeline.sample(PastRabbitEmbraceTimeline.ECHO, true).pulse() > 0.5);
        assertEquals(0, PastRabbitEmbraceTimeline.sample(PastRabbitEmbraceTimeline.DURATION_SEC, false).hand());
    }

    @Test
    void fromAnySideCameraFramesTheActorsFrontAndReturnsToTheActualPlayerEye() {
        Vec3 actor = new Vec3(-131, 75.25, 412);
        for (int heading = -180; heading < 180; heading += 45) {
            Vec3 front = Vec3.directionFromRotation(0, heading);
            for (double range : new double[]{0.48, 1.8, 3.5}) {
                Vec3 eye = actor.add(front.scale(range)).add(0, 1.62, 0);
                float facing = BondScene.facing(actor, eye, 0);
                assertTrue(front.dot(Vec3.directionFromRotation(0, facing)) > 0.999);
                for (boolean tea : new boolean[]{true, false}) {
                    int duration = tea ? MadHatterTeaTimeline.DURATION_TICKS : PastRabbitEmbraceTimeline.DURATION_TICKS;
                    for (int i = 0; i <= duration; i++) {
                        float t = i / 20F;
                        BondSceneView shot = tea ? MadHatterTeaTimeline.sample(t, true).view()
                                : PastRabbitEmbraceTimeline.sample(t, true).view();
                        Vec3 camera = shot.position(eye, actor, facing);
                        var angles = shot.angles(camera, actor, facing, 179, 24);
                        assertTrue(Float.isFinite(angles.yaw()) && Math.abs(angles.pitch()) <= 80);
                        assertTrue(shot.blend() >= 0 && shot.blend() <= 1);
                        if (i == 0 || i == duration) {
                            assertEquals(0, camera.distanceTo(eye), 1e-6);
                            assertEquals(179, angles.yaw());
                            assertEquals(24, angles.pitch());
                            assertEquals(0, shot.roll(), 1e-5);
                        } else if (shot.blend() == 1) {
                            assertTrue(camera.subtract(actor).dot(front) > 0.86);
                            Vec3 target = BondSceneView.world(actor, facing, shot.focus());
                            assertTrue(Vec3.directionFromRotation(angles.pitch(), angles.yaw())
                                    .dot(target.subtract(camera).normalize()) > 0.999);
                        }
                    }
                }
            }
        }
        assertEquals(-160, BondScene.facing(actor, actor, 20));
    }

    @Test
    void pastRabbitDialogueAndEmbracePacketsRoundTripCleanly() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var open = new PastRabbitNetwork.OpenPastDialoguePacket(
                    88, 82, 3, true, false, true, false, 0, 15, 0, true, "Tear Salt Crystal",
                    Component.literal("23:59"), true);
            PastRabbitNetwork.OpenPastDialoguePacket.encode(open, buf);
            assertEquals(open, PastRabbitNetwork.OpenPastDialoguePacket.decode(buf));
            assertEquals(0, buf.readableBytes());

            buf.clear();
            var act = new PastRabbitNetwork.PastDialogueActionPacket(88, PastRabbitDialogue.Action.INTIMATE_EMBRACE);
            PastRabbitNetwork.PastDialogueActionPacket.encode(act, buf);
            assertEquals(act, PastRabbitNetwork.PastDialogueActionPacket.decode(buf));
            assertEquals(0, buf.readableBytes());

            buf.clear();
            var emb = new PastRabbitNetwork.StartEmbracePacket(88, -4.5D, 31.0D, 19.25D, true, PastRabbitEmbraceTimeline.DURATION_TICKS);
            PastRabbitNetwork.StartEmbracePacket.encode(emb, buf);
            assertEquals(emb, PastRabbitNetwork.StartEmbracePacket.decode(buf));
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }
}
