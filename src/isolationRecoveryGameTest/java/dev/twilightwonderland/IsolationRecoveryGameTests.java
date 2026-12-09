package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.combat.naga.NagaRemnantLedger;
import dev.twilightwonderland.isolation.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.common.world.ForgeChunkManager;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Two separate JVM launches: prepare a partial-reset journal, then verify normal startup replay. */
@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class IsolationRecoveryGameTests {
    private static final IsolationArea RESET_AREA = new IsolationArea(100, 100);
    private static final IsolationArea SAVED_AREA = new IsolationArea(0, 0);
    private static final ChunkPos RESET_CHUNK = new ChunkPos(RESET_AREA.minX() + 4, RESET_AREA.minZ() + 4);
    private static final ChunkPos NEIGHBOR = new ChunkPos(RESET_AREA.maxX() + 1, RESET_AREA.minZ() + 4);
    private static final BlockPos TRACE = new BlockPos(128, 220, 128);
    private static final ChunkPos VANILLA_FORCED = new ChunkPos(TRACE);
    private static final ChunkPos FORGE_FORCED = new ChunkPos(VANILLA_FORCED.x - 8, VANILLA_FORCED.z);
    private static final UUID HISTORY = UUID.fromString("f7617b02-2026-4000-8000-000000000001");
    private static final UUID RETIRED = UUID.fromString("f7617b02-2026-4000-8000-000000000002");
    private static final UUID SURVIVING = UUID.fromString("f7617b02-2026-4000-8000-000000000003");
    private static final UUID PART = UUID.fromString("f7617b02-2026-4000-8000-000000000004");
    private static IsolationService staged;
    private static boolean recoveredBeforeStarting;

    @SubscribeEvent public static void checkStartupRecovery(ServerStartingEvent event) {
        if ("prepare".equals(System.getProperty("wonderland.isolationRecoveryPhase"))) return;
        IsolationService service = IsolationService.get(event.getServer());
        var region = service.directory.region(RESET_AREA);
        recoveredBeforeStarting = region.epoch == 1 && !region.resetPending && !region.resetting;
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void interruptedResetAndSavedBranchSurviveAProcessRestart(GameTestHelper helper) throws Exception {
        IsolationService service = IsolationService.get(helper.getLevel().getServer());
        helper.assertTrue(service.root == service.server.getLevel(WonderlandLevels.KEY),
                "Recovery must operate on the registered Wonderland root");
        if ("prepare".equals(System.getProperty("wonderland.isolationRecoveryPhase"))) {
            prepare(helper, service);
            helper.succeed();
            return;
        }
        var region = service.directory.region(RESET_AREA);
        helper.assertTrue(recoveredBeforeStarting && region.epoch == 1 && !region.resetPending && !region.resetting,
                "Startup must finish the interrupted reset before ServerStartingEvent and GameTests");
        helper.assertTrue(terrain(service).loadAsync(RESET_CHUNK).join().isEmpty()
                        && entities(service).loadAsync(RESET_CHUNK).join().isEmpty()
                        && poi(service).loadAsync(RESET_CHUNK).join().isEmpty(),
                "Startup replay must clear the remaining terrain, entity and POI records");
        helper.assertTrue(terrain(service).loadAsync(NEIGHBOR).join().orElseThrow().getBoolean("RecoveryNeighbor"),
                "Startup replay must preserve the neighbor outside the reset area");
        NagaRemnantLedger ledger = NagaRemnantLedger.get(service.root);
        helper.assertTrue(ledger.remaining(RETIRED) == 0 && ledger.remaining(SURVIVING) == 1,
                "The saved encounter journal must finish cleanup even after entity NBT was already erased");

        var saved = service.directory.region(SAVED_AREA);
        helper.assertTrue(HISTORY.equals(saved.retainedBranch) && saved.retainedBroken,
                "Restart must preserve the sole edited history");
        ForkLevel reopened = service.open(SAVED_AREA, HISTORY, saved.epoch);
        ReturningPlayer[] returning = new ReturningPlayer[1];
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(reopened.getChunkSource().getChunkNow(VANILLA_FORCED.x, VANILLA_FORCED.z) != null,
                    "Saved vanilla forced chunk must load without a player or a new chunk request");
            helper.assertTrue(reopened.getChunkSource().getChunkNow(FORGE_FORCED.x, FORGE_FORCED.z) != null,
                    "Saved Forge forced chunk must load without a player or a new chunk request");
        }).thenIdle(60).thenExecute(() -> {
            helper.assertTrue(IsolationService.levels(service.server).contains(reopened),
                    "Idle collection must keep a persistently forced scene open");
            helper.assertTrue(reopened.getBlockState(TRACE).is(Blocks.DIAMOND_BLOCK),
                    "The reopened branch must retain its actual saved blocks");

            ReturningPlayer player = new ReturningPlayer(service.root);
            returning[0] = player;
            player.moveTo(TRACE.getX() + 1.5, TRACE.getY(), TRACE.getZ() + .5, 0, 0);
            CompoundTag data = new CompoundTag();
            data.putUUID("wonderlandIsolationBranch", HISTORY);
            player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
            service.root.addNewPlayer(player);
            // Packet-capture fixture has no Netty handshake; exercise our registered handler directly.
            IsolationService.login(new PlayerEvent.PlayerLoggedInEvent(player));
            helper.assertTrue(service.isPreparing(player.getUUID()), "Login must queue preparation");
        }).thenWaitUntil(() -> helper.assertTrue(returning[0].serverLevel() == reopened,
                "The login handler must restore the saved history asynchronously"))
          .thenExecute(() -> helper.assertTrue(service.leave(returning[0]), "Return preparation must be accepted"))
          .thenWaitUntil(() -> helper.assertTrue(returning[0].serverLevel() == service.root,
                  "Waiting for prepared return; queued=" + service.isPreparing(returning[0].getUUID()) + " " + service.metrics.describe()))
          .thenExecute(() -> {
            ReturningPlayer player = returning[0];
            service.root.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            reopened.setChunkForced(VANILLA_FORCED.x, VANILLA_FORCED.z, false);
            ForgeChunkManager.forceChunk(reopened, TwilightWonderland.MOD_ID, TRACE,
                    FORGE_FORCED.x, FORGE_FORCED.z, false, true);
            try {
                service.closeFork(reopened);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            terrain(service).store(NEIGHBOR, null).join();
            ledger.finish(SURVIVING);
        }).thenSucceed();
    }

    private static void prepare(GameTestHelper helper, IsolationService service) throws Exception {
        var reset = service.directory.region(RESET_AREA);
        helper.assertTrue(reset.epoch == 0 && !reset.resetPending, "Prepare requires a fresh recovery fixture world");
        var saved = service.directory.region(SAVED_AREA);
        saved.retainedBranch = HISTORY;
        saved.retainedBroken = true;
        ForkLevel fork = service.open(SAVED_AREA, HISTORY, saved.epoch);
        fork.setBlock(TRACE, Blocks.DIAMOND_BLOCK.defaultBlockState(), 3);
        fork.setBlock(TRACE.east().below(), Blocks.STONE.defaultBlockState(), 3);
        fork.setChunkForced(VANILLA_FORCED.x, VANILLA_FORCED.z, true);
        ForgeChunkManager.forceChunk(fork, TwilightWonderland.MOD_ID, TRACE,
                FORGE_FORCED.x, FORGE_FORCED.z, true, true);
        service.directory.save();
        var storage = service.server.getWorldPath(LevelResource.ROOT).resolve("dimensions/twilight_wonderland/wonderland/isolation");
        helper.assertTrue(Files.isRegularFile(storage.resolve("index.dat"))
                        && Files.isDirectory(storage.resolve("branches").resolve(HISTORY.toString())),
                "Snapshot and branch storage must both be under the new Wonderland dimension");
        staged = service;
    }

    /** Stage after normal service shutdown starts, so no scheduler can consume the journal in this JVM. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void stageInterruptedReset(ServerStoppingEvent event) throws Exception {
        if (staged == null || staged.server != event.getServer()) return;
        IsolationService service = staged;
        staged = null;
        CompoundTag old = new CompoundTag();
        old.putBoolean("OldRecoveryHistory", true);
        CompoundTag neighbor = new CompoundTag();
        neighbor.putBoolean("RecoveryNeighbor", true);
        terrain(service).store(RESET_CHUNK, old.copy()).join();
        terrain(service).store(NEIGHBOR, neighbor).join();
        entities(service).store(RESET_CHUNK, null).join();
        poi(service).store(RESET_CHUNK, old.copy()).join();
        CompletableFuture.allOf(terrain(service).synchronize(true), entities(service).synchronize(true),
                poi(service).synchronize(true)).join();
        NagaRemnantLedger ledger = NagaRemnantLedger.get(service.root);
        ledger.put(RETIRED, PART, 10, 20);
        ledger.put(SURVIVING, PART, 10, 20);
        service.root.getDataStorage().save();
        var region = service.directory.region(RESET_AREA);
        region.resetPending = true;
        region.resetting = true;
        region.retiredEncounters.add(RETIRED);
        service.directory.save(region); // Newer than the shutdown snapshot: the next JVM must replay the journal.
    }

    private static IOWorker terrain(IsolationService service) {
        return ((IsolationAccess.Storage) service.root.getChunkSource().chunkMap).isolation$worker();
    }
    private static IOWorker entities(IsolationService service) {
        return ((IsolationAccess.Entities) ((IsolationAccess.Level) service.root).isolation$entities()).isolation$worker();
    }
    private static IOWorker poi(IsolationService service) {
        return ((IsolationAccess.Storage) service.root.getPoiManager()).isolation$worker();
    }
    private static final class ReturningPlayer extends ServerPlayer {
        ReturningPlayer(ServerLevel level) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "ReturningFixture"));
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet) {}
                @Override public void disconnect(net.minecraft.network.chat.Component reason) {}
            };
        }
        @Override public boolean hasDisconnected() { return false; }
    }
}
