package dev.twilightwonderland.narrative;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.isolation.ForkLevel;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.world.registration.TFGenerationSettings;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Environmental dark-fairytale whispers when a player steps into major Twilight Forest regions.
 * High SEN (> threshold) perceives the painted Carrollian stage; Low SEN (<= threshold) perceives
 * the peeling Black-Souls / Cthulhu / Alice truth underneath. Each chapter triggers once per SEN
 * polarity per player, with anti-spam spacing.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class WonderlandBiomeWhispers {
    private static final String HIGH_MASK_TAG = "whisperHighMask";
    private static final String LOW_MASK_TAG = "whisperLowMask";
    private static final int MIN_GAP_TICKS = 300;
    private static final Map<ServerPlayer, Long> NEXT_ALLOWED_TICK = new WeakHashMap<>();

    public enum Chapter {
        RIVERBANK("riverbank", false),
        SPORE_WOODS("spore_woods", false),
        PAINTED_GARDEN("painted_garden", false),
        TEA_WOODS("tea_woods", false),
        BOILING_KITCHEN("boiling_kitchen", false),
        NAMELESS_WOODS("nameless_woods", true),
        WINTERBELL_MIRROR("winterbell_mirror", true),
        BRIAR_COURT("briar_court", false),
        WHITE_CASTLE("white_castle", true);

        private final String id;
        private final boolean companionReacts;

        Chapter(String id, boolean companionReacts) {
            this.id = id;
            this.companionReacts = companionReacts;
        }

        public String id() {
            return id;
        }

        public int bit() {
            return 1 << ordinal();
        }

        public boolean companionReacts() {
            return companionReacts;
        }

        public String highKey() {
            return "whisper.twilight_wonderland.biome." + id + ".high";
        }

        public String lowKey() {
            return "whisper.twilight_wonderland.biome." + id + ".low";
        }

        public String companionAsideKey() {
            return "dialogue.twilight_wonderland.companion.biome." + id;
        }
    }

    private static final Map<ResourceLocation, Chapter> BIOME_CHAPTERS = Map.ofEntries(
            entry("stream", Chapter.RIVERBANK),
            entry("lake", Chapter.RIVERBANK),
            entry("mushroom_forest", Chapter.SPORE_WOODS),
            entry("dense_mushroom_forest", Chapter.SPORE_WOODS),
            entry("enchanted_forest", Chapter.PAINTED_GARDEN),
            entry("spooky_forest", Chapter.TEA_WOODS),
            entry("swamp", Chapter.BOILING_KITCHEN),
            entry("fire_swamp", Chapter.BOILING_KITCHEN),
            entry("dark_forest", Chapter.NAMELESS_WOODS),
            entry("dark_forest_center", Chapter.NAMELESS_WOODS),
            entry("snowy_forest", Chapter.WINTERBELL_MIRROR),
            entry("glacier", Chapter.WINTERBELL_MIRROR),
            entry("highlands", Chapter.BRIAR_COURT),
            entry("thornlands", Chapter.BRIAR_COURT),
            entry("final_plateau", Chapter.WHITE_CASTLE)
    );

    private static Map.Entry<ResourceLocation, Chapter> entry(String path, Chapter chapter) {
        return Map.entry(new ResourceLocation("twilightforest", path), chapter);
    }

    public static Optional<Chapter> chapterForBiome(@Nullable ResourceLocation biomeId) {
        if (biomeId == null) return Optional.empty();
        return Optional.ofNullable(BIOME_CHAPTERS.get(biomeId));
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END
                || !(event.player instanceof ServerPlayer player)
                || player instanceof FakePlayer) {
            return;
        }
        if (player.tickCount % 40 != 15 || !WonderlandConfig.NARRATIVE_BIOME_WHISPERS.get()) {
            return;
        }
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        if (!player.serverLevel().dimension().equals(TFGenerationSettings.DIMENSION_KEY)
                && !(player.serverLevel() instanceof ForkLevel)) {
            return;
        }

        Holder<Biome> biomeHolder = player.serverLevel().getBiome(player.blockPosition());
        ResourceLocation biomeId = biomeHolder.unwrapKey().map(ResourceKey::location).orElse(null);
        Optional<Chapter> chapterOpt = chapterForBiome(biomeId);
        if (chapterOpt.isEmpty()) return;

        Chapter chapter = chapterOpt.get();
        boolean lowSen = PlayerSen.get(player) <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
        long now = player.serverLevel().getGameTime();
        long nextAllowed = NEXT_ALLOWED_TICK.getOrDefault(player, 0L);
        if (chapter != Chapter.WHITE_CASTLE && now < nextAllowed) {
            return;
        }

        if (markSeenAndCheckNew(player, chapter, lowSen)) {
            NEXT_ALLOWED_TICK.put(player, now + MIN_GAP_TICKS);
            deliverWhisper(player, chapter, lowSen);
        }
    }

    public static boolean markSeenAndCheckNew(ServerPlayer player, Chapter chapter, boolean lowSen) {
        CompoundTag root = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        String key = lowSen ? LOW_MASK_TAG : HIGH_MASK_TAG;
        int mask = root.getInt(key);
        if ((mask & chapter.bit()) != 0) {
            return false;
        }
        root.putInt(key, mask | chapter.bit());
        player.getPersistentData().put(TwilightWonderland.MOD_ID, root);
        return true;
    }

    private static void deliverWhisper(ServerPlayer player, Chapter chapter, boolean lowSen) {
        if (lowSen) {
            ChatFormatting color = chapter == Chapter.WHITE_CASTLE
                    ? ChatFormatting.DARK_RED
                    : ChatFormatting.DARK_PURPLE;
            player.sendSystemMessage(Component.translatable(chapter.lowKey())
                    .withStyle(color, ChatFormatting.ITALIC));
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.AMBIENT, 0.65F, 0.55F);
        } else {
            player.displayClientMessage(Component.translatable(chapter.highKey())
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
            player.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.AMBIENT, 0.5F, 0.9F);
        }

        if (chapter.companionReacts()) {
            WonderlandCompanion companion = CompanionVessel.active(player);
            if (companion != null && companion.distanceToSqr(player) <= 14 * 14) {
                companion.gestureTalk(60);
                player.sendSystemMessage(Component.translatable("entity.twilight_wonderland.alice_companion")
                        .withStyle(ChatFormatting.LIGHT_PURPLE)
                        .append(Component.literal("：").withStyle(ChatFormatting.GRAY))
                        .append(Component.translatable(chapter.companionAsideKey())
                                .withStyle(ChatFormatting.WHITE)));
            }
        }
    }

    private WonderlandBiomeWhispers() {}
}
