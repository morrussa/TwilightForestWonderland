package dev.twilightwonderland.client.item;

import dev.twilightwonderland.combat.revolver.RevolverTiming;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RevolverViewRigTest {
    private static final float TAN_HALF_HAND_FOV = (float) Math.tan(Math.toRadians(35)); // 70° hand FOV, 16:9 capture.

    @Test
    void reloadPalmsStayOnScreenAndTheWorkingPointsClearTheSurvivalHud() {
        int duration = RevolverTiming.reloadDuration(6);
        for (float side : new float[]{-1.0F, 1.0F}) {
            for (float t = 0; t <= duration; t += 0.125F) {
                var frame = RevolverReloadMotion.keyframe(t, duration, 0, 0, 0, -side);
                var rig = rig(frame, side);
                // In the recorded dip the grip crosses the food row, but the open chambers stay readable.
                assertInFrame(rig.grip(), t);
                var palm = rig.support(frame.support(), true);
                assertInFrame(palm, t);
                if (frame.support().contact() > 0.5F) assertClearOfHud(palm, t);
                if (frame.open() > 0.5F) {
                    for (int i = 0; i < 6; i++) {
                        var p = RevolverReloadMotion.slot(i);
                        assertClearOfHud(rig.cylinder.transformPosition(p.x(), p.y(), p.z(), new Vector3f()), t);
                    }
                }
            }
        }
    }

    @Test
    void restPoseKeepsTheWholeFrameBelowTheCrosshair() {
        for (float side : new float[]{-1.0F, 1.0F}) {
            var frame = RevolverReloadMotion.idle(0, 6, -side);
            for (int t = 0; t < 128; t++) {
                var rig = new RevolverViewRig(frame, side, 1, RevolverDraw.Offset.REST, RevolverRecoil.State.REST, RevolverDrum.REST, 0, t, 0);
                for (Vector3f point : List.of(model(17.665F, 9.665F), model(16.85F, 12.73F), model(3.9F, 12.76F))) {
                    float y = screenY(rig.body.transformPosition(point));
                    assertTrue(y > 0.53F, () -> "gun crosses the crosshair line at y=" + y);
                }
                float muzzle = screenY(rig.body.transformPosition(model(17.665F, 9.665F)));
                assertTrue(muzzle > 0.60F, () -> "muzzle sits too close to the crosshair at y=" + muzzle);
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
                var rig = rig(frame, side);
                var cap = rig.cylinder.transformPosition((13.0F - 8.0F) / 16.0F - RevolverReloadMotion.ROD_TRAVEL * frame.press(),
                        RevolverReloadMotion.DRUM_Y, 0, new Vector3f());
                assertEquals(0.0F, rig.support(frame.support(), true).distance(cap), 0.00001F);
                contacts++;
            }
            assertTrue(contacts > 16);
        }
    }

    @Test
    void recoilLiftsTheMuzzleAndTheDrawStartsOffScreen() {
        var idle = rig(RevolverReloadMotion.idle(0, 6, -1.0F), 1.0F);
        var fired = rig(RevolverReloadMotion.idle(0, 5, -1.0F), 1.0F, RevolverDraw.Offset.REST,
                RevolverRecoil.sample(0.8F, 1.0F));
        assertTrue(fired.grip().z > idle.grip().z, "recoil must push the gun back towards the camera");
        assertTrue(screenY(fired.body.transformPosition(model(17.665F, 9.665F))) < screenY(idle.body.transformPosition(model(17.665F, 9.665F))),
                "recoil must lift the muzzle on screen");
        var drawn = rig(RevolverReloadMotion.idle(0, 6, -1.0F), 1.0F, RevolverDraw.sample(0.0F), RevolverRecoil.State.REST);
        assertTrue(screenY(drawn.grip()) > 1.0F, "the draw must start below the screen");
        assertTrue(screenY(drawn.body.transformPosition(model(16.85F, 12.73F))) > 1.0F, "the front sight must not pop in first");
        assertTrue(screenY(drawn.support(RevolverReloadMotion.idle(0, 6, -1).support(), true)) > 1.0F,
                "the empty hand must not follow the initial spin");
    }

    @Test
    void theVisibleTurnDoesNotDisappearBehindTheHotbar() {
        for (float side : new float[]{-1, 1}) {
            var frame = RevolverReloadMotion.idle(0, 6, -side);
            for (float t = 2.5F; t <= 7.5F; t += 0.125F) {
                var rig = rig(frame, side, RevolverDraw.sample(t), RevolverRecoil.State.REST);
                assertClearOfHud(rig.body.transformPosition(model(17.665F, 9.665F)), t);
            }
        }
    }

    @Test
    void inwardActionTurnsTheMeshBackWithoutCrossingTheNearPlane() {
        for (float side : new float[]{-1, 1}) {
            var frame = RevolverReloadMotion.idle(0, 6, -side);
            for (int i = 0; i <= 20; i++) {
                var rig = new RevolverViewRig(frame, side, 1, RevolverDraw.Offset.REST, RevolverRecoil.State.REST, RevolverDrum.REST, 0, 0, i / 20.0F);
                var tip = rig.body.transformPosition(model(17.665F, 9.665F));
                assertTrue(tip.z < -0.35F);
                assertInFrame(tip, i);
                if (i == 20) {
                    assertTrue(tip.z > rig.grip().z + 0.5F);
                    assertTrue(screenY(rig.support(frame.support(), true)) > 1.0F,
                            "support hand must drop clear off screen instead of crossing the grip during self-aim");
                }
            }
        }
    }

    private static RevolverViewRig rig(RevolverReloadMotion.Frame frame, float side) {
        return rig(frame, side, RevolverDraw.Offset.REST, RevolverRecoil.State.REST);
    }

    private static RevolverViewRig rig(RevolverReloadMotion.Frame frame, float side, RevolverDraw.Offset draw,
                                       RevolverRecoil.State recoil) {
        return new RevolverViewRig(frame, side, 1.0F, draw, recoil, RevolverDrum.REST, 0.0F, 0.0F, 0.0F);
    }

    private static Vector3f model(float x, float y) {
        return new Vector3f((x - 8.0F) / 16.0F, (y - 8.0F) / 16.0F, 0.0F);
    }

    private static float screenY(Vector3f p) {
        return 0.5F - 0.5F * p.y / (-p.z * TAN_HALF_HAND_FOV);
    }

    private static float screenX(Vector3f p) {
        return 0.5F + 0.5F * p.x / (-p.z * TAN_HALF_HAND_FOV * 16 / 9);
    }

    private static void assertInFrame(Vector3f p, float t) {
        float x = screenX(p), y = screenY(p);
        assertTrue(p.z < 0 && x > 0.05F && x < 0.95F && y > 0.025F && y < 0.975F,
                () -> "socket outside the viewport at " + t + ": (" + x + ", " + y + ")");
    }

    private static void assertClearOfHud(Vector3f p, float t) {
        assertInFrame(p, t);
        // 960x540 framebuffer, GUI scale 2. Reserve the hotbar, hearts and food plus a 2px margin.
        float x = screenX(p) * 480, y = screenY(p) * 270;
        assertTrue(Math.abs(x - 240) > 94 || y < 270 - 39 - 2,
                () -> "working point behind survival HUD at " + t + ": (" + x + ", " + y + ")");
    }
}
