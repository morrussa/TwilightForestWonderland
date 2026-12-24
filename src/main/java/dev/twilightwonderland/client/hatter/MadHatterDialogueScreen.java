package dev.twilightwonderland.client.hatter;

import dev.twilightwonderland.bond.NpcBondRecord;
import dev.twilightwonderland.hatter.MadHatterDialogue;
import dev.twilightwonderland.hatter.MadHatterNetwork;
import dev.twilightwonderland.hatter.MadHatterNetwork.OpenDialoguePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Non-pausing gothic dialogue surface for Mad Hatter ("疯帽酱"), styled after {@code RabbitDialogueScreen}
 * with Six O'Clock wine-crimson and antique brass-gold trim.
 */
public final class MadHatterDialogueScreen extends Screen {
    private static final int COL_BG = 0xE0180E1B;
    private static final int COL_HEADER = 0xF0251428;
    private static final int COL_GOLD = 0xFFD4A85C;
    private static final int COL_CRIMSON = 0xFFC8284E;
    private static final int COL_DIM = 0xFF5D4648;
    private static final int COL_TEXT = 0xFFF5ECE0;
    private static final int COL_MUTED = 0xFFB8A2B2;

    private OpenDialoguePacket state;
    private String fullSpeech = "";
    private float revealedChars;
    private float openAlpha;
    private int localGiftCd;
    private int localTeaCd;
    private int subTicks;

    public MadHatterDialogueScreen(OpenDialoguePacket initial) {
        super(Component.translatable("entity.twilight_wonderland.mad_hatter"));
        this.state = initial;
        this.localGiftCd = initial.giftCooldownSec();
        this.localTeaCd = initial.teaCooldownSec();
        applySpeech(initial.speech(), false);
    }

    public static void receiveState(OpenDialoguePacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MadHatterDialogueScreen active) {
            active.updateState(packet);
        } else if (packet.mayOpen()) {
            mc.setScreen(new MadHatterDialogueScreen(packet));
        }
    }

    private void updateState(OpenDialoguePacket next) {
        this.state = next;
        this.localGiftCd = next.giftCooldownSec();
        this.localTeaCd = next.teaCooldownSec();
        this.subTicks = 0;
        applySpeech(next.speech(), true);
        rebuildWidgets();
    }

    private void applySpeech(Component speech, boolean animate) {
        this.fullSpeech = speech == null ? "" : speech.getString();
        this.revealedChars = animate ? 0.0F : Math.min(4.0F, fullSpeech.length());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        rebuildWidgets();
    }

    private int boxW() {
        return Math.min(440, Math.max(290, width - 36));
    }

    private int boxH() {
        return 112;
    }

    @Override
    protected void rebuildWidgets() {
        clearWidgets();
        int bw = boxW();
        int bh = boxH();
        int bx = (width - bw) / 2;
        int by = height - bh - 14;

        // Right-side stacked topic cards above dialogue box
        int cardW = Math.min(182, Math.max(138, bw / 2 - 4));
        int cardH = 19;
        int gap = 3;
        int cardX = bx + bw - cardW;
        int baseCardY = by - 8;

        int slot = 0;
        // [5] Lv.3 Tea-for-Two Whisper/Kiss (player-initiated 14+ scene!)
        if (state.level() >= 3) {
            addCard(cardX, baseCardY - (++slot) * (cardH + gap), cardW, cardH,
                    Component.translatable("gui.twilight_wonderland.mad_hatter.btn.intimate"),
                    COL_CRIMSON, true, () -> {
                        MadHatterNetwork.sendAction(state.entityId(), MadHatterDialogue.Action.INTIMATE_TEA);
                        onClose();
                    });
        }
        // [4] Lv.2 10/6 Seat-Tag Brooch Keepsake
        if (state.level() >= 2) {
            Component broochLbl = Component.translatable(state.broochClaimed()
                    ? "gui.twilight_wonderland.mad_hatter.btn.brooch_reclaim"
                    : "gui.twilight_wonderland.mad_hatter.btn.brooch");
            addCard(cardX, baseCardY - (++slot) * (cardH + gap), cardW, cardH,
                    broochLbl, COL_GOLD, true,
                    () -> MadHatterNetwork.sendAction(state.entityId(), MadHatterDialogue.Action.CLAIM_BROOCH));
        }
        // [3] Lv.1 Six O'Clock Tea (+SEN & Haste + Seat-Pin Tuning)
        if (state.level() >= 1) {
            Component teaLbl = localTeaCd > 0
                    ? Component.translatable("gui.twilight_wonderland.mad_hatter.btn.tea_cd", localTeaCd)
                    : Component.translatable("gui.twilight_wonderland.mad_hatter.btn.tea");
            addCard(cardX, baseCardY - (++slot) * (cardH + gap), cardW, cardH,
                    teaLbl, localTeaCd > 0 ? COL_DIM : COL_GOLD, localTeaCd <= 0,
                    () -> MadHatterNetwork.sendAction(state.entityId(), MadHatterDialogue.Action.TAKE_TEA));
        }
        // [2] Ask About / Claim Grapple Hook (ALWAYS unlocked — zero bond gate!)
        Component grappleLbl = Component.translatable(state.grappleClaimed()
                ? "gui.twilight_wonderland.mad_hatter.btn.grapple_tips"
                : "gui.twilight_wonderland.mad_hatter.btn.grapple_claim");
        addCard(cardX, baseCardY - (++slot) * (cardH + gap), cardW, cardH,
                grappleLbl, state.grappleClaimed() ? COL_GOLD : COL_CRIMSON, true,
                () -> MadHatterNetwork.sendAction(state.entityId(), MadHatterDialogue.Action.ASK_GRAPPLE));

        // [1] Chat / Tea Party banter
        addCard(cardX, baseCardY - (++slot) * (cardH + gap), cardW, cardH,
                Component.translatable("gui.twilight_wonderland.mad_hatter.btn.chat"),
                COL_GOLD, true,
                () -> MadHatterNetwork.sendAction(state.entityId(), MadHatterDialogue.Action.CHAT));

        // Bottom strip inside dialogue box: Give Gift pill + Close button
        int pillY = by + bh - 23;
        Component giftLabel;
        boolean giftActive = state.hasGift() && localGiftCd <= 0;
        if (localGiftCd > 0) {
            giftLabel = Component.translatable("gui.twilight_wonderland.mad_hatter.btn.gift_cd", localGiftCd);
        } else if (state.hasGift()) {
            giftLabel = Component.translatable("gui.twilight_wonderland.mad_hatter.btn.gift_named", state.giftName());
        } else {
            giftLabel = Component.translatable("gui.twilight_wonderland.mad_hatter.btn.gift_empty");
        }
        int giftW = Math.min(bw - 88, Math.max(120, font.width(giftLabel) + 18));
        addCard(bx + 10, pillY, giftW, 17, giftLabel, giftActive ? COL_CRIMSON : COL_DIM, true,
                () -> MadHatterNetwork.sendAction(state.entityId(), MadHatterDialogue.Action.GIVE_GIFT));

        int closeW = 58;
        addCard(bx + bw - closeW - 10, pillY, closeW, 17,
                Component.translatable("gui.twilight_wonderland.dialogue.close"), COL_DIM, true, this::onClose);
    }

    private void addCard(int x, int y, int w, int h, Component label, int accent, boolean enabled, Runnable onClick) {
        addRenderableWidget(new GothicCardButton(x, y, w, h, label, accent, enabled, onClick));
    }

    @Override
    public void tick() {
        super.tick();
        openAlpha = Math.min(1.0F, openAlpha + 0.18F);
        if (revealedChars < fullSpeech.length()) {
            revealedChars = Math.min(fullSpeech.length(), revealedChars + 2.4F);
        }
        subTicks++;
        if (subTicks >= 20) {
            subTicks = 0;
            boolean changed = false;
            if (localGiftCd > 0) { localGiftCd--; changed = true; }
            if (localTeaCd > 0) { localTeaCd--; changed = true; }
            if (changed) rebuildWidgets();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_SPACE && revealedChars < fullSpeech.length()) {
            revealedChars = fullSpeech.length();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int bw = boxW();
        int bh = boxH();
        int bx = (width - bw) / 2;
        int by = height - bh - 14;

        // Main gothic dialogue frame
        g.fill(bx, by, bx + bw, by + bh, COL_BG);
        g.fill(bx, by, bx + bw, by + 22, COL_HEADER);
        int border = state.lowSen() ? COL_CRIMSON : COL_GOLD;
        drawBorder(g, bx, by, bw, bh, border);
        g.fill(bx + 1, by + 22, bx + bw - 1, by + 23, 0x77D4A85C);

        // Speaker name + 10/6 tag + Bond gauge
        Component speaker = Component.translatable("entity.twilight_wonderland.mad_hatter");
        g.drawString(font, speaker, bx + 11, by + 7, COL_GOLD, true);

        Component tierName = Component.translatable("bond.twilight_wonderland.tier." + state.level());
        Component bondBadge = Component.translatable("gui.twilight_wonderland.bond.badge",
                state.level(), tierName, state.bond(), NpcBondRecord.MAX_BOND);
        int badgeW = font.width(bondBadge);
        g.drawString(font, bondBadge, bx + bw - badgeW - 11, by + 7, state.level() >= 3 ? 0xFFFF8BA7 : COL_MUTED, false);

        // Subtle bond progress line right under header
        float frac = Mth.clamp(state.bond() / (float) NpcBondRecord.MAX_BOND, 0.0F, 1.0F);
        int fillW = Math.round((bw - 2) * frac);
        g.fill(bx + 1, by + 21, bx + 1 + fillW, by + 23, COL_CRIMSON);

        // Typewriter dialogue body
        int visibleLen = Math.min(fullSpeech.length(), (int) Math.floor(revealedChars));
        String shown = fullSpeech.substring(0, visibleLen);
        List<FormattedCharSequence> lines = font.split(Component.literal(shown), bw - 24);
        int maxLines = 5;
        int ty = by + 30;
        for (int i = 0; i < Math.min(lines.size(), maxLines); i++) {
            g.drawString(font, lines.get(i), bx + 12, ty + i * 11, COL_TEXT, false);
        }

        super.render(g, mouseX, mouseY, partialTick);
    }

    private static void drawBorder(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    private final class GothicCardButton extends AbstractButton {
        private final int accent;
        private final Runnable onClick;

        GothicCardButton(int x, int y, int w, int h, Component msg, int accent, boolean enabled, Runnable onClick) {
            super(x, y, w, h, msg);
            this.accent = accent;
            this.active = enabled;
            this.onClick = onClick;
        }

        @Override
        public void onPress() {
            if (active && onClick != null) onClick.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hover = isHoveredOrFocused() && active;
            int bg = hover ? 0xEB30172E : 0xD81B1120;
            int brd = hover ? 0xFFF2D28B : accent;
            g.fill(getX(), getY(), getX() + width, getY() + height, bg);
            drawBorder(g, getX(), getY(), width, height, brd);
            // Left vertical accent ribbon
            g.fill(getX() + 1, getY() + 1, getX() + 3, getY() + height - 1, accent);
            int txtColor = !active ? 0xFF7B6D78 : (hover ? 0xFFFFF4DC : COL_TEXT);
            g.drawCenteredString(font, getMessage(), getX() + width / 2 + 1, getY() + (height - 8) / 2, txtColor);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }
}
