package dev.twilightwonderland.client.lake;

import dev.twilightwonderland.lake.PastRabbitNetwork;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PastRabbitStrangleTimelineTest {

    @Test
    void cameraNeverClipsFaceAndTransitionsRemainContinuous() {
        for (float struggle : new float[]{0.0F, 0.5F, 1.0F}) {
            PastRabbitStrangleTimeline.Pose prev = null;
            for (int ms = 0; ms <= 10800; ms += 10) {
                float t = ms / 1000.0F;
                PastRabbitStrangleTimeline.Pose pose = PastRabbitStrangleTimeline.sample(t, struggle);

                assertTrue(pose.cameraToTargetDistance() >= PastRabbitStrangleTimeline.MIN_CAMERA_CLEARANCE - 1.0E-4F,
                        "Camera clipped closer than minimum clearance at t=" + t + "s, struggle=" + struggle
                                + " (dist=" + pose.cameraToTargetDistance() + ")");
                assertTrue(pose.fovScale() >= 0.68F && pose.fovScale() <= 1.24F, "FOV out of bounds at t=" + t);
                assertTrue(pose.veinAlpha() >= 0.0F && pose.veinAlpha() <= 1.0F);
                assertTrue(pose.clockAlpha() >= 0.0F && pose.clockAlpha() <= 1.0F);
                assertTrue(pose.blurStrength() >= 0.0F && pose.blurStrength() <= 1.4F);

                if (prev != null) {
                    assertTrue(Math.abs(pose.camForwardDist() - prev.camForwardDist()) < 0.06F,
                            "Discontinuity in camForwardDist at t=" + t);
                    assertTrue(Math.abs(pose.camHeight() - prev.camHeight()) < 0.06F,
                            "Discontinuity in camHeight at t=" + t);
                    assertTrue(Math.abs(pose.fovScale() - prev.fovScale()) < 0.06F,
                            "Discontinuity in fovScale at t=" + t);
                    assertTrue(Math.abs(pose.rightArm().x() - prev.rightArm().x()) < 0.08F,
                            "Discontinuity in rightArm.x at t=" + t);
                    assertTrue(Math.abs(pose.leftArm().y() - prev.leftArm().y()) < 0.09F,
                            "Discontinuity in leftArm.y at t=" + t);
                }
                prev = pose;
            }
        }
    }

    @Test
    void peelTransitionAndStruggleWindowAlignWithDirectorBeats() {
        var beforePeel = PastRabbitStrangleTimeline.sample(1.90F, 0.0F);
        assertFalse(beforePeel.forcePeeled());
        assertEquals(0.0F, beforePeel.peelFlickerAlpha(), 1.0E-4F);
        assertFalse(beforePeel.struggleWindow());

        var midPeel = PastRabbitStrangleTimeline.sample(2.20F, 0.0F);
        assertTrue(midPeel.forcePeeled());
        assertTrue(midPeel.peelFlickerAlpha() > 0.7F, "Expected water-ripple peel flicker at 2.20s");

        var afterPeel = PastRabbitStrangleTimeline.sample(2.60F, 0.0F);
        assertTrue(afterPeel.forcePeeled());
        assertEquals(0.0F, afterPeel.peelFlickerAlpha(), 1.0E-4F);
        assertTrue(afterPeel.struggleWindow());

        var afterDeath = PastRabbitStrangleTimeline.sample(7.50F, 0.0F);
        assertTrue(afterDeath.forcePeeled());
        assertFalse(afterDeath.struggleWindow());
    }

    @Test
    void antiControlStruggleTightensGripAndIntensifiesDread() {
        var calm = PastRabbitStrangleTimeline.sample(4.50F, 0.0F);
        var resisting = PastRabbitStrangleTimeline.sample(4.50F, 1.0F);

        assertTrue(resisting.rightArm().y() < calm.rightArm().y(),
                "Resisting must push right lace-sleeved hand deeper down onto throat");
        assertTrue(resisting.leftArm().y() < calm.leftArm().y(),
                "Resisting must push left lace-sleeved hand deeper down onto throat");
        assertTrue(resisting.rightArm().x() < calm.rightArm().x(),
                "Resisting must squeeze right hand tighter inward");
        assertTrue(resisting.leftArm().x() > calm.leftArm().x(),
                "Resisting must squeeze left hand tighter inward");
        assertTrue(resisting.gripTremor() > calm.gripTremor() * 1.8F,
                "Resisting must amplify grip tremor");
        assertTrue(resisting.fovScale() < calm.fovScale(),
                "Resisting must tighten claustrophobic FOV");
        assertTrue(resisting.veinAlpha() > calm.veinAlpha(),
                "Resisting must surge capillary veins");
        assertTrue(resisting.clockAlpha() > calm.clockAlpha(),
                "Resisting must intensify phantom 00:00 clockface");
    }

    @Test
    void strangleNetworkPacketsRoundTripCleanly() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var start = new PastRabbitNetwork.StartStranglePacket(
                    137, 12.5D, 48.0D, -73.25D, 134.5F, PastRabbitStrangleTimeline.DURATION_TICKS);
            PastRabbitNetwork.StartStranglePacket.encode(start, buf);
            var decoded = PastRabbitNetwork.StartStranglePacket.decode(buf);
            assertEquals(start, decoded);
            assertEquals(0, buf.readableBytes());

            buf.clear();
            var abort = new PastRabbitNetwork.AbortStranglePacket();
            PastRabbitNetwork.AbortStranglePacket.encode(abort, buf);
            assertEquals(abort, PastRabbitNetwork.AbortStranglePacket.decode(buf));
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }
}
