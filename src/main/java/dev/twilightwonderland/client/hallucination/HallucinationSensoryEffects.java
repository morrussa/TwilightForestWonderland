package dev.twilightwonderland.client.hallucination;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.config.WonderlandClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ViewportEvent;

import java.util.EnumSet;
import java.util.Set;

/**
 * Module C (High-Compatibility Sensory, UI & Audio Hallucinations + Phase Invuln HUD):
 * - Uses ordinary overlays, without installing a PostChain. Shader compatibility still needs testing.
 * - Slow feverish FOV breathing & subtle off-balance tilt (scales with screenEffectScale & motionScale).
 * - Slowly creeping capillary/mold screen-edge vignette (no jumpscare pop-ins).
 * - Subtle fake corrupted heart glitch overlaid near the health bar.
 * - Delayed rear footstep played 1.4 blocks behind your heels half a beat after you stop moving,
 *   plus quiet positioned off-angle sounds (chest shut, scrape, breath).
 * - Sleek cold-cyan phase invulnerability overlay & countdown during Stage VI's 10-second protection.
 */
public final class HallucinationSensoryEffects implements FirstPersonLayer {
    private static final ResourceLocation VEIN_VIGNETTE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/hallucination/vein_vignette.png");

    private static final SoundEvent[] AMBIENT_UNSETTLING_SOUNDS = {
            SoundEvents.CHEST_CLOSE,
            SoundEvents.WOODEN_DOOR_CLOSE,
            SoundEvents.SCULK_VEIN_STEP,
            SoundEvents.CANDLE_EXTINGUISH,
            SoundEvents.AMETHYST_BLOCK_CHIME
    };

    private boolean wasMoving;
    private int pendingRearStepTicks;
    private int rearStepCooldown;
    private int ambientSoundCooldown = 360;
    private int wardKnockCooldown = 1800;
    private int pendingWardBreathTicks;
    private int overworldBleedCooldown = 3600;
    private int fakeHeartTicks;
    private int fakeHeartCooldown = 200;
    private int fakeHeartSlot;
    private int lastClearGen = -1;

    private void checkClear() {
        int gen = ClientHallucinationState.clearGeneration();
        if (gen != lastClearGen) {
            lastClearGen = gen;
            pendingRearStepTicks = 0;
            pendingWardBreathTicks = 0;
            fakeHeartTicks = 0;
        }
    }

    @Override
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        var channels = EnumSet.noneOf(FirstPersonChannel.class);
        if (ClientHallucinationState.phaseInvulnTicks() > 0
                || fakeHeartTicks > 0 && ClientHallucinationState.uiTooltipsAllowed()) {
            channels.add(FirstPersonChannel.HUD);
        }
        boolean sedatedWardAudio = ClientHallucinationState.sedationTicks() > 600
                && ClientHallucinationState.rawTier() > 0
                && WonderlandClientConfig.hallucinationPhantomSoundsEnabled();
        boolean overworldBleedAudio = dev.twilightwonderland.client.companion.ClientCompanionState.isContractEquipped()
                && ClientHallucinationState.sedationTicks() <= 0
                && WonderlandClientConfig.hallucinationPhantomSoundsEnabled();
        if (ClientHallucinationState.phantomSoundsAllowed() || sedatedWardAudio || overworldBleedAudio) {
            channels.add(FirstPersonChannel.AUDIO);
        }
        if (frame.firstPerson()) {
            if (ClientHallucinationState.cameraOverlayAllowed()
                    || ClientHallucinationState.sedationTicks() > 0 && ClientHallucinationState.sedationTicks() <= 600
                    && ClientHallucinationState.rawTier() > 0 && WonderlandClientConfig.hallucinationCameraOverlayEnabled()) {
                channels.add(FirstPersonChannel.OVERLAY);
            }
            if (ClientHallucinationState.cameraOverlayAllowed()) {
                channels.add(FirstPersonChannel.CAMERA);
                channels.add(FirstPersonChannel.FOV);
            }
        }
        return channels;
    }

    @Override
    public void tick(FirstPersonFrame frame) {
        checkClear();
        Minecraft mc = frame.minecraft();
        float severity = ClientHallucinationState.severity();

        // Track fake corrupted heart glitch on HUD (tier >= 3)
        if (fakeHeartTicks > 0) fakeHeartTicks--;
        if (ClientHallucinationState.uiTooltipsAllowed() && ClientHallucinationState.activeTier() >= 3) {
            if (fakeHeartCooldown > 0) {
                fakeHeartCooldown--;
            } else {
                fakeHeartTicks = 18 + mc.level.random.nextInt(14);
                fakeHeartSlot = mc.level.random.nextInt(5);
                fakeHeartCooldown = (int) Mth.clamp(300 / Math.max(0.45F, severity), 110, 420)
                        + mc.level.random.nextInt(140);
            }
        }

    }

    @Override
    public void audioTick(FirstPersonFrame frame, boolean ownsAudio) {
        Minecraft mc = frame.minecraft();
        LocalPlayer player = frame.player();
        if (!ownsAudio || mc.level == null || player.isCreative() || player.isSpectator()) {
            pendingRearStepTicks = 0;
            pendingWardBreathTicks = 0;
            wasMoving = false;
            return;
        }

        // 1) Clinical ward behind-glass knocking while Batch 115 sedative suppresses the Watch
        if (ClientHallucinationState.sedationTicks() > 600 && ClientHallucinationState.rawTier() > 0
                && WonderlandClientConfig.hallucinationPhantomSoundsEnabled()) {
            if (pendingWardBreathTicks > 0) {
                pendingWardBreathTicks--;
                if (pendingWardBreathTicks == 0 && dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.isPresent()) {
                    player.playSound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.get(), 0.24F, 0.90F);
                    int line = mc.level.random.nextInt(3);
                    player.displayClientMessage(Component.translatable("message.twilight_wonderland.sedation_ward_knock." + line)
                            .withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC), true);
                }
            }
            if (--wardKnockCooldown <= 0) {
                wardKnockCooldown = 2100 + mc.level.random.nextInt(1200);
                if (dev.twilightwonderland.sound.WonderlandSounds.GLASS_KNOCK.isPresent()) {
                    player.playSound(dev.twilightwonderland.sound.WonderlandSounds.GLASS_KNOCK.get(), 0.36F, 0.96F);
                    pendingWardBreathTicks = 18;
                }
            }
            pendingRearStepTicks = 0;
            wasMoving = false;
            return;
        }

        // 2) Rare Overworld late-night bleed when wearing the locked 00:00 watch outside Wonderland
        boolean inWonderland = dev.twilightwonderland.WonderlandLevels.isWonderland(mc.level);
        if (!inWonderland && !ClientHallucinationState.isActive()) {
            boolean bleedConfig = !dev.twilightwonderland.config.WonderlandConfig.SPEC.isLoaded()
                    || dev.twilightwonderland.config.WonderlandConfig.OVERWORLD_BLEED_ENABLED.get();
            if (bleedConfig && dev.twilightwonderland.client.companion.ClientCompanionState.isContractEquipped()
                    && ClientHallucinationState.sedationTicks() <= 0
                    && WonderlandClientConfig.hallucinationPhantomSoundsEnabled()) {
                long dayTime = mc.level.getDayTime() % 24000L;
                if (dayTime >= 14500L && dayTime <= 22000L) {
                    if (--overworldBleedCooldown <= 0) {
                        overworldBleedCooldown = 4200 + mc.level.random.nextInt(2600);
                        playOverworldBleedCue(mc, player);
                    }
                }
            }
            pendingRearStepTicks = 0;
            wasMoving = false;
            return;
        }

        float severity = ClientHallucinationState.effectiveSeverity();
        if (!ClientHallucinationState.phantomSoundsAllowed()) {
            pendingRearStepTicks = 0;
            wasMoving = false;
            return;
        }

        // 3) Detect player stopping movement -> schedule a delayed extra footstep right behind them!
        double hSpeedSq = player.getDeltaMovement().x * player.getDeltaMovement().x
                + player.getDeltaMovement().z * player.getDeltaMovement().z;
        boolean moving = player.onGround() && hSpeedSq > 0.004;
        if (rearStepCooldown > 0) rearStepCooldown--;

        if (wasMoving && !moving && rearStepCooldown == 0 && pendingRearStepTicks == 0) {
            float triggerChance = Mth.clamp(0.18F + severity * 0.35F, 0.18F, 0.72F);
            if (mc.level.random.nextFloat() < triggerChance) {
                pendingRearStepTicks = 9 + mc.level.random.nextInt(6);
                rearStepCooldown = (int) Mth.clamp(210 / Math.max(0.35F, severity), 70, 320);
            }
        }
        wasMoving = moving;

        if (pendingRearStepTicks > 0) {
            pendingRearStepTicks--;
            if (pendingRearStepTicks == 0) {
                playDelayedRearFootstep(mc, player);
            }
        }

        // 4) Subtle off-angle close-ear sounds (bespoke horror foley & Rabbit cues, zero jumpscare)
        if (ambientSoundCooldown > 0) {
            ambientSoundCooldown--;
        } else {
            playQuietOffAngleSound(mc, player, severity);
            int base = (int) Mth.clamp(560 / Math.max(0.35F, severity), 220, 780);
            ambientSoundCooldown = base + mc.level.random.nextInt(280);
        }
    }

    private static void playOverworldBleedCue(Minecraft mc, LocalPlayer player) {
        if (mc.level == null) return;
        dev.twilightwonderland.client.audio.WonderlandAudioDirector.triggerVacuumSilence(48);
        Vec3 forward = Vec3.directionFromRotation(0.0F, player.getYRot());
        Vec3 behind = player.getEyePosition().subtract(forward.scale(1.35));
        if (dev.twilightwonderland.lake.PastWatchItem.playerCarriesPastRelic(player)
                && mc.level.random.nextFloat() < 0.45F) {
            SoundEvent pastCue = dev.twilightwonderland.sound.WonderlandSounds.GLASS_KNOCK.isPresent()
                    ? dev.twilightwonderland.sound.WonderlandSounds.GLASS_KNOCK.get()
                    : SoundEvents.BUBBLE_COLUMN_BUBBLE_POP;
            mc.getSoundManager().play(new SimpleSoundInstance(
                    pastCue, SoundSource.AMBIENT, 0.32F, 0.78F, mc.level.random, behind.x, behind.y, behind.z));
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.overworld_bleed.past")
                    .withStyle(net.minecraft.ChatFormatting.DARK_AQUA, net.minecraft.ChatFormatting.ITALIC), true);
            return;
        }
        int pick = mc.level.random.nextInt(3);
        SoundEvent sound = switch (pick) {
            case 0 -> dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.isPresent()
                    ? dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.get() : SoundEvents.PLAYER_BREATH;
            case 1 -> dev.twilightwonderland.sound.WonderlandSounds.REAR_BREATH.isPresent()
                    ? dev.twilightwonderland.sound.WonderlandSounds.REAR_BREATH.get() : SoundEvents.CANDLE_EXTINGUISH;
            default -> dev.twilightwonderland.sound.WonderlandSounds.CHEST_CLOCK_PULSE.isPresent()
                    ? dev.twilightwonderland.sound.WonderlandSounds.CHEST_CLOCK_PULSE.get() : SoundEvents.WARDEN_HEARTBEAT;
        };
        mc.getSoundManager().play(new SimpleSoundInstance(
                sound, SoundSource.AMBIENT, 0.38F, 0.94F, mc.level.random, behind.x, behind.y, behind.z));
        player.displayClientMessage(Component.translatable("message.twilight_wonderland.overworld_bleed." + pick)
                .withStyle(net.minecraft.ChatFormatting.DARK_RED, net.minecraft.ChatFormatting.ITALIC), true);
    }

    private static void playDelayedRearFootstep(Minecraft mc, LocalPlayer player) {
        if (mc.level == null) return;
        Vec3 forward = Vec3.directionFromRotation(0.0F, player.getYRot());
        Vec3 behind = player.position().subtract(forward.scale(1.45));
        SoundEvent step = mc.level.random.nextBoolean() ? SoundEvents.GRASS_STEP : SoundEvents.STONE_STEP;
        float pitch = 0.78F + mc.level.random.nextFloat() * 0.18F;
        mc.getSoundManager().play(new SimpleSoundInstance(
                step, SoundSource.AMBIENT, 0.34F, pitch, mc.level.random,
                behind.x, behind.y + 0.1, behind.z));
    }

    private static void playQuietOffAngleSound(Minecraft mc, LocalPlayer player, float severity) {
        if (mc.level == null) return;
        Vec3 forward = Vec3.directionFromRotation(0.0F, player.getYRot());
        double angle = Math.PI + (mc.level.random.nextBoolean() ? 0.55 : -0.55);
        double dist = 1.9 + mc.level.random.nextDouble() * 2.8;
        Vec3 at = player.getEyePosition().add(forward.yRot((float) angle).scale(dist));

        SoundEvent sound;
        float pitch = 0.90F + mc.level.random.nextFloat() * 0.14F;
        int roll = mc.level.random.nextInt(8);
        if (roll == 0 && dev.twilightwonderland.sound.WonderlandSounds.REAR_BREATH.isPresent()) {
            sound = dev.twilightwonderland.sound.WonderlandSounds.REAR_BREATH.get();
        } else if (roll == 1 && dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
            sound = dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.get();
        } else if (roll == 2 && dev.twilightwonderland.sound.WonderlandSounds.CHEST_CLOCK_PULSE.isPresent()) {
            sound = dev.twilightwonderland.sound.WonderlandSounds.CHEST_CLOCK_PULSE.get();
        } else if (roll == 3 && severity >= 0.45F && dev.twilightwonderland.sound.WonderlandSounds.FLESH_SQUIRM.isPresent()) {
            sound = dev.twilightwonderland.sound.WonderlandSounds.FLESH_SQUIRM.get();
        } else if (roll == 4 && dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.isPresent()) {
            sound = dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.get();
        } else {
            sound = AMBIENT_UNSETTLING_SOUNDS[mc.level.random.nextInt(AMBIENT_UNSETTLING_SOUNDS.length)];
            pitch = 0.62F + mc.level.random.nextFloat() * 0.25F;
        }
        float vol = Mth.clamp(0.18F + severity * 0.16F, 0.16F, 0.36F);
        mc.getSoundManager().play(new SimpleSoundInstance(
                sound, SoundSource.AMBIENT, vol, pitch, mc.level.random, at.x, at.y, at.z));
    }

    @Override
    public void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        if (!ClientHallucinationState.cameraOverlayAllowed()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlive() || mc.screen != null) return;
        if (!mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != mc.player) return;

        float motionScale = mc.options.screenEffectScale().get().floatValue()
                * WonderlandClientConfig.hallucinationMotionScale();
        if (motionScale <= 0.001F) return;

        float sev = ClientHallucinationState.effectiveSeverity();
        if (dev.twilightwonderland.lake.AbyssalAnchorCharmItem.isEquipped(mc.player)) sev *= 0.45F;
        if (sev <= 0.01F) return;
        float t = (ClientHallucinationState.localTicks() + (float) event.getPartialTick()) * 0.045F;

        // Slow feverish off-balance drift (never rapid shaking)
        float roll = (Mth.sin(t) * 1.15F + Mth.sin(t * 0.43F + 1.3F) * 0.65F) * Math.min(1.25F, sev) * motionScale;
        float pitch = Mth.cos(t * 0.72F) * 0.55F * Math.min(1.25F, sev) * motionScale;
        event.setRoll(event.getRoll() + roll);
        event.setPitch(event.getPitch() + pitch);
    }

    @Override
    public void fov(FirstPersonFrame frame, ViewportEvent.ComputeFov event) {
        if (!event.usedConfiguredFov() || !ClientHallucinationState.cameraOverlayAllowed()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlive() || mc.screen != null) return;
        float motionScale = mc.options.screenEffectScale().get().floatValue()
                * WonderlandClientConfig.hallucinationMotionScale();
        if (motionScale <= 0.001F) return;

        float sev = ClientHallucinationState.effectiveSeverity();
        if (dev.twilightwonderland.lake.AbyssalAnchorCharmItem.isEquipped(mc.player)) sev *= 0.45F;
        if (sev <= 0.01F) return;
        float t = (ClientHallucinationState.localTicks() + (float) event.getPartialTick()) * 0.038F;
        double breathe = Mth.sin(t) * 0.022 * Math.min(1.4F, sev) * motionScale;
        event.setFOV(event.getFOV() * (1.0 + breathe));
    }

    @Override
    public void overlay(FirstPersonFrame frame, GuiGraphics gui) {
        Minecraft mc = Minecraft.getInstance();
        if (!frame.firstPerson()) return;
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        float pt = frame.partialTick();
        float t = ClientHallucinationState.localTicks() + pt;

        // 2) Sedation wearing-off warning pulse (last 30s) + clinical pale withdrawal bleach (last 15s)
        int sedTicks = ClientHallucinationState.sedationTicks();
        if (sedTicks > 0 && sedTicks <= 600 && ClientHallucinationState.rawTier() > 0
                && WonderlandClientConfig.hallucinationCameraOverlayEnabled()) {
            float fadeProgress = 1.0F - (sedTicks / 600.0F);
            float pulse = (0.35F + 0.65F * (0.5F + 0.5F * Mth.sin(t * 0.14F))) * fadeProgress * 0.35F;
            drawVeinVignette(gui, width, height, pulse);
            if (sedTicks <= 300) {
                float bleach = (1.0F - sedTicks / 300.0F) * (0.5F + 0.5F * Mth.sin(t * 0.22F));
                int a = Mth.clamp((int) (bleach * 38.0F), 0, 44);
                if (a > 2) {
                    gui.fill(0, 0, width, height, (a << 24) | 0xE6EEF4);
                }
            }
        }

        // 3) Active hallucination creeping capillary / mold border vignette
        if (ClientHallucinationState.cameraOverlayAllowed()) {
            float sev = ClientHallucinationState.effectiveSeverity();
            float breathe = 0.78F + 0.22F * Mth.sin(t * 0.05F);
            float alpha = Mth.clamp(sev * 0.42F * breathe, 0.08F, 0.68F);
            drawVeinVignette(gui, width, height, alpha);
        }

    }

    @Override
    public void hud(FirstPersonFrame frame, GuiGraphics gui) {
        Minecraft mc = frame.minecraft();
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        float t = ClientHallucinationState.localTicks() + frame.partialTick();
        int phaseTicks = ClientHallucinationState.phaseInvulnTicks();
        if (phaseTicks > 0) renderPhaseOverlay(gui, mc, width, height, phaseTicks, t);
        // Gameplay indicators are a separate channel from full-screen presentation.
        if (fakeHeartTicks > 0 && ClientHallucinationState.uiTooltipsAllowed() && !mc.player.isCreative()) {
            int baseX = width / 2 - 91 + fakeHeartSlot * 8;
            int baseY = height - 39 + ((fakeHeartTicks & 2) == 0 ? -1 : 0);
            int a = Math.min(200, fakeHeartTicks * 14);
            gui.fill(baseX, baseY, baseX + 9, baseY + 9, (a << 24) | 0x1A0610);
            gui.fill(baseX + 1, baseY + 1, baseX + 8, baseY + 8, ((a * 3 / 4) << 24) | 0x6A0B1B);
            gui.fill(baseX + 3, baseY + 3, baseX + 6, baseY + 6, (a << 24) | 0x090208);
        }
    }

    private static void drawVeinVignette(GuiGraphics gui, int width, int height, float alpha) {
        if (alpha <= 0.01F) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, Mth.clamp(alpha, 0.0F, 0.85F));
        gui.blit(VEIN_VIGNETTE, 0, 0, 0, 0, width, height, width, height);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static void renderPhaseOverlay(GuiGraphics gui, Minecraft mc, int width, int height,
                                           int phaseTicks, float t) {
        float pulse = 0.65F + 0.35F * Mth.sin(t * 0.25F);
        int edgeAlpha = (int) (78 * pulse);
        int cyanEdge = (edgeAlpha << 24) | 0x8CE6F5;
        int clear = 0x008CE6F5;
        int band = Math.max(12, height / 9);
        gui.fillGradient(0, 0, width, band, cyanEdge, clear);
        gui.fillGradient(0, height - band, width, height, clear, cyanEdge);

        int sec = Math.max(1, (phaseTicks + 19) / 20);
        Component label = Component.translatable("message.twilight_wonderland.watch_phase_invuln", sec);
        int x = (width - mc.font.width(label)) / 2;
        int y = height - 66;
        gui.drawString(mc.font, label, x, y, 0xFFE0FAFF, true);
    }

    @Override
    public void reset() {
        wasMoving = false;
        pendingRearStepTicks = rearStepCooldown = pendingWardBreathTicks = fakeHeartTicks = fakeHeartSlot = 0;
        ambientSoundCooldown = 360;
        wardKnockCooldown = 1800;
        overworldBleedCooldown = 3600;
        fakeHeartCooldown = 200;
        lastClearGen = -1;
    }
}
