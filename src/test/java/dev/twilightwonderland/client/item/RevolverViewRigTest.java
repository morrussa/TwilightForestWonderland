package dev.twilightwonderland.client.item;

import dev.twilightwonderland.combat.revolver.RevolverTiming;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RevolverViewRigTest {
    @Test
    void bothPalmsStayInFrameAboveTheHotbar() {
        int duration = RevolverTiming.reloadDuration(6);
        for (float side : new float[]{-1.0F, 1.0F}) {
            for (float t = 0; t <= duration; t += 0.125F) {
                var frame = RevolverReloadMotion.keyframe(t, duration, 0, 0, 0, -side);
                var rig = new RevolverViewRig(frame, side, 1, 0, 0, 0);
                assertInFrame(rig.grip(), t);
                assertInFrame(rig.support(frame.support(), true), t);
            }
        }
    }

    @Test
    void offAndMainHandTouchTheActualMovingCapThroughoutTheStroke() {
        int duration = RevolverTiming.reloadDuration(2);
        for (float side : new float[]{-1.0F, 1.0F}) {
            int contacts = 0;
            for (float t = 0; t < RevolverTiming.openingEndTick(); t += 0.125F) {
                var frame = RevolverReloadMotion.keyframe(t, duration, 2, 4, 0, -side);
                if (frame.press() <= 0.0F) continue;
                var rig = new RevolverViewRig(frame, side, 1, 0, 0, 0);
                var cap = rig.cylinder.transformPosition((13.0F - 8.0F) / 16.0F - RevolverReloadMotion.ROD_TRAVEL * frame.press(),
                        RevolverReloadMotion.DRUM_Y, 0, new Vector3f());
                assertEquals(0.0F, rig.support(frame.support(), true).distance(cap), 0.00001F);
                contacts++;
            }
            assertTrue(contacts > 16);
        }
    }

    private static void assertInFrame(Vector3f p, float t) {
        float halfHeight = -p.z * (float) Math.tan(Math.toRadians(35)); // 70° hand FOV, 16:9 capture.
        float x = 0.5F + 0.5F * p.x / (halfHeight * 16 / 9);
        float y = 0.5F - 0.5F * p.y / halfHeight;
        assertTrue(halfHeight > 0 && x > 0.05F && x < 0.95F && y > 0.025F && y < 0.86F,
                () -> "wrist outside the working area at " + t + ": (" + x + ", " + y + ")");
    }
}
