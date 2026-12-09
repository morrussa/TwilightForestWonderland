package dev.twilightwonderland.client.companion;

import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FocusTargetOverlayTest {
    @Test
    void projectsBoundsToGuiCoordinatesWithPadding() {
        AABB target = new AABB(0.25, 0.25, 0, 0.5, 0.5, 0.5);
        assertEquals(new FocusTargetOverlay.ScreenBox(78, 30, 98, 50),
                FocusTargetOverlay.project(target, new Matrix4f(), 128, 128));
    }

    @Test
    void retainsOnlyTheOriginalEdgesAtTheViewportBoundary() {
        AABB partlyVisible = new AABB(0.75, -0.25, 0, 1.25, 0.25, 0.5);
        assertEquals(new FocusTargetOverlay.ScreenBox(110, 46, 129, 82),
                FocusTargetOverlay.project(partlyVisible, new Matrix4f(), 128, 128));
        assertNull(FocusTargetOverlay.project(partlyVisible.move(1, 0, 0), new Matrix4f(), 128, 128));
    }

    @Test
    void skipsTargetsBehindTheCameraOrCrossingTheNearPlane() {
        Matrix4f projection = new Matrix4f().perspective((float) (Math.PI / 2), 1.0F, 0.1F, 100.0F);
        assertNotNull(FocusTargetOverlay.project(new AABB(-0.2, -0.5, -4, 0.2, 0.5, -3), projection, 128, 128));
        assertNull(FocusTargetOverlay.project(new AABB(-0.2, -0.5, 1, 0.2, 0.5, 2), projection, 128, 128));
        assertNull(FocusTargetOverlay.project(new AABB(-0.2, -0.5, -1, 0.2, 0.5, -0.05), projection, 128, 128));
    }
}
