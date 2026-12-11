package dev.twilightwonderland.client.item;

import net.minecraft.util.Mth;

final class RevolverDraw {
    static final float TICKS = 12.0F;

    record Offset(float x, float y, float z, float pitch, float yaw, float roll, float brace) {
        static final Offset REST = new Offset(0, 0, 0, 0, 0, 0, 1);
    }

    // The old item can spend several ticks lowering before Forge hands us the incoming mesh.
    static final class Playback {
        private double firstShown = Double.NaN;
        private boolean spinSignaled;

        Offset shown(double now, boolean currentStack) {
            if (Double.isNaN(firstShown)) {
                if (!currentStack) return Offset.REST;
                firstShown = now;
            }
            return sample((float) (now - firstShown));
        }

        boolean consumeSpinStarted() {
            if (Double.isNaN(firstShown) || spinSignaled) return false;
            spinSignaled = true;
            return true;
        }

        void reset() {
            firstShown = Double.NaN;
            spinSignaled = false;
        }
    }

    static Offset sample(float age) {
        if (!(age >= 0.0F && age < TICKS)) return Offset.REST;
        // Underdamped arrival: starts at rest below the frame, passes the grip, then returns to it.
        float phase = 0.70F * age;
        float away = (float) Math.exp(-0.54F * age) * (Mth.cos(phase) + (0.54F / 0.70F) * Mth.sin(phase));
        away *= 1.0F - smooth((age - 8.0F) / (TICKS - 8.0F));
        float turn = smooth((age - 0.75F) / 6.75F);
        float profile = Mth.sin(Mth.PI * turn);
        float lift = Mth.sin(Mth.PI * smooth((age - 0.5F) / 5.5F));
        float catchRoll = Mth.sin(Mth.PI * Mth.clamp((age - 6.5F) / 4.0F, 0.0F, 1.0F));
        // The lift clears the hotbar on the downward half-turn without changing the resting height.
        return new Offset(0.06F * away + 0.035F * profile, -0.62F * away + 0.24F * lift, 0.30F * away,
                -24.0F * away, -9.0F * away + 48.0F * profile, 360.0F * turn + 8.0F * catchRoll * catchRoll,
                smooth((age - 5.0F) / 5.0F));
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private RevolverDraw() {}
}
