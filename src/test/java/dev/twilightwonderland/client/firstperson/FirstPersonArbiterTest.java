package dev.twilightwonderland.client.firstperson;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static dev.twilightwonderland.client.firstperson.FirstPersonChannel.*;
import static org.junit.jupiter.api.Assertions.*;

class FirstPersonArbiterTest {
    @Test
    void medicineOwnsCameraWhileIndependentGameplayHudSurvives() {
        var owners = FirstPersonArbiter.resolve(List.of(
                new FirstPersonArbiter.Claim<>("ambient", 0, Set.of(CAMERA, FOV, OVERLAY, HUD, AUDIO)),
                new FirstPersonArbiter.Claim<>("medicine", 100, Set.of(HANDS, CAMERA, FOV, OVERLAY, AUDIO))));
        assertEquals("medicine", owners.get(CAMERA));
        assertEquals("medicine", owners.get(HANDS));
        assertEquals("medicine", owners.get(AUDIO));
        assertEquals("ambient", owners.get(HUD));
    }

    @Test
    void sceneCanTakeAndReleaseOnlyItsDeclaredChannels() {
        var medicine = new FirstPersonArbiter.Claim<>("medicine", 100, Set.of(HANDS, CAMERA, AUDIO));
        var scene = new FirstPersonArbiter.Claim<>("scene", 200, Set.of(HANDS, CAMERA));
        var active = FirstPersonArbiter.resolve(List.of(scene, medicine));
        assertEquals("scene", active.get(HANDS));
        assertEquals("scene", active.get(CAMERA));
        assertEquals("medicine", active.get(AUDIO));
        assertFalse(active.containsKey(HUD));
        var ended = FirstPersonArbiter.resolve(List.of(medicine));
        assertEquals("medicine", ended.get(CAMERA), "There must be no stale ownership after a scene ends");
        assertTrue(FirstPersonArbiter.resolve(List.of()).isEmpty());
    }

    @Test
    void tiesAreStableAndClaimsCannotBeMutatedAfterSubmission() {
        var requested = java.util.EnumSet.of(HANDS);
        var first = new FirstPersonArbiter.Claim<>("first", 10, requested);
        requested.add(CAMERA);
        var owners = FirstPersonArbiter.resolve(List.of(first,
                new FirstPersonArbiter.Claim<>("second", 10, Set.of(HANDS, CAMERA))));
        assertEquals("first", owners.get(HANDS));
        assertEquals("second", owners.get(CAMERA));
    }
}
