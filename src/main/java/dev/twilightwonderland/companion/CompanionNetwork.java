package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.companion.ClientCompanionState;
import dev.twilightwonderland.client.companion.ClientRabbitBodyState;
import dev.twilightwonderland.client.companion.RabbitDialogueScreen;
import dev.twilightwonderland.client.companion.RabbitHugCinematicClient;
import dev.twilightwonderland.client.companion.RabbitWhisperHud;
import dev.twilightwonderland.messenger.RabbitMessenger;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public final class CompanionNetwork {
    private static final String VERSION = "15";
    private static final int DEFAULT_RABBIT_SPEECH_TICKS = 100;
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TwilightWonderland.MOD_ID, "companion"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public enum Action {
        CYCLE_TASK,
        SET_STRATEGY,
        SET_COMBAT_STYLE,
        TOGGLE_PICKUP,
        RECALL,
        TALK,
        LORE,
        CALIBRATE,
        PAT,
        HUG
    }

    public enum WatchCommand {
        TOGGLE_MANIFEST, FOLLOW, GUARD, GUIDE, STAY, FOCUS, REGROUP, CLEAR_FOCUS, TIME_STOP
    }

    public enum DialogueAction {
        OPEN,
        ASK_PLACE,
        SMALL_TALK,
        ASK_ALICE,
        CALIBRATE,
        PAT,
        FEED_TREAT,
        TOGGLE_SIT,
        OPEN_BAG,
        TOGGLE_MANIFEST,
        HUG
    }

    /** Who is speaking inside the mod's custom dialogue box. */
    public enum DialogueSpeaker {
        WHITE_RABBIT,
        PAST_RABBIT,
        INNER_VOICE,
        RECORD
    }

    /**
     * COMPANION is the player-initiated face-to-face conversation screen (topics + tactile actions).
     * NARRATION is the compact reading panel used only for deliberate record reading; transient
     * whispers and prose never use it.
     */
    public enum DialoguePresentation {
        COMPANION,
        NARRATION
    }

    /** Who is speaking in the fixed, non-modal whisper strip (never a world-space bubble). */
    public enum WhisperSpeaker {
        COMPANION,
        MESSENGER,
        WATCH,
        PAST_RABBIT,
        INNER_VOICE,
        RECORD
    }

    public static void register() {
        int id = 0;
        CHANNEL.registerMessage(id++, WatchCommandPacket.class, WatchCommandPacket::encode, WatchCommandPacket::decode,
                WatchCommandPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, CompanionActionPacket.class, CompanionActionPacket::encode, CompanionActionPacket::decode,
                CompanionActionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, SwitchTabPacket.class, SwitchTabPacket::encode, SwitchTabPacket::decode,
                SwitchTabPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, TeleportCompanionPacket.class, TeleportCompanionPacket::encode, TeleportCompanionPacket::decode,
                TeleportCompanionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, SyncWatchStatePacket.class, SyncWatchStatePacket::encode, SyncWatchStatePacket::decode,
                SyncWatchStatePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, RabbitSpeechPacket.class, RabbitSpeechPacket::encode, RabbitSpeechPacket::decode,
                RabbitSpeechPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, WatchCommandResultPacket.class, WatchCommandResultPacket::encode,
                WatchCommandResultPacket::decode, WatchCommandResultPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, SyncRabbitBodyPacket.class, SyncRabbitBodyPacket::encode,
                SyncRabbitBodyPacket::decode, SyncRabbitBodyPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, StartHugCinematicPacket.class, StartHugCinematicPacket::encode,
                StartHugCinematicPacket::decode, StartHugCinematicPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, DialogueRequestPacket.class, DialogueRequestPacket::encode,
                DialogueRequestPacket::decode, DialogueRequestPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, OpenDialoguePacket.class, OpenDialoguePacket::encode,
                OpenDialoguePacket::decode, OpenDialoguePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        dev.twilightwonderland.dealer.DealerDialogue.register(CHANNEL, id);
    }

    public static void sendWatchCommand(WatchCommand command, InteractionHand hand, long requestId) {
        requireRequestId(requestId);
        CHANNEL.sendToServer(new WatchCommandPacket(command, hand, null, requestId));
    }

    public static void sendFocusCommand(InteractionHand hand, UUID preview, long requestId) {
        requireRequestId(requestId);
        CHANNEL.sendToServer(new WatchCommandPacket(WatchCommand.FOCUS, hand, preview, requestId));
    }

    public static void sendAction(int entityId, Action action, int value) {
        CHANNEL.sendToServer(new CompanionActionPacket(entityId, action, value));
    }

    public static void sendSwitchTab(int entityId, int tab, int curiosPage) {
        CHANNEL.sendToServer(new SwitchTabPacket(entityId, tab, curiosPage));
    }

    public static void sendTeleport(Vec3 target, long requestId) {
        requireRequestId(requestId);
        CHANNEL.sendToServer(new TeleportCompanionPacket(target.x, target.y, target.z, requestId));
    }

    public static void sendDialogueRequest(DialogueAction action) {
        CHANNEL.sendToServer(new DialogueRequestPacket(action));
    }

    public static boolean sendOpenDialogue(ServerPlayer player, OpenDialoguePacket packet) {
        if (packet.speaker() == DialogueSpeaker.WHITE_RABBIT
                && RabbitMemory.silentDimension(player.level().dimension().location())) return false;
        if (player instanceof FakePlayer || player.connection == null
                || !player.connection.connection.isConnected()) return false;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
        return true;
    }

    /**
     * Presents a single unsolicited line (watch whisper, Past Rabbit prose, inner voice, aftermath)
     * in the fixed whisper strip. Never routes dialogue through chat and never opens a screen:
     * only a player-initiated conversation or deliberate record reading may take over the screen.
     */
    public static boolean sendRabbitWhisper(ServerPlayer player, DialogueSpeaker speaker, Component speech) {
        if (speaker == DialogueSpeaker.WHITE_RABBIT
                && RabbitMemory.silentDimension(player.level().dimension().location())) return false;
        if (player instanceof FakePlayer || player.connection == null
                || !player.connection.connection.isConnected()) return false;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new RabbitSpeechPacket(-1, new UUID(0L, 0L), mapWhisperSpeaker(speaker), speech,
                        CompanionDialogue.whisperDurationTicks(speech), false));
        return true;
    }

    /** Deliberate reading of a salvaged record: the only narration that opens the compact reading panel. */
    public static boolean sendRecordReading(ServerPlayer player, Component page, CompanionDialogue.Mood mood) {
        return sendOpenDialogue(player, OpenDialoguePacket.readingRecord(page, (byte) mood.ordinal()));
    }

    private static WhisperSpeaker mapWhisperSpeaker(DialogueSpeaker speaker) {
        return switch (speaker) {
            case WHITE_RABBIT -> WhisperSpeaker.WATCH;
            case PAST_RABBIT -> WhisperSpeaker.PAST_RABBIT;
            case INNER_VOICE -> WhisperSpeaker.INNER_VOICE;
            case RECORD -> WhisperSpeaker.RECORD;
        };
    }

    private static void requireRequestId(long requestId) {
        if (requestId == 0L) throw new IllegalArgumentException("Watch request ID must be nonzero");
    }

    private static void sendWatchCommandResult(ServerPlayer player, long requestId, boolean accepted) {
        if (player instanceof FakePlayer || player.connection == null || !player.connection.connection.isConnected()) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new WatchCommandResultPacket(requestId, accepted));
    }

    static void syncWatchState(ServerPlayer player, SyncWatchStatePacket state) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), state);
    }

    public static void broadcastRabbitBody(ServerPlayer player, boolean embodied) {
        if (player instanceof FakePlayer) return;
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new SyncRabbitBodyPacket(player.getUUID(), embodied));
    }

    public static void sendRabbitBodyTo(ServerPlayer recipient, UUID subjectId, boolean embodied) {
        if (recipient instanceof FakePlayer || recipient.connection == null
                || !recipient.connection.connection.isConnected()) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> recipient),
                new SyncRabbitBodyPacket(subjectId, embodied));
    }

    public static void sendStartHugCinematic(ServerPlayer player, Vec3 rabbitPos, boolean kiss, int durationTicks) {
        if (player instanceof FakePlayer || player.connection == null
                || !player.connection.connection.isConnected()) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new StartHugCinematicPacket(rabbitPos.x, rabbitPos.y, rabbitPos.z, kiss, durationTicks));
    }

    static void cancelHugCinematic(ServerPlayer player) {
        // Zero duration cancels the current scene on the same ordered channel.
        sendStartHugCinematic(player, Vec3.ZERO, false, 0);
    }

    public static boolean sendRabbitSpeech(ServerPlayer player, @Nullable Entity speaker, Component text) {
        return sendRabbitSpeech(player, speaker, text, DEFAULT_RABBIT_SPEECH_TICKS);
    }

    /** Returns whether a live speaker can carry the line, even if the recipient has no transport. */
    public static boolean sendRabbitSpeech(ServerPlayer player, @Nullable Entity speaker, Component text, int durationTicks) {
        return sendRabbitSpeech(player, speaker, text, durationTicks, false);
    }

    static boolean sendOrderSpeech(ServerPlayer player, WonderlandCompanion speaker, Component text) {
        return sendRabbitSpeech(player, speaker, text, 60, true);
    }

    private static boolean sendRabbitSpeech(ServerPlayer player, @Nullable Entity speaker, Component text,
                                            int durationTicks, boolean actionBarFallback) {
        if (!actionBarFallback && RabbitMemory.silentDimension(player.level().dimension().location())) return false;
        if (speaker == null || !speaker.isAlive()) return false;
        boolean owned = speaker instanceof WonderlandCompanion companion && companion.belongsTo(player)
                || speaker instanceof RabbitMessenger messenger && messenger.belongsTo(player);
        ServerLevel level = player.serverLevel();
        // Fork levels share a dimension key; the exact level and its live entity must match.
        if (!owned || speaker.level() != level || level.getEntity(speaker.getId()) != speaker) return false;
        WhisperSpeaker channelSpeaker = speaker instanceof WonderlandCompanion
                ? WhisperSpeaker.COMPANION : WhisperSpeaker.MESSENGER;
        if (!(player instanceof FakePlayer) && player.connection != null && player.connection.connection.isConnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    new RabbitSpeechPacket(speaker.getId(), speaker.getUUID(), channelSpeaker, text,
                            durationTicks, actionBarFallback));
            return true;
        }
        return !actionBarFallback;
    }

    record WatchCommandPacket(WatchCommand command, InteractionHand hand, @Nullable UUID preview, long requestId) {
        static void encode(WatchCommandPacket msg, FriendlyByteBuf buf) {
            buf.writeEnum(msg.command);
            buf.writeEnum(msg.hand);
            buf.writeNullable(msg.preview, FriendlyByteBuf::writeUUID);
            buf.writeLong(msg.requestId);
        }

        static WatchCommandPacket decode(FriendlyByteBuf buf) {
            return new WatchCommandPacket(buf.readEnum(WatchCommand.class), buf.readEnum(InteractionHand.class),
                    buf.readNullable(FriendlyByteBuf::readUUID), buf.readLong());
        }

        static void handle(WatchCommandPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player = ctx.getSender();
                if (player == null || msg.requestId == 0L) return;
                boolean accepted = CompanionVessel.handleWatchCommand(player, msg.command, msg.hand, msg.preview);
                sendWatchCommandResult(player, msg.requestId, accepted);
            });
            ctx.setPacketHandled(true);
        }
    }

    public record CompanionActionPacket(int entityId, Action action, int value) {
        static void encode(CompanionActionPacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeEnum(msg.action);
            buf.writeVarInt(msg.value);
        }

        static CompanionActionPacket decode(FriendlyByteBuf buf) {
            return new CompanionActionPacket(buf.readVarInt(), buf.readEnum(Action.class), buf.readVarInt());
        }

        static void handle(CompanionActionPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player = ctx.getSender();
                if (player == null) return;
                Entity entity = player.serverLevel().getEntity(msg.entityId);
                if (!(entity instanceof WonderlandCompanion companion)
                        || !companion.isAlive()
                        || !companion.belongsTo(player)
                        || companion.distanceToSqr(player) > 144.0) {
                    return;
                }
                switch (msg.action) {
                    case CYCLE_TASK -> CompanionVessel.cycleTask(player, null);
                    case SET_STRATEGY -> CompanionVessel.setTargetStrategy(player, CompanionTargetStrategy.byOrdinal(msg.value));
                    case SET_COMBAT_STYLE -> CompanionVessel.setCombatStyle(player, CompanionCombatStyle.byOrdinal(msg.value));
                    case TOGGLE_PICKUP -> CompanionVessel.setPickupEnabled(player, !CompanionVessel.record(player).pickupEnabled());
                    case RECALL -> CompanionVessel.recall(player, false);
                    case TALK -> CompanionSync.openDialogueMenu(player, companion);
                    case LORE -> CompanionSync.askWonderlandLore(player);
                    case CALIBRATE -> CompanionSync.performCalibration(player);
                    case PAT -> companion.triggerPat(player);
                    case HUG -> CompanionVessel.startHugEmbrace(player, companion);
                }
            });
            ctx.setPacketHandled(true);
        }
    }

    public record SwitchTabPacket(int entityId, int tab, int curiosPage) {
        static void encode(SwitchTabPacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeByte(msg.tab);
            buf.writeVarInt(msg.curiosPage);
        }

        static SwitchTabPacket decode(FriendlyByteBuf buf) {
            return new SwitchTabPacket(buf.readVarInt(), buf.readByte(), buf.readVarInt());
        }

        static void handle(SwitchTabPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player = ctx.getSender();
                if (player == null) return;
                Entity entity = player.serverLevel().getEntity(msg.entityId);
                if (entity instanceof WonderlandCompanion companion
                        && companion.isAlive()
                        && companion.belongsTo(player)
                        && companion.distanceToSqr(player) <= 144.0) {
                    CompanionMenus.openCompanionScreen(player, companion, msg.tab, msg.curiosPage);
                }
            });
            ctx.setPacketHandled(true);
        }
    }

    public record TeleportCompanionPacket(double x, double y, double z, long requestId) {
        static void encode(TeleportCompanionPacket msg, FriendlyByteBuf buf) {
            buf.writeDouble(msg.x);
            buf.writeDouble(msg.y);
            buf.writeDouble(msg.z);
            buf.writeLong(msg.requestId);
        }

        static TeleportCompanionPacket decode(FriendlyByteBuf buf) {
            return new TeleportCompanionPacket(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readLong());
        }

        static void handle(TeleportCompanionPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player = ctx.getSender();
                if (player == null || msg.requestId == 0L) return;
                boolean accepted = CompanionVessel.teleportWithWatch(player, new Vec3(msg.x, msg.y, msg.z));
                sendWatchCommandResult(player, msg.requestId, accepted);
            });
            ctx.setPacketHandled(true);
        }
    }

    record WatchCommandResultPacket(long requestId, boolean accepted) {
        static void encode(WatchCommandResultPacket msg, FriendlyByteBuf buf) {
            buf.writeLong(msg.requestId);
            buf.writeBoolean(msg.accepted);
        }

        static WatchCommandResultPacket decode(FriendlyByteBuf buf) {
            return new WatchCommandResultPacket(buf.readLong(), buf.readBoolean());
        }

        static void handle(WatchCommandResultPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientCompanionState.watchCommandResult(msg.requestId, msg.accepted)));
            ctx.setPacketHandled(true);
        }
    }

    public record FocusState(int targetId, UUID targetUuid, Component targetName) {}

    record SyncWatchStatePacket(boolean equipped, boolean unlocked, boolean manifested, boolean rewinding,
                                boolean embodied, ResourceLocation taskId, boolean oneHpActive, float basePool,
                                @Nullable FocusState focus) {
        boolean canCraft() {
            return equipped || unlocked;
        }

        static void encode(SyncWatchStatePacket msg, FriendlyByteBuf buf) {
            buf.writeBoolean(msg.equipped);
            buf.writeBoolean(msg.unlocked);
            buf.writeBoolean(msg.manifested);
            buf.writeBoolean(msg.rewinding);
            buf.writeBoolean(msg.embodied);
            buf.writeResourceLocation(msg.taskId);
            buf.writeBoolean(msg.oneHpActive);
            buf.writeFloat(msg.basePool);
            buf.writeNullable(msg.focus, (out, focus) -> {
                out.writeVarInt(focus.targetId());
                out.writeUUID(focus.targetUuid());
                out.writeComponent(focus.targetName());
            });
        }

        static SyncWatchStatePacket decode(FriendlyByteBuf buf) {
            return new SyncWatchStatePacket(buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                    buf.readBoolean(), buf.readBoolean(), buf.readResourceLocation(), buf.readBoolean(), buf.readFloat(),
                    buf.readNullable(in -> new FocusState(in.readVarInt(), in.readUUID(), in.readComponent())));
        }

        static void handle(SyncWatchStatePacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientCompanionState.setWatchState(msg.equipped, msg.unlocked, msg.manifested,
                            msg.rewinding, msg.embodied, msg.taskId, msg.oneHpActive, msg.basePool, msg.focus)));
            ctx.setPacketHandled(true);
        }
    }

    record SyncRabbitBodyPacket(UUID playerId, boolean embodied) {
        static void encode(SyncRabbitBodyPacket msg, FriendlyByteBuf buf) {
            buf.writeUUID(msg.playerId);
            buf.writeBoolean(msg.embodied);
        }

        static SyncRabbitBodyPacket decode(FriendlyByteBuf buf) {
            return new SyncRabbitBodyPacket(buf.readUUID(), buf.readBoolean());
        }

        static void handle(SyncRabbitBodyPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientRabbitBodyState.setEmbodied(msg.playerId, msg.embodied)));
            ctx.setPacketHandled(true);
        }
    }

    record StartHugCinematicPacket(double x, double y, double z, boolean kiss, int durationTicks) {
        static void encode(StartHugCinematicPacket msg, FriendlyByteBuf buf) {
            buf.writeDouble(msg.x);
            buf.writeDouble(msg.y);
            buf.writeDouble(msg.z);
            buf.writeBoolean(msg.kiss);
            buf.writeVarInt(msg.durationTicks);
        }

        static StartHugCinematicPacket decode(FriendlyByteBuf buf) {
            return new StartHugCinematicPacket(buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readBoolean(), buf.readVarInt());
        }

        static void handle(StartHugCinematicPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                if (msg.durationTicks == 0) {
                    if (RabbitHugCinematicClient.isActive()) RabbitHugCinematicClient.abort();
                } else {
                    RabbitHugCinematicClient.start(new Vec3(msg.x, msg.y, msg.z), msg.kiss, msg.durationTicks);
                }
            }));
            ctx.setPacketHandled(true);
        }
    }

    record RabbitSpeechPacket(int entityId, UUID entityUuid, WhisperSpeaker speaker, Component text,
                              int durationTicks, boolean actionBarFallback) {
        static void encode(RabbitSpeechPacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeUUID(msg.entityUuid);
            buf.writeEnum(msg.speaker);
            buf.writeComponent(msg.text);
            buf.writeVarInt(msg.durationTicks);
            buf.writeBoolean(msg.actionBarFallback);
        }

        static RabbitSpeechPacket decode(FriendlyByteBuf buf) {
            return new RabbitSpeechPacket(buf.readVarInt(), buf.readUUID(), buf.readEnum(WhisperSpeaker.class),
                    buf.readComponent(), buf.readVarInt(), buf.readBoolean());
        }

        static void handle(RabbitSpeechPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> RabbitWhisperHud.receive(msg.entityId, msg.entityUuid, msg.speaker, msg.text,
                            msg.durationTicks, msg.actionBarFallback)));
            ctx.setPacketHandled(true);
        }
    }

    public record DialogueRequestPacket(DialogueAction action) {
        static void encode(DialogueRequestPacket msg, FriendlyByteBuf buf) {
            buf.writeEnum(msg.action);
        }

        static DialogueRequestPacket decode(FriendlyByteBuf buf) {
            return new DialogueRequestPacket(buf.readEnum(DialogueAction.class));
        }

        static void handle(DialogueRequestPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player = ctx.getSender();
                if (player == null) return;
                if (msg.action == DialogueAction.OPEN && dev.twilightwonderland.morrow.MorrowStory.talk(player)) return;
                CompanionSync.handleDialogueRequest(player, msg.action);
            });
            ctx.setPacketHandled(true);
        }
    }

    public record OpenDialoguePacket(
            int entityId,
            boolean manifested,
            boolean seated,
            boolean canHug,
            boolean canSummon,
            int bond,
            int archiveCount,
            int sen,
            int lowSenThreshold,
            int calibrateCooldownSec,
            float companionHealth,
            float companionMaxHealth,
            String taskKey,
            Component treatName,
            Component speech,
            byte moodOrdinal,
            boolean openIfClosed,
            DialogueSpeaker speaker,
            DialoguePresentation presentation) {
        /** Backwards-compatible constructor: existing call sites address the live companion screen. */
        public OpenDialoguePacket(
                int entityId, boolean manifested, boolean seated, boolean canHug, boolean canSummon,
                int bond, int archiveCount, int sen, int lowSenThreshold, int calibrateCooldownSec,
                float companionHealth, float companionMaxHealth, String taskKey, Component treatName,
                Component speech, byte moodOrdinal, boolean openIfClosed) {
            this(entityId, manifested, seated, canHug, canSummon, bond, archiveCount, sen, lowSenThreshold,
                    calibrateCooldownSec, companionHealth, companionMaxHealth, taskKey, treatName,
                    speech, moodOrdinal, openIfClosed, DialogueSpeaker.WHITE_RABBIT, DialoguePresentation.COMPANION);
        }

        /**
         * Compact narration entry. Never opens the screen unless the player deliberately initiated the
         * reading ({@link #readingRecord}); see {@link #mayOpenScreen()}.
         */
        public static OpenDialoguePacket narration(DialogueSpeaker speaker, Component speech, byte moodOrdinal,
                                                   boolean openIfClosed) {
            return new OpenDialoguePacket(
                    -1, false, false, false, false,
                    0, 0, 0, 0, 0,
                    0.0F, 0.0F,
                    "",
                    Component.empty(),
                    speech,
                    moodOrdinal,
                    openIfClosed,
                    speaker,
                    DialoguePresentation.NARRATION);
        }

        /** Non-modal narration: can update an already-open conversation but never takes over the screen. */
        public static OpenDialoguePacket whisper(DialogueSpeaker speaker, Component speech, byte moodOrdinal) {
            return narration(speaker, speech, moodOrdinal, false);
        }

        /** Deliberate record reading: the only narration presentation allowed to open the reading panel. */
        public static OpenDialoguePacket readingRecord(Component page, byte moodOrdinal) {
            return narration(DialogueSpeaker.RECORD, page, moodOrdinal, true);
        }

        /** Only a player-initiated conversation or a deliberate record reading may take over the screen. */
        public boolean mayOpenScreen() {
            return openIfClosed
                    && (presentation == DialoguePresentation.COMPANION || speaker == DialogueSpeaker.RECORD);
        }

        public OpenDialoguePacket withSpeech(Component nextSpeech, byte nextMoodOrdinal) {
            return new OpenDialoguePacket(
                    entityId, manifested, seated, canHug, canSummon,
                    bond, archiveCount, sen, lowSenThreshold, calibrateCooldownSec,
                    companionHealth, companionMaxHealth, taskKey, treatName,
                    nextSpeech, nextMoodOrdinal, openIfClosed, speaker, presentation);
        }

        public boolean isNarration() {
            return presentation == DialoguePresentation.NARRATION;
        }

        public static void encode(OpenDialoguePacket msg, FriendlyByteBuf buf) {
            buf.writeVarInt(msg.entityId);
            buf.writeBoolean(msg.manifested);
            buf.writeBoolean(msg.seated);
            buf.writeBoolean(msg.canHug);
            buf.writeBoolean(msg.canSummon);
            buf.writeVarInt(msg.bond);
            buf.writeVarInt(msg.archiveCount);
            buf.writeVarInt(msg.sen);
            buf.writeVarInt(msg.lowSenThreshold);
            buf.writeVarInt(msg.calibrateCooldownSec);
            buf.writeFloat(msg.companionHealth);
            buf.writeFloat(msg.companionMaxHealth);
            buf.writeUtf(msg.taskKey, 128);
            buf.writeComponent(msg.treatName);
            buf.writeComponent(msg.speech);
            buf.writeByte(msg.moodOrdinal);
            buf.writeBoolean(msg.openIfClosed);
            buf.writeEnum(msg.speaker);
            buf.writeEnum(msg.presentation);
        }

        public static OpenDialoguePacket decode(FriendlyByteBuf buf) {
            return new OpenDialoguePacket(
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readUtf(128),
                    buf.readComponent(),
                    buf.readComponent(),
                    buf.readByte(),
                    buf.readBoolean(),
                    buf.readEnum(DialogueSpeaker.class),
                    buf.readEnum(DialoguePresentation.class));
        }

        static void handle(OpenDialoguePacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> RabbitDialogueScreen.receiveState(msg)));
            ctx.setPacketHandled(true);
        }
    }

    private CompanionNetwork() {}
}
