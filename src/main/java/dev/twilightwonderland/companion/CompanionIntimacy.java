package dev.twilightwonderland.companion;

import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import dev.twilightwonderland.narrative.WonderlandBiomeWhispers;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/**
 * Handles the Zero-Hour White Rabbit's 4-stage Covenant relationship progression,
 * full-HP tea-sweets feeding, Fairytale Archive folio commentary, mastermind hints,
 * and EULA-safe Black-Souls-inspired gothic intimacy scenes.
 */
public final class CompanionIntimacy {
    private static final ResourceLocation TF_EXPERIMENT_115 = new ResourceLocation("twilightforest", "experiment_115");
    private static final ResourceLocation TF_MAZE_WAFER = new ResourceLocation("twilightforest", "maze_wafer");

    private static final int FEED_COOLDOWN_TICKS = 100;
    private static final int INTIMACY_COOLDOWN_TICKS = 900;
    private static final int WHISPER_HINT_COOLDOWN_TICKS = 3600;

    private static final Map<ServerPlayer, Long> NEXT_FEED_TICK = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> NEXT_INTIMACY_TICK = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> NEXT_SATCHEL_HINT_TICK = new WeakHashMap<>();

    public static String covenantTitleKey(int level) {
        return "covenant.twilight_wonderland.tier." + Math.max(0, Math.min(3, level));
    }

    public static boolean isCareItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.is(WonderlandItems.EAT_ME.get())
                || stack.is(WonderlandItems.DRINK_ME.get())
                || stack.is(Items.SUGAR)
                || stack.is(Items.GOLDEN_CARROT)
                || stack.is(Items.COOKIE)
                || stack.is(Items.PUMPKIN_PIE)
                || stack.is(Items.HONEY_BOTTLE)
                || stack.is(Items.SWEET_BERRIES)) {
            return true;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return TF_EXPERIMENT_115.equals(id) || TF_MAZE_WAFER.equals(id);
    }

    private static boolean isSpecialWonderlandTreat(ItemStack stack) {
        if (stack.is(WonderlandItems.EAT_ME.get())
                || stack.is(WonderlandItems.DRINK_ME.get())
                || stack.is(Items.GOLDEN_CARROT)) {
            return true;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return TF_EXPERIMENT_115.equals(id);
    }

    private static boolean returnsGlassBottle(ItemStack stack) {
        return stack.is(WonderlandItems.DRINK_ME.get()) || stack.is(Items.HONEY_BOTTLE);
    }

    public static void feedCareItem(ServerPlayer player, WonderlandCompanion companion, ItemStack held) {
        CompanionRecord rec = CompanionVessel.record(player);
        boolean needsHeal = companion.getHealth() < companion.getMaxHealth();
        long now = player.serverLevel().getGameTime();

        if (!needsHeal) {
            long nextFeed = NEXT_FEED_TICK.getOrDefault(player, 0L);
            if (now < nextFeed) {
                companion.gestureTalk(30);
                player.displayClientMessage(Component.translatable("message.twilight_wonderland.companion_savoring")
                        .withStyle(ChatFormatting.LIGHT_PURPLE), true);
                return;
            }
        }

        boolean bottleReturn = returnsGlassBottle(held);
        boolean drinkMe = held.is(WonderlandItems.DRINK_ME.get());
        int bondGain = isSpecialWonderlandTreat(held) ? 6 : 4;

        if (!player.getAbilities().instabuild) {
            held.shrink(1);
            if (bottleReturn) {
                ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
                if (!player.getInventory().add(bottle)) {
                    player.drop(bottle, false);
                }
            }
        }

        NEXT_FEED_TICK.put(player, now + FEED_COOLDOWN_TICKS);
        if (needsHeal) {
            companion.heal(10.0F);
            rec.setHealth(companion.getHealth());
        }
        int newTier = rec.addBond(bondGain);
        CompanionVessel.saveRecord(player);

        companion.gestureTalk(50);
        if (companion.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.HEART,
                    companion.getX(), companion.getY() + 1.45, companion.getZ(),
                    4 + rec.covenantLevel() * 2, 0.25, 0.22, 0.25, 0.02);
        }
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.65F, 1.45F);

        if (needsHeal) {
            player.displayClientMessage(Component.translatable(
                    "message.twilight_wonderland.companion_healed",
                    (int) Math.ceil(companion.getHealth()), (int) companion.getMaxHealth())
                    .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        } else {
            String lineKey = drinkMe
                    ? "dialogue.twilight_wonderland.companion.feed.drink_me"
                    : "dialogue.twilight_wonderland.companion.feed.lv" + rec.covenantLevel();
            sendRabbitLine(player, Component.translatable(lineKey).withStyle(ChatFormatting.WHITE));
        }

        if (newTier > 0) {
            announceCovenantRankUp(player, companion, newTier);
        }
    }

    public static void presentFolio(
            ServerPlayer player, WonderlandCompanion companion, WonderlandArchiveBooks.Folio folio) {
        CompanionRecord rec = CompanionVessel.record(player);
        boolean newlyArchived = rec.recordFolio(folio);
        int newTier = newlyArchived ? rec.addBond(12) : -1;
        CompanionVessel.saveRecord(player);

        companion.gestureTalk(90);
        player.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.85F, 0.95F);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.7F, 1.2F);
        if (companion.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.ENCHANT,
                    companion.getX(), companion.getY() + 1.25, companion.getZ(),
                    18, 0.35, 0.4, 0.35, 0.08);
        }

        if (newlyArchived) {
            player.displayClientMessage(Component.translatable(
                    "message.twilight_wonderland.archive_recorded",
                    Component.translatable(folio.titleKey()),
                    rec.archiveCount(),
                    WonderlandArchiveBooks.Folio.values().length)
                    .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        }

        sendRabbitLine(player, Component.translatable(folio.companionCommentKey()).withStyle(ChatFormatting.WHITE));

        if (newTier > 0) {
            announceCovenantRankUp(player, companion, newTier);
        }

        if (newlyArchived && rec.archiveCount() == WonderlandArchiveBooks.Folio.values().length) {
            int finalTier = rec.addBond(25);
            CompanionVessel.saveRecord(player);
            if (finalTier > 0) {
                announceCovenantRankUp(player, companion, finalTier);
            }
            PlayerSen.set(player, PlayerSen.get(player) + 20);
            player.heal(8.0F);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.85F, 1.1F);
            sendRabbitLine(player, Component.translatable("dialogue.twilight_wonderland.companion.archive_complete")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
    }

    public static void announceCovenantRankUp(
            ServerPlayer player, @Nullable WonderlandCompanion companion, int newTier) {
        if (companion != null) {
            companion.gestureTalk(70);
        }
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 1.35F);
        player.sendSystemMessage(Component.translatable(
                "message.twilight_wonderland.covenant_rank_up",
                Component.translatable(covenantTitleKey(newTier)))
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        sendRabbitLine(player, Component.translatable("dialogue.twilight_wonderland.companion.rank_up.lv" + newTier)
                .withStyle(ChatFormatting.WHITE));
        // Reset satchel hint cooldown so next right-click surfaces the new intimacy tier
        NEXT_SATCHEL_HINT_TICK.remove(player);
    }

    public static void maybeSendSatchelWhisperHint(ServerPlayer player) {
        if (!WonderlandConfig.COMPANION_INTIMACY_ENABLED.get()) return;
        long now = player.serverLevel().getGameTime();
        if (now < NEXT_SATCHEL_HINT_TICK.getOrDefault(player, 0L)) return;
        NEXT_SATCHEL_HINT_TICK.put(player, now + WHISPER_HINT_COOLDOWN_TICKS);

        CompanionRecord rec = CompanionVessel.record(player);
        Component prompt = Component.translatable(
                "dialogue.twilight_wonderland.companion.satchel_whisper_link",
                Component.translatable(covenantTitleKey(rec.covenantLevel())))
                .withStyle(Style.EMPTY
                        .withColor(ChatFormatting.LIGHT_PURPLE)
                        .withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wonderland watch talk"))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                Component.translatable("dialogue.twilight_wonderland.companion.satchel_whisper_hover"))));
        player.sendSystemMessage(prompt);
    }

    public static void openDialogueMenu(ServerPlayer player, @Nullable WonderlandCompanion companion) {
        SevenCursesWatch.refreshProgressMask(player);
        CompanionRecord rec = CompanionVessel.record(player);
        int tier = rec.covenantLevel();
        boolean lowSen = PlayerSen.get(player) <= WonderlandConfig.LOW_SEN_THRESHOLD.get();

        if (companion != null) {
            companion.gestureTalk(75);
        }
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.65F, 1.15F);

        player.sendSystemMessage(Component.translatable(
                "dialogue.twilight_wonderland.companion.menu_header",
                Component.translatable(covenantTitleKey(tier)),
                rec.bond(),
                CompanionRecord.MAX_BOND,
                rec.archiveCount(),
                WonderlandArchiveBooks.Folio.values().length)
                .withStyle(ChatFormatting.GOLD));

        String greetKey = lowSen
                ? "dialogue.twilight_wonderland.companion.greet_low.lv" + tier
                : "dialogue.twilight_wonderland.companion.greet_high.lv" + tier;
        sendRabbitLine(player, Component.translatable(greetKey).withStyle(ChatFormatting.WHITE));

        Component loreChoice = Component.translatable("dialogue.twilight_wonderland.companion.choice_lore")
                .withStyle(Style.EMPTY
                        .withColor(ChatFormatting.AQUA)
                        .withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wonderland watch lore"))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                Component.translatable("dialogue.twilight_wonderland.companion.choice_lore_hover"))));

        MutableComponent line = Component.literal("  ").append(loreChoice);

        if (WonderlandConfig.COMPANION_INTIMACY_ENABLED.get()) {
            Component intimacyChoice;
            if (tier <= 0) {
                intimacyChoice = Component.translatable("dialogue.twilight_wonderland.companion.choice_intimacy.lv0")
                        .withStyle(Style.EMPTY
                                .withColor(ChatFormatting.DARK_GRAY)
                                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                        Component.translatable("dialogue.twilight_wonderland.companion.choice_intimacy.lv0_hover"))));
            } else {
                ChatFormatting color = tier >= 3 ? ChatFormatting.RED : ChatFormatting.LIGHT_PURPLE;
                intimacyChoice = Component.translatable("dialogue.twilight_wonderland.companion.choice_intimacy.lv" + tier)
                        .withStyle(Style.EMPTY
                                .withColor(color)
                                .withUnderlined(true)
                                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wonderland watch intimacy"))
                                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                        Component.translatable("dialogue.twilight_wonderland.companion.choice_intimacy_hover"))));
            }
            line = line.append(Component.literal("    ")).append(intimacyChoice);
        }

        if (rec.futureIncidentSeen() && WonderlandConfig.FUTURE_LEAK_ENABLED.get()) {
            Component futureChoice = Component.translatable("dialogue.twilight_wonderland.companion.choice_revisit_future")
                    .withStyle(Style.EMPTY
                            .withColor(ChatFormatting.GRAY)
                            .withUnderlined(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wonderland watch future_menu"))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                    Component.translatable("dialogue.twilight_wonderland.companion.choice_seal_hover"))));
            line = line.append(Component.literal("    ")).append(futureChoice);
        }

        player.sendSystemMessage(line);
    }

    public static boolean askWonderlandLore(ServerPlayer player) {
        SevenCursesWatch.refreshProgressMask(player);
        CompanionRecord rec = CompanionVessel.record(player);
        WonderlandCompanion companion = CompanionVessel.active(player);
        if (companion != null) {
            companion.gestureTalk(85);
        }
        player.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.7F, 1.05F);

        Holder<Biome> biomeHolder = player.serverLevel().getBiome(player.blockPosition());
        ResourceLocation biomeId = biomeHolder.unwrapKey().map(ResourceKey::location).orElse(null);
        Optional<WonderlandBiomeWhispers.Chapter> chapter = WonderlandBiomeWhispers.chapterForBiome(biomeId);

        String key;
        if (chapter.isPresent()) {
            key = "dialogue.twilight_wonderland.companion.ask_biome." + chapter.get().id();
        } else {
            int reversedCount = Integer.bitCount(rec.progressMask() & 0x3F);
            if (reversedCount >= 6) {
                key = "dialogue.twilight_wonderland.companion.ask_progress.endgame";
            } else if (rec.covenantLevel() >= 3) {
                key = "dialogue.twilight_wonderland.companion.ask_progress.mastermind";
            } else if (reversedCount >= 3) {
                key = "dialogue.twilight_wonderland.companion.ask_progress.midgame";
            } else {
                key = "dialogue.twilight_wonderland.companion.ask_progress.early";
            }
        }
        sendRabbitLine(player, Component.translatable(key).withStyle(ChatFormatting.WHITE));
        return true;
    }

    public static boolean performIntimacy(ServerPlayer player) {
        if (!WonderlandConfig.COMPANION_INTIMACY_ENABLED.get()) {
            return false;
        }
        CompanionRecord rec = CompanionVessel.record(player);
        int tier = rec.covenantLevel();
        if (tier <= 0) {
            player.sendSystemMessage(Component.translatable("message.twilight_wonderland.intimacy_too_distant")
                    .withStyle(ChatFormatting.GRAY));
            return false;
        }
        if (rec.rewinding() && !player.getAbilities().instabuild) {
            int totalSec = Math.max(1, (rec.rewindTicks() + 19) / 20);
            String clock = "%02d:%02d".formatted(totalSec / 60, totalSec % 60);
            player.sendSystemMessage(Component.translatable(
                    "message.twilight_wonderland.companion_rewinding", clock)
                    .withStyle(ChatFormatting.DARK_RED));
            return false;
        }

        WonderlandCompanion resolved = CompanionVessel.active(player);
        if (resolved == null) {
            resolved = CompanionVessel.manifest(player, null);
        }
        if (resolved == null) {
            return false;
        }
        final WonderlandCompanion companion = resolved;
        if (companion.distanceToSqr(player) > 10 * 10) {
            CompanionVessel.findSafeSpotNear(player).ifPresent(spot ->
                    companion.moveTo(spot.x, spot.y, spot.z, player.getYRot() + 180.0F, 0.0F));
        }

        long now = player.serverLevel().getGameTime();
        long nextAllowed = NEXT_INTIMACY_TICK.getOrDefault(player, 0L);
        if (now < nextAllowed && !player.getAbilities().instabuild) {
            companion.gestureTalk(45);
            sendRabbitLine(player, Component.translatable("dialogue.twilight_wonderland.companion.intimacy_cooldown")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
            return false;
        }
        NEXT_INTIMACY_TICK.put(player, now + INTIMACY_COOLDOWN_TICKS);

        int senBefore = PlayerSen.get(player);
        boolean deepMadness = senBefore <= 20;
        companion.gestureTalk(110);
        companion.getNavigation().stop();
        companion.getLookControl().setLookAt(player, 35.0F, 35.0F);

        ServerLevel server = player.serverLevel();
        if (tier == 1) {
            server.sendParticles(ParticleTypes.HEART,
                    companion.getX(), companion.getY() + 1.45, companion.getZ(),
                    5, 0.25, 0.2, 0.25, 0.02);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.65F, 1.3F);
            player.sendSystemMessage(Component.translatable("scene.twilight_wonderland.intimacy.lv1.desc")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            sendRabbitLine(player, Component.translatable("scene.twilight_wonderland.intimacy.lv1.line")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));

            PlayerSen.set(player, senBefore + 8);
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 160, 0, true, false, true));
        } else if (tier == 2) {
            server.sendParticles(ParticleTypes.HEART,
                    companion.getX(), companion.getY() + 1.45, companion.getZ(),
                    8, 0.3, 0.25, 0.3, 0.02);
            server.sendParticles(ParticleTypes.END_ROD,
                    companion.getX(), companion.getY() + 1.15, companion.getZ(),
                    10, 0.35, 0.35, 0.35, 0.015);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7F, 1.1F);
            player.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.25F, 1.35F);
            player.sendSystemMessage(Component.translatable("scene.twilight_wonderland.intimacy.lv2.desc")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            sendRabbitLine(player, Component.translatable("scene.twilight_wonderland.intimacy.lv2.line")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));

            PlayerSen.set(player, senBefore + 15);
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 280, 0, true, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 600, 0, true, false, true));
        } else {
            // Covenant Lv.3 — Zero-Hour Cradle / Accomplice Union (with normal vs deep-madness variants)
            server.sendParticles(ParticleTypes.HEART,
                    companion.getX(), companion.getY() + 1.4, companion.getZ(),
                    12, 0.38, 0.3, 0.38, 0.025);
            server.sendParticles(ParticleTypes.CHERRY_LEAVES,
                    player.getX(), player.getY() + 1.6, player.getZ(),
                    18, 0.65, 0.45, 0.65, 0.02);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.75F, 0.95F);
            player.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.35F, deepMadness ? 0.85F : 1.2F);

            String variant = deepMadness ? "mad" : "calm";
            player.sendSystemMessage(Component.translatable("scene.twilight_wonderland.intimacy.lv3." + variant + ".desc1")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            player.sendSystemMessage(Component.translatable("scene.twilight_wonderland.intimacy.lv3." + variant + ".desc2")
                    .withStyle(deepMadness ? ChatFormatting.DARK_PURPLE : ChatFormatting.GRAY, ChatFormatting.ITALIC));
            sendRabbitLine(player, Component.translatable("scene.twilight_wonderland.intimacy.lv3." + variant + ".line")
                    .withStyle(deepMadness ? ChatFormatting.RED : ChatFormatting.LIGHT_PURPLE));

            PlayerSen.set(player, senBefore + 25);
            player.heal(6.0F);
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 320, 1, true, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 1800, 1, true, false, true));
        }

        int newTier = rec.addBond(3);
        CompanionVessel.saveRecord(player);
        if (newTier > 0) {
            announceCovenantRankUp(player, companion, newTier);
        }

        int senDelta = PlayerSen.get(player) - senBefore;
        if (senDelta > 0) {
            player.displayClientMessage(Component.translatable(
                    "message.twilight_wonderland.intimacy_afterglow",
                    PlayerSen.get(player), "+" + senDelta)
                    .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        }
        return true;
    }

    public static void sendRabbitLine(ServerPlayer player, Component speech) {
        player.sendSystemMessage(Component.translatable("entity.twilight_wonderland.alice_companion")
                .withStyle(ChatFormatting.LIGHT_PURPLE)
                .append(Component.literal("：").withStyle(ChatFormatting.GRAY))
                .append(speech));
    }

    private CompanionIntimacy() {}
}
