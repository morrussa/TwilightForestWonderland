package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.companion.CompanionDialogue;
import dev.twilightwonderland.companion.CompanionNetwork;
import dev.twilightwonderland.companion.CompanionNetwork.DialogueAction;
import dev.twilightwonderland.companion.CompanionNetwork.DialoguePresentation;
import dev.twilightwonderland.companion.CompanionNetwork.DialogueSpeaker;
import dev.twilightwonderland.companion.CompanionNetwork.OpenDialoguePacket;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionSync;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Live 3D gothic visual-novel dialogue & non-combat interaction overlay for the Zero-Hour White Rabbit.
 * Inspired by TouhouLittleMaid's in-world AIChatScreen and HeartPact's live interaction UI:
 * keeps the 3D world unobstructed so the player talks face-to-face with her live animations and expressions.
 */
public final class RabbitDialogueScreen extends Screen {
    private static final int COL_BG = 0xDE141020;
    private static final int COL_BG_HEADER = 0xEC1E1830;
    private static final int COL_BORDER_GOLD = 0xFFC5A467;
    private static final int COL_BORDER_DIM = 0xFF564739;
    private static final int COL_TEXT_MAIN = 0xFFF4ECDC;
    private static final int COL_TEXT_MUTED = 0xFFB0A6C4;
    private static final int MAX_HISTORY = 6;
    private static final int MAX_SPEECH_LINES = 6;
    /** How long a narration line stays before a later unsolicited line replaces it in place. */
    private static final int NARRATION_SWAP_MIN_AGE_TICKS = 40;
    /** Readable beat before a queued narration line advances on its own. */
    private static final int NARRATION_HOLD_TICKS = 40;

    private OpenDialoguePacket state;
    private final Deque<Component> history = new ArrayDeque<>();
    private final Deque<OpenDialoguePacket> narrationQueue = new ArrayDeque<>();
    private String fullSpeechText = "";
    private float revealedChars;
    private float openAlpha;
    private boolean showHistory;
    private int localCooldownSec;
    private int cooldownSubTicks;
    private int narrationAgeTicks;

    public RabbitDialogueScreen(OpenDialoguePacket initialState) {
        super(Component.translatable("gui.twilight_wonderland.dialogue.title"));
        this.state = initialState;
        applySpeech(initialState.speech(), false);
        this.localCooldownSec = initialState.calibrateCooldownSec();
    }

    public static void receiveState(OpenDialoguePacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof RabbitDialogueScreen active) {
            active.offerState(packet);
        } else if (packet.openIfClosed()) {
            mc.setScreen(new RabbitDialogueScreen(packet));
        }
    }

    private void offerState(OpenDialoguePacket next) {
        if (next.presentation() == DialoguePresentation.NARRATION) {
            if (state.presentation() == DialoguePresentation.COMPANION) {
                if (next.speaker() == DialogueSpeaker.WHITE_RABBIT) {
                    // A watch whisper arrived while the player is already in the companion screen:
                    // update her spoken line in place instead of replacing the interaction panel.
                    if (!fullSpeechText.isBlank()) pushHistory(this.state.speech());
                    this.state = this.state.withSpeech(next.speech(), next.moodOrdinal());
                    this.narrationAgeTicks = 0;
                    applySpeech(next.speech(), true);
                    rebuildWidgets();
                }
                return;
            }
            if (narrationAgeTicks < NARRATION_SWAP_MIN_AGE_TICKS || !narrationQueue.isEmpty()) {
                narrationQueue.addLast(next);
                rebuildWidgets();
                return;
            }
            updateState(next);
            return;
        }
        narrationQueue.clear();
        updateState(next);
    }

    private void updateState(OpenDialoguePacket next) {
        if (!fullSpeechText.isBlank()) {
            pushHistory(this.state.speech());
        }
        this.state = next;
        this.localCooldownSec = next.calibrateCooldownSec();
        this.cooldownSubTicks = 0;
        this.narrationAgeTicks = 0;
        applySpeech(next.speech(), true);
        rebuildWidgets();
    }

    private void advanceNarration() {
        OpenDialoguePacket next = narrationQueue.pollFirst();
        if (next != null) {
            updateState(next);
        } else if (!isCompanionPresentation()) {
            onClose();
        }
    }

    private boolean isCompanionPresentation() {
        return state.presentation() == DialoguePresentation.COMPANION;
    }

    private void applySpeech(Component speech, boolean animate) {
        this.fullSpeechText = speech == null ? "" : speech.getString();
        this.revealedChars = animate ? 0.0F : Math.min(3.0F, fullSpeechText.length());
    }

    private void pushHistory(Component line) {
        if (line == null || line.getString().isBlank()) return;
        history.addLast(line.copy());
        while (history.size() > MAX_HISTORY) {
            history.removeFirst();
        }
    }

    @Override
    protected void init() {
        super.init();
        rebuildWidgets();
    }

    @Override
    protected void rebuildWidgets() {
        clearWidgets();

        int boxW = dialogueBoxWidth();
        int boxH = dialogueBoxHeight();
        int boxX = (width - boxW) / 2;
        int boxY = height - boxH - 14;

        if (!isCompanionPresentation()) {
            addNarrationWidgets(boxX, boxY, boxW, boxH);
            return;
        }

        // 1. Right-side floating conversational topic cards (above the dialogue box)
        int cardW = Math.min(156, Math.max(122, boxW / 2 - 8));
        int cardH = 19;
        int cardGap = 4;
        int cardX = boxX + boxW - cardW;
        int cardStartY = boxY - 8 - (cardH + cardGap) * 4;

        addRenderableWidget(new GothicChoiceButton(
                cardX, cardStartY, cardW, cardH,
                Component.translatable("gui.twilight_wonderland.dialogue.topic.place"),
                "1",
                0xFF7FD4E8,
                true,
                () -> send(DialogueAction.ASK_PLACE),
                Tooltip.create(Component.translatable("gui.twilight_wonderland.dialogue.topic.place.tip"))));

        addRenderableWidget(new GothicChoiceButton(
                cardX, cardStartY + (cardH + cardGap), cardW, cardH,
                Component.translatable("gui.twilight_wonderland.dialogue.topic.chat"),
                "2",
                0xFFECC888,
                true,
                () -> send(DialogueAction.SMALL_TALK),
                Tooltip.create(Component.translatable("gui.twilight_wonderland.dialogue.topic.chat.tip"))));

        addRenderableWidget(new GothicChoiceButton(
                cardX, cardStartY + (cardH + cardGap) * 2, cardW, cardH,
                Component.translatable("gui.twilight_wonderland.dialogue.topic.alice"),
                "3",
                0xFFC59BFF,
                true,
                () -> send(DialogueAction.ASK_ALICE),
                Tooltip.create(Component.translatable("gui.twilight_wonderland.dialogue.topic.alice.tip",
                        state.archiveCount(), WonderlandArchiveBooks.Folio.values().length))));

        int tier = CompanionRecord.covenantLevelForBond(state.bond());
        Component calLabel;
        Component calTip;
        boolean calActive;
        if (tier <= 0) {
            calLabel = Component.translatable("gui.twilight_wonderland.dialogue.topic.calibrate_locked");
            calTip = Component.translatable("dialogue.twilight_wonderland.companion.choice_calibrate.lv0_hover");
            calActive = false;
        } else if (localCooldownSec > 0) {
            calLabel = Component.translatable("gui.twilight_wonderland.dialogue.topic.calibrate_cd",
                    Component.translatable("gui.twilight_wonderland.dialogue.calibrate_name.lv" + tier),
                    localCooldownSec);
            calTip = Component.translatable("dialogue.twilight_wonderland.companion.choice_calibrate_hover.lv" + tier);
            calActive = false;
        } else {
            calLabel = Component.translatable("gui.twilight_wonderland.dialogue.calibrate_name.lv" + tier);
            calTip = Component.translatable("dialogue.twilight_wonderland.companion.choice_calibrate_hover.lv" + tier);
            calActive = true;
        }
        addRenderableWidget(new GothicChoiceButton(
                cardX, cardStartY + (cardH + cardGap) * 3, cardW, cardH,
                calLabel,
                "4",
                calActive ? 0xFFD09CFF : 0xFF7B738A,
                calActive,
                () -> send(DialogueAction.CALIBRATE),
                Tooltip.create(calTip)));

        // 2. Top-right inline History toggle on dialogue header
        int histW = 36;
        addRenderableWidget(new GothicPillButton(
                boxX + boxW - histW - 6, boxY + 4, histW, 13,
                Component.translatable(showHistory
                        ? "gui.twilight_wonderland.dialogue.btn.history_hide"
                        : "gui.twilight_wonderland.dialogue.btn.history"),
                showHistory ? 0xFFD9B675 : 0xFF8C82A0,
                true,
                () -> {
                    showHistory = !showHistory;
                    rebuildWidgets();
                },
                null));

        // 3. Bottom tactile non-combat interaction strip inside the dialogue box footer
        int stripY = boxY + boxH - 21;
        int cursorX = boxX + 8;
        int btnH = 16;
        int gap = 4;

        if (state.manifested()) {
            cursorX = addFooterPill(cursorX, stripY, 40, btnH, gap,
                    Component.translatable("gui.twilight_wonderland.dialogue.act.pat"),
                    0xFFFFB5C8, true,
                    () -> send(DialogueAction.PAT),
                    Tooltip.create(Component.translatable("gui.twilight_wonderland.dialogue.act.pat.tip")));

            boolean hasTreat = !state.treatName().getString().isBlank();
            Component treatTip = hasTreat
                    ? Component.translatable("gui.twilight_wonderland.dialogue.act.feed.tip_item", state.treatName())
                    : Component.translatable("gui.twilight_wonderland.dialogue.act.feed.tip_none");
            cursorX = addFooterPill(cursorX, stripY, 48, btnH, gap,
                    Component.translatable("gui.twilight_wonderland.dialogue.act.feed"),
                    hasTreat ? 0xFFFFD88A : 0xFF756D85, true,
                    () -> send(DialogueAction.FEED_TREAT),
                    Tooltip.create(treatTip));

            cursorX = addFooterPill(cursorX, stripY, 44, btnH, gap,
                    Component.translatable(state.seated()
                            ? "gui.twilight_wonderland.dialogue.act.follow"
                            : "gui.twilight_wonderland.dialogue.act.sit"),
                    0xFF9AD9C8, true,
                    () -> send(DialogueAction.TOGGLE_SIT),
                    Tooltip.create(Component.translatable("gui.twilight_wonderland.dialogue.act.sit.tip")));

            cursorX = addFooterPill(cursorX, stripY, 54, btnH, gap,
                    Component.translatable("gui.twilight_wonderland.dialogue.act.bag"),
                    0xFFC5A467, true,
                    () -> send(DialogueAction.OPEN_BAG),
                    Tooltip.create(Component.translatable("gui.twilight_wonderland.dialogue.act.bag.tip")));

            if (state.canHug()) {
                cursorX = addFooterPill(cursorX, stripY, 42, btnH, gap,
                        Component.translatable("gui.twilight_wonderland.companion.btn.hug"),
                        0xFFE885B5, true,
                        () -> {
                            send(DialogueAction.HUG);
                            onClose();
                        },
                        Tooltip.create(Component.translatable("gui.twilight_wonderland.dialogue.act.hug.tip")));
            }

            // Right-aligned Recall pill
            int recallW = 42;
            addRenderableWidget(new GothicPillButton(
                    boxX + boxW - recallW - 8, stripY, recallW, btnH,
                    Component.translatable("gui.twilight_wonderland.companion.btn.recall_short"),
                    0xFF9D91AD, true,
                    () -> send(DialogueAction.TOGGLE_MANIFEST),
                    Tooltip.create(Component.translatable("gui.twilight_wonderland.companion.tip.recall"))));
        } else if (state.canSummon()) {
            addFooterPill(cursorX, stripY, 68, btnH, gap,
                    Component.translatable("gui.twilight_wonderland.dialogue.act.summon"),
                    0xFFEAC584, true,
                    () -> send(DialogueAction.TOGGLE_MANIFEST),
                    Tooltip.create(Component.translatable("gui.twilight_wonderland.dialogue.act.summon.tip")));
        }
    }

    private void addNarrationWidgets(int boxX, int boxY, int boxW, int boxH) {
        int histW = 36;
        addRenderableWidget(new GothicPillButton(
                boxX + boxW - histW - 6, boxY + 4, histW, 13,
                Component.translatable(showHistory
                        ? "gui.twilight_wonderland.dialogue.btn.history_hide"
                        : "gui.twilight_wonderland.dialogue.btn.history"),
                showHistory ? 0xFFD9B675 : 0xFF8C82A0,
                true,
                () -> {
                    showHistory = !showHistory;
                    rebuildWidgets();
                },
                null));

        Component closeLabel = Component.translatable(narrationQueue.isEmpty()
                ? "gui.twilight_wonderland.dialogue.btn.close"
                : "gui.twilight_wonderland.dialogue.btn.next");
        int closeW = Math.max(54, font.width(closeLabel) + 16);
        int stripY = boxY + boxH - 21;
        addRenderableWidget(new GothicPillButton(
                boxX + boxW - closeW - 8, stripY, closeW, 16,
                closeLabel,
                0xFFC5A467, true,
                () -> {
                    if (!narrationQueue.isEmpty()) {
                        advanceNarration();
                    } else {
                        onClose();
                    }
                },
                null));
    }

    private int addFooterPill(
            int x, int y, int w, int h, int gap,
            Component label, int accent, boolean enabled,
            Runnable onPress, @Nullable Tooltip tooltip) {
        addRenderableWidget(new GothicPillButton(x, y, w, h, label, accent, enabled, onPress, tooltip));
        return x + w + gap;
    }

    private void send(DialogueAction action) {
        CompanionNetwork.sendDialogueRequest(action);
    }

    @Override
    public void tick() {
        super.tick();
        openAlpha = Math.min(1.0F, openAlpha + 0.18F);
        if (revealedChars < fullSpeechText.length()) {
            revealedChars = Math.min(fullSpeechText.length(), revealedChars + 2.4F);
        }
        if (!isCompanionPresentation()) {
            narrationAgeTicks++;
            if (!narrationQueue.isEmpty() && revealedChars >= fullSpeechText.length()
                    && narrationAgeTicks >= NARRATION_HOLD_TICKS) {
                advanceNarration();
            }
        }
        if (localCooldownSec > 0) {
            cooldownSubTicks++;
            if (cooldownSubTicks >= 20) {
                cooldownSubTicks = 0;
                localCooldownSec = Math.max(0, localCooldownSec - 1);
                rebuildWidgets();
            }
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Subtle bottom cinematic gradient only — never obscure the White Rabbit in the live 3D world!
        int fadeTop = Math.max(0, height - 132);
        graphics.fillGradient(0, fadeTop, width, height, 0x00090712, scaleAlpha(0x96090712, openAlpha));

        int boxW = dialogueBoxWidth();
        int boxH = dialogueBoxHeight();
        int boxX = (width - boxW) / 2;
        int boxY = height - boxH - 14;

        // Optional history drawer floating cleanly above the left side of the dialogue box
        if (showHistory) {
            renderHistoryDrawer(graphics, boxX, boxY - 8, Math.min(boxW - 166, 250));
        }

        // Main gothic dialogue panel — companion gold/uncanny, Past Rabbit sea-slate, inner voice mauve.
        CompanionDialogue.Mood mood = CompanionDialogue.Mood.byOrdinal(state.moodOrdinal());
        boolean companionPresentation = isCompanionPresentation();
        boolean lowSen = companionPresentation && state.sen() <= state.lowSenThreshold();
        boolean uncanny = mood == CompanionDialogue.Mood.UNCANNY;
        int accent;
        int frameBorder;
        int outerFrame;
        int panelFill;
        int headerFill;
        int headerRule;
        int bodyTextColor;
        if (!companionPresentation && (state.speaker() == DialogueSpeaker.PAST_RABBIT
                || state.speaker() == DialogueSpeaker.RECORD)) {
            accent = 0xFF7FBFC4;
            frameBorder = 0xFF4C7C84;
            outerFrame = 0xEB081216;
            panelFill = 0xE00B1418;
            headerFill = 0xEE12222A;
            headerRule = 0xFF3D646A;
            bodyTextColor = 0xFFE6F2EF;
        } else if (!companionPresentation && state.speaker() == DialogueSpeaker.INNER_VOICE) {
            accent = 0xFFB0A6C4;
            frameBorder = 0xFF5F5578;
            outerFrame = 0xEB0B0912;
            panelFill = 0xE0120F1C;
            headerFill = 0xEE181426;
            headerRule = 0xFF4A4169;
            bodyTextColor = 0xFFE9E2F2;
        } else {
            accent = uncanny ? 0xFFB83A4E : (lowSen ? 0xFFA379E8 : mood.accentColor());
            frameBorder = uncanny ? 0xFF8E2438 : COL_BORDER_GOLD;
            outerFrame = uncanny ? 0xEB140509 : 0xE00A0710;
            panelFill = uncanny ? 0xE2180A12 : COL_BG;
            headerFill = uncanny ? 0xEE240D18 : COL_BG_HEADER;
            headerRule = uncanny ? 0xFF6B1E2E : COL_BORDER_DIM;
            bodyTextColor = COL_TEXT_MAIN;
        }

        graphics.fill(boxX - 1, boxY - 1, boxX + boxW + 1, boxY + boxH + 1, outerFrame);
        drawBorder(graphics, boxX, boxY, boxW, boxH, frameBorder);
        graphics.fill(boxX + 1, boxY + 1, boxX + boxW - 1, boxY + boxH - 1, panelFill);

        // Header bar inside dialogue box
        graphics.fill(boxX + 1, boxY + 1, boxX + boxW - 1, boxY + 20, headerFill);
        graphics.fill(boxX + 1, boxY + 20, boxX + boxW - 1, boxY + 21, headerRule);

        // Speaker name + mood glyph + compact calibration & status strip (companion only)
        Component speaker = speakerLabel();
        int headerX = boxX + 8;
        int jitterX = uncanny && companionPresentation && (System.currentTimeMillis() / 90L) % 11L == 0L ? 1 : 0;
        graphics.drawString(font, speaker, headerX + jitterX, boxY + 6, uncanny ? 0xFFF2C8D0 : COL_TEXT_MAIN, true);
        headerX += font.width(speaker) + 6;

        if (companionPresentation) {
            String glyph = uncanny && (System.currentTimeMillis() / 160L) % 9L == 0L ? "00:00" : mood.glyph();
            graphics.drawString(font, glyph, headerX, boxY + 6, accent, false);
            headerX += font.width(glyph) + 8;

            int tier = CompanionRecord.covenantLevelForBond(state.bond());
            Component meta = Component.translatable(
                    "gui.twilight_wonderland.dialogue.meta",
                    Component.translatable(CompanionSync.calibrationTitleKey(tier)),
                    state.bond(),
                    state.archiveCount(),
                    WonderlandArchiveBooks.Folio.values().length);
            graphics.drawString(font, meta, headerX, boxY + 6, COL_TEXT_MUTED, false);

            // Compact HP & mode indicator right next to history button when manifested
            if (state.manifested()) {
                String hpMode = "%s · %d/%d".formatted(
                        Component.translatable(state.taskKey()).getString(),
                        Mth.ceil(state.companionHealth()),
                        Mth.ceil(state.companionMaxHealth()));
                int infoW = font.width(hpMode);
                int rightEdge = boxX + boxW - 48;
                if (rightEdge - infoW > headerX + font.width(meta) + 8) {
                    graphics.drawString(font, hpMode, rightEdge - infoW, boxY + 6, 0xFFD9C7B2, false);
                }
            }
        } else {
            Component tag = narrationHeaderTag();
            if (tag != null && !tag.getString().isBlank()) {
                graphics.drawString(font, tag, headerX, boxY + 6, accent, false);
            }
        }

        // Speech body with smooth typewriter effect
        int textX = boxX + 12;
        int textY = boxY + 27;
        int textMaxW = boxW - 24;
        int visibleCount = Mth.clamp((int) Math.floor(revealedChars), 0, fullSpeechText.length());
        String shown = fullSpeechText.substring(0, visibleCount);
        Component styledShown = Component.literal(shown).withStyle(state.speech().getStyle());
        List<FormattedCharSequence> lines = font.split(styledShown, textMaxW);
        for (int i = 0; i < Math.min(lines.size(), MAX_SPEECH_LINES); i++) {
            graphics.drawString(font, lines.get(i), textX, textY + i * (font.lineHeight + 2), bodyTextColor, true);
        }

        // Subtle animated caret once line finishes typing
        if (visibleCount >= fullSpeechText.length() && (System.currentTimeMillis() / 420L) % 2L == 0L) {
            String caret = !companionPresentation && !narrationQueue.isEmpty() ? "▼" : "▸";
            graphics.drawString(font, caret, boxX + boxW - 14, boxY + boxH - 32, accent, false);
        }

        // Subtle divider above footer action strip
        graphics.fill(boxX + 6, boxY + boxH - 25, boxX + boxW - 6, boxY + boxH - 24, 0x66564739);

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private Component speakerLabel() {
        if (isCompanionPresentation()) {
            return Component.translatable(state.manifested()
                    ? "gui.twilight_wonderland.dialogue.speaker.live"
                    : "gui.twilight_wonderland.dialogue.speaker.watch");
        }
        return switch (state.speaker()) {
            case WHITE_RABBIT -> Component.translatable("gui.twilight_wonderland.dialogue.speaker.watch");
            case PAST_RABBIT -> Component.translatable("gui.twilight_wonderland.dialogue.speaker.past_rabbit");
            case INNER_VOICE -> Component.translatable("gui.twilight_wonderland.dialogue.speaker.inner_voice");
            case RECORD -> Component.translatable("gui.twilight_wonderland.dialogue.speaker.record");
        };
    }

    @Nullable
    private Component narrationHeaderTag() {
        return switch (state.speaker()) {
            case WHITE_RABBIT -> Component.literal("00:00");
            case PAST_RABBIT -> Component.literal("23:59");
            case INNER_VOICE -> null;
            case RECORD -> Component.literal("115");
        };
    }

    private void renderHistoryDrawer(GuiGraphics graphics, int x, int bottomY, int drawerW) {
        if (drawerW < 100) return;
        List<Component> entries = history.stream().toList();
        int pad = 7;
        int innerW = drawerW - pad * 2;
        int totalLines = 0;
        for (Component entry : entries) {
            totalLines += Math.min(2, Math.max(1, font.split(entry, innerW).size()));
        }
        int drawerH = Math.max(28, 18 + Math.max(1, totalLines) * (font.lineHeight + 1) + entries.size() * 2 + pad);
        int topY = Math.max(8, bottomY - drawerH);

        graphics.fill(x - 1, topY - 1, x + drawerW + 1, bottomY + 1, 0xD80A0710);
        drawBorder(graphics, x, topY, drawerW, bottomY - topY, COL_BORDER_DIM);
        graphics.fill(x + 1, topY + 1, x + drawerW - 1, bottomY - 1, 0xD8171324);

        graphics.drawString(font,
                Component.translatable("gui.twilight_wonderland.dialogue.history_title"),
                x + pad, topY + 5, COL_BORDER_GOLD, false);
        int y = topY + 17;
        if (entries.isEmpty()) {
            graphics.drawString(font,
                    Component.translatable("gui.twilight_wonderland.dialogue.history_empty"),
                    x + pad, y, COL_TEXT_MUTED, false);
            return;
        }
        for (Component entry : entries) {
            List<FormattedCharSequence> wrapped = font.split(entry, innerW);
            for (int i = 0; i < Math.min(2, wrapped.size()); i++) {
                if (y + font.lineHeight > bottomY - 4) break;
                graphics.drawString(font, wrapped.get(i), x + pad, y, 0xFFD6CEE4, false);
                y += font.lineHeight + 1;
            }
            y += 2;
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0) {
            if (revealedChars < fullSpeechText.length()) {
                revealedChars = fullSpeechText.length();
                return true;
            }
            if (!isCompanionPresentation() && !narrationQueue.isEmpty()) {
                advanceNarration();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE || RabbitInteractClient.TALK_KEY.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_ENTER) {
            if (revealedChars < fullSpeechText.length()) {
                revealedChars = fullSpeechText.length();
                return true;
            }
            if (!isCompanionPresentation()) {
                if (!narrationQueue.isEmpty()) {
                    advanceNarration();
                } else {
                    onClose();
                }
                return true;
            }
        }
        if (!isCompanionPresentation()) {
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (keyCode == GLFW.GLFW_KEY_1) {
            send(DialogueAction.ASK_PLACE);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_2) {
            send(DialogueAction.SMALL_TALK);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_3) {
            send(DialogueAction.ASK_ALICE);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_4) {
            send(DialogueAction.CALIBRATE);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_E && state.manifested()) {
            send(DialogueAction.OPEN_BAG);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int dialogueBoxWidth() {
        return Mth.clamp(width - 40, 276, 448);
    }

    private int dialogueBoxHeight() {
        int textMaxW = dialogueBoxWidth() - 24;
        int wrapped = fullSpeechText.isBlank() ? 1
                : Math.max(1, font.split(Component.literal(fullSpeechText), textMaxW).size());
        int shown = Math.min(MAX_SPEECH_LINES, wrapped);
        int bodyHeight = shown * (font.lineHeight + 2);
        int minimum = isCompanionPresentation() ? 86 : 64;
        return Math.max(minimum, 27 + bodyHeight + 26);
    }

    private static int scaleAlpha(int argb, float factor) {
        int a = Mth.clamp(Math.round(((argb >>> 24) & 255) * factor), 0, 255);
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static void drawBorder(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    private static final class GothicChoiceButton extends AbstractButton {
        private final String keyHint;
        private final int accent;
        private final Runnable onPress;

        GothicChoiceButton(int x, int y, int w, int h, Component message, String keyHint,
                           int accent, boolean active, Runnable onPress, @Nullable Tooltip tooltip) {
            super(x, y, w, h, message);
            this.keyHint = keyHint;
            this.accent = accent;
            this.active = active;
            this.onPress = onPress;
            if (tooltip != null) setTooltip(tooltip);
        }

        @Override
        public void onPress() {
            if (active) onPress.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hover = isHoveredOrFocused() && active;
            int bg = !active ? 0xB814111C : (hover ? 0xEC2E2544 : 0xDC1B1629);
            int border = !active ? 0x88423B50 : (hover ? accent : COL_BORDER_DIM);

            g.fill(getX(), getY(), getX() + width, getY() + height, bg);
            drawBorder(g, getX(), getY(), width, height, border);
            // Left brass/mood indicator bar
            g.fill(getX() + 1, getY() + 1, getX() + 3, getY() + height - 1, active ? accent : 0xFF4C455A);

            var font = Minecraft.getInstance().font;
            int textY = getY() + (height - font.lineHeight) / 2;
            String badge = "[" + keyHint + "]";
            g.drawString(font, badge, getX() + 6, textY, active ? accent : 0xFF6B637A, false);
            int labelX = getX() + 8 + font.width(badge);
            int maxW = Math.max(10, getX() + width - labelX - 5);
            String raw = getMessage().getString();
            String shown = font.width(raw) > maxW ? font.plainSubstrByWidth(raw, Math.max(4, maxW - 6)) + "…" : raw;
            g.drawString(font, shown, labelX, textY, active ? (hover ? 0xFFFFFFFF : COL_TEXT_MAIN) : 0xFF817A91, true);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    private static final class GothicPillButton extends AbstractButton {
        private final int accent;
        private final Runnable onPress;

        GothicPillButton(int x, int y, int w, int h, Component message, int accent,
                         boolean active, Runnable onPress, @Nullable Tooltip tooltip) {
            super(x, y, w, h, message);
            this.accent = accent;
            this.active = active;
            this.onPress = onPress;
            if (tooltip != null) setTooltip(tooltip);
        }

        @Override
        public void onPress() {
            if (active) onPress.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hover = isHoveredOrFocused() && active;
            int bg = !active ? 0x99161320 : (hover ? 0xF0342A4C : 0xD8211B32);
            int border = !active ? 0x88453E52 : (hover ? accent : 0xAA6A5A48);

            g.fill(getX(), getY(), getX() + width, getY() + height, bg);
            drawBorder(g, getX(), getY(), width, height, border);

            var font = Minecraft.getInstance().font;
            int textColor = !active ? 0xFF7D758B : (hover ? 0xFFFFFFFF : accent);
            g.drawCenteredString(font, getMessage(), getX() + width / 2, getY() + (height - font.lineHeight) / 2, textColor);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
