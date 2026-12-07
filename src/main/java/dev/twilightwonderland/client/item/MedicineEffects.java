package dev.twilightwonderland.client.item;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.item.SedativeItem;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class MedicineEffects {
    private static final int ECHO_VARIANTS = 4;

    private static int pulseTicks;
    private static int pulseDuration;
    private static boolean pulseSuppressed;
    private static int pulseVariant;
    private static int jabFlinchTicks;
    private static int previousUseTicks;
    private static Object usingItem;

    public static void finished(boolean suppressed, boolean injection) {
        var player = Minecraft.getInstance().player;
        if (player == null || !player.isAlive()) return;
        player.playSound(injection ? SoundEvents.BREWING_STAND_BREW : SoundEvents.GENERIC_DRINK, .45F, .85F);
        if (suppressed) {
            pulseDuration = MedicinePoses.SUPPRESSION_TICKS;
            pulseTicks = pulseDuration;
            pulseSuppressed = true;
            pulseVariant = (pulseVariant + 1) % ECHO_VARIANTS;
            player.playSound(SoundEvents.WARDEN_HEARTBEAT, .95F, .82F);
            player.playSound(SoundEvents.SCULK_SHRIEKER_SHRIEK, .24F, .55F);
            player.playSound(SoundEvents.PLAYER_BREATH, .85F, .65F);
        } else if (injection) {
            pulseDuration = MedicinePoses.CALM_STING_TICKS;
            pulseTicks = pulseDuration;
            pulseSuppressed = false;
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        var player = mc.player;
        if (player == null || !player.isAlive()) {
            clear();
            return;
        }
        if (jabFlinchTicks > 0) jabFlinchTicks--;
        if (pulseTicks > 0) {
            pulseTicks--;
            if (pulseSuppressed) {
                int elapsed = pulseDuration - pulseTicks;
                if (elapsed == 8) {
                    player.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, .22F, 1.65F);
                } else if (elapsed == 16) {
                    player.playSound(SoundEvents.WARDEN_HEARTBEAT, .70F, .76F);
                } else if (elapsed == 28) {
                    player.playSound(SoundEvents.TRIPWIRE_CLICK_OFF, .32F, .60F);
                }
            }
        }
        if (!player.isUsingItem() || !(player.getUseItem().getItem() instanceof SedativeItem medicine)
                || !WonderlandClientConfig.customFirstPersonAnimationsEnabled()) {
            previousUseTicks = 0;
            usingItem = null;
            return;
        }
        int elapsed = player.getUseItem().getUseDuration() - player.getUseItemRemainingTicks();
        if (usingItem != medicine || elapsed < previousUseTicks) previousUseTicks = 0;
        if (medicine.isInjection()) {
            if (previousUseTicks < 12 && elapsed >= 12) {
                player.playSound(SoundEvents.TRIPWIRE_CLICK_ON, .35F, 1.65F);
                jabFlinchTicks = 4;
            }
        } else {
            if (previousUseTicks < 10 && elapsed >= 10) {
                player.playSound(SoundEvents.BOTTLE_EMPTY, .30F, 1.5F);
            }
            if (previousUseTicks < 18 && elapsed >= 18) {
                player.playSound(SoundEvents.AMETHYST_CLUSTER_STEP, .25F, 1.85F);
            }
        }
        previousUseTicks = elapsed;
        usingItem = medicine;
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

    private static float elapsedPulse(float partialTick) {
        return pulseDuration - pulseTicks + partialTick;
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (!effectsAllowed(mc)) return;
        float scale = effectScale(mc);
        if (scale <= 0.001F) return;
        float pt = (float) event.getPartialTick();

        if (jabFlinchTicks > 0) {
            float jab = Mth.clamp((jabFlinchTicks - pt) / 4.0F, 0, 1);
            event.setPitch(event.getPitch() - jab * .85F * scale);
            event.setRoll(event.getRoll() + jab * .95F * scale);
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

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov event) {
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

    @SubscribeEvent
    public static void overlay(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (pulseTicks <= 0 || mc.options.hideGui || !effectsAllowed(mc)) return;
        float scale = effectScale(mc);
        if (scale <= 0.001F) return;
        float elapsed = elapsedPulse(event.getPartialTick());
        var gui = event.getGuiGraphics();
        int width = event.getWindow().getGuiScaledWidth();
        int height = event.getWindow().getGuiScaledHeight();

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
        if (tickStep >= 3 && tickStep <= 26) {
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

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    private static void clear() {
        pulseTicks = 0;
        pulseDuration = 0;
        pulseSuppressed = false;
        jabFlinchTicks = 0;
        previousUseTicks = 0;
        usingItem = null;
    }

    private MedicineEffects() {}
}
