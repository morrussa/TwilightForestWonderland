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
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/**
 * Calibration (校准度 0-100) interaction, feeding, archive commentary, and uncanny outer-god
 * dialogue for the Zero-Hour White Rabbit.
 */
public final class CompanionSync {
    private static final ResourceLocation TF_EXPERIMENT_115 = new ResourceLocation("twilightforest", "experiment_115");
    private static final ResourceLocation TF_MAZE_WAFER = new ResourceLocation("twilightforest", "maze_wafer");

    private static final int FEED_COOLDOWN_TICKS = 100;
    private static final int CALIBRATE_LV1_CD = 900;  // 45s
    private static final int CALIBRATE_LV2_CD = 1200; // 60s
    private static final int CALIBRATE_LV3_CD = 1800; // 90s
    private static final int WHISPER_HINT_COOLDOWN_TICKS = 3600;

    private static final Map<ServerPlayer, Long> NEXT_FEED_TICK = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> NEXT_CALIBRATE_TICK = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> NEXT_SATCHEL_HINT_TICK = new WeakHashMap<>();

    public static String calibrationTitleKey(int level) {
        return "calibration.twilight_wonderland.tier." + Math.max(0, Math.min(3, level));
    }

    /**
     * Pure geometric check for whether the owner is looking up beneath the companion's skirt
     * (e.g., crouching/standing lower or shrunk with the Mushroom Charm).
     */
    public static boolean isPeekingUnderSkirt(
            Vec3 ownerEyePos,
            Vec3 ownerLookDir,
            float ownerPitchDeg,
            Vec3 companionPos,
            float companionHeight,
            boolean seated) {
        double dx = companionPos.x - ownerEyePos.x;
        double dz = companionPos.z - ownerEyePos.z;
        double horizDistSqr = dx * dx + dz * dz;
        if (horizDistSqr < 0.04 || horizDistSqr > 3.4 * 3.4) return false;

        double waistY = companionPos.y + (seated ? 0.68 : companionHeight * 0.62);
        if (ownerEyePos.y >= waistY) return false;
        if (ownerPitchDeg > -15.0F) return false;

        Vec3 skirtCenter = new Vec3(companionPos.x, companionPos.y + (seated ? 0.42 : companionHeight * 0.48), companionPos.z);
        Vec3 toSkirt = skirtCenter.subtract(ownerEyePos).normalize();
        Vec3 look = ownerLookDir.normalize();
        return look.dot(toSkirt) > 0.72;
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

    static boolean isSpecialWonderlandTreat(ItemStack stack) {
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
        feedCareItemInternal(player, companion, held, true);
    }

    private static CompanionDialogue.Reply feedCareItemInternal(
            ServerPlayer player, WonderlandCompanion companion, ItemStack held, boolean emitBubble) {
        CompanionRecord rec = CompanionVessel.record(player);
        boolean needsHeal = companion.getHealth() < companion.getMaxHealth();
        long now = player.serverLevel().getGameTime();

        if (!needsHeal) {
            long nextFeed = NEXT_FEED_TICK.getOrDefault(player, 0L);
            if (now < nextFeed) {
                companion.gestureTalk(30);
                Component msg = Component.translatable("message.twilight_wonderland.companion_savoring")
                        .withStyle(ChatFormatting.GRAY);
                if (emitBubble) {
                    player.displayClientMessage(msg, true);
                }
                return new CompanionDialogue.Reply(msg, CompanionDialogue.Mood.NEUTRAL);
            }
        }

        boolean bottleReturn = returnsGlassBottle(held);
        boolean drinkMe = held.is(WonderlandItems.DRINK_ME.get());
        boolean specialTreat = isSpecialWonderlandTreat(held);
        int gain = specialTreat ? 5 : 3;
        float healing = specialTreat ? 10.0F : 6.0F;

        if (!player.getAbilities().instabuild) {
            held.shrink(1);
            if (bottleReturn) {
                ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
                if (!player.getInventory().add(bottle)) {
                    player.drop(bottle, false);
                }
            }
        }

        if (needsHeal) {
            companion.heal(healing);
            rec.setHealth(companion.getHealth());
        }
        NEXT_FEED_TICK.put(player, now + FEED_COOLDOWN_TICKS);

        int newTier = rec.addBond(gain);
        CompanionVessel.commitChanges(player);
        companion.triggerHappy(42);

        if (player.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.HEART,
                    companion.getX(), companion.getY() + 1.5, companion.getZ(),
                    specialTreat ? 4 : 2, 0.24, 0.18, 0.24, 0.015);
            server.sendParticles(ParticleTypes.END_ROD,
                    companion.getX(), companion.getY() + 1.25, companion.getZ(),
                    4, 0.2, 0.2, 0.2, 0.01);
        }
        boolean pastStrangledFeed = !drinkMe && rec.pastRabbitStrangledInVessel() && !rec.sedated()
                && CompanionDialogue.isLowSen(player) && player.getRandom().nextFloat() < 0.28F;
        boolean pastVoiceSlip = !drinkMe && !pastStrangledFeed && rec.pastRabbitMet() && !rec.sedated()
                && player.getRandom().nextFloat() < 0.24F;
        boolean uncannyFeed = drinkMe || pastStrangledFeed || pastVoiceSlip
                || (!rec.sedated() && CompanionDialogue.isLowSen(player) && player.getRandom().nextFloat() < 0.20F);
        if (uncannyFeed) {
            if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
                player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.get(),
                        SoundSource.NEUTRAL, 0.42F, 0.98F);
            }
            if (dev.twilightwonderland.sound.WonderlandSounds.WET_SQUELCH.isPresent()) {
                player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.WET_SQUELCH.get(),
                        SoundSource.NEUTRAL, 0.30F, 0.90F);
            }
        } else if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE.isPresent()) {
            player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE.get(),
                    SoundSource.NEUTRAL, 0.42F, 1.00F);
        }
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.25F, 1.15F);

        if (needsHeal) {
            player.displayClientMessage(Component.translatable(
                    "message.twilight_wonderland.companion_healed",
                    (int) Math.ceil(companion.getHealth()),
                    (int) companion.getMaxHealth()).withStyle(ChatFormatting.GRAY), true);
        }

        String lineKey = drinkMe
                ? "dialogue.twilight_wonderland.companion.feed.drink_me"
                : (pastStrangledFeed
                ? "dialogue.twilight_wonderland.companion.feed.past_strangled"
                : (pastVoiceSlip
                ? "dialogue.twilight_wonderland.companion.feed.past_slip"
                : (uncannyFeed
                ? "dialogue.twilight_wonderland.companion.feed.uncanny." + player.getRandom().nextInt(2)
                : "dialogue.twilight_wonderland.companion.feed.lv" + rec.covenantLevel())));
        Component replyLine = Component.translatable(lineKey).withStyle(uncannyFeed ? ChatFormatting.DARK_RED : ChatFormatting.WHITE);
        if (emitBubble) {
            sendRabbitLine(player, companion, replyLine);
        }

        if (newTier > 0) {
            announceCalibrationRankUp(player, companion, newTier);
        }
        return new CompanionDialogue.Reply(replyLine, uncannyFeed ? CompanionDialogue.Mood.UNCANNY : CompanionDialogue.Mood.HAPPY);
    }

    public static void presentFolio(ServerPlayer player, WonderlandCompanion companion, WonderlandArchiveBooks.Folio folio) {
        CompanionRecord rec = CompanionVessel.record(player);
        boolean newlyRecorded = rec.recordFolio(folio);
        int newTier = newlyRecorded ? rec.addBond(10) : -1;
        CompanionVessel.commitChanges(player);

        companion.gestureTalk(75);
        player.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.85F, 0.9F);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.5F, 0.8F);

        if (newlyRecorded) {
            player.sendSystemMessage(Component.translatable(
                    "message.twilight_wonderland.archive_recorded",
                    Component.translatable(folio.titleKey()),
                    rec.archiveCount(),
                    WonderlandArchiveBooks.Folio.values().length).withStyle(ChatFormatting.GRAY));
        }

        sendRabbitLine(player, companion, Component.translatable(folio.companionCommentKey())
                .withStyle(ChatFormatting.WHITE));

        if (newlyRecorded && rec.archiveCount() == WonderlandArchiveBooks.Folio.values().length) {
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.85F, 0.65F);
            sendRabbitLine(player, companion, Component.translatable("dialogue.twilight_wonderland.companion.archive_complete")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }

        if (newTier > 0) {
            announceCalibrationRankUp(player, companion, newTier);
        }
        tryDeliverLateCalibrationHint(player);
    }

    /** Records a salvaged Ward-115 Lake of Tears case note for +8 calibration once per variant. */
    public static void recordLakeNote(ServerPlayer player, @Nullable WonderlandCompanion companion, int variant) {
        int clamped = Math.max(0, Math.min(dev.twilightwonderland.lake.SoakedCaseNoteItem.VARIANT_COUNT - 1, variant));
        var root = player.getPersistentData().getCompound(dev.twilightwonderland.TwilightWonderland.MOD_ID);
        int mask = root.getInt("lakeNoteMask");
        int bit = 1 << clamped;
        boolean newlyRecorded = (mask & bit) == 0;
        CompanionRecord rec = CompanionVessel.record(player);
        int newTier = -1;
        if (newlyRecorded) {
            root.putInt("lakeNoteMask", mask | bit);
            player.getPersistentData().put(dev.twilightwonderland.TwilightWonderland.MOD_ID, root);
            newTier = rec.addBond(8);
            CompanionVessel.commitChanges(player);
        }

        if (companion != null) {
            companion.gestureTalk(70);
        }
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55F, 0.85F);
        if (newlyRecorded) {
            int count = Integer.bitCount(mask | bit);
            player.sendSystemMessage(Component.translatable(
                    "message.twilight_wonderland.lake_note_recorded",
                    count, dev.twilightwonderland.lake.SoakedCaseNoteItem.VARIANT_COUNT)
                    .withStyle(ChatFormatting.AQUA));
        }
        sendRabbitLine(player, companion, Component.translatable("dialogue.twilight_wonderland.companion.lake_note." + clamped)
                .withStyle(ChatFormatting.WHITE));
        if (newTier > 0) {
            announceCalibrationRankUp(player, companion, newTier);
        }
        tryDeliverLateCalibrationHint(player);
    }

    public static void announceCalibrationRankUp(ServerPlayer player, @Nullable WonderlandCompanion companion, int tier) {
        if (companion != null) {
            companion.gestureTalk(70);
            if (player.level() instanceof ServerLevel server) {
                server.sendParticles(ParticleTypes.REVERSE_PORTAL,
                        companion.getX(), companion.getY() + 1.25, companion.getZ(),
                        16, 0.35, 0.4, 0.35, 0.03);
            }
        }
        player.playNotifySound(SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.65F, 0.9F);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.7F, 1.15F);
        player.sendSystemMessage(Component.translatable(
                "message.twilight_wonderland.calibration_rank_up",
                Component.translatable(calibrationTitleKey(tier))).withStyle(ChatFormatting.LIGHT_PURPLE));
        sendRabbitLine(player, companion, Component.translatable("dialogue.twilight_wonderland.companion.rank_up.lv" + tier)
                .withStyle(ChatFormatting.WHITE));
    }

    public static void maybeSendSatchelWhisperHint(ServerPlayer player) {
        long now = player.serverLevel().getGameTime();
        long next = NEXT_SATCHEL_HINT_TICK.getOrDefault(player, 0L);
        if (now < next) return;
        NEXT_SATCHEL_HINT_TICK.put(player, now + WHISPER_HINT_COOLDOWN_TICKS);

        CompanionRecord rec = CompanionVessel.record(player);
        Component link = Component.translatable(
                "dialogue.twilight_wonderland.companion.satchel_whisper_link",
                Component.translatable(calibrationTitleKey(rec.covenantLevel())))
                .withStyle(Style.EMPTY
                        .withColor(ChatFormatting.GRAY)
                        .withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wonderland watch talk"))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                Component.translatable("dialogue.twilight_wonderland.companion.satchel_whisper_hover"))));
        player.sendSystemMessage(link);
    }

    public static int remainingCalibrateCooldownSec(ServerPlayer player) {
        long now = player.serverLevel().getGameTime();
        long nextAllowed = NEXT_CALIBRATE_TICK.getOrDefault(player, 0L);
        if (now >= nextAllowed) return 0;
        return (int) Math.max(1L, (nextAllowed - now + 19L) / 20L);
    }

    public static void rememberLichGrabFailure(ServerPlayer player) {
        if (CompanionVessel.record(player).rememberLichGrabFailure()) CompanionVessel.writeSnapshot(player);
    }

    public static void openDialogueMenu(ServerPlayer player, @Nullable WonderlandCompanion companion) {
        CompanionRecord rec = CompanionVessel.record(player);
        if (rec.embodiedAsRabbit()) {
            player.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.4F, 0.65F);
            return;
        }
        if (rec.rewinding()) {
            int sec = Math.max(1, (rec.rewindTicks() + 19) / 20);
            String clock = "%02d:%02d".formatted(sec / 60, sec % 60);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.companion_rewinding", clock)
                    .withStyle(ChatFormatting.DARK_RED), true);
            return;
        }

        WonderlandCompanion live = resolveNearbyCompanion(player, companion);
        CompanionDialogue.Reply greeting;
        boolean strangleConfront = false;
        if (rec.pastRabbitStrangledInVessel() && rec.pastRabbitStrangleConfrontStep() < 2) {
            strangleConfront = true;
            if (rec.pastRabbitStrangleConfrontStep() == 0) {
                rec.setPastRabbitStrangleConfrontStep(1);
                greeting = new CompanionDialogue.Reply(
                        Component.translatable("dialogue.twilight_wonderland.companion.past_strangle_confrontation")
                                .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC),
                        CompanionDialogue.Mood.UNCANNY);
            } else {
                rec.setPastRabbitStrangleConfrontStep(2);
                greeting = new CompanionDialogue.Reply(
                        Component.translatable("dialogue.twilight_wonderland.companion.past_strangle_confrontation_followup")
                                .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC),
                        CompanionDialogue.Mood.BLUSH);
            }
            CompanionVessel.commitChanges(player);
        } else if (rec.hasLichGrabHint() && player.isAlive() && !player.isSpectator() && !rec.sedated()
                && (live == null || !live.sleepyDoze()) && player.getLastHurtByMob() == null
                && player.getLastDamageSource() == null
                && player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(48),
                        mob -> mob.isAlive() && mob.getTarget() == player).isEmpty()) {
            greeting = new CompanionDialogue.Reply(Component.translatable(
                    "dialogue.twilight_wonderland.companion.lich_grab", Component.keybind("key.jump")),
                    CompanionDialogue.Mood.NEUTRAL);
            rec.markLichGrabHintShown();
            CompanionVessel.commitChanges(player);
        } else {
            greeting = CompanionDialogue.greeting(player, rec, live);
        }
        if (live != null) {
            live.wakeFromDoze();
            live.enterDialogueFocus(player, 140);
            live.gestureTalk(strangleConfront ? 90 : 60);
        }
        boolean lowSen = CompanionDialogue.isLowSen(player);
        var greetVoice = strangleConfront
                ? dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE
                : (lowSen
                ? dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH
                : dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GASP);
        if (greetVoice.isPresent()) {
            player.playNotifySound(greetVoice.get(), SoundSource.NEUTRAL, strangleConfront ? 0.48F : 0.42F,
                    strangleConfront ? 0.94F : (lowSen ? 0.94F : 1.02F));
        }
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.24F, lowSen ? 0.82F : 1.15F);

        if (pushDialogueState(player, live, greeting, true)) {
            tryDeliverLateCalibrationHint(player);
            return;
        }

        // Headless/non-client fallback for server console tests
        int tier = rec.covenantLevel();
        player.sendSystemMessage(Component.translatable(
                "dialogue.twilight_wonderland.companion.menu_header",
                Component.translatable(calibrationTitleKey(tier)),
                rec.bond(), CompanionRecord.MAX_BOND,
                rec.archiveCount(), WonderlandArchiveBooks.Folio.values().length)
                .withStyle(ChatFormatting.DARK_GRAY));
        sendRabbitLine(player, live, greeting.line());
        tryDeliverLateCalibrationHint(player);
    }

    public static void handleDialogueRequest(ServerPlayer player, CompanionNetwork.DialogueAction action) {
        if (!player.isAlive() || player.isSpectator()) return;
        CompanionRecord rec = CompanionVessel.record(player);
        WonderlandCompanion active = resolveNearbyCompanion(player, null);
        if (!SevenCursesWatch.isEquipped(player) && active == null && !player.getAbilities().instabuild) return;
        if (rec.embodiedAsRabbit()) return;
        if (rec.rewinding() && action != CompanionNetwork.DialogueAction.OPEN) {
            int sec = Math.max(1, (rec.rewindTicks() + 19) / 20);
            String clock = "%02d:%02d".formatted(sec / 60, sec % 60);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.companion_rewinding", clock)
                    .withStyle(ChatFormatting.DARK_RED), true);
            return;
        }

        if (active != null && action != CompanionNetwork.DialogueAction.HUG
                && action != CompanionNetwork.DialogueAction.TOGGLE_MANIFEST) {
            active.enterDialogueFocus(player, 140);
        }

        switch (action) {
            case OPEN -> openDialogueMenu(player, active);
            case ASK_PLACE -> {
                if (active != null) active.gestureTalk(65);
                if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.isPresent()) {
                    player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.get(),
                            SoundSource.NEUTRAL, 0.36F, 1.00F);
                }
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.22F, 1.0F);
                pushDialogueState(player, active, CompanionDialogue.askPlace(player, rec), false);
            }
            case SMALL_TALK -> {
                CompanionDialogue.Reply reply;
                if (rec.pastRabbitStrangledInVessel() && rec.pastRabbitStrangleConfrontStep() == 1) {
                    rec.setPastRabbitStrangleConfrontStep(2);
                    CompanionVessel.commitChanges(player);
                    reply = new CompanionDialogue.Reply(
                            Component.translatable("dialogue.twilight_wonderland.companion.past_strangle_confrontation_followup")
                                    .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC),
                            CompanionDialogue.Mood.UNCANNY);
                } else {
                    reply = CompanionDialogue.smallTalk(player, rec, active);
                }
                if (active != null) {
                    active.gestureTalk(60);
                    if (reply.mood() == CompanionDialogue.Mood.HAPPY || reply.mood() == CompanionDialogue.Mood.BLUSH) {
                        active.triggerHappy(28);
                    }
                }
                var chatVoice = reply.mood() == CompanionDialogue.Mood.UNCANNY
                        ? dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE
                        : (reply.mood() == CompanionDialogue.Mood.HAPPY || reply.mood() == CompanionDialogue.Mood.BLUSH
                        ? dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE
                        : dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH);
                if (chatVoice.isPresent()) {
                    player.playNotifySound(chatVoice.get(), SoundSource.NEUTRAL, 0.38F,
                            reply.mood() == CompanionDialogue.Mood.UNCANNY ? 0.96F : 1.02F);
                }
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.20F,
                        reply.mood() == CompanionDialogue.Mood.UNCANNY ? 0.85F : 1.18F);
                pushDialogueState(player, active, reply, false);
            }
            case ASK_ALICE -> {
                CompanionDialogue.Reply reply = CompanionDialogue.askAliceAndWatch(player, rec);
                if (active != null) active.gestureTalk(70);
                if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
                    player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.get(),
                            SoundSource.NEUTRAL, 0.32F, 0.96F);
                }
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.25F, 0.85F);
                pushDialogueState(player, active, reply, false);
            }
            case CALIBRATE -> {
                CompanionDialogue.Reply reply = performCalibrationInternal(player, false);
                pushDialogueState(player, resolveNearbyCompanion(player, active), reply, false);
            }
            case PAT -> {
                if (active == null) return;
                CompanionDialogue.Reply reply = active.triggerPatForDialogue(player, ItemStack.EMPTY, false);
                pushDialogueState(player, active, reply, false);
            }
            case FEED_TREAT -> {
                if (active == null) return;
                Optional<CompanionDialogue.TreatChoice> treat = CompanionDialogue.findBestTreat(player);
                if (treat.isEmpty()) {
                    active.gestureTalk(30);
                    pushDialogueState(player, active, new CompanionDialogue.Reply(
                            Component.translatable("dialogue.twilight_wonderland.companion.no_treat")
                                    .withStyle(ChatFormatting.GRAY),
                            CompanionDialogue.Mood.NEUTRAL), false);
                    return;
                }
                CompanionDialogue.Reply reply = feedCareItemInternal(player, active, treat.get().stack(), false);
                pushDialogueState(player, active, reply, false);
            }
            case TOGGLE_SIT -> {
                if (active == null) return;
                boolean nowSeated = CompanionVessel.toggleSitFollow(player, active, false);
                Component line = Component.translatable(nowSeated
                        ? "dialogue.twilight_wonderland.companion.sit_toggle.sit"
                        : "dialogue.twilight_wonderland.companion.sit_toggle.follow")
                        .withStyle(ChatFormatting.WHITE);
                pushDialogueState(player, active, new CompanionDialogue.Reply(
                        line, nowSeated ? CompanionDialogue.Mood.SLEEPY : CompanionDialogue.Mood.HAPPY), false);
            }
            case OPEN_BAG -> {
                if (active != null) {
                    active.wakeFromDoze();
                    active.gestureTalk(25);
                    CompanionMenus.openCompanionScreen(player, active, CompanionMenu.defaultTab(), 0);
                    player.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.65F, 1.2F);
                }
            }
            case TOGGLE_MANIFEST -> {
                if (active != null || CompanionVessel.active(player) != null) {
                    CompanionVessel.recall(player, false);
                    boolean eerieRecall = rec.pastRabbitStrangledInVessel() && !rec.sedated()
                            && player.getRandom().nextFloat() < 0.38F;
                    pushDialogueState(player, null, new CompanionDialogue.Reply(
                            Component.translatable(eerieRecall
                                    ? "dialogue.twilight_wonderland.companion.recalled_past_strangled"
                                    : "dialogue.twilight_wonderland.companion.recalled_whisper")
                                    .withStyle(eerieRecall ? ChatFormatting.DARK_RED : ChatFormatting.GRAY),
                            eerieRecall ? CompanionDialogue.Mood.UNCANNY : CompanionDialogue.Mood.NEUTRAL), false);
                } else {
                    WonderlandCompanion spawned = CompanionVessel.manifest(player, null);
                    if (spawned != null) {
                        spawned.enterDialogueFocus(player, 140);
                        pushDialogueState(player, spawned, CompanionDialogue.greeting(player, CompanionVessel.record(player), spawned), false);
                    }
                }
            }
            case HUG -> CompanionVessel.startHugEmbrace(player, active);
        }
    }

    @Nullable
    private static WonderlandCompanion resolveNearbyCompanion(ServerPlayer player, @Nullable WonderlandCompanion hint) {
        WonderlandCompanion candidate = hint != null ? hint : CompanionVessel.active(player);
        if (candidate != null && candidate.isAlive() && candidate.belongsTo(player)
                && candidate.level() == player.serverLevel() && candidate.distanceToSqr(player) <= 144.0) {
            return candidate;
        }
        return null;
    }

    private static boolean pushDialogueState(
            ServerPlayer player,
            @Nullable WonderlandCompanion companion,
            CompanionDialogue.Reply reply,
            boolean openIfClosed) {
        CompanionRecord rec = CompanionVessel.record(player);
        boolean manifested = companion != null;
        boolean seated = manifested && companion.seated();
        boolean canHug = manifested && !rec.embodiedAsRabbit() && !rec.rewinding() && companion.distanceToSqr(player) <= 36.0;
        boolean canSummon = !manifested && !rec.rewinding() && !rec.embodiedAsRabbit() && SevenCursesWatch.isEquipped(player);
        int cdSec = remainingCalibrateCooldownSec(player);
        float hp = manifested ? companion.getHealth() : rec.health();
        float maxHp = manifested ? companion.getMaxHealth() : CompanionRecord.MAX_HEALTH;
        String taskKey = manifested ? companion.currentTask().translationKey() : CompanionTasks.byId(rec.taskId()).translationKey();
        Component treatName = CompanionDialogue.findBestTreat(player)
                .map(choice -> choice.stack().getHoverName().copy())
                .orElse(Component.empty());

        var packet = new CompanionNetwork.OpenDialoguePacket(
                manifested ? companion.getId() : -1,
                manifested,
                seated,
                canHug,
                canSummon,
                rec.bond(),
                rec.archiveCount(),
                PlayerSen.get(player),
                WonderlandConfig.LOW_SEN_THRESHOLD.get(),
                cdSec,
                hp,
                maxHp,
                taskKey,
                treatName,
                reply.line(),
                (byte) reply.mood().ordinal(),
                openIfClosed);
        return CompanionNetwork.sendOpenDialogue(player, packet);
    }

    public static boolean askWonderlandLore(ServerPlayer player) {
        CompanionRecord rec = CompanionVessel.record(player);
        if (rec.rewinding()) return false;
        WonderlandCompanion companion = CompanionVessel.active(player);
        if (companion != null) companion.gestureTalk(65);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.45F, 1.0F);

        Holder<Biome> biomeHolder = player.serverLevel().getBiome(player.blockPosition());
        ResourceLocation biomeId = biomeHolder.unwrapKey().map(ResourceKey::location).orElse(null);
        Optional<WonderlandBiomeWhispers.Chapter> chapter = WonderlandBiomeWhispers.chapterForBiome(biomeId);

        if (chapter.isPresent()) {
            sendRabbitLine(player, companion, Component.translatable(
                    "dialogue.twilight_wonderland.companion.ask_biome." + chapter.get().id())
                    .withStyle(ChatFormatting.WHITE));
        } else {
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
            sendRabbitLine(player, companion, Component.translatable(
                    "dialogue.twilight_wonderland.companion.ask_progress." + stageKey)
                    .withStyle(ChatFormatting.WHITE));
        }
        return true;
    }

    /**
     * Executes the calibration-tier watch interaction (non-romantic, uncanny & mechanically useful).
     */
    public static boolean performCalibration(ServerPlayer player) {
        return performCalibrationInternal(player, true) != null;
    }

    @Nullable
    private static CompanionDialogue.Reply performCalibrationInternal(ServerPlayer player, boolean emitSpeech) {
        if (!WonderlandConfig.COMPANION_CALIBRATION_ENABLED.get()) {
            return emitSpeech ? null : new CompanionDialogue.Reply(
                    Component.translatable("message.twilight_wonderland.calibration_too_low").withStyle(ChatFormatting.GRAY),
                    CompanionDialogue.Mood.NEUTRAL);
        }
        CompanionRecord rec = CompanionVessel.record(player);
        if (rec.rewinding()) {
            return emitSpeech ? null : new CompanionDialogue.Reply(
                    Component.translatable("message.twilight_wonderland.companion_rewinding", "00:00").withStyle(ChatFormatting.DARK_RED),
                    CompanionDialogue.Mood.UNCANNY);
        }

        int tier = rec.covenantLevel();
        if (tier <= 0) {
            Component lowMsg = Component.translatable("message.twilight_wonderland.calibration_too_low")
                    .withStyle(ChatFormatting.GRAY);
            if (emitSpeech) {
                player.displayClientMessage(lowMsg, true);
                return null;
            }
            return new CompanionDialogue.Reply(
                    Component.translatable("dialogue.twilight_wonderland.companion.calibrate_locked").withStyle(ChatFormatting.GRAY),
                    CompanionDialogue.Mood.NEUTRAL);
        }

        long now = player.serverLevel().getGameTime();
        long nextAllowed = NEXT_CALIBRATE_TICK.getOrDefault(player, 0L);
        if (now < nextAllowed) {
            int remSec = (int) Math.max(1L, (nextAllowed - now + 19L) / 20L);
            Component cdMsg = Component.translatable("message.twilight_wonderland.calibration_cooldown", remSec)
                    .withStyle(ChatFormatting.GRAY);
            if (emitSpeech) {
                player.displayClientMessage(cdMsg, true);
                return null;
            }
            return new CompanionDialogue.Reply(
                    Component.translatable("dialogue.twilight_wonderland.companion.calibrate_cooldown", remSec)
                            .withStyle(ChatFormatting.GRAY),
                    CompanionDialogue.Mood.NEUTRAL);
        }

        int cooldown = tier >= 3 ? CALIBRATE_LV3_CD : (tier == 2 ? CALIBRATE_LV2_CD : CALIBRATE_LV1_CD);
        NEXT_CALIBRATE_TICK.put(player, now + cooldown);

        WonderlandCompanion companion = CompanionVessel.active(player);
        if (companion != null) {
            companion.gestureTalk(85);
            companion.getLookControl().setLookAt(player, 35.0F, 35.0F);
        }

        int senBefore = PlayerSen.get(player);
        boolean lowSen = senBefore <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
        ServerLevel server = player.serverLevel();
        Component spokenLine;
        CompanionDialogue.Mood mood;

        if (tier == 1) {
            server.sendParticles(ParticleTypes.ASH,
                    player.getX(), player.getY() + 1.1, player.getZ(),
                    10, 0.3, 0.3, 0.3, 0.02);
            player.playNotifySound(SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.55F, 1.35F);
            if (senBefore < 50) {
                PlayerSen.set(player, senBefore + 8);
            } else {
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 240, 0, true, false, true));
            }
            spokenLine = Component.translatable("dialogue.twilight_wonderland.calibrate.lv1").withStyle(ChatFormatting.WHITE);
            mood = CompanionDialogue.Mood.HAPPY;
        } else if (tier == 2) {
            server.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    player.getX(), player.getY() + 1.1, player.getZ(),
                    14, 0.35, 0.4, 0.35, 0.03);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.65F, 0.9F);
            boolean cleansed = cleanseOneOrdinaryHarmfulEffect(player);
            if (!cleansed && senBefore < 50) {
                PlayerSen.set(player, senBefore + 6);
            }
            spokenLine = Component.translatable(cleansed
                    ? "dialogue.twilight_wonderland.calibrate.lv2.cleansed"
                    : "dialogue.twilight_wonderland.calibrate.lv2.quiet").withStyle(ChatFormatting.WHITE);
            mood = CompanionDialogue.Mood.NEUTRAL;
        } else {
            server.sendParticles(lowSen ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.END_ROD,
                    player.getX(), player.getY() + 1.2, player.getZ(),
                    18, 0.4, 0.45, 0.4, 0.025);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.75F, lowSen ? 0.6F : 1.05F);
            if (lowSen) {
                rec.setSyncBoostTicks(400);
                spokenLine = Component.translatable("dialogue.twilight_wonderland.calibrate.lv3.low").withStyle(ChatFormatting.DARK_PURPLE);
                mood = CompanionDialogue.Mood.UNCANNY;
            } else {
                player.heal(4.0F);
                player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 300, 0, true, false, true));
                spokenLine = Component.translatable("dialogue.twilight_wonderland.calibrate.lv3.high").withStyle(ChatFormatting.WHITE);
                mood = CompanionDialogue.Mood.BLUSH;
            }
        }

        if (emitSpeech) {
            sendRabbitLine(player, companion, spokenLine);
        }

        int newTier = rec.addBond(2);
        CompanionVessel.commitChanges(player);
        if (newTier > 0) {
            announceCalibrationRankUp(player, companion, newTier);
        }
        tryDeliverLateCalibrationHint(player);
        return new CompanionDialogue.Reply(spokenLine, mood);
    }

    /**
     * One-time late-game offhand slip hinting that "Calibration" was originally labeled "Affection".
     */
    public static boolean isEligibleForLateCalibrationHint(CompanionRecord rec) {
        if (rec == null || rec.calibrationHintShown() || rec.rewinding()) return false;
        if (rec.covenantLevel() < 3) return false;
        return rec.reversedCount() >= 4 || rec.archiveCount() >= 5;
    }

    public static boolean tryDeliverLateCalibrationHint(ServerPlayer player) {
        CompanionRecord rec = CompanionVessel.record(player);
        if (!isEligibleForLateCalibrationHint(rec)) return false;
        rec.markCalibrationHintShown();
        CompanionVessel.commitChanges(player);
        sendRabbitLine(player, Component.translatable("dialogue.twilight_wonderland.companion.calibration_affection_hint")
                .withStyle(ChatFormatting.GRAY));
        return true;
    }

    private static boolean cleanseOneOrdinaryHarmfulEffect(ServerPlayer player) {
        MobEffect target = null;
        for (MobEffectInstance inst : player.getActiveEffects()) {
            if (inst.getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                target = inst.getEffect();
                break;
            }
        }
        if (target != null) {
            player.removeEffect(target);
            return true;
        }
        return false;
    }

    public static void sendRabbitLine(ServerPlayer player, Component speech) {
        sendRabbitLine(player, null, speech);
    }

    public static void sendRabbitLine(ServerPlayer player, @Nullable WonderlandCompanion companion, Component speech) {
        WonderlandCompanion speaker = companion != null ? companion : CompanionVessel.active(player);
        if (CompanionNetwork.sendRabbitSpeech(player, speaker, speech)) return;
        player.sendSystemMessage(Component.translatable("entity.twilight_wonderland.alice_companion")
                .withStyle(ChatFormatting.LIGHT_PURPLE)
                .append(Component.literal("：").withStyle(ChatFormatting.GRAY))
                .append(speech));
    }

    private CompanionSync() {}
}
