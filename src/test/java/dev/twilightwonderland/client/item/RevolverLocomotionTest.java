package dev.twilightwonderland.client.item;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RevolverLocomotionTest {
    private static final float EPSILON = 0.0001F;

    @Test
    void locomotionRestIsZeroAndSprintCrouchLandingAndSwayRespondWithWeight() {
        var rest = RevolverLocomotion.evaluate(0, 0, 0, 0, 0, 0, 0, 1.0F, false);
        assertEquals(0.0F, rest.x(), EPSILON);
        assertEquals(0.0F, rest.y(), EPSILON);
        assertEquals(0.0F, rest.pitch(), EPSILON);
        assertEquals(1.0F, rest.breathScale(), EPSILON);

        var sprint = RevolverLocomotion.evaluate(0, 0, 1.0F, 0, 1.0F, 0, 0, 1.0F, false);
        assertTrue(sprint.x() < -0.05F && sprint.y() < -0.04F && sprint.pitch() < -10.0F && sprint.yaw() > 15.0F);

        var crouch = RevolverLocomotion.evaluate(0, 0, 0, 1.0F, 0, 0, 0, 1.0F, false);
        assertTrue(crouch.breathScale() < 0.7F);

        var land = RevolverLocomotion.evaluate(0, 0, 0, 0, 0, 0, 1.0F, 1.0F, false);
        assertTrue(land.y() < -0.02F && land.pitch() < -3.0F);

        var rightTurnR = RevolverLocomotion.evaluate(5.0F, 0, 0, 0, 0, 0, 0, 1.0F, false);
        var rightTurnL = RevolverLocomotion.evaluate(5.0F, 0, 0, 0, 0, 0, 0, -1.0F, false);
        assertEquals(-rightTurnR.x(), rightTurnL.x(), EPSILON);
        assertEquals(-rightTurnR.roll(), rightTurnL.roll(), EPSILON);
    }

    @Test
    void tiedScalpelThrustsForwardWhileBareRevolverWhipsAcross() {
        assertEquals(RevolverLocomotion.Melee.REST, RevolverLocomotion.Melee.sample(0.0F, false));
        assertEquals(RevolverLocomotion.Melee.REST, RevolverLocomotion.Melee.sample(1.0F, true));
        float maxThrustScalpel = 0.0F;
        float maxThrustBare = 0.0F;
        float maxRollBare = 0.0F;
        for (float p = 0.02F; p < 1.0F; p += 0.02F) {
            var scalpel = RevolverLocomotion.Melee.sample(p, true);
            var bare = RevolverLocomotion.Melee.sample(p, false);
            maxThrustScalpel = Math.min(maxThrustScalpel, scalpel.z());
            maxThrustBare = Math.min(maxThrustBare, bare.z());
            maxRollBare = Math.min(maxRollBare, bare.roll());
        }
        assertTrue(maxThrustScalpel < -0.20F && maxThrustScalpel < maxThrustBare * 2.0F,
                "underbarrel scalpel must visibly lunge forward compared to a bare pistol-whip");
        assertTrue(maxRollBare < -25.0F, "bare pistol-whip must deliver a decisive diagonal chop");
    }
}
