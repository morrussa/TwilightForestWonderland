package dev.twilightwonderland.client.lake;

import dev.twilightwonderland.bond.NpcBondRecord;
import dev.twilightwonderland.lake.PastRabbitDialogue;
import dev.twilightwonderland.lake.PastRabbitNetwork;
import dev.twilightwonderland.lake.PastRabbitNetwork.OpenPastDialoguePacket;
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
 * Silent-gesture gothic interaction screen for the mute Past Rabbit ("海兔子 / 过去兔", 23:59).
 * Uses drowned sea-slate and seafoam-silver tones, presenting her wordless gestures and gentle bond actions.
 */
public final class PastRabbitDialogueScreen extends Screen {
    private static final int COL_BG = 0xE00B151E;
    private static final int COL_HEADER = 0xF011222F;
    private static final int COL_AQUA = 0xFF69C5D4;
    private static final int COL_ROSE_TIDE = 0xFFD27C9E;
    private static final int COL_DIM = 0xFF3E5966;
    private static final int COL_TEXT = 0xFFE6F4F7;
    private static final int COL_MUTED = 0xFF8FB4C2;

    private OpenPastDialoguePacket state;
    private String fullGesture = "";
    private float revealedChars;
    private int localComfortCd;
    private int localGiftCd;
    private int localBlessCd;
    private int subTicks;

    public PastRabbitDialogueScreen(OpenPastDialoguePacket initial) {
        super(Component.translatable("npc.twilight_wonderland.past_rabbit"));
        this.state = initial;
        this.localComfortCd = initial.comfortCdSec();
        this.localGiftCd = initial.giftCdSec();
        this.localBlessCd = initial.blessingCdSec();
        applyGesture(initial.gesture(), false);
    }

    public static void receiveState(OpenPastDialoguePacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof PastRabbitDialogueScreen active) {
            active.updateState(packet);
        } else if (packet.mayOpen()) {
            mc.setScreen(new PastRabbitDialogueScreen(packet));
        }
    }

    private void updateState(OpenPastDialoguePacket next) {
        this.state = next;
        this.localComfortCd = next.comfortCdSec();
        this.localGiftCd = next.giftCdSec();
        this.localBlessCd = next.blessingCdSec();
        this.subTicks = 0;
        applyGesture(next.gesture(), true);
        rebuildWidgets();
    }

    private void applyGesture(Component text, boolean animate) {
        this.fullGesture = text == null ? "" : text.getString();
        this.revealedChars = animate ? 0.0F : Math.min(4.0F, fullGesture.length());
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

        int cardW = Math.min(184, Math.max(138, bw / 2 - 4));
        int cardH = 19;
        int gap = 3;
        int cardX = bx + bw - cardW;
        int baseCardY = by - 8;

        int slot = 0;
        // Lv.3 Sunken Warmth Silent Embrace (player-initiated 14+ scene)
        if (state.level() >= 3) {
            addCard(cardX, baseCardY - (++slot) * (cardH + gap), cardW, cardH,
                    Component.translatable("gui.twilight_wonderland.past_rabbit.btn.embrace"),
                    COL_ROSE_TIDE, true, () -> {
                        PastRabbitNetwork.sendDialogueAction(state.entityId(), PastRabbitDialogue.Action.INTIMATE_EMBRACE);
                        onClose();
                    });
        }
        // Lv.2 Brine-Tear Keepsake
        if (state.level() >= 2) {
            Component keepLbl = Component.translatable(state.keepsakeClaimed()
                    ? "gui.twilight_wonderland.past_rabbit.btn.keepsake_reclaim"
                    : "gui.twilight_wonderland.past_rabbit.btn.keepsake");
            addCard(cardX, baseCardY - (++slot) * (cardH + gap), cardW, cardH,
                    keepLbl, COL_AQUA, true,
                    () -> PastRabbitNetwork.sendDialogueAction(state.entityId(), PastRabbitDialogue.Action.CLAIM_KEEPSAKE));
        }
        // Past Watch claim (via original proof OR Lv.2 bond)
        if (!state.pastWatchClaimed()) {
            Component watchLbl = Component.translatable(state.watchAvailable()
                    ? "gui.twilight_wonderland.past_rabbit.btn.watch_claim"
                    : "gui.twilight_wonderland.past_rabbit.btn.watch_locked");
            addCard(cardX, baseCardY - (++slot) * (cardH + gap), cardW, cardH,
                    watchLbl, state.watchAvailable() ? COL_AQUA : COL_DIM, true,
                    () -> PastRabbitNetwork.sendDialogueAction(state.entityId(), PastRabbitDialogue.Action.CLAIM_WATCH));
        }
        // Lv.1 Salt-Lullaby Blessing
        if (state.level() >= 1) {
            Component blessLbl = localBlessCd > 0
                    ? Component.translatable("gui.twilight_wonderland.past_rabbit.btn.blessing_cd", localBlessCd)
                    : Component.translatable("gui.twilight_wonderland.past_rabbit.btn.blessing");
            addCard(cardX, baseCardY - (++slot) * (cardH + gap), cardW, cardH,
                    blessLbl, localBlessCd > 0 ? COL_DIM : COL_AQUA, localBlessCd <= 0,
                    () -> PastRabbitNetwork.sendDialogueAction(state.entityId(), PastRabbitDialogue.Action.BLESSING));
        }
        // Silent Comfort / Wipe Salt
        Component comfortLbl = localComfortCd > 0
                ? Component.translatable("gui.twilight_wonderland.past_rabbit.btn.comfort_cd", localComfortCd)
                : Component.translatable("gui.twilight_wonderland.past_rabbit.btn.comfort");
        addCard(cardX, baseCardY - (++slot) * (cardH + gap), cardW, cardH,
                comfortLbl, COL_AQUA, true,
                () -> PastRabbitNetwork.sendDialogueAction(state.entityId(), PastRabbitDialogue.Action.COMFORT));

        // Bottom strip: Offer Gentle Gift + Close
        int pillY = by + bh - 23;
        Component giftLbl;
        boolean giftReady = state.hasGift() && localGiftCd <= 0;
        if (localGiftCd > 0) {
            giftLbl = Component.translatable("gui.twilight_wonderland.past_rabbit.btn.gift_cd", localGiftCd);
        } else if (state.hasGift()) {
            giftLbl = Component.translatable("gui.twilight_wonderland.past_rabbit.btn.gift_named", state.giftName());
        } else {
            giftLbl = Component.translatable("gui.twilight_wonderland.past_rabbit.btn.gift_empty");
        }
        int giftW = Math.min(bw - 88, Math.max(120, font.width(giftLbl) + 18));
        addCard(bx + 10, pillY, giftW, 17, giftLbl, giftReady ? COL_AQUA : COL_DIM, true,
                () -> PastRabbitNetwork.sendDialogueAction(state.entityId(), PastRabbitDialogue.Action.GIVE_GIFT));

        int closeW = 58;
        addCard(bx + bw - closeW - 10, pillY, closeW, 17,
                Component.translatable("gui.twilight_wonderland.dialogue.close"), COL_DIM, true, this::onClose);
    }

    private void addCard(int x, int y, int w, int h, Component label, int accent, boolean enabled, Runnable onClick) {
        addRenderableWidget(new SeaCardButton(x, y, w, h, label, accent, enabled, onClick));
    }

    @Override
    public void tick() {
        super.tick();
        if (revealedChars < fullGesture.length()) {
            revealedChars = Math.min(fullGesture.length(), revealedChars + 2.0F);
        }
        subTicks++;
        if (subTicks >= 20) {
            subTicks = 0;
            boolean dirty = false;
            if (localComfortCd > 0) { localComfortCd--; dirty = true; }
            if (localGiftCd > 0) { localGiftCd--; dirty = true; }
            if (localBlessCd > 0) { localBlessCd--; dirty = true; }
            if (dirty) rebuildWidgets();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_SPACE && revealedChars < fullGesture.length()) {
            revealedChars = fullGesture.length();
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

        g.fill(bx, by, bx + bw, by + bh, COL_BG);
        g.fill(bx, by, bx + bw, by + 22, COL_HEADER);
        int border = state.lowSen() ? COL_ROSE_TIDE : COL_AQUA;
        drawBorder(g, bx, by, bw, bh, border);
        g.fill(bx + 1, by + 22, bx + bw - 1, by + 23, 0x6669C5D4);

        Component speaker = Component.translatable("npc.twilight_wonderland.past_rabbit");
        g.drawString(font, speaker, bx + 11, by + 7, COL_AQUA, true);

        Component tierName = Component.translatable("bond.twilight_wonderland.tier." + state.level());
        Component badge = Component.translatable("gui.twilight_wonderland.bond.badge",
                state.level(), tierName, state.bond(), NpcBondRecord.MAX_BOND);
        g.drawString(font, badge, bx + bw - font.width(badge) - 11, by + 7,
                state.level() >= 3 ? COL_ROSE_TIDE : COL_MUTED, false);

        float frac = Mth.clamp(state.bond() / (float) NpcBondRecord.MAX_BOND, 0.0F, 1.0F);
        int fillW = Math.round((bw - 2) * frac);
        g.fill(bx + 1, by + 21, bx + 1 + fillW, by + 23, state.level() >= 3 ? COL_ROSE_TIDE : COL_AQUA);

        int visible = Math.min(fullGesture.length(), (int) Math.floor(revealedChars));
        List<FormattedCharSequence> lines = font.split(Component.literal(fullGesture.substring(0, visible)), bw - 24);
        int ty = by + 30;
        for (int i = 0; i < Math.min(lines.size(), 5); i++) {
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

    private final class SeaCardButton extends AbstractButton {
        private final int accent;
        private final Runnable onClick;

        SeaCardButton(int x, int y, int w, int h, Component msg, int accent, boolean enabled, Runnable onClick) {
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
            int bg = hover ? 0xEB152E3E : 0xD80D1B26;
            int brd = hover ? 0xFFB0EEF7 : accent;
            g.fill(getX(), getY(), getX() + width, getY() + height, bg);
            drawBorder(g, getX(), getY(), width, height, brd);
            g.fill(getX() + 1, getY() + 1, getX() + 3, getY() + height - 1, accent);
            int txt = !active ? 0xFF607884 : (hover ? 0xFFF4FCFF : COL_TEXT);
            g.drawCenteredString(font, getMessage(), getX() + width / 2 + 1, getY() + (height - 8) / 2, txt);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }
}
