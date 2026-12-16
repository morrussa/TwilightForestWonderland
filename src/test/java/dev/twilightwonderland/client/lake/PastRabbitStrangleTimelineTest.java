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
            for (int ms = 0; ms <= Math.round(PastRabbitStrangleTimeline.DURATION_SEC * 1000.0F); ms += 10) {
                float t = ms / 1000.0F;
                PastRabbitStrangleTimeline.Pose pose = PastRabbitStrangleTimeline.sample(t, struggle);

                assertTrue(pose.cameraToTargetDistance() >= PastRabbitStrangleTimeline.MIN_CAMERA_CLEARANCE - 1.0E-4F,
                        "Camera clipped closer than minimum clearance at t=" + t + "s, struggle=" + struggle
                                + " (dist=" + pose.cameraToTargetDistance() + ")");
                assertTrue(pose.fovScale() >= 0.72F && pose.fovScale() <= 1.22F, "FOV out of bounds at t=" + t);
                assertTrue(pose.eyelidClose() >= 0.0F && pose.eyelidClose() <= 0.58F);
                assertTrue(pose.blushWarmth() >= 0.0F && pose.blushWarmth() <= 0.92F);
                assertTrue(pose.veinAlpha() >= 0.0F && pose.veinAlpha() <= 0.56F);
                assertTrue(pose.clockAlpha() >= 0.0F && pose.clockAlpha() <= 0.68F);
                assertTrue(pose.blurStrength() >= 0.0F && pose.blurStrength() <= 1.25F);

                if (prev != null) {
                    assertTrue(Math.abs(pose.camForwardDist() - prev.camForwardDist()) < 0.06F,
                            "Discontinuity in camForwardDist at t=" + t);
                    assertTrue(Math.abs(pose.camHeight() - prev.camHeight()) < 0.06F,
                            "Discontinuity in camHeight at t=" + t);
                    assertTrue(Math.abs(pose.lookForwardOffset() - prev.lookForwardOffset()) < 0.06F,
                            "Discontinuity in lookForwardOffset at t=" + t);
                    assertTrue(Math.abs(pose.fovScale() - prev.fovScale()) < 0.06F,
                            "Discontinuity in fovScale at t=" + t);
                    assertTrue(Math.abs(pose.rightArm().x() - prev.rightArm().x()) < 0.08F,
                            "Discontinuity in rightArm.x at t=" + t);
                    assertTrue(Math.abs(pose.rightArm().y() - prev.rightArm().y()) < 0.08F,
                            "Discontinuity in rightArm.y at t=" + t);
                    assertTrue(Math.abs(pose.leftArm().x() - prev.leftArm().x()) < 0.08F,
                            "Discontinuity in leftArm.x at t=" + t);
                    assertTrue(Math.abs(pose.leftArm().y() - prev.leftArm().y()) < 0.08F,
                            "Discontinuity in leftArm.y at t=" + t);
                }
                prev = pose;
            }
        }
    }

    @Test
    void peelTransitionAndStruggleWindowAlignWithDirectorBeats() {
        var beforePeel = PastRabbitStrangleTimeline.sample(PastRabbitStrangleTimeline.BEAT2_PEEL_SEC - 0.25F, 0.0F);
        assertFalse(beforePeel.forcePeeled());
        assertEquals(0.0F, beforePeel.peelFlickerAlpha(), 1.0E-4F);

        float peelMid = (PastRabbitStrangleTimeline.BEAT2_PEEL_SEC + PastRabbitStrangleTimeline.BEAT2_PEEL_END_SEC) * 0.5F;
        var midPeel = PastRabbitStrangleTimeline.sample(peelMid, 0.0F);
        assertTrue(midPeel.forcePeeled());
        assertTrue(midPeel.peelFlickerAlpha() > 0.7F, "Expected water-ripple peel flicker mid-peel");

        var inStruggle = PastRabbitStrangleTimeline.sample(PastRabbitStrangleTimeline.BEAT3_SUFFOCATE_SEC + 0.50F, 0.0F);
        assertTrue(inStruggle.forcePeeled());
        assertTrue(inStruggle.struggleWindow());
        assertTrue(inStruggle.eyelidClose() > 0.12F, "Languid half-lidded framing should engage as exhaustion sets in");
        assertTrue(inStruggle.blushWarmth() > 0.20F, "Warm rose flush should bloom during intimate suffocation");

        var afterDeath = PastRabbitStrangleTimeline.sample(PastRabbitStrangleTimeline.BEAT4_DEAD_SEC + 0.25F, 0.0F);
        assertTrue(afterDeath.forcePeeled());
        assertFalse(afterDeath.struggleWindow());
    }

    @Test
    void cornerRetreatForeplaySuddenPounceStruggleAndLingeringStrokeAreOrdered() {
        assertTrue(PastRabbitStrangleTimeline.BEAT0_RETREAT1_START_SEC < PastRabbitStrangleTimeline.BEAT0_RETREAT1_END_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT0_RETREAT1_END_SEC < PastRabbitStrangleTimeline.BEAT0_RETREAT2_START_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT0_RETREAT2_START_SEC < PastRabbitStrangleTimeline.BEAT0_CORNERED_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT0_CORNERED_SEC < PastRabbitStrangleTimeline.BEAT0_CARESS_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT0_CARESS_SEC < PastRabbitStrangleTimeline.BEAT0_TOUCH_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT0_TOUCH_SEC < PastRabbitStrangleTimeline.BEAT0_JAW_SLIDE_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT0_JAW_SLIDE_SEC < PastRabbitStrangleTimeline.BEAT1_LOCK_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT1_LOCK_SEC < PastRabbitStrangleTimeline.BEAT1_POUNCE_START_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT1_POUNCE_START_SEC < PastRabbitStrangleTimeline.BEAT1_PIN_IMPACT_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT1_PIN_IMPACT_SEC - PastRabbitStrangleTimeline.BEAT1_POUNCE_START_SEC < 0.50F,
                "Pounce-pin must be sudden and forceful, not a slow gentle lay-down");
        assertTrue(PastRabbitStrangleTimeline.BEAT1_PIN_IMPACT_SEC < PastRabbitStrangleTimeline.BEAT2_STRUGGLE_PEAK_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT2_STRUGGLE_PEAK_SEC < PastRabbitStrangleTimeline.BEAT2_PEEL_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT2_PEEL_SEC < PastRabbitStrangleTimeline.BEAT3_SUFFOCATE_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT3_SUFFOCATE_SEC < PastRabbitStrangleTimeline.BEAT3_WHISPER_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT3_WHISPER_SEC < PastRabbitStrangleTimeline.BEAT3_WEAKEN_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT3_WEAKEN_SEC < PastRabbitStrangleTimeline.BEAT4_ARCH_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT4_ARCH_SEC < PastRabbitStrangleTimeline.BEAT4_DEAD_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT4_DEAD_SEC < PastRabbitStrangleTimeline.BEAT5_LINGER_CARESS_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT5_LINGER_CARESS_SEC < PastRabbitStrangleTimeline.BEAT5_RELEASE_SEC);
        assertTrue(PastRabbitStrangleTimeline.BEAT5_RELEASE_SEC < PastRabbitStrangleTimeline.DURATION_SEC);

        // 1) Cornered retreat: she backs up twice until hitting CORNER_RETREAT_BLOCKS, and lookForward follows her.
        assertEquals(0.0F, PastRabbitStrangleTimeline.bodyBackoffBlocks(0.20F), 1.0E-4F);
        float midBackoff = PastRabbitStrangleTimeline.bodyBackoffBlocks(1.40F);
        assertTrue(midBackoff > 0.08F && midBackoff < PastRabbitStrangleTimeline.CORNER_RETREAT_BLOCKS - 0.05F,
                "First frightened scoot should move her partway toward the corner");
        assertEquals(PastRabbitStrangleTimeline.CORNER_RETREAT_BLOCKS,
                PastRabbitStrangleTimeline.bodyBackoffBlocks(PastRabbitStrangleTimeline.BEAT0_CORNERED_SEC + 0.05F), 1.0E-3F);

        // 2) Corner foreplay: only right lace hand strokes her cheek & glides along her jaw; left stays hidden.
        var caress = PastRabbitStrangleTimeline.sample(PastRabbitStrangleTimeline.BEAT0_TOUCH_SEC + 0.30F, 0.0F);
        assertEquals(1.0F, caress.rightArm().alpha(), 1.0E-4F);
        assertTrue(caress.rightArm().x() > 0.14F && caress.rightArm().y() > 0.01F);
        assertEquals(0.0F, caress.leftArm().alpha(), 1.0E-4F);
        var jawSlide = PastRabbitStrangleTimeline.sample(PastRabbitStrangleTimeline.BEAT0_JAW_SLIDE_SEC + 0.35F, 0.0F);
        assertTrue(jawSlide.rightArm().y() < caress.rightArm().y());
        assertEquals(0.0F, jawSlide.leftArm().alpha(), 1.0E-4F);

        // 3) Sudden pounce-pin vaults cleanly over her falling head (zero skull-clipping) and slams both hands onto her throat.
        var midPounce = PastRabbitStrangleTimeline.sample(5.15F, 0.0F);
        assertTrue(midPounce.camHeight() > 1.10F,
                "High-arc pounce must crest cleanly over her falling head (got camHeight=" + midPounce.camHeight() + ")");
        var impact = PastRabbitStrangleTimeline.sample(PastRabbitStrangleTimeline.BEAT1_PIN_IMPACT_SEC, 0.0F);
        assertTrue(impact.pulseShock() > 0.55F, "Sudden pin impact must register a tactile pulse jolt");
        assertEquals(1.0F, impact.leftArm().alpha(), 1.0E-4F);
        assertEquals(1.0F, impact.rightArm().alpha(), 1.0E-4F);

        // 4) Whisper beat dips gently closer & laterally toward her ear with heavy eyelids and warm flush.
        var whisper = PastRabbitStrangleTimeline.sample(PastRabbitStrangleTimeline.BEAT3_WHISPER_SEC + 0.30F, 0.0F);
        assertTrue(whisper.camSideOffset() > 0.035F);
        assertTrue(whisper.eyelidClose() > 0.30F);
        assertTrue(whisper.blushWarmth() > 0.45F);

        // 5) Lingering post-death caress: left hand retreats first while right strokes up across her cooling cheek.
        var linger = PastRabbitStrangleTimeline.sample(PastRabbitStrangleTimeline.BEAT5_LINGER_CARESS_SEC + 0.45F, 0.0F);
        assertEquals(1.0F, linger.rightArm().alpha(), 1.0E-4F);
        assertTrue(linger.rightArm().y() > 0.02F);
        assertTrue(linger.leftArm().x() < -0.18F);
        assertTrue(linger.blushWarmth() < 0.08F);
    }

    @Test
    void framingKeepsHandsLateralOfFaceAndRecoversCleanlyOverCorpse() {
        var choke = PastRabbitStrangleTimeline.sample(9.40F, 0.0F);
        assertTrue(choke.cameraToTargetDistance() < 0.64F,
                "Head-close choke framing must stay intimate enough for unstretched arms to grip her actual neck");
        assertTrue(choke.cameraToTargetDistance() > PastRabbitStrangleTimeline.MIN_CAMERA_CLEARANCE,
                "Suffocation framing must stay clear of her face");
        assertTrue(choke.leftArm().x() < -0.045F && choke.rightArm().x() > 0.045F);
        assertTrue(choke.leftArm().y() < -0.02F && choke.rightArm().y() < -0.02F);
        assertEquals(1.0F, choke.leftArm().alpha(), 1.0E-4F);
        assertEquals(1.0F, choke.rightArm().alpha(), 1.0E-4F);

        var standing = PastRabbitStrangleTimeline.sample(PastRabbitStrangleTimeline.DURATION_SEC, 0.0F);
        assertEquals(1.25F, standing.camForwardDist(), 1.0E-3F);
        assertEquals(1.58F, standing.camHeight(), 1.0E-3F);
        assertEquals(0.0F, standing.leftArm().alpha(), 1.0E-4F);
        assertEquals(0.0F, standing.rightArm().alpha(), 1.0E-4F);
        assertEquals(0.0F, standing.eyelidClose(), 1.0E-4F);
        assertTrue(standing.lookHeight() < 0.35F);
    }

    @Test
    void antiControlStruggleTightensGripDeepensEyelidsAndIntensifiesDread() {
        float chokeMoment = 9.70F;
        var calm = PastRabbitStrangleTimeline.sample(chokeMoment, 0.0F);
        var resisting = PastRabbitStrangleTimeline.sample(chokeMoment, 1.0F);

        assertTrue(resisting.rightArm().y() < calm.rightArm().y());
        assertTrue(resisting.leftArm().y() < calm.leftArm().y());
        assertTrue(resisting.rightArm().x() < calm.rightArm().x());
        assertTrue(resisting.leftArm().x() > calm.leftArm().x());
        assertTrue(resisting.eyelidClose() > calm.eyelidClose() + 0.08F);
        assertTrue(resisting.gripTremor() > calm.gripTremor() * 1.8F);
        assertTrue(resisting.fovScale() < calm.fovScale());
        assertTrue(resisting.veinAlpha() > calm.veinAlpha());
        assertTrue(resisting.clockAlpha() > calm.clockAlpha());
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
