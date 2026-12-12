package dev.twilightwonderland.client.hallucination;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.hallucination.HallucinationNetwork;
import dev.twilightwonderland.hallucination.HallucinationState;
import dev.twilightwonderland.sen.ClientSen;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Client-local personal hallucination & phase-invulnerability state synced strictly to this player.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class ClientHallucinationState {
    private static int activeTier;
    private static int rawTier;
    private static boolean rewinding;
    private static int sedationTicks;
    private static boolean strongSedation;
    private static int phaseInvulnTicks;
    private static int featureFlags = HallucinationState.FLAG_ENTITY_DESYNC
            | HallucinationState.FLAG_BLOOD_DECALS
            | HallucinationState.FLAG_SENSORY_DISTORTION
            | HallucinationState.FLAG_FOOD_AVERSION;
    private static int hostileMinStage = 5;
    private static float intensity = 1.0F;
    private static int clearGeneration;
    private static long localTicks;

    public static void applySync(HallucinationNetwork.SyncPacket msg) {
        boolean cleared = msg.clearNow() || (activeTier > 0 && msg.activeTier() == 0);
        activeTier = msg.activeTier();
        rawTier = msg.rawTier();
        rewinding = msg.rewinding();
        sedationTicks = msg.sedationTicks();
        strongSedation = msg.strongSedation();
        phaseInvulnTicks = msg.phaseInvulnTicks();
        featureFlags = msg.featureFlags();
        hostileMinStage = msg.hostileMinStage();
        intensity = msg.intensity();
        if (cleared) {
            clearGeneration++;
        }
    }

    public static int activeTier() {
        return activeTier;
    }

    public static int rawTier() {
        return rawTier;
    }

    public static boolean rewinding() {
        return rewinding;
    }

    public static int sedationTicks() {
        return sedationTicks;
    }

    public static boolean strongSedation() {
        return strongSedation;
    }

    public static int phaseInvulnTicks() {
        return phaseInvulnTicks;
    }

    public static int clearGeneration() {
        return clearGeneration;
    }

    public static long localTicks() {
        return localTicks;
    }

    public static float severity() {
        if (!WonderlandClientConfig.hallucinationVisualsEnabled()) return 0.0F;
        return HallucinationState.computeSeverity(activeTier, ClientSen.get(), intensity);
    }

    /** Ambient early-game low-SEN horror severity in Wonderland even before Watch Stage I. */
    public static float ambientSeverity() {
        if (!WonderlandClientConfig.hallucinationVisualsEnabled()) return 0.0F;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.player.isCreative() || mc.player.isSpectator()) return 0.0F;
        int threshold = dev.twilightwonderland.config.WonderlandConfig.SPEC.isLoaded()
                ? dev.twilightwonderland.config.WonderlandConfig.LOW_SEN_THRESHOLD.get() : 30;
        boolean enabled = !dev.twilightwonderland.config.WonderlandConfig.SPEC.isLoaded()
                || dev.twilightwonderland.config.WonderlandConfig.HALLUCINATIONS_ENABLED.get();
        return HallucinationState.computeAmbientHorrorSeverity(
                ClientSen.get(),
                threshold,
                dev.twilightwonderland.WonderlandLevels.isWonderland(mc.level),
                sedationTicks > 0,
                enabled,
                intensity);
    }

    public static float effectiveSeverity() {
        return Math.max(severity(), ambientSeverity());
    }

    public static boolean isActive() {
        return activeTier > 0 && severity() > 0.001F;
    }

    public static boolean isEarlyHorrorActive() {
        return isActive() || ambientSeverity() > 0.001F;
    }

    public static boolean entityDesyncAllowed() {
        return isActive()
                && (featureFlags & HallucinationState.FLAG_ENTITY_DESYNC) != 0
                && WonderlandClientConfig.hallucinationEntityDesyncEnabled();
    }

    public static boolean earlyEntityAnomaliesAllowed() {
        return isEarlyHorrorActive()
                && (featureFlags & HallucinationState.FLAG_ENTITY_DESYNC) != 0
                && WonderlandClientConfig.hallucinationEntityDesyncEnabled();
    }

    public static boolean hostilesDesyncAllowed() {
        return entityDesyncAllowed()
                && HallucinationState.shouldDesyncHostiles(activeTier, rewinding, hostileMinStage);
    }

    public static boolean groundDecalsAllowed() {
        return (isActive() || ambientSeverity() >= 0.34F)
                && (featureFlags & HallucinationState.FLAG_BLOOD_DECALS) != 0
                && WonderlandClientConfig.hallucinationGroundDecalsEnabled();
    }

    public static boolean cameraOverlayAllowed() {
        return (isActive() || ambientSeverity() >= 0.34F)
                && (featureFlags & HallucinationState.FLAG_SENSORY_DISTORTION) != 0
                && WonderlandClientConfig.hallucinationCameraOverlayEnabled();
    }

    public static boolean uiTooltipsAllowed() {
        return isActive()
                && (featureFlags & HallucinationState.FLAG_SENSORY_DISTORTION) != 0
                && WonderlandClientConfig.hallucinationUiTooltipsEnabled();
    }

    public static boolean phantomSoundsAllowed() {
        return isEarlyHorrorActive()
                && (featureFlags & HallucinationState.FLAG_SENSORY_DISTORTION) != 0
                && WonderlandClientConfig.hallucinationPhantomSoundsEnabled();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        localTicks++;
        if (sedationTicks > 0) sedationTicks--;
        if (phaseInvulnTicks > 0) phaseInvulnTicks--;
        if (mc.player == null || !mc.player.isAlive()) {
            phaseInvulnTicks = 0;
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        activeTier = 0;
        rawTier = 0;
        rewinding = false;
        sedationTicks = 0;
        strongSedation = false;
        phaseInvulnTicks = 0;
        clearGeneration++;
    }

    private ClientHallucinationState() {}
}
