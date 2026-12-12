package dev.twilightwonderland.client.item;

import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.client.firstperson.UseTimeline;
import dev.twilightwonderland.config.WonderlandClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/** Existing medicine choreography, now one layer with one session and explicit channel ownership. */
public final class MedicineAnimation implements FirstPersonLayer {
    private static final int ECHO_VARIANTS = 4;

    private int pulseTicks;
    private int pulseDuration;
    private boolean pulseSuppressed;
    private int pulseVariant;
    private int jabFlinchTicks;
    private MedicineUse use;
    private final UseTimeline<MedicineUse.Key> timeline = new UseTimeline<>();
    private boolean pendingFinished;
    private boolean finishedInjection;
    private boolean finishedSuppressed;

    public void finished(boolean suppressed, boolean injection) {
        var player = Minecraft.getInstance().player;
        if (player == null || !player.isAlive()) return;
        pendingFinished = true;
        finishedInjection = injection;
        finishedSuppressed = suppressed;
        jabFlinchTicks = 0;
        pulseTicks = pulseDuration = 0;
        if (suppressed) {
            pulseDuration = MedicinePoses.SUPPRESSION_TICKS;
            pulseTicks = pulseDuration;
            pulseSuppressed = true;
            pulseVariant = (pulseVariant + 1) % ECHO_VARIANTS;
        } else if (injection) {
            pulseDuration = MedicinePoses.CALM_STING_TICKS;
            pulseTicks = pulseDuration;
            pulseSuppressed = false;
        }
    }

    @Override
    public void prepare(FirstPersonFrame frame) {
        MedicineUse next = MedicineUse.capture(frame.player());
        if (!Objects.equals(use == null ? null : use.key(), next == null ? null : next.key())
                || use != null && next != null && next.elapsedTicks() < use.elapsedTicks()) {
            timeline.reset();
            jabFlinchTicks = 0;
        }
        use = next;
    }

    @Override
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        var channels = EnumSet.noneOf(FirstPersonChannel.class);
        boolean animateUse = use != null && WonderlandClientConfig.customFirstPersonAnimationsEnabled();
        boolean pulse = pulseTicks > 0 || jabFlinchTicks > 0;
        if (animateUse || pulse || pendingFinished) channels.add(FirstPersonChannel.AUDIO);
        if (frame.firstPerson()) {
            if (animateUse && MedicineHandRenderer.available(frame.player(), use)) {
                channels.add(FirstPersonChannel.HANDS);
            }
            // Reserve the camera during a two-handed action, even with recoil turned off.
            if (animateUse || pulse && WonderlandClientConfig.medicineScreenEffectsEnabled()) {
                channels.addAll(EnumSet.of(FirstPersonChannel.CAMERA, FirstPersonChannel.FOV,
                        FirstPersonChannel.OVERLAY));
            }
        }
        return channels;
    }

    @Override
    public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        return use != null && MedicineHandRenderer.render(event, frame.player(), use);
    }

    @Override
    public void tick(FirstPersonFrame frame) {
        if (jabFlinchTicks > 0) jabFlinchTicks--;
        if (pulseTicks > 0) pulseTicks--;
        timeline.advance(use == null ? null : use.key(), use == null ? 0 : use.elapsedTicks());
        if (use != null && use.injection() && WonderlandClientConfig.customFirstPersonAnimationsEnabled()
                && timeline.crossed(12)) jabFlinchTicks = 4;
    }

    @Override
    public void audioTick(FirstPersonFrame frame, boolean ownsAudio) {
        var player = frame.player();
        if (pendingFinished) {
            pendingFinished = false;
            if (ownsAudio) {
                player.playSound(finishedInjection ? SoundEvents.BREWING_STAND_BREW : SoundEvents.GENERIC_DRINK, .45F, .85F);
                if (finishedSuppressed) {
                    var hb = dev.twilightwonderland.sound.WonderlandSounds.HEARTBEAT_CLOSE.isPresent()
                            ? dev.twilightwonderland.sound.WonderlandSounds.HEARTBEAT_CLOSE.get()
                            : SoundEvents.WARDEN_HEARTBEAT;
                    player.playSound(hb, .92F, .94F);
                    if (dev.twilightwonderland.sound.WonderlandSounds.TINNITUS_RING.isPresent()) {
                        player.playSound(dev.twilightwonderland.sound.WonderlandSounds.TINNITUS_RING.get(), .28F, 1.04F);
                    }
                    player.playSound(SoundEvents.PLAYER_BREATH, .72F, .65F);
                }
            }
        }
        if (!ownsAudio) return;
        if (pulseTicks > 0 && pulseSuppressed) {
            int elapsed = pulseDuration - pulseTicks;
            if (elapsed == 8) {
                player.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, .22F, 1.65F);
            } else if (elapsed == 16) {
                var hb = dev.twilightwonderland.sound.WonderlandSounds.HEARTBEAT_CLOSE.isPresent()
                        ? dev.twilightwonderland.sound.WonderlandSounds.HEARTBEAT_CLOSE.get()
                        : SoundEvents.WARDEN_HEARTBEAT;
                player.playSound(hb, .70F, .88F);
            } else if (elapsed == 28) {
                player.playSound(SoundEvents.TRIPWIRE_CLICK_OFF, .32F, .60F);
            }
        }
        if (use == null || !WonderlandClientConfig.customFirstPersonAnimationsEnabled()) return;
        if (use.injection()) {
            if (timeline.crossed(12)) {
                var pierce = dev.twilightwonderland.sound.WonderlandSounds.SYRINGE_PIERCE.isPresent()
                        ? dev.twilightwonderland.sound.WonderlandSounds.SYRINGE_PIERCE.get()
                        : SoundEvents.TRIPWIRE_CLICK_ON;
                player.playSound(pierce, .55F, 1.00F);
            }
            if (timeline.crossed(18)) {
                player.playSound(SoundEvents.BREWING_STAND_BREW, .18F, 1.35F);
            }
            if (timeline.crossed(29)) {
                player.playSound(SoundEvents.TRIPWIRE_CLICK_OFF, .22F, 1.55F);
            }
        } else {
            if (timeline.crossed(7)) {
                player.playSound(SoundEvents.BOTTLE_EMPTY, .28F, 1.65F);
            }
            if (timeline.crossed(16)) {
                player.playSound(SoundEvents.AMETHYST_CLUSTER_STEP, .24F, 1.90F);
            }
            if (timeline.crossed(19)) {
                player.playSound(SoundEvents.AMETHYST_CLUSTER_STEP, .20F, 2.05F);
            }
            if (timeline.crossed(27)) {
                player.playSound(SoundEvents.GENERIC_DRINK, .32F, 1.05F);
            }
            if (timeline.crossed(34)) {
                player.playSound(SoundEvents.TRIPWIRE_CLICK_ON, .24F, 1.45F);
            }
        }
    }

    private static boolean effectsAllowed(Minecraft mc) {
        return mc.player != null && mc.player.isAlive() && mc.screen == null
                && mc.options.getCameraType().isFirstPerson()
                && mc.getCameraEntity() == mc.player
                && WonderlandClientConfig.medicineScreenEffectsEnabled();
    }

    private static float effectScale(Minecraft mc) {
        return mc.options.screenEffectScale().get().floatValue();
    }

    private float elapsedPulse(float partialTick) {
        return pulseDuration - pulseTicks + partialTick;
    }

    @Override
    public void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (!effectsAllowed(mc)) return;
        float scale = effectScale(mc);
        if (scale <= 0.001F) return;
        float pt = (float) event.getPartialTick();

        if (use != null && WonderlandClientConfig.customFirstPersonAnimationsEnabled()) {
            float progress = use.progress(pt);
            if (use.injection()) {
                // Subtle focus downward toward the forearm while aiming and pushing.
                float focus = MedicinePoses.injectionFocusTilt(progress) * scale;
                event.setPitch(event.getPitch() + focus * 2.2F);
                event.setRoll(event.getRoll() - focus * 0.65F);
            } else {
                // Natural head-tilt back when tossing pills into the mouth and swallowing.
                float swallowTilt = MedicinePoses.tabletSwallowTilt(progress) * scale;
                event.setPitch(event.getPitch() - swallowTilt * 4.2F);
                event.setRoll(event.getRoll() - swallowTilt * 1.1F);
            }
        }

        if (jabFlinchTicks > 0) {
            float jab = Mth.clamp((jabFlinchTicks - pt) / 4.0F, 0, 1);
            event.setPitch(event.getPitch() - jab * 1.05F * scale);
            event.setRoll(event.getRoll() + jab * 1.15F * scale);
        }

        if (pulseTicks <= 0) return;
        float elapsed = elapsedPulse(pt);
        if (pulseSuppressed) {
            float env = MedicinePoses.suppressionEnvelope(elapsed) * scale;
            float impact = MedicinePoses.suppressionImpact(elapsed) * scale;
            float roll = Mth.sin(elapsed * 3.4F) * impact * 5.2F + Mth.sin(elapsed * 1.45F) * env * 2.5F;
            float pitch = -impact * 4.2F - env * 1.4F;
            float yaw = Mth.cos(elapsed * 4.1F) * impact * 1.6F;
            event.setRoll(event.getRoll() + roll);
            event.setPitch(event.getPitch() + pitch);
            event.setYaw(event.getYaw() + yaw);
        } else {
            float sting = MedicinePoses.calmSting(elapsed) * scale;
            event.setPitch(event.getPitch() - sting * 1.1F);
            event.setRoll(event.getRoll() + Mth.sin(elapsed * 2.5F) * sting * 1.2F);
        }
    }

    @Override
    public void fov(FirstPersonFrame frame, ViewportEvent.ComputeFov event) {
        // Leave the hand projection unchanged, so needle and skin stay registered.
        if (!event.usedConfiguredFov() || pulseTicks <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (!effectsAllowed(mc)) return;
        float scale = effectScale(mc);
        float elapsed = elapsedPulse((float) event.getPartialTick());
        if (pulseSuppressed) {
            float impact = MedicinePoses.suppressionImpact(elapsed) * scale;
            float env = MedicinePoses.suppressionEnvelope(elapsed) * scale;
            // Snap tight on chemical shock, then rebound slightly wide as adrenaline settles.
            double delta = -impact * 0.085 + (env - impact) * 0.022;
            event.setFOV(event.getFOV() * (1.0 + delta));
        } else {
            float sting = MedicinePoses.calmSting(elapsed) * scale;
            event.setFOV(event.getFOV() * (1.0 - sting * 0.018));
        }
    }

    @Override
    public void overlay(FirstPersonFrame frame, GuiGraphics gui) {
        Minecraft mc = Minecraft.getInstance();
        if (pulseTicks <= 0 || !effectsAllowed(mc)) return;
        float scale = effectScale(mc);
        if (scale <= 0.001F) return;
        float elapsed = elapsedPulse(frame.partialTick());
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();

        if (!pulseSuppressed) {
            float sting = MedicinePoses.calmSting(elapsed) * scale;
            if (sting <= .01F) return;
            int band = Math.max(8, height / 10);
            int rim = ((int) (sting * 52) << 24) | 0x5A0E18;
            gui.fillGradient(0, 0, width, band, rim, 0x005A0E18);
            gui.fillGradient(0, height - band, width, height, 0x005A0E18, rim);
            return;
        }

        float env = MedicinePoses.suppressionEnvelope(elapsed) * scale;
        float impact = MedicinePoses.suppressionImpact(elapsed) * scale;
        if (env <= .01F && impact <= .01F) return;

        // Blood-rush crimson flash during initial shock blending into cold dark suppression vignette.
        int vBand = Math.max(18, height / 5);
        int hBand = Math.max(20, width / 7);
        int darkAlpha = Math.min(185, (int) (env * 165));
        int darkColor = (darkAlpha << 24) | 0x120912;
        gui.fillGradient(0, 0, width, vBand, darkColor, 0x00120912);
        gui.fillGradient(0, height - vBand, width, height, 0x00120912, darkColor);
        gui.fill(0, 0, hBand / 2, height, (Math.min(130, darkAlpha / 2) << 24) | 0x120912);
        gui.fill(width - hBand / 2, 0, width, height, (Math.min(130, darkAlpha / 2) << 24) | 0x120912);

        if (impact > .02F) {
            int flashAlpha = Math.min(140, (int) (impact * 125));
            int crimson = (flashAlpha << 24) | 0x7A0C18;
            gui.fillGradient(0, 0, width, height / 3, crimson, 0x007A0C18);
            gui.fillGradient(0, height - height / 3, width, height, 0x007A0C18, crimson);
        }

        // Brief horizontal static/glitch tear bars during the first ~18 ticks.
        int tickStep = (int) elapsed;
        if (tickStep >= 1 && tickStep <= 18) {
            int barAlpha = Math.min(125, (int) (env * 115));
            for (int i = 0; i < 3; i++) {
                int seed = (tickStep * 37 + i * 73 + pulseVariant * 19) & 0xFF;
                int y = (seed * Math.max(1, height - 16)) / 255;
                int h = 1 + (seed % 3);
                int xOff = ((seed % 11) - 5) * 4;
                int color = (i == 0 ? 0xA81626 : (i == 1 ? 0x9ADCE6 : 0x0E090F));
                gui.fill(Math.max(0, xOff), y, Math.min(width, width + xOff), y + h, (barAlpha << 24) | color);
            }
        }

        // Chromatic-split clinical/eldritch echo text flashing briefly after injection.
        if (frame.hudVisible() && tickStep >= 3 && tickStep <= 26) {
            Component line = Component.translatable("effect.twilight_wonderland.medicine_echo." + pulseVariant);
            int jitterX = ((tickStep * 13 + pulseVariant * 7) % 5) - 2;
            int jitterY = ((tickStep * 7 + pulseVariant * 11) % 3) - 1;
            int x = (width - mc.font.width(line)) / 2 + jitterX;
            int y = height / 2 + 26 + jitterY;
            int textAlpha = tickStep > 20 ? (int) (210 * (27 - tickStep) / 7.0F) : 210;
            int redGhost = (Math.min(170, textAlpha) << 24) | 0xC41E32;
            int cyanGhost = (Math.min(140, textAlpha) << 24) | 0x86C8D4;
            int mainColor = (textAlpha << 24) | 0xE6E0DA;
            gui.drawString(mc.font, line, x - 2, y, redGhost, false);
            gui.drawString(mc.font, line, x + 2, y, cyanGhost, false);
            gui.drawString(mc.font, line, x, y, mainColor, false);
        }
    }

    @Override
    public void reset() {
        pulseTicks = 0;
        pulseDuration = 0;
        pulseSuppressed = false;
        jabFlinchTicks = 0;
        pulseVariant = 0;
        use = null;
        timeline.reset();
        pendingFinished = false;
        finishedInjection = false;
        finishedSuppressed = false;
    }
}
