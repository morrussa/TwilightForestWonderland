package dev.twilightwonderland.client.item;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RevolverHudLayoutTest {
    @Test
    void projectsSpreadHalfAngleWithVerticalWorldFovAndGuiHeight() {
        assertEquals(120.0, RevolverHudLayout.spreadPixels(45.0F, 90.0, 70.0, 240), 1e-6);
        double radius = RevolverHudLayout.spreadPixels(5.0F, 70.0, 90.0, 240);
        assertTrue(RevolverHudLayout.spreadPixels(5.0F, 55.0, 90.0, 240) > radius);
        assertTrue(RevolverHudLayout.spreadPixels(5.0F, 100.0, 90.0, 240) < radius);
        assertEquals(radius * 2.0, RevolverHudLayout.spreadPixels(5.0F, 70.0, 90.0, 480), 1e-6);
    }

    @Test
    void fallsBackToTheConfiguredFovWhenThereIsNoValidWorldSample() {
        double configured = RevolverHudLayout.spreadPixels(5.0F, 85.0, 70.0, 240);
        assertEquals(configured, RevolverHudLayout.spreadPixels(5.0F, Double.NaN, 85.0, 240));
        assertEquals(configured, RevolverHudLayout.spreadPixels(5.0F, 180.0, 85.0, 240));
        assertEquals(RevolverHudLayout.spreadPixels(5.0F, 70.0, 70.0, 240),
                RevolverHudLayout.spreadPixels(5.0F, 0.0, 0.0, 240));
        assertEquals(0.0, RevolverHudLayout.spreadPixels(0.0F, 90.0, 70.0, 240));
    }

    @Test
    void clearsVanillaCrosshairAndClampsStrokesToTheViewport() {
        var tight = RevolverHudLayout.reticle(320, 241, 0.0, 0);
        assertNotNull(tight);
        assertEquals(159, tight.centerX());
        assertEquals(120, tight.centerY());
        assertEquals(9, tight.radius());
        assertEquals(tight.centerY() + tight.radius(), tight.lowerY());

        double sprint = RevolverHudLayout.spreadPixels(0.70F, 70.0, 70.0, 241);
        var running = RevolverHudLayout.reticle(320, 241, sprint, 0);
        assertNotNull(running);
        assertTrue(running.radius() > tight.radius());

        for (int[] viewport : new int[][]{{64, 101}, {101, 64}}) {
            var wide = RevolverHudLayout.reticle(viewport[0], viewport[1], 1000.0, 0);
            assertNotNull(wide);
            int reach = wide.radius() + RevolverHudLayout.STROKE_LENGTH;
            assertTrue(wide.centerX() - reach >= 0 && wide.centerX() + reach < viewport[0]);
            assertTrue(wide.centerY() - reach >= 0 && wide.centerY() + reach < viewport[1]);
        }
        assertNull(RevolverHudLayout.reticle(24, 240, 12.0, 0));
    }

    @Test
    void movesOnlyTheLowerStrokePastTheVanillaAttackIndicator() {
        for (int height : new int[]{240, 241}) {
            for (int iconHeight : new int[]{4, 16}) {
                var reticle = RevolverHudLayout.reticle(320, height, 10.0, iconHeight);
                assertNotNull(reticle);
                assertEquals(19, reticle.radius());
                assertTrue(reticle.lowerY() > height / 2 + 9 + iconHeight);
            }
        }
        var broad = RevolverHudLayout.reticle(320, 240, 40.0, 16);
        assertNotNull(broad);
        assertEquals(broad.centerY() + broad.radius(), broad.lowerY());
        assertNull(RevolverHudLayout.reticle(160, 40, 10.0, 16));
    }

    @Test
    void fitsTheWidePanelBesideHotbarWidgetsAndBelowSubtitles() {
        for (int hotbarRight : new int[]{92, 115, 120}) {
            var panel = RevolverHudLayout.panel(480, 270, 50, hotbarRight, 59, true);
            assertNotNull(panel);
            assertFalse(panel.compact());
            assertTrue(panel.left() > 240 + hotbarRight);
            assertTrue(panel.left() + panel.width() < 480);
            assertTrue(panel.top() > 270 - 29);
            assertTrue(panel.top() + RevolverHudLayout.PANEL_HEIGHT < 270);
            assertTrue(panel.width() - 2 * panel.padding() >= 50);
        }
    }

    @Test
    void raisesTheCompactPanelAboveStackedVitalsAndOutOfTheSubtitleLane() {
        var low = RevolverHudLayout.panel(320, 240, 45, 92, 59, true);
        var high = RevolverHudLayout.panel(320, 240, 45, 92, 89, true);
        var noSubtitles = RevolverHudLayout.panel(320, 240, 45, 92, 89, false);
        assertNotNull(low);
        assertNotNull(high);
        assertNotNull(noSubtitles);
        assertTrue(low.compact() && high.compact() && noSubtitles.compact());
        assertTrue(high.left() > 0 && high.left() + high.width() < 160);
        assertTrue(noSubtitles.left() > 160);
        assertTrue(high.top() < low.top());
        assertTrue(high.top() + RevolverHudLayout.PANEL_HEIGHT < 240 - 89);
        assertTrue(high.width() - 2 * high.padding() >= 45);
        assertNull(RevolverHudLayout.panel(320, 101, 45, 92, 89, true));
        assertNull(RevolverHudLayout.panel(100, 240, 45, 92, 59, true));
    }
}
