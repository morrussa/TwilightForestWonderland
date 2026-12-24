package dev.twilightwonderland.client.grapple;

import com.mojang.blaze3d.platform.InputConstants;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.grapple.GrappleConfig;
import dev.twilightwonderland.grapple.GrappleNetwork;
import dev.twilightwonderland.grapple.HatterGrappleHookItem;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * Ergonomic dual-mode input controller:
 * <ul>
 *   <li>Right-Click hold/release while holding the grappling hook drives Swing Mode & Seat-Anchor plant/pullback
 *       (never blocking right-click NPC interaction when aiming directly at an entity!).</li>
 *   <li>Keybind {@code B} (rebindable) or Sneak+Left-Click toggles SWING ↔ SEAT_ANCHOR (or cuts an active Seat-Anchor).</li>
 *   <li>Sneak + Mouse Scroll while Seat-Anchored manually shortens/lengthens the crimson tether without changing hotbar slot.</li>
 *   <li>Optional Quick-Grapple key (UNBOUND by default so modpacks are never polluted) fires/pulls from hotbar or offhand.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class GrappleInputHandler {
    public static final KeyMapping MODE_KEY = new KeyMapping(
            "key.twilight_wonderland.grapple_mode",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            "key.categories.twilight_wonderland");

    /** Intentionally unbound by default so we never steal a key in kitchen-sink modpacks. */
    public static final KeyMapping QUICK_GRAPPLE_KEY = new KeyMapping(
            "key.twilight_wonderland.grapple_quick",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            "key.categories.twilight_wonderland");

    private static boolean holdingUseForSwing;
    private static boolean holdingQuickForSwing;
    private static boolean prevJumpDown;

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Keys {
        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent event) {
            event.register(MODE_KEY);
            event.register(QUICK_GRAPPLE_KEY);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null) return;

        InteractionHand heldHand = HatterGrappleHookItem.heldHand(player);
        if (heldHand == null) return;

        if (event.isUseItem()) {
            // Preserve NPC / entity right-click interactions even while holding the hook!
            if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY) return;
            // Only intercept the hand actually holding the hook so offhand torches/food still work if main hand is empty
            if (event.getHand() != heldHand && heldHand == InteractionHand.MAIN_HAND) return;

            event.setCanceled(true);
            event.setSwingHand(false);
            GrappleNetwork.sendAction(GrappleNetwork.ActionType.FIRE_OR_INTERACT, heldHand, player.isShiftKeyDown(), false);
            holdingUseForSwing = true;
            return;
        }

        if (event.isAttack() && player.isShiftKeyDown()) {
            // Sneak + Left-Click while holding hook: cut active seat-anchor, or switch mode cleanly if aiming at air!
            if (GrappleClientState.isLocalSeatAnchored()) {
                event.setCanceled(true);
                event.setSwingHand(false);
                GrappleNetwork.sendAction(GrappleNetwork.ActionType.CUT_SEAT, heldHand, true, false);
            } else if (mc.hitResult == null || mc.hitResult.getType() == HitResult.Type.MISS) {
                event.setCanceled(true);
                event.setSwingHand(false);
                GrappleNetwork.sendAction(GrappleNetwork.ActionType.TOGGLE_MODE, heldHand, true, false);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null) return;
        if (!player.isShiftKeyDown() || !GrappleClientState.isLocalSeatAnchored()) return;
        double delta = event.getScrollDelta();
        if (Math.abs(delta) < 1.0E-4D) return;

        // Scroll UP reels thread SHORTER (pulls seat closer); Scroll DOWN pays out MORE crimson thread!
        double lengthDelta = delta > 0 ? -GrappleConfig.TETHER_SCROLL_STEP : GrappleConfig.TETHER_SCROLL_STEP;
        GrappleNetwork.sendAdjustTether(lengthDelta);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null) {
            holdingUseForSwing = false;
            holdingQuickForSwing = false;
            prevJumpDown = false;
            return;
        }

        // Mode toggle key (B)
        while (MODE_KEY.consumeClick()) {
            if (!HatterGrappleHookItem.findInHotbarOrHands(player).isEmpty()) {
                InteractionHand hand = HatterGrappleHookItem.heldHand(player);
                GrappleNetwork.sendAction(GrappleNetwork.ActionType.TOGGLE_MODE,
                        hand != null ? hand : InteractionHand.MAIN_HAND, player.isShiftKeyDown(), false);
            }
        }

        // Optional unbound Quick-Grapple key
        boolean quickDown = !QUICK_GRAPPLE_KEY.isUnbound() && QUICK_GRAPPLE_KEY.isDown();
        if (quickDown && !holdingQuickForSwing) {
            if (!HatterGrappleHookItem.findInHotbarOrHands(player).isEmpty()) {
                InteractionHand hand = HatterGrappleHookItem.heldHand(player);
                GrappleNetwork.sendAction(GrappleNetwork.ActionType.FIRE_OR_INTERACT,
                        hand != null ? hand : InteractionHand.MAIN_HAND, player.isShiftKeyDown(), true);
                holdingQuickForSwing = true;
            }
        } else if (!quickDown && holdingQuickForSwing) {
            holdingQuickForSwing = false;
            if (GrappleClientState.isLocalSwinging()) {
                GrappleNetwork.sendAction(GrappleNetwork.ActionType.RELEASE_SWING, InteractionHand.MAIN_HAND, false, true);
            }
        }

        // Release Swing when right-click button is lifted
        if (holdingUseForSwing && !mc.options.keyUse.isDown()) {
            holdingUseForSwing = false;
            if (GrappleClientState.isLocalSwinging()) {
                GrappleNetwork.sendAction(GrappleNetwork.ActionType.RELEASE_SWING, InteractionHand.MAIN_HAND, false, false);
            }
        }

        // Stream live air-strafe + Space slingshot edge to server while actively swinging
        boolean jumpDown = mc.options.keyJump.isDown();
        if (GrappleClientState.isLocalSwinging()) {
            boolean jumpEdge = jumpDown && !prevJumpDown;
            GrappleNetwork.sendSwingInput(player.input.leftImpulse, player.input.forwardImpulse, jumpEdge);
        }
        prevJumpDown = jumpDown;
    }

    private GrappleInputHandler() {}
}
