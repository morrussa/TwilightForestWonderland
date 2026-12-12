package dev.twilightwonderland.client.audio;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.client.companion.ClientCompanionState;
import dev.twilightwonderland.client.hallucination.ClientHallucinationState;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.sen.ClientSen;
import dev.twilightwonderland.sound.WonderlandSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Client-side horror audio director:
 * <ul>
 *   <li>Black Souls style BGM cut: cleanly stops and suppresses {@link SoundSource#MUSIC}
 *       whenever the player's SEN drops to/below threshold in Wonderland, during Future Rabbit
 *       meltdown, or during an active Vacuum Silence window.</li>
 *   <li>Vacuum Silence: brief 2-4s dead-air cut of music &amp; ambient noise right before major
 *       psychological beats so close-ear cues land in sudden stillness.</li>
 *   <li>Subtle low-SEN void hum &amp; rare detuned music-box fragments when BGM is absent.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class WonderlandAudioDirector {
    private static int vacuumSilenceTicks;
    private static int voidHumCooldown = 260;
    private static int musicBoxCooldown = 1400;
    private static boolean wasBgmMuted;

    /** Triggers a short vacuum-silence pocket (silencing music & ambient chatter). */
    public static void triggerVacuumSilence(int ticks) {
        if (ticks <= 0) return;
        vacuumSilenceTicks = Math.max(vacuumSilenceTicks, Math.min(120, ticks));
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSoundManager() != null) {
            mc.getMusicManager().stopPlaying();
            mc.getSoundManager().stop(null, SoundSource.MUSIC);
            mc.getSoundManager().stop(null, SoundSource.AMBIENT);
        }
    }

    public static boolean isVacuumSilent() {
        return vacuumSilenceTicks > 0;
    }

    /** Pure deterministic rule for whether background music should be cut (unit-tested). */
    public static boolean shouldSilenceBgm(
            boolean featureEnabled,
            boolean inWonderland,
            int sen,
            int lowSenThreshold,
            boolean rewinding,
            boolean sedated,
            int activeVacuumTicks) {
        if (activeVacuumTicks > 0) return true;
        if (!featureEnabled) return false;
        if (rewinding && !sedated) return true;
        return inWonderland && sen <= lowSenThreshold && !sedated;
    }

    public static boolean isBgmMutedNow() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || player.isCreative() || player.isSpectator()) {
            return vacuumSilenceTicks > 0;
        }
        int threshold = WonderlandConfig.SPEC.isLoaded() ? WonderlandConfig.LOW_SEN_THRESHOLD.get() : 30;
        boolean inWonderland = WonderlandLevels.isWonderland(mc.level);
        boolean sedated = ClientHallucinationState.sedationTicks() > 0;
        return shouldSilenceBgm(
                WonderlandClientConfig.lowSenMutesBgmEnabled(),
                inWonderland,
                ClientSen.get(),
                threshold,
                ClientHallucinationState.rewinding(),
                sedated,
                vacuumSilenceTicks);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onPlaySound(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (sound == null) return;
        SoundSource source = sound.getSource();
        if (source == SoundSource.MUSIC && isBgmMutedNow()) {
            event.setSound(null);
            return;
        }
        if (vacuumSilenceTicks > 0 && (source == SoundSource.AMBIENT || source == SoundSource.WEATHER)) {
            // Allow our own close-ear horror/rabbit cues to pierce the vacuum silence!
            String ns = sound.getLocation().getNamespace();
            if (!TwilightWonderland.MOD_ID.equals(ns)) {
                event.setSound(null);
            }
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        if (vacuumSilenceTicks > 0) vacuumSilenceTicks--;

        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !player.isAlive()) {
            wasBgmMuted = false;
            return;
        }

        boolean muted = isBgmMutedNow();
        if (muted) {
            if (!wasBgmMuted || player.tickCount % 40 == 0) {
                mc.getMusicManager().stopPlaying();
                mc.getSoundManager().stop(null, SoundSource.MUSIC);
            }
            if (vacuumSilenceTicks == 0 && WonderlandClientConfig.hallucinationPhantomSoundsEnabled()
                    && !player.isCreative() && !player.isSpectator()) {
                tickLowSenVoidAtmosphere(mc, player);
            }
        }
        wasBgmMuted = muted;
    }

    private static void tickLowSenVoidAtmosphere(Minecraft mc, LocalPlayer player) {
        int threshold = WonderlandConfig.SPEC.isLoaded() ? WonderlandConfig.LOW_SEN_THRESHOLD.get() : 30;
        int sen = ClientSen.get();
        float dread = Mth.clamp((threshold - sen + 10.0F) / Math.max(10.0F, threshold + 10.0F), 0.25F, 1.0F);

        if (--voidHumCooldown <= 0) {
            voidHumCooldown = 520 + mc.level.random.nextInt(420);
            if (WonderlandSounds.VOID_HUM.isPresent()) {
                float vol = Mth.clamp(0.14F + dread * 0.14F, 0.12F, 0.28F);
                mc.getSoundManager().play(SimpleSoundInstance.forLocalAmbience(
                        WonderlandSounds.VOID_HUM.get(), 0.92F + mc.level.random.nextFloat() * 0.14F, vol));
            }
        }

        // Rare detuned antique music-box fragment drifting through the BGM-less dark
        if (--musicBoxCooldown <= 0) {
            musicBoxCooldown = 1900 + mc.level.random.nextInt(1500);
            if (WonderlandSounds.MUSIC_BOX_BROKEN.isPresent()
                    && (WonderlandLevels.isWonderland(mc.level) || ClientCompanionState.isContractEquipped())) {
                double ang = mc.level.random.nextDouble() * Mth.TWO_PI;
                double dist = 8.0D + mc.level.random.nextDouble() * 9.0D;
                Vec3 at = player.getEyePosition().add(Math.cos(ang) * dist, 1.5D, Math.sin(ang) * dist);
                mc.getSoundManager().play(new SimpleSoundInstance(
                        WonderlandSounds.MUSIC_BOX_BROKEN.get(), SoundSource.AMBIENT,
                        0.22F + dread * 0.10F, 0.94F + mc.level.random.nextFloat() * 0.10F,
                        mc.level.random, at.x, at.y, at.z));
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        vacuumSilenceTicks = 0;
        voidHumCooldown = 260;
        musicBoxCooldown = 1400;
        wasBgmMuted = false;
    }

    private WonderlandAudioDirector() {}
}
