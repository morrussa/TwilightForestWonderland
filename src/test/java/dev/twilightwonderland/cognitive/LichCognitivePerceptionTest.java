package dev.twilightwonderland.cognitive;

import dev.twilightwonderland.combat.lich.LichAction;
import org.junit.jupiter.api.Test;

import static dev.twilightwonderland.cognitive.CognitiveFormMode.*;
import static dev.twilightwonderland.cognitive.LichCognitivePerception.*;
import static org.junit.jupiter.api.Assertions.*;

final class LichCognitivePerceptionTest {
    @Test
    void senTierClassifiesBoundariesCleanly() {
        assertEquals(SenTier.LOW, SenTier.classify(0, 30));
        assertEquals(SenTier.LOW, SenTier.classify(30, 30));
        assertEquals(SenTier.MID, SenTier.classify(31, 30));
        assertEquals(SenTier.MID, SenTier.classify(65, 30));
        assertEquals(SenTier.HIGH, SenTier.classify(66, 30));
        assertEquals(SenTier.HIGH, SenTier.classify(100, 30));
    }

    @Test
    void studioTriggerDistancesAreUnchanged() {
        assertEquals(5.5D, studioTriggerRadius(SenTier.LOW));
        assertEquals(7.5D, studioTriggerRadius(SenTier.MID));
        assertEquals(7.5D, studioTriggerRadius(SenTier.HIGH));
    }

    @Test
    void onlyTheRealLichInTheVictimsWalkCanChangeForm() {
        var glimpse = evaluateGrabWalkBlink(10.5F);
        for (var action : LichAction.values()) {
            assertEquals(BEAST_ONLY, formFor(action, false, GrabBlinkState.NONE), action.name());
            assertEquals(BEAST_ONLY, formFor(action, true, glimpse), action.name());
            assertEquals(action == LichAction.GRAB_SLOW_WALK ? HUMAN_ONLY : BEAST_ONLY,
                    formFor(action, false, glimpse), action.name());
        }
    }

    @Test
    void oneThreeTickGlimpseBetweenClosedLidsEvenOnALongWalk() {
        for (float t = 0; t <= 52; t += 0.125F) {
            var blink = evaluateGrabWalkBlink(t);
            assertEquals(t >= 9 && t < 12, blink.showPainter(), "walk tick " + t);
            assertTrue(blink.eyelidClose() >= 0 && blink.eyelidClose() <= 1);
            if (blink.showPainter()) assertTrue(blink.eyelidClose() > 0);
            if (t <= 6 || t >= 15) assertEquals(GrabBlinkState.NONE, blink);
        }
        assertEquals(1.0F, evaluateGrabWalkBlink(9).eyelidClose(), 0.001F);
        assertEquals(0.28F, evaluateGrabWalkBlink(10.5F).eyelidClose(), 0.001F);
        assertEquals(1.0F, evaluateGrabWalkBlink(12).eyelidClose(), 0.001F);
    }
}
