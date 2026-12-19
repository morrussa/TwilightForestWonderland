package dev.twilightwonderland.client.item;

import dev.twilightwonderland.dealer.Roulette.Scene;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DealerMotionTest {
    @Test void hoverIsContinuousAndNeverPreviewsTheSecretRound() {
        for (float side : new float[]{-1, 1}) {
            var rest = DealerMotion.ready(0, 0, 0, 0, 1, side);
            var peek = DealerMotion.ready(0, 0, 1, 0, 1, side);
            assertTrue(peek.frame().open() > rest.frame().open());
            assertEquals(0, peek.frame().seated());
            var watch = DealerMotion.ready(0, 0, 0, 1, 1, side);
            assertTrue(watch.watch().visible() && watch.watch().lid() > 90);
            assertTrue(watch.draw().y() < rest.draw().y() - .5F);
            var self = DealerMotion.ready(1, 0, 0, 0, 1, side);
            var aim = DealerMotion.ready(0, 1, 0, 0, 1, side);
            assertTrue(self.inward() > .9F && aim.supportHand());
            assertSame(self, self.towards(aim, 0));
            assertSame(aim, self.towards(aim, 1));
            assertEquals(.48F, self.towards(aim, .5F).inward(), .001F);
            assertEquals(.5F, self.towards(aim, .5F).draw().brace(), .001F);
        }
    }

    @Test
    void reverseUsesPocketWatchInsteadOfRevolver() {
        var hiddenEarly = DealerMotion.sample(Scene.REVERSE, 1.0F, 1.0F);
        assertFalse(hiddenEarly.watch().visible());

        var peak = DealerMotion.sample(Scene.REVERSE, 14.0F, 1.0F);
        assertTrue(peak.watch().visible());
        assertTrue(peak.watch().lift() > 0.9F, "watch should be raised at mid-scene");
        assertTrue(peak.watch().lid() > 120.0F, "watch lid should swing open");
        assertTrue(peak.watch().needle() < -150.0F, "watch needle should spin counter-clockwise");
        assertTrue(peak.watch().glow() > 0.8F, "watch jewel should glow during rewind");
        assertFalse(peak.supportHand());

        var settled = DealerMotion.sample(Scene.REVERSE, 27.5F, 1.0F);
        assertFalse(settled.watch().visible());
    }

    @Test
    void inspectIsOneHandedWithOpenCylinderAndMicroRoll() {
        var mid = DealerMotion.sample(Scene.INSPECT, 14.5F, 1.0F);
        assertFalse(mid.watch().visible());
        assertFalse(mid.supportHand(), "INSPECT must not obstruct view with support arm");
        assertTrue(mid.frame().open() > 0.9F, "cylinder should be cracked open");
        assertTrue(mid.drum().degrees() > 5.0F, "drum should perform subtle inspection roll");
        assertEquals(0.0F, mid.inward(), 0.001F);
    }

    @Test
    void exchangeUsesSupportHandAndEjectorPress() {
        var ejectBeat = DealerMotion.sample(Scene.EXCHANGE, 11.4F, 1.0F);
        assertFalse(ejectBeat.watch().visible());
        assertTrue(ejectBeat.supportHand());
        assertTrue(ejectBeat.frame().open() > 0.9F);
        assertTrue(ejectBeat.frame().press() > 0.4F, "ejector rod should press during swap");

        var seatBeat = DealerMotion.sample(Scene.EXCHANGE, 15.0F, 1.0F);
        assertEquals(0, seatBeat.frame().carriedSlot(), "support hand should carry cartridge mid-swap");
        assertEquals(1, seatBeat.frame().seated());
    }

    @Test
    void playerShotsDivergeBetweenSelfInwardAndCenteredDealerAim() {
        var selfPeak = DealerMotion.sample(Scene.PLAYER_SELF, 15.0F, 1.0F);
        assertFalse(selfPeak.supportHand());
        assertTrue(selfPeak.inward() > 0.95F, "PLAYER_SELF must turn barrel inward");

        var otherPeak = DealerMotion.sample(Scene.PLAYER_OTHER, 15.0F, 1.0F);
        assertTrue(otherPeak.supportHand(), "PLAYER_OTHER should use a two-hand brace");
        assertEquals(0.0F, otherPeak.inward(), 0.001F);
        assertTrue(otherPeak.draw().x() < -0.20F, "PLAYER_OTHER should center barrel toward dealer");
        assertTrue(otherPeak.draw().brace() > 0.95F);
    }
}
