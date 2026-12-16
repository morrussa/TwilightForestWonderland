package dev.twilightwonderland.companion;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import io.netty.buffer.Unpooled;
import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CompanionDialogueTest {
    @Test
    void dialoguePacketsRoundTripCleanly() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (CompanionNetwork.DialogueAction action : CompanionNetwork.DialogueAction.values()) {
                var req = new CompanionNetwork.DialogueRequestPacket(action);
                CompanionNetwork.DialogueRequestPacket.encode(req, buf);
                assertEquals(req, CompanionNetwork.DialogueRequestPacket.decode(buf));
                assertEquals(0, buf.readableBytes());
                buf.clear();
            }

            var open = new CompanionNetwork.OpenDialoguePacket(
                    42, true, false, true, false,
                    63, 4, 24, 30, 18,
                    34.5F, 40.0F,
                    "task.twilight_wonderland.companion.idle",
                    Component.literal("Golden Carrot"),
                    Component.translatable("dialogue.twilight_wonderland.companion.chat.close.0")
                            .withStyle(ChatFormatting.LIGHT_PURPLE),
                    (byte) CompanionDialogue.Mood.BLUSH.ordinal(),
                    true,
                    CompanionNetwork.DialogueSpeaker.WHITE_RABBIT,
                    CompanionNetwork.DialoguePresentation.COMPANION);
            CompanionNetwork.OpenDialoguePacket.encode(open, buf);
            var decoded = CompanionNetwork.OpenDialoguePacket.decode(buf);
            assertEquals(open, decoded);
            assertTrue(decoded.mayOpenScreen(), "Player-initiated conversation opens the dialogue screen");
            assertEquals(0, buf.readableBytes());

            buf.clear();
            var pastLine = CompanionNetwork.OpenDialoguePacket.whisper(
                    CompanionNetwork.DialogueSpeaker.PAST_RABBIT,
                    Component.translatable("message.twilight_wonderland.past_rabbit.trace_time")
                            .withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC),
                    (byte) CompanionDialogue.Mood.NEUTRAL.ordinal());
            CompanionNetwork.OpenDialoguePacket.encode(pastLine, buf);
            var decodedPast = CompanionNetwork.OpenDialoguePacket.decode(buf);
            assertEquals(pastLine, decodedPast);
            assertTrue(decodedPast.isNarration());
            assertEquals(CompanionNetwork.DialogueSpeaker.PAST_RABBIT, decodedPast.speaker());
            assertFalse(decodedPast.mayOpenScreen(), "Past Rabbit prose must never take over the screen");
            assertEquals(0, buf.readableBytes());

            buf.clear();
            var reading = CompanionNetwork.OpenDialoguePacket.readingRecord(
                    Component.literal("115 record"), (byte) CompanionDialogue.Mood.NEUTRAL.ordinal());
            CompanionNetwork.OpenDialoguePacket.encode(reading, buf);
            var decodedReading = CompanionNetwork.OpenDialoguePacket.decode(buf);
            assertTrue(decodedReading.isNarration());
            assertTrue(decodedReading.mayOpenScreen(), "Deliberate record reading opens the reading panel");
            assertEquals(CompanionNetwork.DialogueSpeaker.RECORD, decodedReading.speaker());
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }

    @Test
    void narrationSpeechMoodAndPacketFactoryStayConsistent() {
        assertEquals(CompanionDialogue.Mood.UNCANNY, CompanionDialogue.moodForSpeech(
                Component.literal("whisper").withStyle(ChatFormatting.DARK_RED)));
        assertEquals(CompanionDialogue.Mood.BLUSH, CompanionDialogue.moodForSpeech(
                Component.literal("blush").withStyle(ChatFormatting.LIGHT_PURPLE)));
        assertEquals(CompanionDialogue.Mood.HAPPY, CompanionDialogue.moodForSpeech(
                Component.literal("happy").withStyle(ChatFormatting.AQUA)));
        assertEquals(CompanionDialogue.Mood.NEUTRAL, CompanionDialogue.moodForSpeech(
                Component.literal("plain").withStyle(ChatFormatting.WHITE)));
        assertEquals(CompanionDialogue.Mood.NEUTRAL, CompanionDialogue.moodForSpeech(null));

        var inner = CompanionNetwork.OpenDialoguePacket.whisper(
                CompanionNetwork.DialogueSpeaker.INNER_VOICE,
                Component.literal("...you only meant to touch her."),
                (byte) CompanionDialogue.Mood.NEUTRAL.ordinal());
        assertTrue(inner.isNarration());
        assertEquals(CompanionNetwork.DialoguePresentation.NARRATION, inner.presentation());
        assertEquals(CompanionNetwork.DialogueSpeaker.INNER_VOICE, inner.speaker());
        assertEquals(-1, inner.entityId());
        assertFalse(inner.manifested());
        assertFalse(inner.canSummon());
        assertFalse(inner.openIfClosed());
        assertFalse(inner.mayOpenScreen(), "Unsolicited inner voice must stay non-modal");

        // Even a mislabelled narration packet with openIfClosed=true stays non-modal unless it is a record reading.
        var mislabelled = CompanionNetwork.OpenDialoguePacket.narration(
                CompanionNetwork.DialogueSpeaker.PAST_RABBIT,
                Component.literal("prose"), (byte) CompanionDialogue.Mood.NEUTRAL.ordinal(), true);
        assertFalse(mislabelled.mayOpenScreen(), "Only conversations and record readings may take over the screen");

        var advanced = inner.withSpeech(Component.literal("next"),
                (byte) CompanionDialogue.Mood.UNCANNY.ordinal());
        assertEquals(CompanionNetwork.DialogueSpeaker.INNER_VOICE, advanced.speaker());
        assertEquals("next", advanced.speech().getString());
        assertEquals((byte) CompanionDialogue.Mood.UNCANNY.ordinal(), advanced.moodOrdinal());
    }

    @Test
    void smallTalkCandidatesAdaptToContextAndAvoidImmediateRepeats() {
        List<String> rainyHurt = CompanionDialogue.buildSmallTalkCandidates(
                false, 2, true, true, false, true, true);
        assertTrue(rainyHurt.contains("dialogue.twilight_wonderland.companion.chat.low_hp.0"));
        assertTrue(rainyHurt.contains("dialogue.twilight_wonderland.companion.chat.rain.0"));
        assertTrue(rainyHurt.contains("dialogue.twilight_wonderland.companion.chat.night.0"));
        assertTrue(rainyHurt.contains("dialogue.twilight_wonderland.companion.chat.seated.0"));
        assertTrue(rainyHurt.contains("dialogue.twilight_wonderland.companion.chat.close.0"));

        List<String> lowSenPool = CompanionDialogue.buildSmallTalkCandidates(
                true, 0, false, false, false, false, false);
        assertTrue(lowSenPool.contains("dialogue.twilight_wonderland.companion.chat.low.0"));
        assertFalse(lowSenPool.contains("dialogue.twilight_wonderland.companion.chat.rain.0"));

        UUID id = UUID.randomUUID();
        List<String> pool = List.of("a", "b", "c", "d");
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 4; i++) {
            seen.add(CompanionDialogue.selectNonRepeating(id, pool, 0));
        }
        assertEquals(Set.of("a", "b", "c", "d"), seen, "Anti-repeat selector must cycle through fresh lines");
        CompanionDialogue.clearHistory(id);
    }

    @Test
    void aliceLoreKeysScaleWithCalibrationAndLoggedFolios() {
        List<String> base = CompanionDialogue.buildAliceLoreKeys(0, 0, 0);
        assertEquals(2, base.size());

        int mask = WonderlandArchiveBooks.Folio.RABBIT_HOLE.bit()
                | WonderlandArchiveBooks.Folio.GOING_TO_ALICE.bit();
        List<String> deep = CompanionDialogue.buildAliceLoreKeys(3, mask, 5);
        assertEquals(CompanionDialogue.ALICE_LORE_COUNT + 2, deep.size());
        assertTrue(deep.contains(WonderlandArchiveBooks.Folio.RABBIT_HOLE.companionCommentKey()));
        assertTrue(deep.contains(WonderlandArchiveBooks.Folio.GOING_TO_ALICE.companionCommentKey()));
    }

    @Test
    void allNewDialoguePoolKeysExistInBothLocalizations() throws Exception {
        JsonObject zh = readJson("/assets/twilight_wonderland/lang/zh_cn.json");
        JsonObject en = readJson("/assets/twilight_wonderland/lang/en_us.json");

        List<String> allSmallTalk = CompanionDialogue.buildSmallTalkCandidates(false, 0, true, true, true, true, true);
        allSmallTalk.addAll(CompanionDialogue.buildSmallTalkCandidates(false, 3, false, false, false, false, false));
        allSmallTalk.addAll(CompanionDialogue.buildSmallTalkCandidates(true, 0, false, false, false, false, false));
        for (String key : allSmallTalk) {
            assertTrue(zh.has(key), "Missing zh_cn key: " + key);
            assertTrue(en.has(key), "Missing en_us key: " + key);
        }

        for (String key : CompanionDialogue.buildAliceLoreKeys(3, WonderlandArchiveBooks.ALL_FOLIOS_MASK, 6)) {
            assertTrue(zh.has(key), "Missing zh_cn alice lore key: " + key);
            assertTrue(en.has(key), "Missing en_us alice lore key: " + key);
        }

        for (int i = 0; i < CompanionDialogue.AMBIENT_GENERAL_HIGH_COUNT; i++) {
            String key = "dialogue.twilight_wonderland.companion.ambient.high." + i;
            assertTrue(zh.has(key), "Missing zh_cn ambient high key: " + key);
            assertTrue(en.has(key), "Missing en_us ambient high key: " + key);
        }
        for (int i = 0; i < CompanionDialogue.AMBIENT_GENERAL_LOW_COUNT; i++) {
            String key = "dialogue.twilight_wonderland.companion.ambient.low." + i;
            assertTrue(zh.has(key), "Missing zh_cn ambient low key: " + key);
            assertTrue(en.has(key), "Missing en_us ambient low key: " + key);
        }
    }

    private static JsonObject readJson(String resourcePath) throws Exception {
        try (var reader = new InputStreamReader(
                Objects.requireNonNull(CompanionDialogueTest.class.getResourceAsStream(resourcePath),
                        "Missing resource: " + resourcePath),
                StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
