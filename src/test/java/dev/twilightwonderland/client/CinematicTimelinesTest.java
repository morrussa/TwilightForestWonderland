package dev.twilightwonderland.client;

import dev.twilightwonderland.client.hatter.MadHatterTeaTimeline;
import dev.twilightwonderland.client.lake.PastRabbitEmbraceTimeline;
import dev.twilightwonderland.lake.PastRabbitDialogue;
import dev.twilightwonderland.lake.PastRabbitNetwork;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies safety bounds, smooth start/end neutrality, and high/low-SEN differentiation for
 * Mad Hatter's Lv.3 Tea-for-Two whisper scene and Past Rabbit's Lv.3 Sunken Warmth embrace scene.
 */
class CinematicTimelinesTest {

    @Test
    void madHatterTeaTimelineStaysBoundedAndDifferentiatesLowSen() {
        boolean sawPeakCloseness = false;
        boolean sawLowSenFlash = false;
        for (int ms = 0; ms <= Math.round(MadHatterTeaTimeline.DURATION_SEC * 1000.0F); ms += 20) {
            float t = ms / 1000.0F;
            var calm = MadHatterTeaTimeline.sample(t, false);
            var eerie = MadHatterTeaTimeline.sample(t, true);

            assertTrue(calm.forwardProgress() >= 0.0F && calm.forwardProgress() <= 0.60F,
                    "Camera must stay clear of face mesh at t=" + t);
            assertTrue(calm.fovScale() >= 0.75F && calm.fovScale() <= 1.01F);
            assertTrue(calm.eyelidClose() >= 0.0F && calm.eyelidClose() <= 0.80F);
            assertEquals(0.0F, calm.crimsonThreadFlash(), 1.0E-5F, "High SEN must never trigger crimson thread flash");

            if (calm.forwardProgress() > 0.45F && calm.eyelidClose() > 0.50F) sawPeakCloseness = true;
            if (eerie.crimsonThreadFlash() > 0.50F) sawLowSenFlash = true;
        }
        assertTrue(sawPeakCloseness, "Expected intimate lean-in peak during Tea-for-Two scene");
        assertTrue(sawLowSenFlash, "Expected fleeting low-SEN crimson thread flash");

        var start = MadHatterTeaTimeline.sample(0.0F, false);
        var end = MadHatterTeaTimeline.sample(MadHatterTeaTimeline.DURATION_SEC, false);
        assertEquals(0.0F, start.forwardProgress(), 1.0E-4F);
        assertEquals(1.0F, start.fovScale(), 1.0E-4F);
        assertEquals(0.0F, end.forwardProgress(), 1.0E-4F);
        assertEquals(1.0F, end.fovScale(), 1.0E-4F);
        assertEquals(0.0F, end.eyelidClose(), 1.0E-4F);
    }

    @Test
    void pastRabbitEmbraceTimelineStaysBoundedAndDifferentiatesLowSen() {
        boolean sawEmbracePeak = false;
        boolean sawLowSenSuture = false;
        for (int ms = 0; ms <= Math.round(PastRabbitEmbraceTimeline.DURATION_SEC * 1000.0F); ms += 20) {
            float t = ms / 1000.0F;
            var calm = PastRabbitEmbraceTimeline.sample(t, false);
            var eerie = PastRabbitEmbraceTimeline.sample(t, true);

            assertTrue(calm.forwardProgress() >= 0.0F && calm.forwardProgress() <= 0.60F,
                    "Camera must stay clear of Sea Bunny mesh at t=" + t);
            assertTrue(calm.fovScale() >= 0.75F && calm.fovScale() <= 1.01F);
            assertTrue(calm.eyelidClose() >= 0.0F && calm.eyelidClose() <= 0.82F);
            assertEquals(0.0F, calm.sutureFlashAlpha(), 1.0E-5F, "High SEN must never trigger suture flash");

            if (calm.forwardProgress() > 0.42F && calm.eyelidClose() > 0.55F) sawEmbracePeak = true;
            if (eerie.sutureFlashAlpha() > 0.50F) sawLowSenSuture = true;
        }
        assertTrue(sawEmbracePeak, "Expected forehead-rest embrace peak");
        assertTrue(sawLowSenSuture, "Expected fleeting low-SEN throat suture shimmer");

        var start = PastRabbitEmbraceTimeline.sample(0.0F, false);
        var end = PastRabbitEmbraceTimeline.sample(PastRabbitEmbraceTimeline.DURATION_SEC, false);
        assertEquals(0.0F, start.forwardProgress(), 1.0E-4F);
        assertEquals(1.0F, start.fovScale(), 1.0E-4F);
        assertEquals(0.0F, end.forwardProgress(), 1.0E-4F);
        assertEquals(1.0F, end.fovScale(), 1.0E-4F);
        assertEquals(0.0F, end.eyelidClose(), 1.0E-4F);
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
            var emb = new PastRabbitNetwork.StartEmbracePacket(88, -4.5D, 31.0D, 19.25D, true, 96);
            PastRabbitNetwork.StartEmbracePacket.encode(emb, buf);
            assertEquals(emb, PastRabbitNetwork.StartEmbracePacket.decode(buf));
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }
}
