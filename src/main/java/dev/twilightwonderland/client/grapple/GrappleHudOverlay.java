package dev.twilightwonderland.client.grapple;

import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.grapple.GrappleMode;
import dev.twilightwonderland.grapple.HatterGrappleHookItem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import dev.twilightwonderland.grapple.GrappleManager.Phase;
import dev.twilightwonderland.grapple.BossPin;
import net.minecraft.util.Mth;

/** No persistent caption. The two knots sit outside the vanilla crosshair. */
final class GrappleHudOverlay {
    static void draw(FirstPersonFrame frame, GuiGraphics gui) {
        var player = frame.player();
        var hand = HatterGrappleHookItem.heldHand(player);
        var e = GrappleClientState.localEntry();
        if (hand == null && !GrappleClientState.isLocalActive()) return;
        boolean seat = (hand != null ? HatterGrappleHookItem.getMode(player.getItemInHand(hand)) : e.mode)
                == GrappleMode.SEAT_ANCHOR;
        int x = gui.guiWidth() / 2, y = gui.guiHeight() / 2;
        int color = seat ? 0xffd78a88 : 0xffe0c498;
        if (e != null && e.cooldownTicks > 0) {
            int width = Math.round(14F * e.cooldownTicks / e.maxCooldownTicks);
            gui.fill(x - 7, y + 11, x + 7 - width, y + 12, color);
        } else if (e != null && e.phase == Phase.BOSS_PINNED) {
            int left = Mth.clamp(24 - e.ticksInPhase * 24 / BossPin.WINDOW, 0, 24);
            gui.fill(x - 12, y + 11, x + 12, y + 13, 0x992a1924);
            gui.fill(x - 12, y + 11, x - 12 + left, y + 12, color);
        } else if (e != null && e.phase == Phase.SEAT_ANCHORED) {
            int fill = Math.round(24 * Mth.clamp((float)(player.getEyePosition().distanceTo(e.anchorPos)
                    / Math.max(1, e.ropeLength)), 0, 1));
            gui.fill(x - 12, y + 11, x + 12, y + 13, 0x992a1924);
            gui.fill(x - 12, y + 11, x - 12 + fill, y + 12, fill == 24 ? 0xffffd9bd : color);
            int mark = (int)Math.round(24 * e.ropeLength / Math.max(1, e.maxTetherLength));
            gui.fill(x - 12 + mark, y + 10, x - 11 + mark, y + 14, 0xffebd9bf);
        } else if (GrappleClientState.aimValid() && !GrappleClientState.isLocalActive()) {
            for (int side : new int[]{-1, 1}) {
                int a = x + side * 10;
                gui.fill(a, y - 1, a + 1, y + 2, color);
                gui.fill(a - side, y, a - side + 1, y + 1, color);
            }
            if (!seat && GrappleClientState.aimLedgeReady()) {
                gui.fill(x - 2, y - 10, x + 3, y - 9, color);
                gui.fill(x - 1, y - 11, x + 2, y - 10, color);
            }
        }
        if (e != null && (e.phase == Phase.BOSS_PINNED || e.phase == Phase.SEAT_ANCHORED)
                && e.ticksInPhase >= 3 && e.ticksInPhase < 25) {
            var text = Component.translatable(e.phase.boss() ? "hud.twilight_wonderland.grapple.chase"
                    : "hud.twilight_wonderland.grapple.return");
            gui.drawCenteredString(frame.minecraft().font, text, x, y + 17, color);
        }
    }

    private GrappleHudOverlay() {}
}
