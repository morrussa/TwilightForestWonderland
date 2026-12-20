package dev.twilightwonderland.companion;

import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import dev.twilightwonderland.narrative.WonderlandBiomeWhispers;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Contextual dialogue, small-talk, ambient murmur, and non-combat mood engine for the
 * Zero-Hour White Rabbit. Inspired by TouhouLittleMaid's expressive chat bubbles and
 * HeartPact / TLM-Self-Talk's context-aware dialogue pools with anti-repeat memory.
 */
public final class CompanionDialogue {
    public static final int SMALL_TALK_POOL_SIZE = 4;
    public static final int ALICE_LORE_COUNT = 5;
    public static final int AMBIENT_GENERAL_HIGH_COUNT = 4;
    public static final int AMBIENT_GENERAL_LOW_COUNT = 4;

    private static final int RECENT_HISTORY_LIMIT = 5;
    private static final Map<UUID, Deque<String>> RECENT_KEYS = new WeakHashMap<>();
    private static final Map<UUID, Integer> ALICE_LORE_CURSOR = new WeakHashMap<>();

    public enum Mood {
        NEUTRAL(0xFFE8DCFF, "00:00"),
        HAPPY(0xFFFFD89B, "♪"),
        BLUSH(0xFFFFB5C8, "♡"),
        FLUSTERED(0xFFFF9FB0, "!?"),
        UNCANNY(0xFFC59BFF, "◈"),
        SLEEPY(0xFFB9C6E8, "zzZ");

        private final int accentColor;
        private final String glyph;

        Mood(int accentColor, String glyph) {
            this.accentColor = accentColor;
            this.glyph = glyph;
        }

        public int accentColor() {
            return accentColor;
        }

        public String glyph() {
            return glyph;
        }

        public static Mood byOrdinal(int ord) {
            Mood[] all = values();
            return ord >= 0 && ord < all.length ? all[ord] : NEUTRAL;
        }
    }

    public record Reply(Component line, Mood mood) {}

    public record TreatChoice(int inventorySlot, ItemStack stack) {}

    /** Infers the dialogue-box mood from a line's colour so text-only callers stay consistent. */
    public static Mood moodForSpeech(@Nullable Component speech) {
        if (speech == null) return Mood.NEUTRAL;
        var color = speech.getStyle().getColor();
        if (color == null) return Mood.NEUTRAL;
        int rgb = color.getValue();
        if (rgb == ChatFormatting.DARK_RED.getColor() || rgb == ChatFormatting.DARK_PURPLE.getColor()) {
            return Mood.UNCANNY;
        }
        if (rgb == ChatFormatting.LIGHT_PURPLE.getColor()) return Mood.BLUSH;
        if (rgb == ChatFormatting.AQUA.getColor() || rgb == ChatFormatting.GOLD.getColor()) return Mood.HAPPY;
        return Mood.NEUTRAL;
    }

    /**
     * Picks the best contextual greeting when opening the dialogue screen.
     */
    public static Reply greeting(ServerPlayer player, CompanionRecord rec, @Nullable WonderlandCompanion companion) {
        int tier = rec.covenantLevel();
        boolean lowSen = isLowSen(player);
        if (companion != null && companion.sleepyDoze()) {
            return new Reply(
                    Component.translatable("dialogue.twilight_wonderland.companion.wake_fake_sleep")
                            .withStyle(ChatFormatting.WHITE),
                    Mood.FLUSTERED);
        }
        Reply reunion = RabbitMemoryEvents.conversation(player, rec, true);
        if (reunion != null) return reunion;
        String key = (lowSen
                ? "dialogue.twilight_wonderland.companion.greet_low.lv"
                : "dialogue.twilight_wonderland.companion.greet_high.lv") + tier;
        Mood mood = lowSen ? Mood.UNCANNY : (tier >= 3 ? Mood.BLUSH : (tier >= 2 ? Mood.HAPPY : Mood.NEUTRAL));
        return new Reply(Component.translatable(key).withStyle(lowSen ? ChatFormatting.GRAY : ChatFormatting.WHITE), mood);
    }

    /**
     * Picks a biome-specific or progression-specific response for "Ask About This Place".
     */
    public static Reply askPlace(ServerPlayer player, CompanionRecord rec) {
        Holder<Biome> biomeHolder = player.serverLevel().getBiome(player.blockPosition());
        ResourceLocation biomeId = biomeHolder.unwrapKey().map(ResourceKey::location).orElse(null);
        Optional<WonderlandBiomeWhispers.Chapter> chapter = WonderlandBiomeWhispers.chapterForBiome(biomeId);
        if (chapter.isPresent()) {
            return new Reply(
                    Component.translatable("dialogue.twilight_wonderland.companion.ask_biome." + chapter.get().id())
                            .withStyle(ChatFormatting.WHITE),
                    isLowSen(player) ? Mood.UNCANNY : Mood.NEUTRAL);
        }
        int unlocked = Integer.bitCount(rec.progressMask());
        String stageKey;
        if (unlocked >= 6) {
            stageKey = "endgame";
        } else if (rec.covenantLevel() >= 2) {
            stageKey = "outer_god";
        } else if (unlocked >= 3) {
            stageKey = "midgame";
        } else {
            stageKey = "early";
        }
        return new Reply(
                Component.translatable("dialogue.twilight_wonderland.companion.ask_progress." + stageKey)
                        .withStyle(ChatFormatting.WHITE),
                unlocked >= 6 ? Mood.BLUSH : Mood.NEUTRAL);
    }

    /**
     * Picks a varied, context-aware small-talk response considering SEN, health, weather,
     * time of day, calibration tier, and recent dialogue history to prevent repetition.
     */
    public static Reply smallTalk(ServerPlayer player, CompanionRecord rec, @Nullable WonderlandCompanion companion) {
        Reply memory = RabbitMemoryEvents.conversation(player, rec, false);
        if (memory != null) return memory;
        ServerLevel level = player.serverLevel();
        boolean lowSen = isLowSen(player);
        int tier = rec.covenantLevel();
        boolean ownerLowHp = player.getHealth() <= player.getMaxHealth() * 0.45F;
        boolean raining = level.isRaining();
        boolean thundering = level.isThundering();
        long dayTime = level.getDayTime() % 24000L;
        boolean night = dayTime >= 13000L && dayTime <= 23000L;
        boolean seated = companion != null && companion.seated();

        List<String> candidates = buildSmallTalkCandidates(lowSen, tier, ownerLowHp, raining, thundering, night, seated);
        String chosen = selectNonRepeating(player.getUUID(), candidates, player.getRandom().nextInt(Math.max(1, candidates.size())));

        ChatFormatting style = lowSen ? ChatFormatting.GRAY : (tier >= 3 ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.WHITE);
        Mood mood = inferSmallTalkMood(chosen, lowSen, tier, ownerLowHp);
        return new Reply(Component.translatable(chosen).withStyle(style), mood);
    }

    public static List<String> buildSmallTalkCandidates(
            boolean lowSen,
            int tier,
            boolean ownerLowHp,
            boolean raining,
            boolean thundering,
            boolean night,
            boolean seated) {
        List<String> keys = new ArrayList<>();
        if (ownerLowHp) {
            keys.add("dialogue.twilight_wonderland.companion.chat.low_hp.0");
            keys.add("dialogue.twilight_wonderland.companion.chat.low_hp.1");
        }
        if (thundering || raining) {
            keys.add("dialogue.twilight_wonderland.companion.chat.rain.0");
            keys.add("dialogue.twilight_wonderland.companion.chat.rain.1");
        }
        if (night) {
            keys.add("dialogue.twilight_wonderland.companion.chat.night.0");
            keys.add("dialogue.twilight_wonderland.companion.chat.night.1");
        }
        if (seated) {
            keys.add("dialogue.twilight_wonderland.companion.chat.seated.0");
            keys.add("dialogue.twilight_wonderland.companion.chat.seated.1");
        }
        String poolPrefix = lowSen
                ? "dialogue.twilight_wonderland.companion.chat.low."
                : (tier >= 2
                ? "dialogue.twilight_wonderland.companion.chat.close."
                : "dialogue.twilight_wonderland.companion.chat.calm.");
        for (int i = 0; i < SMALL_TALK_POOL_SIZE; i++) {
            keys.add(poolPrefix + i);
        }
        return keys;
    }

    private static Mood inferSmallTalkMood(String key, boolean lowSen, int tier, boolean ownerLowHp) {
        if (key.contains(".low_hp.")) return Mood.FLUSTERED;
        if (key.contains(".seated.")) return Mood.SLEEPY;
        if (lowSen) return Mood.UNCANNY;
        if (key.contains(".close.") || tier >= 3) return Mood.BLUSH;
        return Mood.HAPPY;
    }

    /**
     * Cycles through deep lore lines about Alice, 00:00, and any Fairytale Folios
     * the player has already shown her, so every folio becomes a revisit-able memory.
     */
    public static Reply askAliceAndWatch(ServerPlayer player, CompanionRecord rec) {
        List<String> unlocked = buildAliceLoreKeys(
                rec.covenantLevel(), rec.archiveMask(), rec.reversedCount(),
                rec.pastRabbitMet(), rec.pastRabbitEmbodiedSeen(), rec.pastRabbitStrangledInVessel());
        int cursor = ALICE_LORE_CURSOR.getOrDefault(player.getUUID(), 0);
        String key = unlocked.get(Math.floorMod(cursor, unlocked.size()));
        ALICE_LORE_CURSOR.put(player.getUUID(), cursor + 1);

        boolean lowSen = isLowSen(player);
        boolean isFolioMemory = key.contains(".folio.");
        boolean isPastFracture = key.contains(".past_");
        Mood mood = (isFolioMemory || isPastFracture) ? Mood.UNCANNY : (rec.covenantLevel() >= 3 ? Mood.BLUSH : Mood.UNCANNY);
        ChatFormatting style = isPastFracture ? ChatFormatting.DARK_RED
                : (lowSen || isFolioMemory ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.WHITE);
        return new Reply(Component.translatable(key).withStyle(style), mood);
    }

    public static List<String> buildAliceLoreKeys(int tier, int archiveMask, int reversedCount) {
        return buildAliceLoreKeys(tier, archiveMask, reversedCount, false, false);
    }

    public static List<String> buildAliceLoreKeys(
            int tier, int archiveMask, int reversedCount, boolean pastRabbitMet, boolean pastRabbitEmbodiedSeen) {
        return buildAliceLoreKeys(tier, archiveMask, reversedCount, pastRabbitMet, pastRabbitEmbodiedSeen, false);
    }

    public static List<String> buildAliceLoreKeys(
            int tier, int archiveMask, int reversedCount,
            boolean pastRabbitMet, boolean pastRabbitEmbodiedSeen, boolean pastRabbitStrangledInVessel) {
        List<String> keys = new ArrayList<>();
        keys.add("dialogue.twilight_wonderland.companion.alice_lore.0");
        keys.add("dialogue.twilight_wonderland.companion.alice_lore.1");
        if (tier >= 1 || reversedCount >= 1) {
            keys.add("dialogue.twilight_wonderland.companion.alice_lore.2");
        }
        if (tier >= 2 || reversedCount >= 3) {
            keys.add("dialogue.twilight_wonderland.companion.alice_lore.3");
        }
        if (tier >= 3 || reversedCount >= 5) {
            keys.add("dialogue.twilight_wonderland.companion.alice_lore.4");
        }
        if (pastRabbitMet) {
            keys.add("dialogue.twilight_wonderland.companion.alice_lore.past_voice");
        }
        if (pastRabbitEmbodiedSeen) {
            keys.add("dialogue.twilight_wonderland.companion.alice_lore.past_embodied");
        }
        if (pastRabbitStrangledInVessel) {
            keys.add("dialogue.twilight_wonderland.companion.alice_lore.past_strangled");
        }
        for (WonderlandArchiveBooks.Folio folio : WonderlandArchiveBooks.Folio.values()) {
            if ((archiveMask & folio.bit()) != 0) {
                keys.add(folio.companionCommentKey());
            }
        }
        return keys;
    }

    /**
     * Picks an ambient overhead murmur for IDLE / GUIDE / STAY ticks, reacting to environment
     * without repeating the same sentence endlessly.
     */
    public static Component pickAmbientMurmur(ServerPlayer owner, WonderlandCompanion companion) {
        CompanionRecord rec = CompanionVessel.record(owner);
        if (rec.pastWatchSilencing()) {
            return Component.translatable("dialogue.twilight_wonderland.companion.past_watch_silence")
                    .withStyle(ChatFormatting.DARK_AQUA);
        }
        boolean lowSen = isLowSen(owner);
        boolean deepBond = rec.covenantLevel() >= 3;
        ServerLevel level = owner.serverLevel();

        List<String> candidates = new ArrayList<>();
        if (owner.getHealth() <= owner.getMaxHealth() * 0.45F) {
            candidates.add("dialogue.twilight_wonderland.companion.chat.low_hp.0");
        }
        if (level.isRaining()) {
            candidates.add("dialogue.twilight_wonderland.companion.chat.rain.0");
        }
        if (deepBond) {
            candidates.add(lowSen
                    ? "dialogue.twilight_wonderland.companion.murmur_covenant3_low"
                    : "dialogue.twilight_wonderland.companion.murmur_covenant3_high");
        }
        candidates.add(lowSen
                ? "dialogue.twilight_wonderland.companion.murmur_low"
                : "dialogue.twilight_wonderland.companion.murmur_high");
        String prefix = lowSen
                ? "dialogue.twilight_wonderland.companion.ambient.low."
                : "dialogue.twilight_wonderland.companion.ambient.high.";
        int count = lowSen ? AMBIENT_GENERAL_LOW_COUNT : AMBIENT_GENERAL_HIGH_COUNT;
        for (int i = 0; i < count; i++) {
            candidates.add(prefix + i);
        }

        String chosen = selectNonRepeating(owner.getUUID(), candidates, owner.getRandom().nextInt(candidates.size()));
        ChatFormatting color = deepBond && !lowSen ? ChatFormatting.LIGHT_PURPLE
                : (lowSen ? ChatFormatting.DARK_PURPLE : ChatFormatting.GRAY);
        return Component.translatable(chosen).withStyle(color);
    }

    /**
     * Finds the highest-priority treat in the player's hands or inventory for one-click feeding
     * inside the dialogue overlay.
     */
    public static Optional<TreatChoice> findBestTreat(ServerPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (CompanionSync.isCareItem(main)) {
            return Optional.of(new TreatChoice(player.getInventory().selected, main));
        }
        ItemStack off = player.getOffhandItem();
        if (CompanionSync.isCareItem(off)) {
            return Optional.of(new TreatChoice(-1, off));
        }
        TreatChoice fallback = null;
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            ItemStack stack = player.getInventory().items.get(i);
            if (!CompanionSync.isCareItem(stack)) continue;
            if (CompanionSync.isSpecialWonderlandTreat(stack)) {
                return Optional.of(new TreatChoice(i, stack));
            }
            if (fallback == null) {
                fallback = new TreatChoice(i, stack);
            }
        }
        return Optional.ofNullable(fallback);
    }

    public static String selectNonRepeating(UUID playerId, List<String> candidates, int seedOffset) {
        if (candidates.isEmpty()) return "dialogue.twilight_wonderland.companion.murmur_high";
        if (candidates.size() == 1) return candidates.get(0);
        Deque<String> recent = RECENT_KEYS.computeIfAbsent(playerId, unused -> new ArrayDeque<>());
        List<String> fresh = new ArrayList<>();
        for (String key : candidates) {
            if (!recent.contains(key)) {
                fresh.add(key);
            }
        }
        List<String> pool = fresh.isEmpty() ? candidates : fresh;
        String picked = pool.get(Math.floorMod(seedOffset, pool.size()));
        recent.remove(picked);
        recent.addLast(picked);
        while (recent.size() > RECENT_HISTORY_LIMIT) {
            recent.removeFirst();
        }
        return picked;
    }

    public static boolean isLowSen(ServerPlayer player) {
        return PlayerSen.get(player) <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
    }

    /** Reading time for a whisper strip line: ~65 ticks base, longer for prose, clamped to 4–10 seconds. */
    public static int whisperDurationTicks(@Nullable Component speech) {
        String plain = speech == null ? "" : speech.getString();
        return Math.max(80, Math.min(200, 65 + plain.length() * 2));
    }

    public static void clearHistory(UUID playerId) {
        RECENT_KEYS.remove(playerId);
        ALICE_LORE_CURSOR.remove(playerId);
    }

    private CompanionDialogue() {}
}
