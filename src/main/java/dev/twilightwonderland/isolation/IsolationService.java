package dev.twilightwonderland.isolation;

import com.mojang.logging.LogUtils;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.combat.naga.NagaRemnantLedger;
import dev.twilightwonderland.config.WonderlandConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheRadiusPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ForcedChunksSavedData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class IsolationService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<MinecraftServer, IsolationService> SERVICES = new java.util.concurrent.ConcurrentHashMap<>();
    public static final TagKey<Block> EXEMPT = TagKey.create(Registries.BLOCK,
            new ResourceLocation(TwilightWonderland.MOD_ID, "isolation_break_exempt"));
    private static final TicketType<UUID> PREPARATION = TicketType.create("wonderland_fork", UUID::compareTo);
    private static final String BRANCH = "wonderlandIsolationBranch";
    private record Session(ServerPlayer player, IsolationArea area, UUID branch, long graceUntil) {}
    private static final class Preparing {
        final ServerPlayer player;
        final ServerLevel level, source;
        final ChunkPos center;
        final long started;
        final long startedNanos = System.nanoTime();
        final Vec3 sourcePosition;
        final UUID ticket = UUID.randomUUID();
        final List<CompletableFuture<com.mojang.datafixers.util.Either<net.minecraft.world.level.chunk.ChunkAccess,
                ChunkHolder.ChunkLoadingFailure>>> ready = new ArrayList<>();
        Preparing(ServerPlayer player, ServerLevel level, long started) {
            this.player = player; this.level = level; this.source = player.serverLevel();
            this.center = player.chunkPosition(); this.started = started; this.sourcePosition = player.position();
        }
        IsolationArea area() { return IsolationArea.atChunk(center.x, center.z); }
    }
    public final MinecraftServer server;
    public final ServerLevel root;
    public final IsolationDirectory directory;
    public final IsolationMetrics metrics = new IsolationMetrics();
    private long tickStarted;
    private final Path storageRoot;
    private final Map<UUID, ForkLevel> levels = new LinkedHashMap<>();
    private List<ForkLevel> levelsSnapshot = List.of();
    private final Map<UUID, Session> sessions = new LinkedHashMap<>();
    private final Map<UUID, Preparing> preparing = new LinkedHashMap<>();
    private final Map<UUID, Long> idleSince = new HashMap<>();
    private final Set<UUID> draining = new HashSet<>();
    private final RetiredBranchCleanup cleanup;
    private final Map<UUID, Integer> unseenTicks = new HashMap<>();
    private final Map<Long, CompletableFuture<Void>> resetBarriers = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<Long, String> resetStatus = new HashMap<>();
    private final ResetRetryPolicy resetRetries = new ResetRetryPolicy();
    private long lastResetCandidate = Long.MIN_VALUE;
    private boolean stopped;
    private IsolationLoadBudget.Load load = new IsolationLoadBudget.Load(0, 0, 0, 0, 0, 0);

    private IsolationService(MinecraftServer server, ServerLevel root) throws IOException {
        this.server = server;
        this.root = root;
        Path index = indexPath(server);
        storageRoot = index.getParent();
        directory = new IsolationDirectory(index);
        cleanup = new RetiredBranchCleanup(storageRoot.resolve("branches"));
    }

    private static Path indexPath(MinecraftServer server) {
        // Never probe or replay the former world-root isolation history for native Twilight Forest.
        Path dimensionRoot = DimensionType.getStorageFolder(WonderlandLevels.KEY, server.getWorldPath(LevelResource.ROOT));
        return IsolationDirectory.indexIn(dimensionRoot);
    }

    public static IsolationService get(MinecraftServer server) {
        IsolationService service = SERVICES.get(server);
        if (service != null) return service;
        ServerLevel root = server.getLevel(WonderlandLevels.KEY);
        if (root == null) throw new IllegalStateException("Wonderland dimension is not loaded");
        try { service = new IsolationService(server, root); SERVICES.put(server, service); return service; }
        catch (IOException e) { throw new IllegalStateException("Cannot open Wonderland isolation history", e); }
    }
    public static Collection<ForkLevel> levels(MinecraftServer server) {
        IsolationService service = SERVICES.get(server);
        return service == null ? List.of() : service.levelsSnapshot;
    }
    public static boolean managedDimension(ServerLevel level) {
        if (!WonderlandLevels.isWonderland(level)) return false;
        IsolationService service = SERVICES.get(level.getServer());
        return service != null && !service.levelsSnapshot.isEmpty() && service.owns(level);
    }
    private boolean owns(ServerLevel level) {
        return level == root || level instanceof ForkLevel fork && levels.get(fork.branch) == fork;
    }
    @Nullable public static CompletableFuture<Void> readBarrier(ServerLevel level, ChunkPos pos) {
        IsolationService service = SERVICES.get(level.getServer());
        return service == null || level != service.root ? null
                : service.resetBarriers.get(IsolationArea.atChunk(pos.x, pos.z).key());
    }
    public static void awaitReset(ServerLevel level, ChunkPos pos) {
        CompletableFuture<Void> barrier = readBarrier(level, pos);
        if (barrier == null) return;
        if (level.getServer().isSameThread())
            ((IsolationAccess.Chunks) level.getChunkSource().chunkMap).isolation$await(barrier);
        else barrier.join();
    }
    public CompletableFuture<Void> resetCompletion(IsolationArea area) {
        return resetBarriers.getOrDefault(area.key(), CompletableFuture.completedFuture(null));
    }
    public int activeForks() { return levels.size(); }
    public boolean isPreparing(UUID player) { return preparing.containsKey(player); }

    /** Simultaneous newcomers use pristine generation; sequential visitors inherit the settled history. */
    public boolean enter(ServerPlayer player, boolean forceFork) {
        ServerLevel source = player.serverLevel();
        if (stopped || !owns(source) || !player.isAlive()
                || player.isPassenger() || player.isVehicle() || player.isSpectator()) return false;
        IsolationArea area = IsolationArea.at(player.blockPosition());
        IsolationDirectory.Region region = directory.region(area);
        if (region.resetting || resetBarriers.containsKey(area.key()) || preparing.containsKey(player.getUUID())) return false;
        if (preparing.size() >= 2) return false;
        if (source instanceof ForkLevel fork && fork.area.equals(area) && !forceFork) {
            sessions.put(player.getUUID(), new Session(player, fork.area, fork.branch, now() + 100));
            return true;
        }
        boolean occupied = sessions.values().stream().anyMatch(s -> s.area.equals(area) && s.player != player
                && s.player.serverLevel() == source && s.player.isAlive()
                && s.player.position().distanceToSqr(player.position()) < 96 * 96);
        if (!forceFork && !occupied) {
            if (region.retainedBranch != null) {
                try { return prepare(player, open(area, region.retainedBranch, region.epoch)); }
                catch (IOException e) { LOGGER.error("Cannot open retained history", e); return false; }
            }
            sessions.put(player.getUUID(), new Session(player, area, null, now() + 100));
            player.sendSystemMessage(Component.translatable("message.twilight_wonderland.isolation_warning"));
            return true;
        }
        if (levels.size() >= WonderlandConfig.ISOLATION_MAX_FORKS.get() || !canAdmit()) {
            metrics.count("admission_deferred", 1);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.isolation_capacity"), true);
            return false;
        }
        UUID id = UUID.randomUUID();
        region.branches.put(id, false);
        persist(region);
        try {
            ForkLevel fork = open(area, id, region.epoch);
            player.sendSystemMessage(Component.translatable("message.twilight_wonderland.isolation_warning"));
            return prepare(player, fork);
        } catch (IOException | RuntimeException e) {
            region.branches.remove(id); persist(region);
            LOGGER.error("Could not prepare regional fork {}", id, e);
            return false;
        }
    }
    private boolean prepare(ServerPlayer player, ServerLevel destination) {
        if (preparing.size() >= 2 || preparing.containsKey(player.getUUID())) return false;
        Preparing pending = new Preparing(player, destination, now());
        preparing.put(player.getUUID(), pending);
        destination.getChunkSource().addRegionTicket(PREPARATION, pending.center, 2, pending.ticket);
        metrics.count("preparations", 1);
        return true;
    }

    public ForkLevel open(IsolationArea area, UUID id, long epoch) throws IOException {
        ForkLevel found = levels.get(id);
        if (found != null) { draining.remove(id); idleSince.remove(id); return found; }
        if (levels.size() >= WonderlandConfig.ISOLATION_MAX_FORKS.get()) throw new IOException("Active scene budget exhausted");
        Path branches = storageRoot.resolve("branches");
        Files.createDirectories(branches);
        var access = LevelStorageSource.createDefault(branches).createAccess(id.toString());
        ForkLevel fork;
        try { fork = new ForkLevel(server, root, access, id, area, epoch); }
        catch (RuntimeException e) { access.close(); throw e; }
        fork.getChunkSource().setViewDistance(Math.min(server.getPlayerList().getViewDistance(), WonderlandConfig.ISOLATION_VIEW_DISTANCE.get()));
        fork.getChunkSource().setSimulationDistance(Math.min(server.getPlayerList().getSimulationDistance(), WonderlandConfig.ISOLATION_SIMULATION_DISTANCE.get()));
        levels.put(id, fork);
        levelsSnapshot = List.copyOf(levels.values());
        MinecraftForge.EVENT_BUS.post(new LevelEvent.Load(fork));
        // Vanilla only restores these while preparing registered dimensions at server startup.
        // Sparse scenes can reopen later and must restore their own saved tickets as well.
        ForcedChunksSavedData forced = fork.getDataStorage().get(ForcedChunksSavedData::load, "chunks");
        if (forced != null) {
            for (long pos : forced.getChunks()) fork.getChunkSource().updateChunkForced(new ChunkPos(pos), true);
            net.minecraftforge.common.world.ForgeChunkManager.reinstatePersistentChunks(fork, forced);
        }
        return fork;
    }

    /** Explicitly returns to the original world; natural admission can subsequently select retained history. */
    public boolean leave(ServerPlayer player) {
        if (!owns(player.serverLevel())) return false;
        Preparing pending = preparing.get(player.getUUID());
        if (pending != null) cancelPreparation(pending);
        if (player.serverLevel() instanceof ForkLevel) {
            Vec3 safe = safePosition(root, player.position(), player);
            if (safe == null) return prepare(player, root);
            transfer(player, root, safe);
            if (player.serverLevel() != root) return false;
        }
        sessions.remove(player.getUUID());
        clearBranch(player);
        unseenTicks.remove(player.getUUID());
        return true;
    }

    private void transfer(ServerPlayer player, ServerLevel destination, Vec3 pos) {
        player.closeContainer();
        player.teleportTo(destination, pos.x, pos.y, pos.z, player.getYRot(), player.getXRot());
        if (player.serverLevel() != destination) return;
        int radius = destination instanceof ForkLevel ? Math.min(server.getPlayerList().getViewDistance(),
                WonderlandConfig.ISOLATION_VIEW_DISTANCE.get()) : server.getPlayerList().getViewDistance();
        player.connection.send(new ClientboundSetChunkCacheRadiusPacket(radius));
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        if (destination instanceof ForkLevel fork) {
            CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
            data.putUUID(BRANCH, fork.branch);
            player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
            sessions.put(player.getUUID(), new Session(player, fork.area, fork.branch, now() + 100));
        } else {
            clearBranch(player);
            sessions.put(player.getUUID(), new Session(player, IsolationArea.at(player.blockPosition()), null, now() + 100));
        }
    }

    @Nullable private static Vec3 safePosition(ServerLevel level, Vec3 wanted, ServerPlayer player) {
        BlockPos base = BlockPos.containing(wanted);
        // Check the entire collision/search neighborhood before using APIs that can load chunks.
        for (int x = (base.getX() - 4) >> 4; x <= (base.getX() + 4) >> 4; x++)
            for (int z = (base.getZ() - 4) >> 4; z <= (base.getZ() + 4) >> 4; z++)
                if (level.getChunkSource().getChunkNow(x, z) == null) return null;
        for (int radius = 0; radius <= 3; radius++) {
            for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
                BlockPos column = base.offset(x, 0, z);
                int floor = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
                for (int y : new int[]{base.getY(), base.getY() + 1, floor}) {
                    BlockPos feet = new BlockPos(column.getX(), y, column.getZ());
                    Vec3 at = Vec3.atBottomCenterOf(feet);
                    AABB box = player.getBoundingBox().move(at.subtract(player.position()));
                    if (level.getWorldBorder().isWithinBounds(feet) && level.noCollision(player, box)
                            && !level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty()
                            && level.getFluidState(feet).isEmpty()) return at;
                }
            }
        }
        return null;
    }

    public void tick(BooleanSupplier haveTime) {
        if (stopped) return;
        long started = System.nanoTime();
        long maintenanceDeadline = started + 2_000_000;
        BooleanSupplier maintenance = () -> haveTime.getAsBoolean() && System.nanoTime() < maintenanceDeadline;
        for (ForkLevel level : List.copyOf(levels.values())) {
            long sceneStarted = System.nanoTime();
            MinecraftForge.EVENT_BUS.post(new TickEvent.LevelTickEvent(net.minecraftforge.fml.LogicalSide.SERVER, TickEvent.Phase.START, level, maintenance));
            level.tick(maintenance);
            MinecraftForge.EVENT_BUS.post(new TickEvent.LevelTickEvent(net.minecraftforge.fml.LogicalSide.SERVER, TickEvent.Phase.END, level, maintenance));
            metrics.record("scene_tick", System.nanoTime() - sceneStarted);
        }
        metrics.record("all_scenes", System.nanoTime() - started);
        if (now() % 20 == 0) sampleLoad();
        // A recovering server can report no spare time for many ticks. Provide bounded progress
        // without waiting for completion; ticket cleanup is owned by cancel/transfer/logout.
        if (!preparing.isEmpty() && now() % 10 == 0) {
            long deadline = System.nanoTime() + 1_000_000;
            int polled = 0;
            for (Preparing pending : List.copyOf(preparing.values()))
                while (polled < 2 && System.nanoTime() < deadline && pending.level.getChunkSource().pollTask()) polled++;
        }
        int requests = 2;
        for (Preparing pending : List.copyOf(preparing.values())) {
            ServerPlayer player = pending.player;
            if (!player.isAlive() || player.hasDisconnected() || player.serverLevel() != pending.source
                    || System.nanoTime() - pending.startedNanos > 10_000_000_000L
                    || player.position().distanceToSqr(pending.sourcePosition) > 8 * 8) {
                metrics.count("preparation_cancelled", 1);
                LOGGER.debug("Cancelled preparation: age={} requested={} ready={} alive={} same_source={} distance={}",
                        now() - pending.started, pending.ready.size(), pending.ready.stream().filter(CompletableFuture::isDone).count(),
                        player.isAlive(), player.serverLevel() == pending.source, player.position().distanceToSqr(pending.sourcePosition));
                cancelPreparation(pending); continue;
            }
            while (requests > 0 && pending.ready.size() < 9
                    && (haveTime.getAsBoolean() || now() % 10 == 0)) {
                int index = pending.ready.size();
                pending.ready.add(((IsolationAccess.Preparation) pending.level.getChunkSource()).isolation$request(
                        pending.center.x + index / 3 - 1, pending.center.z + index % 3 - 1, ChunkStatus.FULL, true));
                requests--;
            }
            if (pending.ready.size() < 9 || pending.ready.stream().anyMatch(f -> !f.isDone())) continue;
            try {
                if (pending.ready.stream().anyMatch(f -> f.join().right().isPresent())) {
                    cancelPreparation(pending); continue;
                }
                Vec3 pos = safePosition(pending.level, player.position(), player);
                // FULL generation can finish before the holder is promoted to an accessible chunk.
                if (pos == null) continue;
                transfer(player, pending.level, pos);
                metrics.record("prepare_latency", System.nanoTime() - pending.startedNanos);
            } catch (RuntimeException e) { LOGGER.warn("Fork preparation failed", e); }
            cancelPreparation(pending);
        }
        if (now() % 10 == 0) routePlayers();
        if (now() % 10 == 0 && haveTime.getAsBoolean()) closeIdleForks();
        if (now() % 40 == 0) {
            Set<IsolationArea> occupiedAreas = new HashSet<>();
            sessions.values().forEach(s -> occupiedAreas.add(s.area));
            preparing.values().forEach(p -> occupiedAreas.add(p.area()));
            Set<IsolationArea> openAreas = new HashSet<>();
            levelsSnapshot.forEach(l -> openAreas.add(l.area));
            List<IsolationDirectory.Region> candidates = new ArrayList<>(directory.workRegions());
            int previous = -1;
            for (int i = 0; i < candidates.size(); i++)
                if (candidates.get(i).area.key() == lastResetCandidate) previous = i;
            if (!candidates.isEmpty()) Collections.rotate(candidates, -(previous + 1));
            for (IsolationDirectory.Region region : candidates) {
                boolean occupied = occupiedAreas.contains(region.area);
                boolean open = openAreas.contains(region.area);
                if (!occupied && !open && region.resetPending && !resetBarriers.containsKey(region.area.key())
                        && resetRetries.ready(region.area.key(), region.epoch, now())) {
                    lastResetCandidate = region.area.key();
                    tryReset(region);
                    break; // One attempt, including a failed one; round-robin avoids starvation.
                }
                else if (!occupied && !open && !region.resetPending && !region.branches.isEmpty()) {
                    Set<UUID> retired = region.settle();
                    persist(region);
                    retired.forEach(this::retireBranch);
                }
            }
        }
        metrics.record("isolation_total", System.nanoTime() - started);
    }
    private void cancelPreparation(Preparing pending) {
        preparing.remove(pending.player.getUUID());
        pending.level.getChunkSource().removeRegionTicket(PREPARATION, pending.center, 2, pending.ticket);
    }
    private void routePlayers() {
        sessions.entrySet().removeIf(entry -> !entry.getValue().player.isAlive() || entry.getValue().player.hasDisconnected()
                || !owns(entry.getValue().player.serverLevel()));
        for (ForkLevel level : List.copyOf(levels.values())) {
            for (ServerPlayer player : List.copyOf(level.players())) {
                if (!level.area.equals(IsolationArea.at(player.blockPosition())) && !preparing.containsKey(player.getUUID()))
                    routeBoundary(player);
                else if (!sessions.containsKey(player.getUUID()))
                    sessions.put(player.getUUID(), new Session(player, level.area, level.branch, now() + 100));
            }
        }
        if (!WonderlandConfig.ISOLATION_ENABLED.get()) return;
        IsolationSpatialIndex<Session> nearby = new IsolationSpatialIndex<>();
        sessions.values().forEach(s -> nearby.add(s.player.serverLevel(), s.player.getX(), s.player.getZ(), s));
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            if (!owns(player.serverLevel()) || !player.isAlive() || player.isSpectator() || player.isCreative()) continue;
            if (preparing.containsKey(player.getUUID())) continue;
            Session old = sessions.get(player.getUUID());
            IsolationArea area = IsolationArea.at(player.blockPosition());
            if (player.serverLevel() instanceof ForkLevel fork) {
                if (!fork.area.equals(area)) { routeBoundary(player); continue; }
                if (old == null || !Objects.equals(old.branch, fork.branch)) {
                    sessions.put(player.getUUID(), new Session(player, fork.area, fork.branch, now() + 100));
                    continue;
                }
            }
            if (old == null || !old.area.equals(area) || old.branch != null && player.serverLevel() == root) {
                if (directory.region(area).retainedBranch != null) enter(player, false);
                else {
                    sessions.put(player.getUUID(), new Session(player, area, null, now() + 100));
                    player.sendSystemMessage(Component.translatable("message.twilight_wonderland.isolation_warning"));
                }
                continue;
            }
            if (old.graceUntil > now() || preparing.containsKey(player.getUUID()) || player.isPassenger() || player.isVehicle()) continue;
            List<Session> peers = nearby.nearby(player.serverLevel(), player.getX(), player.getZ());
            boolean olderPeer = peers.stream().anyMatch(peer -> peer.player != player && peer.area.equals(area)
                    && Objects.equals(peer.branch, old.branch) && peer.player.serverLevel() == player.serverLevel()
                    && peer.player.position().distanceToSqr(player.position()) < 96 * 96
                    && (peer.graceUntil < old.graceUntil || peer.graceUntil == old.graceUntil
                    && peer.player.getUUID().compareTo(player.getUUID()) < 0));
            if (!olderPeer) { unseenTicks.remove(player.getUUID()); continue; }
            boolean observed = peers.stream().anyMatch(peer -> peer.player != player && peer.area.equals(area)
                    && Objects.equals(peer.branch, old.branch) && peer.player.serverLevel() == player.serverLevel()
                    && (sees(peer.player, player) || sees(player, peer.player)));
            if (observed || combatLocked(player)) { unseenTicks.remove(player.getUUID()); continue; }
            int unseen = unseenTicks.merge(player.getUUID(), 10, Integer::sum);
            if (unseen >= 40 && enter(player, true)) unseenTicks.remove(player.getUUID());
        }
    }
    private static boolean sees(ServerPlayer observer, ServerPlayer subject) {
        if (observer.distanceToSqr(subject) < 4 * 4) return true;
        Vec3 direction = subject.getEyePosition().subtract(observer.getEyePosition());
        return direction.lengthSqr() < 96 * 96 && observer.getLookAngle().dot(direction.normalize()) > .15 && observer.hasLineOfSight(subject);
    }
    private static boolean combatLocked(ServerPlayer player) {
        return player.tickCount - player.getLastHurtByMobTimestamp() < 100 && player.getLastHurtByMob() != null
                || !player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(32),
                mob -> mob.getTarget() == player).isEmpty();
    }
    private void routeBoundary(ServerPlayer player) {
        IsolationArea next = IsolationArea.at(player.blockPosition());
        if (!WonderlandConfig.ISOLATION_ENABLED.get() || directory.region(next).retainedBranch == null) {
            leave(player); return;
        }
        enter(player, false); // Resolve the final retained scene directly; no intermediate root respawn.
    }
    private void closeIdleForks() {
        for (ForkLevel level : List.copyOf(levels.values())) {
            boolean inUse = !level.players().isEmpty() || preparing.values().stream().anyMatch(p -> p.level == level);
            if (inUse) { idleSince.remove(level.branch); draining.remove(level.branch); continue; }
            long idle = idleSince.computeIfAbsent(level.branch, id -> now());
            int grace = levels.size() >= WonderlandConfig.ISOLATION_MAX_FORKS.get() ? 40 : 200;
            if (now() - idle < grace) continue;
            if (net.minecraftforge.common.world.ForgeChunkManager.hasForcedChunks(level)) continue;
            if (draining.add(level.branch)) {
                level.getChunkSource().removeTicketsOnClosing();
                level.save(null, false, false);
                break;
            }
            if (level.getChunkSource().chunkMap.hasWork()) continue;
            try { closeFork(level); }
            catch (IOException e) { LOGGER.error("Could not close fork {}", level.branch, e); }
            break; // Never synchronously close several worlds in one maintenance slice.
        }
    }
    public void closeFork(ForkLevel level) throws IOException {
        if (!level.players().isEmpty()) throw new IllegalStateException("Cannot close occupied fork");
        long started = System.nanoTime();
        level.getChunkSource().removeTicketsOnClosing();
        level.save(null, true, false);
        MinecraftForge.EVENT_BUS.post(new LevelEvent.Unload(level));
        level.close();
        levels.remove(level.branch);
        levelsSnapshot = List.copyOf(levels.values());
        idleSince.remove(level.branch);
        draining.remove(level.branch);
        metrics.record("scene_close", System.nanoTime() - started);
    }
    public static void broken(ServerPlayer player, BlockPos pos, BlockState original) {
        ServerLevel level = player.serverLevel();
        if (!WonderlandLevels.isWonderland(level) || player instanceof FakePlayer || original.isAir() || original.is(EXEMPT)) return;
        IsolationService service = SERVICES.get(player.server);
        if (service == null || !service.owns(level)
                || !WonderlandConfig.ISOLATION_ENABLED.get() && !service.sessions.containsKey(player.getUUID())) return;
        IsolationArea area = IsolationArea.at(pos);
        if (level instanceof ForkLevel fork && !fork.area.equals(area)) return;
        IsolationDirectory.Region region = service.directory.region(area);
        UUID branch = level instanceof ForkLevel fork ? fork.branch : null;
        boolean wasPending = region.resetPending;
        boolean already = Objects.equals(branch, region.retainedBranch) ? region.retainedBroken : region.branches.getOrDefault(branch, false);
        if (already) return;
        region.broken(branch);
        service.persist(region);
        if (!wasPending && region.resetPending) {
            for (Session session : service.sessions.values())
                if (session.area.equals(area)) session.player.sendSystemMessage(
                        Component.translatable("message.twilight_wonderland.isolation_marked"));
        }
    }

    /** Invoked only after every relevant chunk and entity section has completed unloading. */
    public boolean tryReset(IsolationDirectory.Region region) {
        IsolationArea area = region.area;
        if (!region.resetting && !resetRetries.ready(area.key(), region.epoch, now())) return false;
        if (!region.resetPending || !resetBarriers.isEmpty()
                || levels.values().stream().anyMatch(l -> l.area.equals(area))
                || root.players().stream().anyMatch(p -> area.near(p.blockPosition(), server.getPlayerList().getViewDistance() + 8))) return false;
        IsolationAccess.Chunks chunks = (IsolationAccess.Chunks) root.getChunkSource().chunkMap;
        IsolationAccess.Entities entities = (IsolationAccess.Entities) ((IsolationAccess.Level) root).isolation$entities();
        if (chunks.isolation$hasChunks(area, 1) || entities.isolation$busy(area)) {
            resetRetries.defer(area.key(), region.epoch, now(), false);
            resetStatus.put(area.key(), "waiting_for_unload"); return false;
        }
        CompletableFuture<Void> barrier = new CompletableFuture<>();
        resetBarriers.put(area.key(), barrier);
        IOWorker terrain = ((IsolationAccess.Storage) root.getChunkSource().chunkMap).isolation$worker();
        IOWorker entityStore = entities.isolation$worker();
        IOWorker poiStore = ((IsolationAccess.Storage) root.getPoiManager()).isolation$worker();
        var executor = chunks.isolation$executor();
        long started = System.nanoTime();
        resetStatus.put(area.key(), "checking_storage");
        var terrainPositions = ((IsolationAccess.Worker) terrain).isolation$existing(area);
        var entityPositions = ((IsolationAccess.Worker) entityStore).isolation$existing(area);
        var poiPositions = ((IsolationAccess.Worker) poiStore).isolation$existing(area);
        Set<UUID> encounters = java.util.concurrent.ConcurrentHashMap.newKeySet();
        encounters.addAll(region.retiredEncounters);
        java.util.concurrent.atomic.AtomicBoolean spanning = new java.util.concurrent.atomic.AtomicBoolean();
        boolean recovering = region.resetting;
        CompletableFuture<Void> work = CompletableFuture.allOf(terrainPositions, entityPositions, poiPositions)
                .thenComposeAsync(ignored -> {
                    metrics.count("reset_terrain_scans", terrainPositions.join().size());
                    return IsolationStorageJobs.scan(terrain, terrainPositions.join(),
                            new net.minecraft.nbt.visitors.FieldSelector(CompoundTag.TYPE, "structures"),
                            tag -> { if (!recovering && crossesBoundary(Optional.of(tag), area)) spanning.set(true); });
                }, executor).thenCompose(ignored -> {
                    if (spanning.get()) return CompletableFuture.completedFuture(null);
                    return IsolationStorageJobs.scan(entityStore, entityPositions.join(),
                            new net.minecraft.nbt.visitors.FieldSelector(net.minecraft.nbt.ListTag.TYPE, "Entities"),
                            tag -> collectRetiredEncounters(tag, encounters));
                }).thenComposeAsync(ignored -> {
                    if (spanning.get()) return CompletableFuture.completedFuture(null);
                    // Persist the complete recovery intent before any destructive operation.
                    region.resetting = true;
                    region.retiredEncounters.addAll(encounters);
                    persist(region);
                    chunks.isolation$forget(area);
                    ((IsolationAccess.Level) root).isolation$clearStructureCache(area);
                    ((IsolationAccess.Poi) root.getPoiManager()).isolation$evict(area);
                    resetStatus.put(area.key(), "clearing_storage");
                    metrics.count("reset_records_erased", terrainPositions.join().size()
                            + entityPositions.join().size() + poiPositions.join().size());
                    return CompletableFuture.allOf(IsolationStorageJobs.erase(terrain, terrainPositions.join()),
                            IsolationStorageJobs.erase(entityStore, entityPositions.join()),
                            IsolationStorageJobs.erase(poiStore, poiPositions.join()))
                            .thenCompose(done -> CompletableFuture.allOf(terrain.synchronize(true),
                                    entityStore.synchronize(true), poiStore.synchronize(true)));
                }, executor);
        work.whenCompleteAsync((ignored, failure) -> {
            if (failure != null) {
                resetStatus.put(area.key(), "reset_io_failed");
                barrier.completeExceptionally(failure); // Keep failed reads gated until recovery/restart.
                LOGGER.error("Isolation reset failed; reads remain gated and recovery intent is retained", failure);
                return;
            }
            try {
                if (spanning.get()) {
                    resetStatus.put(area.key(), "spanning_structure");
                    resetRetries.defer(area.key(), region.epoch, now(), true);
                } else {
                    encounters.forEach(id -> NagaRemnantLedger.get(root).finish(id));
                    root.getDataStorage().save();
                    Set<UUID> retired = new HashSet<>(region.branches.keySet());
                    if (region.retainedBranch != null) retired.add(region.retainedBranch);
                    region.resetComplete();
                    resetRetries.invalidate(area.key());
                    persist(region);
                    retired.forEach(this::retireBranch);
                    resetStatus.put(area.key(), "regenerated_on_next_load");
                    LOGGER.info("Retired isolation region {},{} asynchronously; {} stored records; {} ms elapsed",
                            area.x(), area.z(), terrainPositions.join().size() + entityPositions.join().size()
                                    + poiPositions.join().size(), (System.nanoTime() - started) / 1_000_000);
                }
                metrics.record("reset_elapsed", System.nanoTime() - started);
                resetBarriers.remove(area.key());
                barrier.complete(null);
            } catch (RuntimeException e) {
                resetStatus.put(area.key(), "reset_io_failed");
                barrier.completeExceptionally(e);
                LOGGER.error("Could not finalize isolation reset", e);
            }
        }, executor);
        return true;
    }
    /** Closed private scene data is discarded only after metadata no longer refers to it. */
    private void retireBranch(UUID id) {
        if (levels.containsKey(id) || directory.owning(id).isPresent()) return;
        cleanup.enqueue(id);
    }
    private static void collectRetiredEncounters(CompoundTag tag, Set<UUID> retired) {
        for (var entity : tag.getList("Entities", 10)) {
            CompoundTag row = (CompoundTag) entity;
            if (row.getString("id").equals("twilightforest:naga") && row.hasUUID("UUID")) retired.add(row.getUUID("UUID"));
            if (row.getString("id").equals("twilight_wonderland:naga_remnant") && row.hasUUID("Encounter")) retired.add(row.getUUID("Encounter"));
        }
    }
    private static boolean crossesBoundary(Optional<CompoundTag> optional, IsolationArea area) {
        if (optional.isEmpty()) return false;
        CompoundTag structures = optional.get().getCompound("structures");
        CompoundTag refs = structures.getCompound("References");
        for (String key : refs.getAllKeys()) for (long packed : refs.getLongArray(key)) {
            ChunkPos pos = new ChunkPos(packed);
            if (!area.contains(pos.x, pos.z)) return true;
        }
        CompoundTag starts = structures.getCompound("starts");
        for (String key : starts.getAllKeys()) for (var child : starts.getCompound(key).getList("Children", 10)) {
            int[] box = ((CompoundTag) child).getIntArray("BB");
            if (box.length == 6 && (!area.contains(box[0] >> 4, box[2] >> 4) || !area.contains(box[3] >> 4, box[5] >> 4))) return true;
        }
        return false;
    }
    public String status(IsolationArea area) {
        var region = directory.region(area);
        return "region=" + area.x() + "," + area.z() + " epoch=" + region.epoch + " forks=" + region.branches.size()
                + " retained=" + (region.retainedBranch == null ? "original" : region.retainedBranch)
                + " pending=" + region.resetPending + " state=" + resetStatus.getOrDefault(area.key(), "active")
                + " load=" + load + " can_admit=" + canAdmit();
    }
    private void sampleLoad() {
        int chunks = 0, entities = 0, blockEntities = 0;
        for (ForkLevel level : levelsSnapshot) {
            int[] counts = ((IsolationAccess.Chunks) level.getChunkSource().chunkMap).isolation$loadCounts();
            chunks += counts[0]; blockEntities += counts[1];
            for (var ignored : level.getAllEntities()) entities++;
        }
        var ticks = metrics.summary("full_tick");
        load = new IsolationLoadBudget.Load(chunks, entities, blockEntities, preparing.size(), ticks.samples(), ticks.p95Ms());
    }
    private boolean canAdmit() {
        var current = new IsolationLoadBudget.Load(load.chunkHolders(), load.entities(), load.blockEntities(),
                preparing.size(), load.tickSamples(), load.p95Ms());
        return IsolationLoadBudget.allows(current, new IsolationLoadBudget.Limits(
                WonderlandConfig.ISOLATION_MAX_CHUNKS.get(), WonderlandConfig.ISOLATION_MAX_ENTITIES.get(),
                WonderlandConfig.ISOLATION_MAX_BLOCK_ENTITIES.get(), 2, WonderlandConfig.ISOLATION_ADMISSION_MS.get()));
    }
    public void retryReset(IsolationArea area) {
        resetRetries.invalidate(area.key());
        resetStatus.remove(area.key());
    }
    private long now() { return root.getGameTime(); }
    public static void tickStarted(MinecraftServer server) {
        IsolationService service = SERVICES.get(server);
        if (service != null) service.tickStarted = System.nanoTime();
    }
    public static void tickFinished(MinecraftServer server) {
        IsolationService service = SERVICES.get(server);
        if (service != null && service.tickStarted != 0) {
            service.metrics.record("full_tick", System.nanoTime() - service.tickStarted);
            service.tickStarted = 0;
        }
    }
    private void persist() {
        try { directory.save(); }
        catch (IOException e) { throw new IllegalStateException("Cannot persist isolation history; refusing unsafe continuation", e); }
    }
    private void persist(IsolationDirectory.Region region) {
        long started = System.nanoTime();
        try { directory.save(region); }
        catch (IOException e) { throw new IllegalStateException("Cannot journal isolation history", e); }
        metrics.record("metadata_append", System.nanoTime() - started);
    }
    private static void clearBranch(ServerPlayer player) {
        player.getPersistentData().getCompound(TwilightWonderland.MOD_ID).remove(BRANCH);
    }
    public static void teleported(ServerPlayer player) {
        IsolationService service = SERVICES.get(player.server);
        if (service == null) return;
        ServerLevel level = player.serverLevel();
        if (!service.owns(level)) {
            service.sessions.remove(player.getUUID()); clearBranch(player); return;
        }
        UUID branch = level instanceof ForkLevel f ? f.branch : null;
        if (branch == null) {
            clearBranch(player);
            if (!WonderlandConfig.ISOLATION_ENABLED.get() && !service.sessions.containsKey(player.getUUID())) return;
        } else {
            CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
            data.putUUID(BRANCH, branch);
            player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
        }
        service.sessions.put(player.getUUID(), new Session(player, IsolationArea.at(player.blockPosition()), branch, service.now() + 100));
    }

    @SubscribeEvent public static void tickServer(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (WonderlandConfig.ISOLATION_ENABLED.get() && server.getLevel(WonderlandLevels.KEY) != null) get(server);
        IsolationService service = SERVICES.get(server);
        if (service != null) service.tick(event::haveTime);
    }
    public static void recoverExisting(MinecraftServer server) {
        ServerLevel level = server.getLevel(WonderlandLevels.KEY);
        if (level == null || !IsolationDirectory.hasHistory(indexPath(server))) return;
        IsolationService service = get(server);
        for (var region : service.directory.regions()) {
            if (!region.resetting) continue;
            if (!service.tryReset(region))
                throw new IllegalStateException("Interrupted Wonderland isolation reset could not be recovered before loading players: " + region.area);
            ((IsolationAccess.Chunks) level.getChunkSource().chunkMap).isolation$await(service.resetCompletion(region.area));
        }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            IsolationService service = SERVICES.get(player.server);
            if (service != null) {
                service.sessions.remove(player.getUUID());
                Preparing pending = service.preparing.get(player.getUUID());
                if (pending != null) service.cancelPreparation(pending);
            }
        }
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || player.serverLevel() != player.server.getLevel(WonderlandLevels.KEY)) return;
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        if (!data.hasUUID(BRANCH)) return;
        IsolationService service = get(player.server);
        UUID id = data.getUUID(BRANCH);
        var region = service.directory.owning(id);
        if (region.isEmpty() || region.get().resetting) { clearBranch(player); return; }
        try {
            ForkLevel level = service.open(region.get().area, id, region.get().epoch);
            service.prepare(player, level);
        } catch (IOException e) { LOGGER.error("Cannot restore player's fork {}", id, e); }
    }
    @SubscribeEvent public static void stopping(ServerStoppingEvent event) {
        IsolationService service = SERVICES.get(event.getServer());
        if (service != null) {
            service.stopped = true;
            for (CompletableFuture<Void> reset : List.copyOf(service.resetBarriers.values())) {
                try { ((IsolationAccess.Chunks) service.root.getChunkSource().chunkMap).isolation$await(reset); }
                catch (RuntimeException e) { LOGGER.error("Preserving failed reset for restart recovery", e); }
            }
            service.persist();
        }
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        IsolationService service = SERVICES.remove(event.getServer());
        if (service != null) service.cleanup.close();
    }
}
