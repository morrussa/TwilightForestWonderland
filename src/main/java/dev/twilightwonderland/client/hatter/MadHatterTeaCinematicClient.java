package dev.twilightwonderland.client.hatter;

import dev.twilightwonderland.client.firstperson.BondCinematic;
import dev.twilightwonderland.client.firstperson.BondSceneView;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.hatter.MadHatterEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

public final class MadHatterTeaCinematicClient extends BondCinematic<MadHatterEntity> {
    public static final MadHatterTeaCinematicClient INSTANCE = new MadHatterTeaCinematicClient();

    private MadHatterTeaCinematicClient() {}

    public static boolean isActive() { return INSTANCE.actor != null; }
    public static boolean isControllingCamera() { return isActive(); }
    public static Vec3 computeCameraWorldPos(float pt) { return INSTANCE.cameraPosition(pt); }

    public static void start(int id, Vec3 origin, boolean lowSen, int duration) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(id) instanceof MadHatterEntity hatter) {
            INSTANCE.begin(hatter, origin, lowSen, Math.min(duration, MadHatterTeaTimeline.DURATION_TICKS));
        }
    }

    MadHatterTeaTimeline.Pose pose(float pt) {
        return MadHatterTeaTimeline.sample(seconds(pt), lowSen);
    }

    @Override
    protected BondSceneView view(float seconds) {
        return MadHatterTeaTimeline.sample(seconds, lowSen).view();
    }

    @Override
    public void audioTick(FirstPersonFrame frame, boolean ownsAudio) {
        if (!ownsAudio) return;
        switch (ticks) {
            case 22, 92 -> frame.player().playSound(SoundEvents.AMETHYST_BLOCK_HIT, 0.32F, 1.46F);
            case 67 -> frame.player().playSound(SoundEvents.GENERIC_DRINK, 0.22F, 1.28F);
            case 79 -> {
                if (lowSen) frame.player().playSound(SoundEvents.SHEEP_SHEAR, 0.23F, 0.88F);
            }
        }
    }

    @Override
    public void overlay(FirstPersonFrame frame, GuiGraphics gui) {
        caption(frame, gui, lowSen ? "cinematic.twilight_wonderland.mad_hatter.whisper_low"
                        : "cinematic.twilight_wonderland.mad_hatter.whisper",
                pose(frame.partialTick()).caption(), lowSen ? 0xFFB7BC : 0xFFE6BD);
    }
}
