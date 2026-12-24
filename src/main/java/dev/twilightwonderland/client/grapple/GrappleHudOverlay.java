package dev.twilightwonderland.client.grapple;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.grapple.GrappleManager;
import dev.twilightwonderland.grapple.GrappleMode;
import dev.twilightwonderland.grapple.HatterGrappleHookItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;

/**
 * Subtle gothic crosshair telemetry & mode pill for Mad Hatter's Grappling Hook.
 * Only renders while holding the hook, during cooldown, or while a Seat-Anchor crimson thread is active.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class GrappleHudOverlay {

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui || mc.screen != null) return;

        ItemStack held = HatterGrappleHookItem.heldHand(player) != null
                ? player.getItemInHand(HatterGrappleHookItem.heldHand(player))
                : ItemStack.EMPTY;
        GrappleClientState.Entry state = GrappleClientState.localEntry();
        boolean active = state != null && state.phase != GrappleManager.Phase.IDLE;
        boolean onCd = state != null && state.cooldownTicks > 0 && !HatterGrappleHookItem.findInHotbarOrHands(player).isEmpty();
        if (held.isEmpty() && !active && !onCd) return;

        GuiGraphics g = event.getGuiGraphics();
        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2;

        GrappleMode mode = !held.isEmpty()
                ? HatterGrappleHookItem.getMode(held)
                : (state != null ? state.mode : GrappleMode.SWING);
        boolean isSeat = mode == GrappleMode.SEAT_ANCHOR
                || (state != null && (state.phase == GrappleManager.Phase.SEAT_ANCHORED
                || state.phase == GrappleManager.Phase.SEAT_PULLING));

        // 1. Crosshair anchor-valid pips (when holding hook)
        if (!held.isEmpty()) {
            boolean ready = GrappleClientState.aimValid() && (state == null || state.cooldownTicks <= 0);
            int pipColor = ready
                    ? (isSeat ? 0xFFE63960 : 0xFFE8C46A)
                    : 0x667C7688;
            int r = ready ? 7 : 9;
            // Subtle 4 corner ticks around crosshair
            g.fill(cx - r, cy - r, cx - r + 3, cy - r + 1, pipColor);
            g.fill(cx - r, cy - r, cx - r + 1, cy - r + 3, pipColor);
            g.fill(cx + r - 2, cy - r, cx + r + 1, cy - r + 1, pipColor);
            g.fill(cx + r, cy - r, cx + r + 1, cy - r + 3, pipColor);
            g.fill(cx - r, cy + r, cx - r + 3, cy + r + 1, pipColor);
            g.fill(cx - r, cy + r - 2, cx - r + 1, cy + r + 1, pipColor);
            g.fill(cx + r - 2, cy + r, cx + r + 1, cy + r + 1, pipColor);
            g.fill(cx + r, cy + r - 2, cx + r + 1, cy + r + 1, pipColor);

            // Ledge-mantle assist chevron above crosshair when aiming at a climbable rim in Swing mode
            if (ready && !isSeat && GrappleClientState.aimLedgeReady()) {
                int y = cy - 13;
                g.fill(cx - 2, y + 1, cx - 1, y + 2, 0xFFF7E5A8);
                g.fill(cx - 1, y, cx + 2, y + 1, 0xFFF7E5A8);
                g.fill(cx + 1, y + 1, cx + 2, y + 2, 0xFFF7E5A8);
            }
        }

        // 2. Compact mode / tether / cooldown badge neatly below crosshair
        int py = cy + 16;
        if (state != null && (state.phase == GrappleManager.Phase.SEAT_ANCHORED
                || state.phase == GrappleManager.Phase.SEAT_PULLING)) {
            double currentDist = player.position().add(0, player.getBbHeight() * 0.55D, 0).distanceTo(state.anchorPos);
            String distStr = String.format(Locale.ROOT, "%.1fm / %.0fm (%.0fm)",
                    currentDist, state.ropeLength, state.maxTetherLength);
            Component badge = Component.translatable("hud.twilight_wonderland.grapple.seat_status", distStr);
            int w = mc.font.width(badge) + 10;
            int x0 = cx - w / 2;
            float ratio = Mth.clamp((float) (currentDist / Math.max(1.0D, state.maxTetherLength)), 0.0F, 1.0F);
            int border = ratio > 0.82F ? 0xFFFF4D6D : 0xFFC5385A;
            drawPill(g, x0, py, w, 13, 0xB8140E1C, border);
            g.drawCenteredString(mc.font, badge, cx, py + 3, ratio > 0.82F ? 0xFFFFB4C2 : 0xFFF2D8DF);
            // Distance bar along bottom edge of pill
            int barW = Math.round((w - 2) * ratio);
            g.fill(x0 + 1, py + 11, x0 + 1 + barW, py + 12, border);
        } else if (!held.isEmpty() || onCd) {
            Component modeText = Component.translatable(isSeat
                    ? "hud.twilight_wonderland.grapple.mode.seat_anchor"
                    : "hud.twilight_wonderland.grapple.mode.swing");
            int w = mc.font.width(modeText) + 12;
            int x0 = cx - w / 2;
            int border = isSeat ? 0xFFC5385A : 0xFFC5A467;
            drawPill(g, x0, py, w, 12, 0xA8141020, border);
            g.drawCenteredString(mc.font, modeText, cx, py + 2, isSeat ? 0xFFF5BAC8 : 0xFFF4E4BA);

            if (onCd) {
                float rem = Mth.clamp((float) state.cooldownTicks / Math.max(1, state.maxCooldownTicks), 0.0F, 1.0F);
                int barW = Math.round((w - 2) * (1.0F - rem));
                g.fill(x0 + 1, py + 10, x0 + 1 + barW, py + 11, 0xFFE5C878);
            }
        }
    }

    private static void drawPill(GuiGraphics g, int x, int y, int w, int h, int bg, int border) {
        g.fill(x, y, x + w, y + h, bg);
        g.fill(x, y, x + w, y + 1, border);
        g.fill(x, y + h - 1, x + w, y + h, border);
        g.fill(x, y, x + 1, y + h, border);
        g.fill(x + w - 1, y, x + w, y + h, border);
    }

    private GrappleHudOverlay() {}
}
