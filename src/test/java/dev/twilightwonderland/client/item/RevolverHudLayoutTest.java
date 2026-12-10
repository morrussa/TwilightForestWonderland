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
    void hidesSpreadWhenEmptyReloadingOrTheWatchWheelIsOpen() {
        assertTrue(RevolverHudLayout.showsSpread(1, false, false));
        assertFalse(RevolverHudLayout.showsSpread(0, false, false));
        assertFalse(RevolverHudLayout.showsSpread(3, true, false));
        assertFalse(RevolverHudLayout.showsSpread(3, false, true));
    }

    @Test
    void fadesTheMarksInFromZeroAsProjectedSpreadIncreases() {
        assertNull(RevolverHudLayout.reticle(320, 241, 0.0, 0));
        assertNull(RevolverHudLayout.reticle(320, 241, -1.0, 0));
        assertNull(RevolverHudLayout.reticle(320, 241, Double.NaN, 0));
        assertNull(RevolverHudLayout.reticle(320, 241, Double.POSITIVE_INFINITY, 0));

        var faint = RevolverHudLayout.reticle(320, 241, 0.25, 0);
        var settling = RevolverHudLayout.reticle(320, 241, 1.0, 0);
        double sprint = RevolverHudLayout.spreadPixels(0.70F, 70.0, 70.0, 241);
        var running = RevolverHudLayout.reticle(320, 241, sprint, 0);
        var broad = RevolverHudLayout.reticle(320, 241, 10.0, 0);
        assertNotNull(faint);
        assertNotNull(settling);
        assertNotNull(running);
        assertNotNull(broad);
        assertTrue(faint.opacity() > 0.0F && faint.opacity() < 0.1F);
        assertTrue(settling.opacity() > faint.opacity());
        assertTrue(running.opacity() > settling.opacity() && running.opacity() < broad.opacity());
        assertEquals(1.0F, broad.opacity());
        assertTrue(running.radius() > faint.radius());
    }

    @Test
    void clearsVanillaCrosshairAndClampsStrokesToTheViewport() {
        var tight = RevolverHudLayout.reticle(320, 241, 0.25, 0);
        assertNotNull(tight);
        assertEquals(159, tight.centerX());
        assertEquals(120, tight.centerY());
        assertEquals(9, tight.radius());
        assertEquals(tight.centerY() + tight.radius(), tight.lowerY());

        assertEquals(2, RevolverHudLayout.STROKE_LENGTH);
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
                var reticle = RevolverHudLayout.reticle(320, height, 1.0, iconHeight);
                assertNotNull(reticle);
                assertEquals(10, reticle.radius());
                assertTrue(reticle.lowerY() > height / 2 + 9 + iconHeight);
            }
        }
        var broad = RevolverHudLayout.reticle(320, 240, 40.0, 16);
        assertNotNull(broad);
        assertEquals(broad.centerY() + broad.radius(), broad.lowerY());
        assertNull(RevolverHudLayout.reticle(160, 40, 10.0, 16));
    }

    @Test
    void mirrorsTheOffhandSlotAndHotbarAttackIndicatorExtents() {
        assertEquals(new RevolverHudLayout.Hotbar(120, 115), RevolverHudLayout.hotbar(true, true, true));
        assertEquals(new RevolverHudLayout.Hotbar(115, 120), RevolverHudLayout.hotbar(false, true, true));
        assertEquals(new RevolverHudLayout.Hotbar(92, 115), RevolverHudLayout.hotbar(true, false, true));
        assertEquals(new RevolverHudLayout.Hotbar(120, 92), RevolverHudLayout.hotbar(true, true, false));
        assertEquals(new RevolverHudLayout.Hotbar(92, 92), RevolverHudLayout.hotbar(false, false, false));
    }

    @Test
    void fitsSidePanelsOppositeTheGunBesideHotbarWidgetsAndBelowSubtitles() {
        for (int extent : new int[]{92, 115, 120}) {
            var hotbar = new RevolverHudLayout.Hotbar(extent, extent);
            var left = RevolverHudLayout.panel(480, 270, 50, hotbar, 59, true, true, true);
            var right = RevolverHudLayout.panel(480, 270, 50, hotbar, 59, true, false, true);
            assertNotNull(left);
            assertNotNull(right);
            assertFalse(left.compact());
            assertFalse(right.compact());
            assertTrue(left.left() > 0 && left.left() + left.width() < 240 - extent);
            assertTrue(right.left() > 240 + extent && right.left() + right.width() < 480);
            for (var panel : new RevolverHudLayout.Panel[]{left, right}) {
                assertTrue(panel.top() > 270 - 29);
                assertTrue(panel.top() + panel.height() < 270);
                assertEquals(50, panel.width() - 2 * panel.padding());
            }
        }
    }

    @Test
    void raisesTheCompactPanelAboveStackedVitalsAndOutOfTheSubtitleLane() {
        var hotbar = RevolverHudLayout.hotbar(true, false, false);
        int content = RevolverHudLayout.contentWidth(45, 6);
        var low = RevolverHudLayout.panel(288, 240, content, hotbar, 59, true, false, false);
        var high = RevolverHudLayout.panel(288, 240, content, hotbar, 89, true, false, true);
        var noSubtitles = RevolverHudLayout.panel(288, 240, content, hotbar, 89, false, false, true);
        assertNotNull(low);
        assertNotNull(high);
        assertNotNull(noSubtitles);
        assertTrue(low.compact() && high.compact() && noSubtitles.compact());
        assertTrue(high.left() > 0 && high.left() + high.width() < 144);
        assertTrue(noSubtitles.left() > 144 && noSubtitles.left() + noSubtitles.width() < 288);
        assertTrue(high.top() < low.top());
        assertTrue(high.top() + high.height() <= 240 - 89 - 16);
        assertEquals(content, high.width() - 2 * high.padding());
        assertNull(RevolverHudLayout.panel(288, 101, content, hotbar, 89, true, false, true));
        assertNull(RevolverHudLayout.panel(100, 240, content, hotbar, 59, true, false, false));
    }

    @Test
    void prefersTheOppositeCompactPanelBeforeFallingBackToTheGunSide() {
        var hotbar = RevolverHudLayout.hotbar(true, true, false);
        int content = RevolverHudLayout.contentWidth(32, 6);
        var raised = RevolverHudLayout.panel(320, 240, content, hotbar, 59, false, true, false);
        assertNotNull(raised);
        assertTrue(raised.compact());
        assertTrue(raised.left() + raised.width() < 160);

        var shortWindow = RevolverHudLayout.panel(320, 96, content, hotbar, 59, false, true, false);
        assertNotNull(shortWindow);
        assertFalse(shortWindow.compact());
        assertTrue(shortWindow.left() > 160 + hotbar.right());
        assertTrue(shortWindow.left() + shortWindow.width() < 320);
    }

    @Test
    void addsRoomOnlyForAnActiveReloadWithoutMovingTheCounterOrChambers() {
        var hotbar = RevolverHudLayout.hotbar(true, false, false);
        int content = RevolverHudLayout.contentWidth(32, 6);
        for (int width : new int[]{288, 480}) {
            var idle = RevolverHudLayout.panel(width, 240, content, hotbar, 59, false, true, false);
            var reload = RevolverHudLayout.panel(width, 240, content, hotbar, 59, false, true, true);
            assertNotNull(idle);
            assertNotNull(reload);
            assertEquals(idle.left(), reload.left());
            assertEquals(idle.top(), reload.top());
            assertEquals(idle.width(), reload.width());
            assertEquals(RevolverHudLayout.CHAMBER_TOP + RevolverHudLayout.CHAMBER_HEIGHT + 2, idle.height());
            assertEquals(RevolverHudLayout.RELOAD_BAR_TOP + RevolverHudLayout.RELOAD_BAR_HEIGHT + 2, reload.height());
            assertTrue(reload.height() > idle.height());
        }
    }

    @Test
    void sizesForSixReadableChambersOrForAWiderAmmoHeader() {
        int capacity = 6;
        assertTrue(RevolverHudLayout.contentWidth(32, capacity) >= 6 * 6 + 5 * RevolverHudLayout.CHAMBER_GAP);
        int widerHeader = RevolverHudLayout.contentWidth(90, capacity);
        assertEquals(90, widerHeader);
        var panel = RevolverHudLayout.panel(288, 240, widerHeader, RevolverHudLayout.hotbar(true, false, false),
                59, true, true, false);
        assertNotNull(panel);
        assertTrue(panel.compact());
        assertEquals(widerHeader, panel.width() - 2 * panel.padding());
        assertTrue(panel.left() >= 4 && panel.left() + panel.width() <= 144 - 8);
    }

    @Test
    void chamberOccupancyWrapsFromTheActiveChamber() {
        for (int i = 0; i < 6; i++) {
            assertFalse(RevolverHudLayout.chamberLoaded(i, 4, 6, 0));
            assertTrue(RevolverHudLayout.chamberLoaded(i, 4, 6, 6));
        }
        assertTrue(RevolverHudLayout.chamberLoaded(4, 4, 6, 3));
        assertTrue(RevolverHudLayout.chamberLoaded(5, 4, 6, 3));
        assertTrue(RevolverHudLayout.chamberLoaded(0, 4, 6, 3));
        assertFalse(RevolverHudLayout.chamberLoaded(1, 4, 6, 3));
        assertFalse(RevolverHudLayout.chamberLoaded(2, 4, 6, 3));
        assertFalse(RevolverHudLayout.chamberLoaded(3, 4, 6, 3));
    }
}
