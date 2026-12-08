package dev.twilightwonderland.client.firstperson;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;

import java.util.Set;

/**
 * Content supplies poses/effects; only FirstPersonController subscribes to their Forge events.
 * Claims must be side-effect free. Losing a channel does not pause the layer's timeline.
 */
public interface FirstPersonLayer {
    default void prepare(FirstPersonFrame frame) {}
    Set<FirstPersonChannel> channels(FirstPersonFrame frame);
    default void tick(FirstPersonFrame frame) {}
    default void audioTick(FirstPersonFrame frame, boolean ownsAudio) {}
    /** Return true only when the layer has handled (or intentionally hidden) this hand. */
    default boolean hands(FirstPersonFrame frame, RenderHandEvent event) { return false; }
    default void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {}
    default void fov(FirstPersonFrame frame, ViewportEvent.ComputeFov event) {}
    default void overlay(FirstPersonFrame frame, GuiGraphics graphics) {}
    default void hud(FirstPersonFrame frame, GuiGraphics graphics) {}
    void reset();
}
