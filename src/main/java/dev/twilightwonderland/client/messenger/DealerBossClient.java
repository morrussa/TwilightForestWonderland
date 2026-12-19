package dev.twilightwonderland.client.messenger;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.item.DealerScene;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.dealer.DealerBoss;
import dev.twilightwonderland.dealer.DealerBossAction;
import dev.twilightwonderland.dealer.DealerBossNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Client-side state receiver for {@link DealerBoss}, input lock during the {@code Scene.AWAKEN} cinematic,
 * and subtle impact camera shake during boss Phase Shift eruption, Devil's Wager discharge, and Stagger breaks.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class DealerBossClient {
    private static float shakeStrength;
    private static int shakeTicks;

    public static void receive(DealerBossNetwork.State packet) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level != null
                && level.getEntity(packet.entityId()) instanceof DealerBoss boss
                && boss.getUUID().equals(packet.uuid())) {
            DealerBossAction prev = boss.combat().action();
            int prevTick = boss.combat().actionTick();
            boss.combat().receiveClientState(packet);

            // Trigger restrained, distance-attenuated camera impact shake on major boss beats
            if (mc.player != null && boss.distanceToSqr(mc.player) <= 26.0 * 26.0) {
                float distFactor = 1.0F - Mth.clamp((float) (boss.distanceTo(mc.player) / 26.0), 0.0F, 0.85F);
                if (packet.action() == DealerBossAction.PHASE_SHIFT && prevTick < 26 && packet.actionTick() >= 26) {
                    pulseShake(2.2F * distFactor, 12);
                } else if (packet.action() == DealerBossAction.DEVILS_WAGER && prevTick < 44 && packet.actionTick() >= 44) {
                    pulseShake(1.8F * distFactor, 10);
                } else if (packet.action() == DealerBossAction.STAGGER && prev != DealerBossAction.STAGGER) {
                    pulseShake(1.4F * distFactor, 8);
                }
            }
        }
    }

    private static void pulseShake(float strength, int durationTicks) {
        if (strength > shakeStrength) {
            shakeStrength = strength;
            shakeTicks = Math.max(shakeTicks, durationTicks);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (shakeTicks > 0) {
            shakeTicks--;
            shakeStrength *= 0.82F;
            if (shakeTicks == 0) shakeStrength = 0.0F;
        }
    }

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (shakeStrength <= 0.02F || DealerScene.atTable()) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null) return;
        float scale = mc.options.screenEffectScale().get().floatValue()
                * WonderlandClientConfig.hallucinationMotionScale();
        if (scale <= 0.01F) return;
        float t = mc.player.tickCount + (float) event.getPartialTick();
        float s = shakeStrength * scale;
        event.setPitch(event.getPitch() + s * 0.55F * Mth.sin(t * 2.4F));
        event.setRoll(event.getRoll() + s * 0.85F * Mth.cos(t * 2.9F));
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!DealerScene.isAwakening()) return;
        var input = event.getInput();
        input.forwardImpulse = 0.0F;
        input.leftImpulse = 0.0F;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (DealerScene.isAwakening()) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    private DealerBossClient() {}
}
