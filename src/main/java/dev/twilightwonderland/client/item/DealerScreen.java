package dev.twilightwonderland.client.item;

import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.RevolverSounds;
import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.dealer.DealerDialogue;
import dev.twilightwonderland.dealer.Roulette.Action;
import dev.twilightwonderland.dealer.Roulette.Scene;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** A single screen stays open throughout the contract. Only server snapshots grant actions. */
public final class DealerScreen extends Screen {
    private static final int GOLD = 0xFFEAC079, PAPER = 0xFFFFE7BD, RED = 0xFFFF796B, DIM = 0xFFB7A491;
    private static final String PREFIX = "dealer.twilight_wonderland.";
    private final Set<Integer> held = new HashSet<>();
    private DealerDialogue page;
    private Action confirm, hover;
    private boolean sent;

    private DealerScreen(DealerDialogue next) {
        super(text("title"));
        page = next;
    }

    public static boolean isTableOpen() {
        return Minecraft.getInstance().screen instanceof DealerScreen;
    }

    static void table(DealerDialogue next) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof DealerScreen screen) {
            screen.page = next;
            screen.sent = false;
            screen.confirm = null;
            screen.rebuildWidgets();
        } else if (mc.screen == null) mc.setScreen(new DealerScreen(next));
    }

    private static Component text(String key) { return Component.translatable(PREFIX + key); }
    private static String key(Action a) { return a.name().toLowerCase(Locale.ROOT); }
    private static int number(Action a) {
        return switch (a) {
            case DEAL, SELF -> 1;
            case RAISE, OTHER -> 2;
            case PEEK -> 3;
            case REWIND -> 4;
            case PRAY -> 5;
            case SWITCH -> 6;
            case STRIKE -> 9;
            case LEAVE -> 0;
        };
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() { DealerScene.setHoveredAction(null); }

    private void choose(Action action) {
        if (sent || page.scene().ticks != 0 || action != Action.LEAVE && !page.allows(action)) return;
        if (confirm == null && (action == Action.STRIKE || action == Action.LEAVE && page.scene() == Scene.TURN)) {
            confirm = action;
            rebuildWidgets();
            return;
        }
        if (confirm != null && action != confirm) return;
        sent = true;
        page.choose(action);
    }

    @Override public void onClose() {
        if (sent || page.scene().ticks != 0) return;
        if (confirm != null) {
            confirm = null;
            rebuildWidgets();
        } else choose(Action.LEAVE);
    }

    @Override public boolean keyPressed(int code, int scan, int mods) {
        boolean accept = code == GLFW.GLFW_KEY_ENTER || code == GLFW.GLFW_KEY_KP_ENTER;
        boolean digit = code >= GLFW.GLFW_KEY_1 && code <= GLFW.GLFW_KEY_9;
        if ((accept || digit || code == GLFW.GLFW_KEY_ESCAPE || code == GLFW.GLFW_KEY_SPACE)
                && !held.add(code)) return true;
        if (sent || page.scene().ticks != 0) return true;
        if (code == GLFW.GLFW_KEY_ESCAPE) onClose();
        else if (confirm != null && accept) choose(confirm);
        else if (digit) {
            if (confirm == null) for (Action a : Action.values()) {
                if (page.allows(a) && number(a) == code - GLFW.GLFW_KEY_0) choose(a);
            }
        } else if ((accept || code == GLFW.GLFW_KEY_SPACE) && page.choices() == 0) onClose();
        else return super.keyPressed(code, scan, mods);
        return true;
    }

    @Override public boolean keyReleased(int code, int scan, int mods) {
        held.remove(code);
        return super.keyReleased(code, scan, mods);
    }

    private int cardWidth() { return Math.min(width - 20, 310); }

    @Override protected void init() {
        hover = null;
        DealerScene.setHoveredAction(null);
        if (page.scene().ticks != 0) return;
        int cx = width / 2, bottom = height - 22;
        if (page.scene() == Scene.TURN && confirm == null) {
            int slot = Math.min(106, (width - 100) / 2 - 8);
            int margin = Math.max(6, Math.min(width / 20, cx - slot - 55));
            int span = Math.min(cx - margin - slot - 2, Math.max(49, height / 5));
            add(Action.OTHER, cx - span, height / 6, span * 2, height * 32 / 100, ItemStack.EMPTY);
            add(Action.SELF, cx - span, height * 68 / 100, span * 2, height / 5, ItemStack.EMPTY);
            int y = height * 59 / 100 - 13;
            add(Action.PEEK, margin, y, slot, 24, new ItemStack(Items.ENDER_EYE));
            add(Action.REWIND, margin, y + 29, slot, 24, new ItemStack(WonderlandItems.RABBIT_POCKET_WATCH.get()));
            add(Action.PRAY, width - margin - slot, y, slot, 24, new ItemStack(Items.CANDLE));
            add(Action.SWITCH, width - margin - slot, y + 29, slot, 24, RevolverModels.icon(Cartridge.SCATTER));
        } else if (confirm != null || page.scene() == Scene.TERMS) {
            int half = cardWidth() / 2 - 12;
            add(confirm == null ? Action.DEAL : Action.LEAVE, cx - half - 3, bottom - 25, half, 18, ItemStack.EMPTY);
            add(confirm == null ? Action.RAISE : confirm, cx + 3, bottom - 25, half, 18, ItemStack.EMPTY);
        }
        if (confirm == null) {
            add(Action.LEAVE, 6, bottom, 100, 19, ItemStack.EMPTY);
            if (page.allows(Action.STRIKE)) add(Action.STRIKE, width - 116, bottom, 110, 19, ItemStack.EMPTY);
        }
    }

    private void add(Action a, int x, int y, int w, int h, ItemStack icon) {
        boolean cancel = confirm != null && x < width / 2;
        Component label = confirm != null ? (cancel ? Component.translatable("gui.cancel") : text("confirm"))
                : a != Action.LEAVE ? text(key(a)) : page.scene() == Scene.TERMS ? text("decline")
                : page.scene() == Scene.TURN ? text("leave") : Component.translatable("gui.done");
        addRenderableWidget(new Mark(a, x, y, w, h, label, icon, cancel));
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        Scene scene = page.scene();
        float t = DealerScene.time(partial);
        int cx = width / 2;
        if (scene == Scene.ARRIVE) return;
        boolean blinking = (scene == Scene.PLAYER_SELF || scene == Scene.HOUSE_OTHER) && page.live()
                && t >= DealerMotion.FIRE && t < DealerMotion.FIRE + 9;
        if (scene != Scene.TERMS && !blinking) status(g, t);
        if (scene == Scene.LOAD) {
            int y = height * 56 / 100;
            for (int i = 0; i < 6; i++) {
                float age = t - DealerMotion.seatTick(i);
                int x = cx - 60 + i * 20;
                int lift = Math.round(4 * (1 - DealerMotion.ease(age, 0, 2)));
                plaque(g, x + 1, y - lift, 18, 28, 0xDA170F12, age < 0 ? 0xFF624C3D : GOLD);
                shell(g, x + 10, y + 14 - lift, i < page.liveCount(), age >= 0, 2);
            }
            ribbon(g, cx, y + 35, page.score().getString(), PAPER);
            return;
        }
        if (scene.ticks > 0) return;
        g.fillGradient(0, height - 44, width, height, 0, 0xAC090508);
        if (scene != Scene.TURN || confirm != null) {
            String body = confirm == null ? page.speech().getString()
                    : text(confirm == Action.LEAVE ? "leave_warning" : "strike_warning").getString();
            int w = cardWidth(), x = cx - w / 2, line = font.lineHeight + 2;
            int y = height - 71 - line * font.split(Component.literal(body), w - 26).size();
            plaque(g, x, y, w, height - 24 - y, 0xF44D101A, GOLD);
            g.fillGradient(x + 3, y + 3, x + w - 3, height - 27, 0x99240911, 0x2012050A);
            ribbon(g, cx, y + 5, (confirm == null ? title : text(key(confirm))).getString(), GOLD);
            int count = confirm == null ? Math.min(body.length(), (int)(t * 6)) : body.length();
            int row = y + 19;
            for (var s : font.split(Component.literal(body.substring(0, count)), w - 26)) {
                g.drawString(font, s, x + 13, row, PAPER);
                row += line;
            }
        } else if (page.known() || !page.speech().equals(text("turn"))) {
            String label = page.known() ? text(page.live() ? "next_live" : "next_blank").getString() : page.speech().getString();
            if (hover != Action.REWIND) ribbon(g, cx, height * 58 / 100, label, page.known() && page.live() ? RED : GOLD);
        }
        super.render(g, mx, my, partial);
        Mark selected = null;
        for (var child : children()) {
            if (child instanceof Mark m && m.isHoveredOrFocused()) {
                selected = m;
                if (m.isHovered()) break;
            }
        }
        if (sent || confirm != null) return;
        Action next = selected != null && selected.active ? selected.action : null;
        if (hover != next) {
            hover = next;
            DealerScene.setHoveredAction(next);
            if (next != null) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(
                    next == Action.REWIND ? PocketWatchSounds.TICK.get() : RevolverSounds.WHEEL_TICK.get(),
                    next == Action.SELF ? .88f : 1.13f, .28f));
        }
        if (selected != null && selected.action != Action.LEAVE) {
            Component tip = text(key(selected.action) + ".tip");
            if (!selected.active) tip = text("unavailable").copy().append("  ").append(tip);
            var lines = font.split(tip, Math.min(320, width - 26));
            int y = height - 12 - (lines.size() - 1) * 11;
            if (width - 230 < font.width(tip)) y -= 16;
            if (scene == Scene.TERMS && width - 230 < font.width(tip)) {
                y = height - 84 - (lines.size() + font.split(page.speech(), cardWidth() - 26).size()) * 11;
            }
            for (var line : lines) {
                g.drawCenteredString(font, line, cx, y, PAPER);
                y += 11;
            }
        }
    }

    private void status(GuiGraphics g, float t) {
        int x = width / 2, y = 12;
        boolean fired = page.scene().shot() && t >= DealerMotion.FIRE;
        boolean playerHit = page.scene() == Scene.PLAYER_SELF || page.scene() == Scene.HOUSE_OTHER;
        int live = page.liveCount() - (fired && page.live() ? 1 : 0);
        int blank = page.blankCount() - (fired && !page.live() ? 1 : 0);
        g.fillGradient(0, 0, width, 36, 0xD609050A, 0);
        int half = Math.min(161, x - 6);
        g.fill(x - half, 21, x + half, 22, 0x887E5A36);
        for (int sign : new int[]{-1, 1}) {
            int edge = x + sign * (half - 2);
            boolean you = sign < 0;
            int chips = you ? page.playerChips() : page.houseChips();
            if (fired && playerHit == you && page.live()) chips--;
            int wins = you ? page.wins() : page.losses();
            int color = you ? GOLD : RED;
            Component name = text(you ? "hud.you" : "hud.dealer");
            g.drawString(font, name, edge - (you ? 0 : font.width(name)), y - 4, color);
            for (int i = 0; i < 3; i++) {
                int px = edge - sign * (font.width(name) + 9 + i * 9);
                diamond(g, px, y, 3, i < chips ? color : 0xFF635253);
                diamond(g, px, y, 1, i < chips ? PAPER : 0xFF251419);
            }
            g.drawCenteredString(font, wins + "/2", edge - sign * (font.width(name) + 45), y - 4, DIM);
            diamond(g, edge, 21, 1, GOLD);
        }
        shell(g, x - 28, y, true, true, 1);
        g.drawString(font, "" + live, x - 21, y - 4, RED);
        shell(g, x - 5, y, false, true, 1);
        g.drawString(font, "" + blank, x + 2, y - 4, GOLD);
        g.drawString(font, "SEN " + page.sen(), x + 17, y - 4, page.sen() <= 30 ? 0xFFD6A7FC : DIM);
    }

    private static void shell(GuiGraphics g, int x, int y, boolean live, boolean lit, int s) {
        int ink = !lit ? 0xFF594041 : live ? RED : GOLD;
        g.fill(x - 2*s, y - 4*s, x + 2*s, y + 4*s, ink);
        g.fill(x - s, y - 3*s, x + s, y + 3*s, live && lit ? 0xFFA6142E : 0xFF190F14);
        if (live && lit) g.fill(x - s, y - 5*s, x + s, y - 3*s, PAPER);
        g.fill(x - 3*s, y + 3*s, x + 3*s, y + 5*s, lit ? GOLD : ink);
    }

    private static void diamond(GuiGraphics g, int x, int y, int r, int ink) {
        for (int i = -r; i <= r; i++) g.fill(x - r + Math.abs(i), y + i, x + r + 1 - Math.abs(i), y + i + 1, ink);
    }

    private static void target(GuiGraphics g, int x, int y, int r, int ink) {
        for (int d : new int[]{-1, 1}) {
            diamond(g, x + d * r, y, 2, ink);
            diamond(g, x, y + d * r, 2, ink);
            g.fill(x + d * r, y - 4, x + d * r + 1, y + 5, ink);
            g.fill(x - 4, y + d * r, x + 5, y + d * r + 1, ink);
        }
        diamond(g, x, y, 1, PAPER);
    }

    private void ribbon(GuiGraphics g, int x, int y, String label, int ink) {
        int r = font.width(label) / 2 + 6;
        g.fill(x - r, y - 3, x + r, y + 11, 0xBC160B10);
        diamond(g, x - r, y + 4, 2, ink);
        diamond(g, x + r, y + 4, 2, ink);
        g.drawCenteredString(font, label, x, y, ink);
    }

    private static void plaque(GuiGraphics g, int x, int y, int w, int h, int bg, int ink) {
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, bg);
        g.renderOutline(x, y, w, h, ink);
        for (int dx : new int[]{x + 2, x + w - 3}) {
            diamond(g, dx, y + 2, 1, ink);
            diamond(g, dx, y + h - 3, 1, ink);
        }
    }

    private final class Mark extends AbstractButton {
        final Action action;
        final ItemStack icon;
        final boolean cancel;

        Mark(Action a, int x, int y, int w, int h, Component label, ItemStack item, boolean cancel) {
            super(x, y, w, h, label);
            action = a;
            icon = item;
            this.cancel = cancel;
            active = a == Action.LEAVE || page.allows(a);
        }

        @Override public void onPress() {
            if (cancel) onClose();
            else choose(action);
        }

        @Override protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            boolean hot = isHoveredOrFocused() && active && !sent;
            int x = getX(), y = getY(), cx = x + width / 2, cy = y + height / 2;
            int accent = !active ? 0xFF95877F : action == Action.SELF || action == Action.STRIKE
                    || action == Action.SWITCH || confirm != null && !cancel ? RED : GOLD;
            String hint = confirm != null ? (cancel ? "Esc" : "Enter") : action == Action.LEAVE ? "Esc" : "" + number(action);
            String label = "[" + hint + "] " + getMessage().getString();
            int ink = hot ? 0xFFFFFFFF : active ? PAPER : DIM;
            if (action == Action.OTHER || action == Action.SELF) {
                if (!hot && (hover == Action.REWIND || action == Action.OTHER && hover == Action.SELF
                        || action == Action.SELF && hover == Action.OTHER)) return;
                int ty = action == Action.OTHER ? y + height * 3 / 4 : cy;
                target(g, cx, ty, hot ? 7 : 10, accent);
                ribbon(g, cx, ty + 13, label, hot ? PAPER : accent);
            } else if (!icon.isEmpty()) {
                int sign = cx < DealerScreen.this.width / 2 ? 1 : -1;
                x += hot ? sign * 3 : 0;
                plaque(g, x, y, width, height, hot ? 0xF4541924 : 0xCD190F15, hot ? PAPER : 0xAA98734E);
                int ix = sign > 0 ? x + 4 : x + width - 20;
                g.renderItem(icon, ix, y + 4);
                if (!active) {
                    g.pose().pushPose();
                    g.pose().translate(0, 0, 200);
                    g.fill(ix, y + 4, ix + 16, y + 20, 0x92190F15);
                    g.pose().popPose();
                }
                int tx = x + (sign > 0 ? 23 : 5);
                g.drawString(font, hint, tx, cy - 4, accent);
                String name = getMessage().getString();
                int available = width - 37;
                if (font.width(name) > available) {
                    int cut = name.lastIndexOf(' ', name.lastIndexOf(' ') - 1);
                    if (cut < 1) cut = name.lastIndexOf(' ');
                    if (cut > 0) {
                        g.drawString(font, name.substring(0, cut), tx + 9, cy - 9, ink);
                        g.drawString(font, name.substring(cut + 1), tx + 9, cy + 1, ink);
                        return;
                    }
                }
                g.drawString(font, name, tx + 9, cy - 4, ink);
            } else if (confirm == null && (action == Action.LEAVE || action == Action.STRIKE)) {
                g.drawString(font, label, action == Action.LEAVE ? x + 4 : x + width - font.width(label) - 4,
                        cy - 4, hot ? accent : DIM);
            } else {
                plaque(g, x, y, width, height, hot ? 0xFF853337 : 0xAC250910, accent);
                g.drawCenteredString(font, label, cx, cy - 4, hot ? PAPER : accent);
            }
        }
    }
}
