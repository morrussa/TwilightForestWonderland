package dev.twilightwonderland.client.grapple;

import com.mojang.blaze3d.platform.InputConstants;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.grapple.GrappleConfig;
import dev.twilightwonderland.grapple.BossPin;
import dev.twilightwonderland.grapple.GrappleMode;
import dev.twilightwonderland.grapple.GrappleNetwork;
import dev.twilightwonderland.grapple.HatterGrappleHookItem;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ScreenEvent;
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

    private static final Press USE = new Press();
    private static final Press QUICK = new Press();
    private static boolean prevJumpDown;

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        var lines = event.getToolTip();
        if (!(stack.getItem() instanceof HatterGrappleHookItem)) return;
        var keys = Minecraft.getInstance().options;
        if (!MODE_KEY.isUnbound()) lines.add(Component.translatable("tooltip.twilight_wonderland.grapple.toggle",
                MODE_KEY.getTranslatedKeyMessage()).withStyle(ChatFormatting.DARK_GRAY));
        if (net.minecraft.client.gui.screens.Screen.hasShiftDown()) {
            lines.add(Component.translatable("tooltip.twilight_wonderland.grapple.ground").withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("tooltip.twilight_wonderland.grapple.boss", BossPin.WINDOW / 20,
                    keys.keyLeft.getTranslatedKeyMessage(), keys.keyRight.getTranslatedKeyMessage(),
                    keys.keyUse.getTranslatedKeyMessage()).withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("tooltip.twilight_wonderland.grapple.cancel").withStyle(ChatFormatting.GRAY));
        }
    }

    /** Only the first tick of a press may fire. Vanilla may dispatch Use again every four ticks. */
    static final class Press {
        private boolean wasDown;
        private int armedSlot = -1;
        private int firedSlot = -1;

        void beginTick(boolean down, int slot) {
            // A short click may already be up by the time vanilla drains its queued click.
            armedSlot = wasDown ? -1 : slot;
            wasDown = down;
        }

        boolean consume(int slot) {
            if (slot < 0 || slot != armedSlot) return false;
            armedSlot = -1;
            firedSlot = slot;
            return true;
        }

        boolean releaseIfNeeded(boolean down, int slot) {
            if (firedSlot < 0 || (down && slot == firedSlot)) return false;
            firedSlot = -1;
            return true;
        }

        boolean interrupt() {
            // KeyMapping.releaseAll() on GUI open is not a physical release.
            wasDown = true;
            armedSlot = -1;
            return releaseIfNeeded(false, -1);
        }
    }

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
            if (mc.hitResult instanceof EntityHitResult hit &&
                    (HatterGrappleHookItem.getMode(player.getItemInHand(heldHand)) != GrappleMode.SEAT_ANCHOR
                            || !BossPin.eligible(player, hit.getEntity()))) return;
            // Leave the other hand's use event untouched (especially main-hand items with an offhand hook).
            if (event.getHand() != heldHand) return;

            event.setCanceled(true);
            event.setSwingHand(false);
            if (USE.consume(heldSlot(player))) {
                GrappleNetwork.sendAction(GrappleNetwork.ActionType.FIRE_OR_INTERACT, heldHand, player.isShiftKeyDown(), false, strafe(mc));
            }
            return;
        }

        if (event.isAttack() && player.isShiftKeyDown()) {
            // Sneak + Left-Click while holding hook: cut active seat-anchor, or switch mode cleanly if aiming at air!
            var state = GrappleClientState.localEntry();
            if (GrappleClientState.isLocalSeatAnchored() || state != null && state.phase.boss()) {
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
    public static void onScreenOpening(ScreenEvent.Opening event) {
        interrupt(Minecraft.getInstance().player);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null || mc.getOverlay() != null || !mc.isWindowActive()) {
            interrupt(player);
            return;
        }
        boolean useDown = mc.options.keyUse.isDown();
        int slot = heldSlot(player);
        if (event.phase == TickEvent.Phase.START) {
            // Sample even when no hook is held or an entity/other hand will consume the event.
            // This runs before vanilla applies hotbar changes and dispatches either hand's Use.
            USE.beginTick(useDown, slot);
            return;
        }

        if (USE.releaseIfNeeded(useDown, slot)) {
            GrappleNetwork.sendAction(GrappleNetwork.ActionType.RELEASE_SWING, InteractionHand.MAIN_HAND, false, false);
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
        int quickSlot = quickDown && !HatterGrappleHookItem.findInHotbarOrHands(player).isEmpty() ? 0 : -1;
        QUICK.beginTick(quickDown, quickSlot);
        if (QUICK.consume(quickSlot)) {
            InteractionHand hand = HatterGrappleHookItem.heldHand(player);
            GrappleNetwork.sendAction(GrappleNetwork.ActionType.FIRE_OR_INTERACT,
                    hand != null ? hand : InteractionHand.MAIN_HAND, player.isShiftKeyDown(), true, strafe(mc));
        } else if (QUICK.releaseIfNeeded(quickDown, quickSlot)) {
            GrappleNetwork.sendAction(GrappleNetwork.ActionType.RELEASE_SWING, InteractionHand.MAIN_HAND, false, true);
        }

        // Stream live air-strafe + Space slingshot edge to server while actively swinging
        boolean jumpDown = mc.options.keyJump.isDown();
        if (GrappleClientState.isLocalSwinging()) {
            boolean jumpEdge = jumpDown && !prevJumpDown;
            GrappleNetwork.sendSwingInput(player.input.leftImpulse, player.input.forwardImpulse, jumpEdge);
        }
        prevJumpDown = jumpDown;
    }

    private static int strafe(Minecraft mc) {
        return (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
    }

    private static int heldSlot(LocalPlayer player) {
        InteractionHand hand = HatterGrappleHookItem.heldHand(player);
        if (hand == null) return -1;
        return hand == InteractionHand.MAIN_HAND ? player.getInventory().selected : Inventory.SLOT_OFFHAND;
    }

    private static void interrupt(LocalPlayer player) {
        boolean use = USE.interrupt();
        boolean quick = QUICK.interrupt();
        prevJumpDown = false;
        if (player != null && (use || quick)) {
            GrappleNetwork.sendAction(GrappleNetwork.ActionType.RELEASE_SWING, InteractionHand.MAIN_HAND, false, false);
        }
    }

    private GrappleInputHandler() {}
}
