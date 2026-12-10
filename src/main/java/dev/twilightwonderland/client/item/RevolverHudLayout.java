package dev.twilightwonderland.client.item;

final class RevolverHudLayout {
    static final int STROKE_LENGTH = 2;
    static final int CHAMBER_GAP = 2;
    static final int CHAMBER_TOP = 15;
    static final int CHAMBER_HEIGHT = 4;
    static final int RELOAD_BAR_TOP = CHAMBER_TOP + CHAMBER_HEIGHT + 1;
    static final int RELOAD_BAR_HEIGHT = 2;
    static final int PANEL_HEIGHT = CHAMBER_TOP + CHAMBER_HEIGHT + 2;
    static final int RELOAD_PANEL_HEIGHT = RELOAD_BAR_TOP + RELOAD_BAR_HEIGHT + 2;
    private static final int MIN_RADIUS = 9;
    private static final double FULL_OPACITY_SPREAD_PIXELS = 3.0;
    private static final int MARGIN = 4;
    private static final int HOTBAR_EDGE = 91;
    private static final int COMPACT_CENTER_GAP = 8;
    private static final int SIDE_PADDING = 4;
    private static final int COMPACT_PADDING = 3;
    private static final int MIN_CHAMBER_WIDTH = 6;

    record Panel(int left, int top, int width, int height, boolean compact) {
        int padding() {
            return compact ? COMPACT_PADDING : SIDE_PADDING;
        }
    }

    record Hotbar(int left, int right) {}

    record Reticle(int centerX, int centerY, int radius, int lowerY, float opacity) {}

    static Hotbar hotbar(boolean mainHandRight, boolean hasOffhand, boolean hotbarAttackIndicator) {
        int main = hotbarAttackIndicator ? 115 : 92;
        int off = hasOffhand ? 120 : 92;
        return mainHandRight ? new Hotbar(off, main) : new Hotbar(main, off);
    }

    static int contentWidth(int headerWidth, int capacity) {
        return Math.max(headerWidth, capacity * MIN_CHAMBER_WIDTH + (capacity - 1) * CHAMBER_GAP);
    }

    static boolean chamberLoaded(int index, int active, int capacity, int loaded) {
        return Math.floorMod(index - active, capacity) < loaded;
    }

    static Panel panel(int width, int height, int contentWidth, Hotbar hotbar, int vitalsHeight,
                       boolean subtitles, boolean gunOnRight, boolean reloading) {
        int panelHeight = reloading ? RELOAD_PANEL_HEIGHT : PANEL_HEIGHT;
        boolean preferRight = !gunOnRight;
        Panel opposite = sidePanel(width, height, contentWidth, panelHeight, hotbar, preferRight);
        if (opposite != null) return opposite;

        // A raised panel must stay out of the lower-right subtitle lane.
        boolean compactRight = preferRight && !subtitles;
        Panel raised = compactPanel(width, height, contentWidth, panelHeight, vitalsHeight, compactRight);
        if (raised != null && compactRight == preferRight) return raised;

        Panel sameSide = sidePanel(width, height, contentWidth, panelHeight, hotbar, !preferRight);
        return sameSide != null ? sameSide : raised;
    }

    private static Panel sidePanel(int width, int height, int contentWidth, int panelHeight, Hotbar hotbar, boolean right) {
        int panelWidth = contentWidth + 2 * SIDE_PADDING;
        int left = right ? width / 2 + hotbar.right() + MARGIN : width / 2 - hotbar.left() - MARGIN - panelWidth;
        // Reserve room below the same top edge for the reload-only row. Even that fits below subtitles.
        int top = height - MARGIN - RELOAD_PANEL_HEIGHT;
        return left >= MARGIN && left + panelWidth <= width - MARGIN && top >= MARGIN
                ? new Panel(left, top, panelWidth, panelHeight, false) : null;
    }

    private static Panel compactPanel(int width, int height, int contentWidth, int panelHeight, int vitalsHeight, boolean right) {
        int center = width / 2;
        int panelWidth = contentWidth + 2 * COMPACT_PADDING;
        int offset = Math.max(HOTBAR_EDGE, panelWidth + COMPACT_CENTER_GAP);
        int left = right ? Math.min(width - MARGIN, center + offset) - panelWidth : Math.max(MARGIN, center - offset);
        // Allow for Forge's selected-item and action-bar text above the vitals as well.
        int top = height - Math.max(75, vitalsHeight + 16) - RELOAD_PANEL_HEIGHT;
        boolean fitsHalf = right ? left >= center + COMPACT_CENTER_GAP : left + panelWidth <= center - COMPACT_CENTER_GAP;
        return fitsHalf && top >= MARGIN ? new Panel(left, top, panelWidth, panelHeight, true) : null;
    }

    static boolean showsSpread(int loaded, boolean reloading, boolean wheelOpen) {
        return loaded > 0 && !reloading && !wheelOpen;
    }

    static double spreadPixels(float spreadDegrees, double worldFov, double configuredFov, int height) {
        if (!(spreadDegrees > 0.0F && spreadDegrees < 90.0F) || height <= 0) return 0.0;
        double fov = validFov(worldFov) ? worldFov : validFov(configuredFov) ? configuredFov : 70.0;
        return height * 0.5 * Math.tan(Math.toRadians(spreadDegrees)) / Math.tan(Math.toRadians(fov * 0.5));
    }

    private static boolean validFov(double fov) {
        return fov > 0.0 && fov < 180.0;
    }

    static Reticle reticle(int width, int height, double spreadPixels, int attackIndicatorHeight) {
        if (!(spreadPixels > 0.0) || !Double.isFinite(spreadPixels)) return null;
        // Vanilla draws a 15x15 crosshair at (size - 15) / 2. Leave room for the 1px shadow and viewport edge.
        int x = (width - 1) / 2;
        int y = (height - 1) / 2;
        int maxRadius = Math.min(x, y) - STROKE_LENGTH - 1;
        if (maxRadius < MIN_RADIUS) return null;
        int radius = (int) Math.round(Math.min(maxRadius, MIN_RADIUS + spreadPixels));
        int lowerY = y + radius;
        if (attackIndicatorHeight > 0) {
            lowerY = Math.max(lowerY, height / 2 + 9 + attackIndicatorHeight + 1);
        }
        if (lowerY + STROKE_LENGTH >= height - 1) return null;

        // Ease the ink and shadow together so tiny projected spreads don't pop at the minimum radius.
        double fade = Math.min(1.0, spreadPixels / FULL_OPACITY_SPREAD_PIXELS);
        float opacity = (float) (fade * fade * (3.0 - 2.0 * fade));
        return new Reticle(x, y, radius, lowerY, opacity);
    }

    private RevolverHudLayout() {}
}
