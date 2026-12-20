package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.guillotine.GuillotineCinematicClient;
import dev.twilightwonderland.client.item.DealerScene;
import dev.twilightwonderland.client.lake.PastRabbitStrangleCinematicClient;
import dev.twilightwonderland.client.lich.LichGrabCinematicClient;
import dev.twilightwonderland.companion.CompanionDialogue;
import dev.twilightwonderland.companion.CompanionNetwork.DialogueSpeaker;
import dev.twilightwonderland.companion.CompanionNetwork.WhisperSpeaker;
import dev.twilightwonderland.companion.RabbitMemory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * Screen-anchored whisper strip for bodyless voices (watch whispers, Past Rabbit prose, inner voice, record).
 * Live speakers keep their original in-world overhead bubbles ({@link RabbitSpeechBubbles}); anything
 * without a body in the world uses this one fixed, non-interactive slot above the hotbar instead of a
 * modal dialogue box. It never opens a screen, never captures input, and yields to cutscenes so
 * performances stay unobstructed.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class RabbitWhisperHud {
    private static final int MAX_WIDTH = 320;
    private static final int MAX_LINES = 5;
    private static final int FADE_IN_TICKS = 4;
    private static final int FADE_OUT_TICKS = 10;
    private static final int HOTBAR_CLEARANCE = 58;

    @Nullable private static Line current;

    private record Line(WhisperSpeaker speaker, String text, int moodOrdinal, int totalTicks, int remainingTicks) {}

    /** Client-side presentation of a narration line (watch whisper, Past Rabbit prose, inner voice, record). */
    public static void receiveNarration(DialogueSpeaker speaker, Component text, byte moodOrdinal) {
        if (text == null || text.getString().isBlank()) return;
        WhisperSpeaker mapped = switch (speaker) {
            case WHITE_RABBIT -> WhisperSpeaker.WATCH;
            case PAST_RABBIT -> WhisperSpeaker.PAST_RABBIT;
            case INNER_VOICE -> WhisperSpeaker.INNER_VOICE;
            case RECORD -> WhisperSpeaker.RECORD;
        };
        show(mapped, text.getString(), moodOrdinal, CompanionDialogue.whisperDurationTicks(text));
    }

    /** Local (client-only) narration line, e.g. pressing Talk while the watch is hollow. */
    public static void showLocal(DialogueSpeaker speaker, Component text) {
        receiveNarration(speaker, text, (byte) CompanionDialogue.moodForSpeech(text).ordinal());
    }

    public static void receive(int entityId, UUID entityUuid, WhisperSpeaker speaker, Component text,
                               int durationTicks, boolean actionBarFallback) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || text == null) return;
        if (!actionBarFallback && (speaker == WhisperSpeaker.WATCH || speaker == WhisperSpeaker.COMPANION
                || speaker == WhisperSpeaker.MESSENGER) && RabbitMemory.silentDimension(mc.level.dimension().location())) return;
        if (speaker == WhisperSpeaker.WATCH && text.getContents() instanceof TranslatableContents tr
                && RabbitMemory.isCoverLine(tr.getKey())) RabbitCoverGesture.start(player);
        if (actionBarFallback) {
            // Tactical order receipts stay vanilla action-bar feedback, not character voice.
            player.displayClientMessage(text, true);
            return;
        }
        if ((speaker == WhisperSpeaker.COMPANION || speaker == WhisperSpeaker.WATCH)
                && RabbitDialogueScreen.offerWhisperToOpenScreen(text)) {
            return;
        }
        if (speaker == WhisperSpeaker.COMPANION || speaker == WhisperSpeaker.MESSENGER) {
            // A speaker who is actually standing in the world keeps her in-world overhead bubble.
            RabbitSpeechBubbles.add(entityId, entityUuid, text, durationTicks);
            return;
        }
        // Bodyless voices have no anchor in the world: use the fixed strip instead of a floating bubble.
        show(speaker, text.getString(), CompanionDialogue.moodForSpeech(text).ordinal(), durationTicks);
    }

    private static void show(WhisperSpeaker speaker, String plain, int moodOrdinal, int durationTicks) {
        if (plain.isBlank()) return;
        int duration = Mth.clamp(durationTicks, 40, 200);
        current = new Line(speaker, plain, moodOrdinal, duration, duration);
    }

    public static void clear() {
        current = null;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Line line = current;
        if (line == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || cinematicLocked()
                || line.speaker() == WhisperSpeaker.WATCH && RabbitMemory.silentDimension(mc.level.dimension().location())) {
            // Never leave a stale line floating over a logout or a cutscene.
            current = null;
            return;
        }
        // Hold while any menu/dialogue panel (e.g. the record reading panel) is open instead of
        // expiring unseen; opening the dialogue screen explicitly clears the strip instead.
        if (mc.screen != null || mc.getOverlay() != null) return;
        if (mc.options.hideGui || PocketWatchCommandWheel.showsWheel(mc) || PocketWatchDragHandler.isDragging()) {
            return;
        }
        int remaining = line.remainingTicks() - 1;
        current = remaining <= 0 ? null
                : new Line(line.speaker(), line.text(), line.moodOrdinal(), line.totalTicks(), remaining);
    }

    @SubscribeEvent
    public static void onRenderHud(RenderGuiEvent.Post event) {
        Line line = current;
        if (line == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (mc.screen != null || mc.getOverlay() != null || mc.options.hideGui || cinematicLocked()) return;
        if (PocketWatchCommandWheel.showsWheel(mc) || PocketWatchDragHandler.isDragging()) return;

        GuiGraphics graphics = event.getGuiGraphics();
        Font font = mc.font;
        int maxW = Math.min(MAX_WIDTH, graphics.guiWidth() - 40);
        if (maxW < 80) return;

        Tone tone = Tone.of(line.speaker(), line.moodOrdinal());
        MutableComponent styled = Component.literal(line.text());
        if (tone.italic) styled = styled.withStyle(ChatFormatting.ITALIC);
        List<FormattedCharSequence> wrapped = font.split(styled, maxW - 16);
        if (wrapped.isEmpty()) return;
        int shownLines = Math.min(MAX_LINES, wrapped.size());

        Component label = Component.translatable(labelKey(line.speaker()));
        int contentW = font.width(label);
        for (int i = 0; i < shownLines; i++) {
            contentW = Math.max(contentW, font.width(wrapped.get(i)));
        }
        int boxW = Mth.clamp(contentW + 20, 132, maxW);
        int lineHeight = font.lineHeight + 1;
        int boxH = 5 + font.lineHeight + 4 + shownLines * lineHeight + 4;
        int left = (graphics.guiWidth() - boxW) / 2;
        int bottom = graphics.guiHeight() - HOTBAR_CLEARANCE;
        int top = bottom - boxH;

        int age = line.totalTicks() - line.remainingTicks();
        float alpha = Math.min(1.0F, Math.min(
                (age + 1) / (float) FADE_IN_TICKS,
                (line.remainingTicks() + 1) / (float) FADE_OUT_TICKS));

        graphics.fill(left - 1, top - 1, left + boxW + 1, bottom + 1, scaleAlpha(0xE00A0710, alpha));
        graphics.fill(left, top, left + boxW, bottom, scaleAlpha(tone.fill, alpha));
        graphics.fill(left, top, left + boxW, top + 1, scaleAlpha(tone.accent, alpha));
        graphics.fill(left, bottom - 1, left + boxW, bottom, scaleAlpha(tone.frame, alpha));
        graphics.fill(left, top, left + 2, bottom, scaleAlpha(tone.accent, alpha));

        int textLeft = left + 10;
        graphics.drawString(font, label, textLeft, top + 5, scaleAlpha(tone.accent, alpha), false);
        graphics.fill(textLeft, top + 6 + font.lineHeight, left + boxW - 8, top + 7 + font.lineHeight,
                scaleAlpha(tone.rule, alpha));

        int y = top + 9 + font.lineHeight;
        int textColor = scaleAlpha(tone.text, alpha);
        for (int i = 0; i < shownLines; i++) {
            graphics.drawString(font, wrapped.get(i), textLeft, y, textColor, true);
            y += lineHeight;
        }
    }

    private static String labelKey(WhisperSpeaker speaker) {
        return switch (speaker) {
            case COMPANION -> "gui.twilight_wonderland.dialogue.speaker.live";
            case MESSENGER -> "gui.twilight_wonderland.whisper.speaker.messenger";
            case WATCH -> "gui.twilight_wonderland.dialogue.speaker.watch";
            case PAST_RABBIT -> "gui.twilight_wonderland.dialogue.speaker.past_rabbit";
            case INNER_VOICE -> "gui.twilight_wonderland.dialogue.speaker.inner_voice";
            case RECORD -> "gui.twilight_wonderland.dialogue.speaker.record";
        };
    }

    private static boolean cinematicLocked() {
        return GuillotineCinematicClient.isLockingInput() || RabbitHugCinematicClient.isLockingInput()
                || PastRabbitStrangleCinematicClient.isLockingInput() || LichGrabCinematicClient.isLockingInput()
                || DealerScene.isAwakening();
    }

    private static int scaleAlpha(int argb, float factor) {
        int a = Mth.clamp(Math.round(((argb >>> 24) & 255) * factor), 0, 255);
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private enum Tone {
        COMPANION(0xFFC5A467, 0xD9141020, 0xFFF4ECDC, 0xFF564739, 0x80564739, false),
        WATCH(0xFFB0A6C4, 0xD9141020, 0xFFF4ECDC, 0xFF564739, 0x80564739, false),
        MESSENGER(0xFFE8DCFF, 0xD9141020, 0xFFF4ECDC, 0xFF564739, 0x80564739, false),
        PAST_RABBIT(0xFF7FBFC4, 0xD90B1418, 0xFFE6F2EF, 0xFF3D646A, 0x803D646A, true),
        INNER_VOICE(0xFFB0A6C4, 0xD9120F1C, 0xFFE9E2F2, 0xFF4A4169, 0x804A4169, true),
        RECORD(0xFF7FBFC4, 0xD90B1418, 0xFFE6F2EF, 0xFF3D646A, 0x803D646A, true),
        UNCANNY(0xFFB83A4E, 0xE0140509, 0xFFF2D6DA, 0xFF6B1E2E, 0x806B1E2E, true);

        final int accent;
        final int fill;
        final int text;
        final int frame;
        final int rule;
        final boolean italic;

        Tone(int accent, int fill, int text, int frame, int rule, boolean italic) {
            this.accent = accent;
            this.fill = fill;
            this.text = text;
            this.frame = frame;
            this.rule = rule;
            this.italic = italic;
        }

        static Tone of(WhisperSpeaker speaker, int moodOrdinal) {
            if (CompanionDialogue.Mood.byOrdinal(moodOrdinal) == CompanionDialogue.Mood.UNCANNY) {
                return UNCANNY;
            }
            return switch (speaker) {
                case COMPANION -> COMPANION;
                case MESSENGER -> MESSENGER;
                case WATCH -> WATCH;
                case PAST_RABBIT -> PAST_RABBIT;
                case INNER_VOICE -> INNER_VOICE;
                case RECORD -> RECORD;
            };
        }
    }

    private RabbitWhisperHud() {}
}
