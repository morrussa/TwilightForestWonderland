package dev.twilightwonderland.client.lake;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.twilightwonderland.client.firstperson.BondCinematic;
import dev.twilightwonderland.client.firstperson.BondSceneRig;
import dev.twilightwonderland.client.firstperson.BondSceneView;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.lake.PastRabbitEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Retain the existing voluntary dialogue action and translation keys for the silent tide scene. */
public final class PastRabbitEmbraceCinematicClient extends BondCinematic<PastRabbitEntity> {
    public static final PastRabbitEmbraceCinematicClient INSTANCE = new PastRabbitEmbraceCinematicClient();

    private PastRabbitEmbraceCinematicClient() {}

    public static boolean isActive() { return INSTANCE.actor != null; }
    public static boolean isControllingCamera() { return isActive(); }
    public static Vec3 computeCameraWorldPos(float pt) { return INSTANCE.cameraPosition(pt); }

    public static void start(int id, Vec3 origin, boolean lowSen, int duration) {
        var mc = Minecraft.getInstance();
        if (mc.level != null && mc.player != null && mc.level.getEntity(id) instanceof PastRabbitEntity rabbit
                && rabbit.belongsTo(mc.player) && !rabbit.isCorpse() && !rabbit.isStrangling() && !rabbit.dissolving()) {
            INSTANCE.begin(rabbit, origin, lowSen, Math.min(duration, PastRabbitEmbraceTimeline.DURATION_TICKS));
        }
    }

    private PastRabbitEmbraceTimeline.Pose pose(float pt) {
        return PastRabbitEmbraceTimeline.sample(seconds(pt), lowSen);
    }

    boolean revealsSeam(PastRabbitEntity rabbit) {
        // Local to this performance; leave the ambient gaze timer and the strangle texture alone.
        return owns(rabbit) && lowSen && ticks >= 60;
    }

    void renderGesture(PoseStack pose, MultiBufferSource buffers, int light, float pt, Vec3 hand, Vec3 collar) {
        var motion = pose(pt);
        if (motion.hand() <= 0) return;
        BondSceneRig.wrist(pose, buffers, light, motion.wrist(hand, collar), 0.22F + motion.guide() * 0.84F);
        if (motion.guide() <= 0) return;
        var film = new BondSceneRig.Surface(pose.last(), buffers.getBuffer(RenderType.entityTranslucent(BondSceneRig.WHITE)),
                LightTexture.FULL_BRIGHT);
        float t = seconds(pt);
        // Tiny glints rise out of the seam, past the cheek, never drawn over the HUD.
        bubble(film, collar, t - PastRabbitEmbraceTimeline.FIRST, -1, 0.018, false);
        bubble(film, collar, t - PastRabbitEmbraceTimeline.FIRST - 0.17F, -1, 0.010, false);
        // The second bubble stalls, then runs backwards into the seam on the extra pulse.
        bubble(film, collar, t - PastRabbitEmbraceTimeline.SECOND, 1, 0.021, lowSen);
        if (lowSen) bubble(film, collar, t - PastRabbitEmbraceTimeline.SECOND + 0.08F, -1, 0.013, true);
    }

    private static void bubble(BondSceneRig.Surface film, Vec3 collar, float age, int side, double radius, boolean returnToSeam) {
        float life = returnToSeam ? PastRabbitEmbraceTimeline.ECHO - PastRabbitEmbraceTimeline.SECOND : 0.92F;
        if (age <= 0 || age >= life) return;
        float u = age / life;
        float drift = returnToSeam ? 0.55F * Mth.sin(u * Mth.PI) : u;
        float outward = PastRabbitStrangleTimeline.smoothstep(0, 0.48F, drift);
        Vec3 center = collar.add(side * (0.026 + 0.176 * outward + radius * Mth.sin(10 * drift)),
                0.014 + 0.25 * drift, 0.111 + 0.052 * drift);
        double r = radius * Math.min(1, Math.min(9 * u, 7 * (1 - u)));
        for (int i = 0; i < 8; i++) {
            float a = Mth.TWO_PI * i / 8, b = Mth.TWO_PI * (i + 1) / 8;
            Vec3 p = new Vec3(r * Mth.cos(a), r * Mth.sin(a), 0);
            Vec3 q = new Vec3(r * Mth.cos(b), r * Mth.sin(b), 0);
            double thickness = i == 2 ? 0.46 : 0.86;
            film.quad(i == 2 ? 0xFFF1FFFF : returnToSeam ? 0xF1B1CCFF : 0xCB97F3FF,
                    center.add(p), center.add(q), center.add(q.scale(thickness)), center.add(p.scale(thickness)));
        }
    }

    @Override
    protected BondSceneView view(float seconds) {
        return PastRabbitEmbraceTimeline.sample(seconds, lowSen).view();
    }

    @Override
    public void overlay(FirstPersonFrame frame, GuiGraphics gui) {
        caption(frame, gui, lowSen ? "cinematic.twilight_wonderland.past_rabbit.embrace_low"
                        : "cinematic.twilight_wonderland.past_rabbit.embrace",
                pose(frame.partialTick()).caption(), lowSen ? 0xAEEEF5 : 0xE8FAFD);
    }
}
