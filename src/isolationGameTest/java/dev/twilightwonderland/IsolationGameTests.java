package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.combat.naga.NagaAccess;
import dev.twilightwonderland.combat.naga.NagaEntities;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.isolation.*;
import dev.twilightwonderland.timestop.TimeStopSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.*;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.Visibility;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.gametest.*;
import twilightforest.events.ProgressionEvents;
import twilightforest.init.TFEntities;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.*;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IsolationGameTests {
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "time_stop_fork")
    public static void sameDimensionTimeStopsAreIndependent(GameTestHelper helper) throws Exception {
        var server = helper.getLevel().getServer();
        var service = IsolationService.get(server);
        var root = service.root;
        var pos = new BlockPos(70, 204, 70);
        var fork = service.open(IsolationArea.at(pos), UUID.randomUUID(), 0);
        var caster = new PlayerFixture(fork);
        var control = new PlayerFixture(root);
        var a = EntityType.IRON_GOLEM.create(root);
        var b = EntityType.IRON_GOLEM.create(fork);
        var freezeBlocks = WonderlandConfig.TIME_STOP_FREEZE_BLOCK_ENTITIES;
        boolean previous = freezeBlocks.get();
        try {
            freezeBlocks.set(true);
            for (var player : List.of(caster, control)) {
                var level = player.serverLevel();
                level.getChunkAt(pos);
                ((IsolationAccess.Level) level).isolation$entities().updateChunkStatus(new ChunkPos(pos), Visibility.TICKING);
                player.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, 0, 0);
                level.addNewPlayer(player);
                CompanionVessel.record(player).setEmbodiedAsRabbit(true);
            }
            a.moveTo(caster.position().add(2, 0, 0));
            b.moveTo(a.position());
            b.setUUID(a.getUUID()); // Even identical target IDs must not alias across worlds.
            helper.assertTrue(root.addFreshEntity(a) && fork.addFreshEntity(b)
                    && root.getEntity(a.getUUID()) == a && fork.getEntity(b.getUUID()) == b, "Both golems must be visible");
            control.packets.clear();
            caster.packets.clear();
            helper.assertTrue(TimeStopSystem.toggle(caster) && TimeStopSystem.isEntityFrozen(b)
                    && !TimeStopSystem.isEntityFrozen(a) && TimeStopSystem.isBlockPosFrozen(fork, pos)
                    && !TimeStopSystem.isBlockPosFrozen(root, pos), "Time stop leaked across two worlds with one dimension ID");
            helper.assertTrue(zoneCount(caster) == 1 && zoneCount(control) == -1,
                    "Only players inside the casting scene should receive its zone list");
            helper.assertTrue(TimeStopSystem.toggle(control) && zoneCount(control) == 1, "Root snapshot must exclude fork zones");
            float rootHealth = a.getHealth(), forkHealth = b.getHealth();
            for (int i = 0; i < 2; i++) {
                helper.assertTrue(TimeStopSystem.tryBankFrozenHit(b, fork.damageSources().playerAttack(caster), 10)
                        && TimeStopSystem.tryBankFrozenHit(a, root.damageSources().playerAttack(control), 5), "Both hits must bank");
            }
            TimeStopSystem.endForOwner(caster);
            helper.assertTrue(forkHealth - b.getHealth() == 10 && rootHealth == a.getHealth()
                    && zoneCount(caster) == 0 && TimeStopSystem.isEntityFrozen(a), "Fork release must leave root frozen");
            TimeStopSystem.endForOwner(control);
            for (int i = 0; i <= TimeStopSystem.SHATTER_INTERVAL_TICKS; i++) {
                TimeStopSystem.onServerTick(new TickEvent.ServerTickEvent(TickEvent.Phase.END, () -> true, server));
            }
            helper.assertTrue(forkHealth - b.getHealth() == 20 && rootHealth - a.getHealth() == 10,
                    "Immediate and delayed hits must use the original ServerLevel, including for identical UUIDs");
            helper.succeed();
        } finally {
            freezeBlocks.set(previous);
            for (var player : List.of(caster, control)) {
                TimeStopSystem.endForOwner(player);
                CompanionVessel.forgetRecord(player);
                player.serverLevel().removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            }
            a.discard();
            b.discard();
            service.closeFork(fork);
        }
    }

    private static int zoneCount(PlayerFixture player) {
        for (int i = player.packets.size() - 1; i >= 0; i--) {
            if (player.packets.get(i) instanceof ClientboundCustomPayloadPacket packet
                    && packet.getIdentifier().toString().equals("twilight_wonderland:timestop")) {
                var data = packet.getData();
                try {
                    if (data.readVarInt() != 0) continue; // Ignore cast animation packets.
                    data.readResourceLocation();
                    return data.readVarInt();
                } finally {
                    data.release();
                }
            }
        }
        return -1;
    }

    @GameTest(template = "empty", timeoutTicks = 1200, batch = "boundary_routing")
    public static void boundaryRoutesDirectlyToRetainedHistory(GameTestHelper helper) throws Exception {
        var service = IsolationService.get(helper.getLevel().getServer());
        IsolationArea first = new IsolationArea(12, 12), second = new IsolationArea(13, 12);
        UUID sourceId = UUID.randomUUID(), targetId = UUID.randomUUID();
        var region = service.directory.region(second);
        region.retainedBranch = targetId; region.retainedBroken = true; service.directory.save(region);
        ForkLevel source = service.open(first, sourceId, 0);
        ForkLevel target = service.open(second, targetId, region.epoch);
        BlockPos at = new BlockPos(second.minX() * 16 + 8, 220, second.z() * 512);
        source.setBlock(at.below(), Blocks.STONE.defaultBlockState(), 3);
        target.setBlock(at.below(), Blocks.STONE.defaultBlockState(), 3);
        PlayerFixture player = new PlayerFixture(source);
        player.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
        source.addNewPlayer(player);
        PlayerFixture resident = new PlayerFixture(target);
        resident.moveTo(at.getX() + 2.5, at.getY(), at.getZ() + .5, 0, 0);
        target.addNewPlayer(resident);
        helper.assertTrue(service.enter(resident, false), "A resident of the retained scene should be admitted there");
        boolean enabled = dev.twilightwonderland.config.WonderlandConfig.ISOLATION_ENABLED.get();
        dev.twilightwonderland.config.WonderlandConfig.ISOLATION_ENABLED.set(true);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(player.serverLevel() == target, "Waiting for direct boundary transfer"))
                .thenExecute(() -> {
                    dev.twilightwonderland.config.WonderlandConfig.ISOLATION_ENABLED.set(enabled);
                    helper.assertTrue(player.packets.stream().filter(p -> p instanceof ClientboundRespawnPacket).count() == 1,
                            "Boundary routing must not produce an intermediate root-world respawn");
                    IsolationService.logout(new net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(player));
                    IsolationService.logout(new net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(resident));
                    target.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
                    target.removePlayerImmediately(resident, Entity.RemovalReason.DISCARDED);
                    try { service.closeFork(source); service.closeFork(target); }
                    catch (Exception e) { throw new RuntimeException(e); }
                }).thenSucceed();
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void structureCacheEvictionPreservesNeighborQueries(GameTestHelper helper) throws Exception {
        var root = IsolationService.get(helper.getLevel().getServer()).root;
        var field = ServerLevel.class.getDeclaredField("structureCheck");
        field.setAccessible(true);
        var cache = field.get(root);
        var loadedField = cache.getClass().getDeclaredField("loadedChunks");
        loadedField.setAccessible(true);
        var loaded = (it.unimi.dsi.fastutil.longs.Long2ObjectMap) loadedField.get(cache);
        IsolationArea area = new IsolationArea(700, 700);
        long inside = net.minecraft.world.level.ChunkPos.asLong(area.minX(), area.minZ());
        long outside = net.minecraft.world.level.ChunkPos.asLong(area.maxX() + 1, area.minZ());
        Object value = new it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap<>();
        loaded.put(inside, value); loaded.put(outside, value);
        ((IsolationAccess.Level) root).isolation$clearStructureCache(area);
        helper.assertTrue(!loaded.containsKey(inside) && loaded.get(outside) == value,
                "Local reset must evict only the affected structure-query cache");
        loaded.remove(outside);
        helper.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void realForksKeepCoordinatesButSeparateTerrainEntitiesAndContainers(GameTestHelper helper) throws Exception {
        IsolationService service = IsolationService.get(helper.getLevel().getServer());
        ServerLevel root = service.root;
        IsolationArea area = new IsolationArea(0, 0);
        UUID id = UUID.randomUUID();
        var region = service.directory.region(area);
        region.branches.put(id, false);
        ForkLevel fork = service.open(area, id, region.epoch);
        ServerLevel stock = service.server.getLevel(TFGenerationSettings.DIMENSION_KEY);
        helper.assertTrue(root == service.server.getLevel(WonderlandLevels.KEY) && stock != null && stock != root,
                "The registered Wonderland root must be separate from native Twilight Forest");
        helper.assertTrue(IsolationService.managedDimension(root) && IsolationService.managedDimension(fork)
                        && !IsolationService.managedDimension(stock),
                "Only real Wonderland scenes may switch to instance-local broadcasts");
        PlayerFixture stockPlayer = new PlayerFixture(stock);
        helper.assertTrue(!service.enter(stockPlayer, true) && !service.leave(stockPlayer),
                "Native Twilight Forest players cannot join or leave Wonderland branches");
        BlockPos at = new BlockPos(40, 220, 40);
        root.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
        ((ChestBlockEntity) root.getBlockEntity(at)).setItem(0, new ItemStack(Items.DIAMOND, 3));
        helper.assertTrue(fork.getBlockState(at).isAir(), "New fork must start from seed, not copy the first player's chest");
        fork.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
        ((ChestBlockEntity) fork.getBlockEntity(at)).setItem(0, new ItemStack(Items.EMERALD, 7));
        helper.assertTrue(((ChestBlockEntity) root.getBlockEntity(at)).getItem(0).is(Items.DIAMOND), "Container changes must stay in their real Level");
        helper.assertTrue(root.dimension() == fork.dimension() && root.getSeed() == fork.getSeed(), "Dimension identity and seed must remain unchanged");
        BlockPos column = new BlockPos(42, 0, 42);
        int rootHeight = root.getChunkSource().getGenerator().getBaseHeight(column.getX(), column.getZ(),
                net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, root, root.getChunkSource().randomState());
        int forkHeight = fork.getChunkSource().getGenerator().getBaseHeight(column.getX(), column.getZ(),
                net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, fork, fork.getChunkSource().randomState());
        helper.assertTrue(rootHeight == forkHeight, "Base terrain mismatch: " + rootHeight + " / " + forkHeight);
        helper.assertTrue(root.getBiome(column.atY(32)).unwrapKey().equals(fork.getBiome(column.atY(32)).unwrapKey()),
                "Cloned generator must preserve biome identity");
        ItemEntity item = new ItemEntity(fork, at.getX(), at.getY() + 1, at.getZ(), new ItemStack(Items.APPLE));
        fork.addFreshEntity(item);
        helper.assertTrue(!((IsolationAccess.Level) root).isolation$entities().isLoaded(item.getUUID())
                && ((IsolationAccess.Level) (Object) fork).isolation$entities().isLoaded(item.getUUID()), "Entity indexes must be independent, including unticked sections");
        var naga = NagaEntities.WONDERLAND_NAGA.get().create(root);
        naga.moveTo(40, 220, 45);
        var victim = new FixturePlayer(fork);
        victim.setPos(40, 220, 44);
        helper.assertTrue(!((NagaAccess) naga).twilightWonderland$combat().validTarget(victim), "Real Naga hit filtering must reject another branch");
        fork.removeBlock(at, false);
        helper.assertTrue(root.getBlockState(at).is(Blocks.CHEST), "Breaking a fork's block must not remove the retained block");
        fork.setBlock(at, Blocks.GOLD_BLOCK.defaultBlockState(), 3);
        var job = PoiTypes.forState(Blocks.CARTOGRAPHY_TABLE.defaultBlockState()).orElseThrow();
        var poi = fork.getPoiManager();
        var oldSite = at.east();
        poi.add(oldSite, job);
        helper.assertTrue(poi.existsAtPosition(job.unwrapKey().orElseThrow(), oldSite), "Live fork accepts POI updates");
        service.closeFork(fork);
        // Deliver the late callbacks against a cached section, so even a regression fails
        // by assertion instead of joining a closed disk worker and hanging the test process.
        poi.remove(oldSite);
        poi.add(at.west(), job);
        helper.assertTrue(poi.existsAtPosition(job.unwrapKey().orElseThrow(), oldSite)
                && !poi.existsAtPosition(job.unwrapKey().orElseThrow(), at.west()), "Retired fork accepted a late POI callback");
        ForkLevel reopened = service.open(area, id, region.epoch);
        helper.assertTrue(reopened.getBlockState(at).is(Blocks.GOLD_BLOCK), "A closed branch must reopen its own saved history");
        reopened.getPoiManager().add(at.west(), job);
        helper.assertTrue(reopened.getPoiManager().existsAtPosition(job.unwrapKey().orElseThrow(), at.west()),
                "Retiring a fork must not mute its replacement");
        service.closeFork(reopened);
        root.removeBlock(at, false);
        region.branches.remove(id);
        service.directory.save();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void sameDimensionSoundAndEventsDoNotLeakBetweenScenes(GameTestHelper helper) throws Exception {
        var service = IsolationService.get(helper.getLevel().getServer());
        UUID id = UUID.randomUUID();
        IsolationArea area = new IsolationArea(2, 0);
        ForkLevel fork = service.open(area, id, 0);
        FixturePlayer original = new FixturePlayer(service.root);
        FixturePlayer isolated = new FixturePlayer(fork);
        original.setPos(1024, 220, 0); isolated.setPos(1024, 220, 0);
        service.root.addNewPlayer(original);
        fork.addNewPlayer(isolated);
        original.packets.clear(); isolated.packets.clear();
        fork.playSound(null, isolated.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 1, 1);
        fork.playSeededSound(null, isolated, net.minecraft.core.Holder.direct(SoundEvents.BELL_BLOCK),
                SoundSource.NEUTRAL, 1, 1, 42L);
        fork.levelEvent(null, 2001, isolated.blockPosition(), Block.getId(Blocks.STONE.defaultBlockState()));
        var protection = ProgressionEvents.class.getDeclaredMethod("sendAreaProtectionPacket", Level.class, BlockPos.class, List.class);
        protection.setAccessible(true);
        protection.invoke(null, fork, isolated.blockPosition(), List.of());
        helper.assertTrue(original.packets.stream().noneMatch(p -> p instanceof ClientboundSoundPacket
                        || p instanceof ClientboundSoundEntityPacket || p instanceof ClientboundLevelEventPacket
                        || p instanceof ClientboundCustomPayloadPacket),
                "Dimension ID equality must not leak sound, block events, or TF area protection");
        helper.assertTrue(isolated.packets.stream().anyMatch(p -> p instanceof ClientboundSoundPacket)
                        && isolated.packets.stream().anyMatch(p -> p instanceof ClientboundSoundEntityPacket)
                        && isolated.packets.stream().anyMatch(p -> p instanceof ClientboundLevelEventPacket)
                        && isolated.packets.stream().anyMatch(p -> p instanceof ClientboundCustomPayloadPacket),
                "The recipient inside the real scene must receive its events and TF area protection");
        original.packets.clear(); isolated.packets.clear();
        service.root.playSeededSound(null, original, net.minecraft.core.Holder.direct(SoundEvents.BELL_BLOCK),
                SoundSource.NEUTRAL, 1, 1, 43L);
        protection.invoke(null, service.root, original.blockPosition(), List.of());
        helper.assertTrue(original.packets.stream().anyMatch(p -> p instanceof ClientboundSoundEntityPacket)
                        && original.packets.stream().anyMatch(p -> p instanceof ClientboundCustomPayloadPacket)
                        && isolated.packets.stream().noneMatch(p -> p instanceof ClientboundSoundEntityPacket
                        || p instanceof ClientboundCustomPayloadPacket),
                "The root's entity sounds and TF area protection must also remain in its own scene");
        service.root.removePlayerImmediately(original, Entity.RemovalReason.DISCARDED);
        fork.removePlayerImmediately(isolated, Entity.RemovalReason.DISCARDED);
        service.closeFork(fork);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void grassIsExemptAndPendingResetWaitsForLoadedChunks(GameTestHelper helper) {
        var service = IsolationService.get(helper.getLevel().getServer());
        helper.assertTrue(Blocks.GRASS.defaultBlockState().is(IsolationService.EXEMPT), "Grass should not qualify");
        helper.assertTrue(!Blocks.OAK_LOG.defaultBlockState().is(IsolationService.EXEMPT), "Tree trunks should qualify");
        IsolationArea area = new IsolationArea(0, 0);
        service.root.getChunk(0, 0);
        var region = service.directory.region(area);
        region.resetPending = true;
        helper.assertTrue(!service.tryReset(region), "A loaded retained chunk must block destructive cleanup");
        helper.assertTrue(region.resetPending, "Deferred cleanup must not clear the pending decision");
        region.resetPending = false;
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1200, batch = "player_transfer")
    public static void aRealPlayerTransfersAndOnlySuccessfulMiningCounts(GameTestHelper helper) {
        var service = IsolationService.get(helper.getLevel().getServer());
        PlayerFixture player = new PlayerFixture(service.root);
        BlockPos base = new BlockPos(-1000, 220, 0);
        service.root.setBlock(base.below(), Blocks.STONE.defaultBlockState(), 3);
        player.moveTo(base.getX() + .5, base.getY(), base.getZ() + .5, 0, 0);
        service.root.addNewPlayer(player);
        player.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
        var region = service.directory.region(IsolationArea.at(base));
        region.retainedBroken = false; region.resetPending = false; region.branches.clear();
        helper.assertTrue(service.enter(player, false), "Retained history must be admitted without a fork");
        BlockPos stone = base.offset(1, 0, 0);
        service.root.setBlock(stone, Blocks.STONE.defaultBlockState(), 3);
        helper.assertTrue(player.gameMode.destroyBlock(stone), "Fixture must actually mine the block");
        helper.assertTrue(region.retainedBroken && !region.resetPending, "Successful direct mining must be recorded by the actual Mixin");
        helper.assertTrue(service.enter(player, true), "A real fork must prepare asynchronously");
        helper.assertTrue(IsolationService.levels(service.server).stream()
                        .filter(f -> f.area.equals(IsolationArea.at(base)))
                        .allMatch(f -> f.getChunkSource().getChunkNow(base.getX() >> 4, base.getZ() >> 4) == null),
                "Admission must return before cold chunks are materialized");
        ForkLevel[] transferred = new ForkLevel[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(player.serverLevel() instanceof ForkLevel,
                        "Waiting for actual player transfer " + service.metrics.describe()))
                .thenExecute(() -> {
                    ForkLevel fork = (ForkLevel) player.serverLevel();
                    transferred[0] = fork;
                    helper.assertTrue(player.level().dimension() == service.root.dimension(), "Transfer must keep the public dimension");
                    helper.assertTrue(player.packets.stream().anyMatch(p -> p instanceof ClientboundCustomPayloadPacket)
                            && player.packets.stream().anyMatch(p -> p instanceof ClientboundRespawnPacket), "Transfer must send reset and vanilla respawn packets");
                    BlockPos p = player.blockPosition().offset(1, 0, 0);
                    fork.setBlock(p, Blocks.GRASS.defaultBlockState(), 3);
                    player.gameMode.destroyBlock(p);
                    helper.assertTrue(!region.resetPending, "Grass removal must not trigger a conflict");
                    fork.setBlock(p, Blocks.STONE.defaultBlockState(), 3);
                    player.gameMode.destroyBlock(p);
                    helper.assertTrue(region.resetPending, "Mining in the second history must mark delayed reset");
                    helper.assertTrue(service.leave(player), "Return must be accepted");
                }).thenWaitUntil(() -> helper.assertTrue(player.serverLevel() == service.root, "Waiting for prepared return"))
                .thenExecute(() -> {
                    service.root.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
                    try { service.closeFork(transferred[0]); } catch (Exception e) { throw new RuntimeException(e); }
                    region.resetPending = false; region.retainedBroken = false; region.branches.clear();
                    service.root.removeBlock(base.below(), false);
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void resetErasesAllThreeStoresAndRegeneratesWithoutTouchingNeighbors(GameTestHelper helper) throws Exception {
        var service = IsolationService.get(helper.getLevel().getServer());
        Set<Integer> used = new HashSet<>();
        service.directory.regions().forEach(r -> used.add(r.area.x()));
        int freshArea = 100;
        while (used.contains(freshArea)) freshArea++;
        IsolationArea area = new IsolationArea(freshArea, 10);
        var region = service.directory.region(area);
        var terrain = ((IsolationAccess.Storage) service.root.getChunkSource().chunkMap).isolation$worker();
        var entityManager = ((IsolationAccess.Level) service.root).isolation$entities();
        var entities = ((IsolationAccess.Entities) entityManager).isolation$worker();
        var poi = ((IsolationAccess.Storage) service.root.getPoiManager()).isolation$worker();
        var pos = new net.minecraft.world.level.ChunkPos(area.minX() + 4, area.minZ() + 4);
        var neighbor = new net.minecraft.world.level.ChunkPos(area.maxX() + 1, area.minZ() + 4);
        CompoundTag marker = new CompoundTag();
        marker.putString("Marker", "old-history");
        terrain.store(pos, marker.copy()).join();
        terrain.store(neighbor, marker.copy()).join();
        entities.store(pos, marker.copy()).join();
        poi.store(pos, marker.copy()).join();
        region.resetPending = true;
        long epoch = region.epoch;
        helper.assertTrue(service.tryReset(region), "Unloaded isolated region must reset");
        var completion = service.resetCompletion(area);
        var readDuringReset = service.root.getChunkSource().chunkMap.read(pos);
        helper.assertTrue(!completion.isDone() && !readDuringReset.isDone() && region.epoch == epoch,
                "Reset must return before I/O finishes, and new terrain reads must wait");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(completion.isDone(), "Waiting for bounded reset"))
                .thenExecute(() -> {
                    completion.join();
                    helper.assertTrue(region.epoch == epoch + 1 && !region.resetPending, "Advance only after durable cleanup");
                    helper.assertTrue(readDuringReset.join().isEmpty() && entities.loadAsync(pos).join().isEmpty()
                                    && poi.loadAsync(pos).join().isEmpty(), "Old terrain, entities and POI must all be absent");
                    helper.assertTrue(((IsolationAccess.Poi) service.root.getPoiManager()).isolation$cachedSections(area) == 0,
                            "Clearing an unused region must not allocate empty POI cache entries");
                    helper.assertTrue(terrain.loadAsync(neighbor).join().orElseThrow().getString("Marker").equals("old-history"),
                            "Outside chunk must survive cleanup");
                    terrain.store(neighbor, null).join();
                    var fresh = service.root.getChunk(pos.x, pos.z);
                    helper.assertTrue(fresh.getStatus() == net.minecraft.world.level.chunk.ChunkStatus.FULL,
                            "Next demand must run real terrain generation");
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1200, batch = "retained_history")
    public static void aLaterVisitorReceivesTheSoleEditedHistory(GameTestHelper helper) throws Exception {
        var service = IsolationService.get(helper.getLevel().getServer());
        IsolationArea area = new IsolationArea(4, -4);
        var region = service.directory.region(area);
        region.retainedBranch = null; region.retainedBroken = false; region.resetPending = false; region.branches.clear();
        UUID id = UUID.randomUUID();
        region.branches.put(id, false);
        ForkLevel fork = service.open(area, id, region.epoch);
        BlockPos marker = new BlockPos(2048, 220, -2048);
        fork.setBlock(marker, Blocks.DIAMOND_BLOCK.defaultBlockState(), 3);
        fork.setBlock(marker.below(), Blocks.STONE.defaultBlockState(), 3);
        fork.setBlock(marker.east().below(), Blocks.STONE.defaultBlockState(), 3);
        region.broken(id);
        service.closeFork(fork);
        region.settle();
        service.directory.save();
        PlayerFixture visitor = new PlayerFixture(service.root);
        visitor.moveTo(marker.getX() + 1.5, marker.getY(), marker.getZ() + .5, 0, 0);
        service.root.addNewPlayer(visitor);
        helper.assertTrue(service.enter(visitor, false), "Later visitor must enter the settled scene");
        ForkLevel[] retained = new ForkLevel[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(visitor.serverLevel() instanceof ForkLevel,
                        "Waiting for retained history " + service.metrics.describe()))
                .thenExecute(() -> {
                    ForkLevel reopened = (ForkLevel) visitor.serverLevel();
                    retained[0] = reopened;
                    helper.assertTrue(reopened.branch.equals(id) && reopened.getBlockState(marker).is(Blocks.DIAMOND_BLOCK),
                            "Later visitor must see the original saved trace, not a newly regenerated copy");
                    helper.assertTrue(region.branches.isEmpty() && !region.resetPending, "Sequential visit must not create another fork or reset");
                    helper.assertTrue(service.leave(visitor), "Return must be accepted");
                }).thenWaitUntil(() -> helper.assertTrue(visitor.serverLevel() == service.root, "Waiting for prepared return"))
                .thenExecute(() -> {
                    service.root.removePlayerImmediately(visitor, Entity.RemovalReason.DISCARDED);
                    try { service.closeFork(retained[0]); } catch (Exception e) { throw new RuntimeException(e); }
                }).thenSucceed();
    }

    private static final class FixturePlayer extends FakePlayer {
        final List<Packet<?>> packets = new ArrayList<>();
        FixturePlayer(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "ForkFixture"));
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet) { packets.add(packet); }
            };
        }
    }
    private static final class PlayerFixture extends ServerPlayer {
        final List<Packet<?>> packets = new ArrayList<>();
        PlayerFixture(ServerLevel level) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "RealForkFixture"));
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet) { packets.add(packet); }
                @Override public void disconnect(net.minecraft.network.chat.Component reason) {}
            };
        }
        @Override public boolean hasDisconnected() { return false; }
    }
}
