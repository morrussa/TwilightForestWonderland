package dev.twilightwonderland.client.item;

final class RevolverHudLayout {
    static final int PANEL_HEIGHT = 23;
    static final int STROKE_LENGTH = 3;
    private static final int MIN_RADIUS = 9;
    private static final int MARGIN = 4;
    private static final int SIDE_PADDING = 5;
    private static final int COMPACT_PADDING = 4;

    record Panel(int left, int top, int width, boolean compact) {
        int padding() {
            return compact ? COMPACT_PADDING : SIDE_PADDING;
        }
    }

    record Reticle(int centerX, int centerY, int radius, int lowerY) {}

    static Panel panel(int width, int height, int contentWidth, int hotbarRight, int vitalsHeight, boolean subtitles) {
        int center = width / 2;
        int sideWidth = Math.max(68, contentWidth + 2 * SIDE_PADDING);
        int sideLeft = center + hotbarRight + MARGIN;
        // This height fits below the bottom subtitle row (anchored at height - 35).
        int sideTop = height - MARGIN - PANEL_HEIGHT;
        if (sideLeft + sideWidth <= width - MARGIN && sideTop >= MARGIN) {
            return new Panel(sideLeft, sideTop, sideWidth, false);
        }

        int compactWidth = Math.max(48, contentWidth + 2 * COMPACT_PADDING);
        // When raised into the subtitle band, use the left half instead of the lower right.
        int compactRight = subtitles ? center - 8 : Math.min(width - MARGIN, center + 91);
        int compactLeft = compactRight - compactWidth;
        // Allow for Forge's selected-item and action-bar text above the vitals as well.
        int compactTop = height - Math.max(75, vitalsHeight + 16) - PANEL_HEIGHT;
        return compactLeft >= MARGIN && compactTop >= MARGIN ? new Panel(compactLeft, compactTop, compactWidth, true) : null;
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
        // Vanilla draws a 15x15 crosshair at (size - 15) / 2. Leave room for each stroke's 1px shadow.
        int x = (width - 1) / 2;
        int y = (height - 1) / 2;
        int maxRadius = Math.min(x, y) - STROKE_LENGTH;
        if (maxRadius < MIN_RADIUS) return null;
        int radius = (int) Math.round(Math.min(maxRadius, MIN_RADIUS + Math.max(0.0, spreadPixels)));
        int lowerY = y + radius;
        if (attackIndicatorHeight > 0) {
            lowerY = Math.max(lowerY, height / 2 + 9 + attackIndicatorHeight + 1);
        }
        if (lowerY + STROKE_LENGTH >= height) return null;
        return new Reticle(x, y, radius, lowerY);
    }

    private RevolverHudLayout() {}
}
