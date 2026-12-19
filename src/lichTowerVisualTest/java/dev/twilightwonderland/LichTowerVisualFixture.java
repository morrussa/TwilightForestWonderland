package dev.twilightwonderland;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.twilightwonderland.worldgen.LichSealBlock;
import dev.twilightwonderland.worldgen.LichTower;
import dev.twilightwonderland.worldgen.WonderlandChunkGenerator;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Opt-in client capture of the natural Jigsaw Lich Tower: exterior, wing roofs and four interior storeys. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class LichTowerVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.lichTowerVisualTest");
    private static final Logger LOGGER = LogUtils.getLogger();
    private record Shot(String file, Vec3 eye, Vec3 look, int waitTicks) {}
    private static volatile boolean serverReady = false;
    private static volatile List<Shot> shots = List.of();
    private static volatile int requestedShot = -1;
    private static volatile ServerPlayer observer = null;
    private static volatile Path outputDir = null;

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!ENABLED || !(event.getEntity() instanceof ServerPlayer player)) return;
        IntegratedServer server = (IntegratedServer) player.getServer();
        ServerLevel level = server.getLevel(WonderlandLevels.KEY);
        if (level == null) return;
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.setWeatherParameters(12000, 0, false, false);
        WonderlandChunkGenerator generator = WonderlandChunkGenerator.in(level);
        if (generator == null) return;
        var holder = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(LichTower.KEY);
        var located = generator.findNearestMapStructure(level, HolderSet.direct(holder),
                new BlockPos(0, generator.getSeaLevel(), 0), 240, false);
        if (located == null) { LOGGER.error("LICH_TOWER_VISUAL could not locate tower"); return; }
        BlockPos center = located.getFirst();
        var chunk = level.getChunkSource().getChunk(center.getX() >> 4, center.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS, true);
        StructureStart start = chunk.getStartForStructure(holder.value());
        if (start == null || !start.isValid()) { LOGGER.error("LICH_TOWER_VISUAL no valid start at " + center); return; }
        BoundingBox bounds = start.getBoundingBox();
        for (int cx = (bounds.minX() >> 4) - 1; cx <= (bounds.maxX() >> 4) + 1; cx++)
            for (int cz = (bounds.minZ() >> 4) - 1; cz <= (bounds.maxZ() >> 4) + 1; cz++)
                level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, true);
        var seals = new TreeMap<Integer, BlockPos>();
        for (BlockPos p : BlockPos.betweenClosed(bounds.minX(), bounds.minY(), bounds.minZ(), bounds.maxX(), bounds.maxY(), bounds.maxZ())) {
            var state = level.getBlockState(p);
            if (state.getBlock() instanceof LichSealBlock) seals.put(state.getValue(LichSealBlock.TIER), p.immutable());
            if (state.getBlock() instanceof dev.twilightwonderland.worldgen.LichStudioAnchorBlock) seals.put(3, p.immutable());
        }
        if (seals.size() != 4) { LOGGER.error("LICH_TOWER_VISUAL expected 4 seals, got " + seals); return; }
        Rotation rot = ((PoolElementStructurePiece) start.getPieces().get(0)).getRotation();
        double x = center.getX() + 0.5, z = center.getZ() + 0.5;
        double ground = center.getY() + 1.0;
        LOGGER.info("LICH_TOWER_VISUAL center={} ground={} rot={} seals={}", center, ground, rot, seals);
        List<Shot> plan = new ArrayList<>();
        Vec3 mid = new Vec3(x, ground + 48, z);
        plan.add(shot("01_lich_tower_hero_southeast.png", x + 64, ground + 64, z + 64, mid, 140));
        plan.add(shot("02_lich_tower_hero_northwest.png", x - 64, ground + 64, z - 64, mid, 100));
        plan.add(shot("03_lich_tower_hero_southwest.png", x - 66, ground + 42, z + 62, new Vec3(x, ground + 38, z), 100));
        Vec3 canopy = local(rot, -33, 78);
        plan.add(shot("10_canopy.png", x + canopy.x, ground + 35, z + canopy.z, mid, 70));
        Vec3 facade = local(rot, 32, 78);
        plan.add(shot("13_clock.png", x + facade.x, ground + 47, z + facade.z, mid, 70));
        Vec3 approach = local(rot, 5, 34);
        plan.add(shot("11_approach.png", x + approach.x, ground + 3, z + approach.z,
                new Vec3(x, ground + 12, z), 45));
        Vec3 bridge = local(rot, -4, -13);
        Vec3 desk = local(rot, -4, -27);
        plan.add(shot("12_scriptorium.png", x + bridge.x, ground + 14, z + bridge.z,
                new Vec3(x + desk.x, ground + 14, z + desk.z), 40));
        // Gate hall: from south entrance arch looking toward central atrium & chandelier.
        Vec3 gateOff = local(rot, 0, 8.2);
        plan.add(shot("04_gate_hall.png", x + gateOff.x, ground + 3.6, z + gateOff.z, new Vec3(x, ground + 3.4, z), 30));
        // The three trial storeys: framed to capture each floor's 3D puzzle props + central seal.
        interior(plan, "05_archive_memory_seal.png", center, rot, seals.get(0), -6.2, 2.2, 2.5);
        interior(plan, "06_gallery_ward_seal.png", center, rot, seals.get(1), -5.8, 6.8, 2.5);
        interior(plan, "07_sanctuary_drain_seal.png", center, rot, seals.get(2), 6.2, 2.2, 2.5);
        // Court: wide diagonal shot showing 31x31 birch+glass floor, portraits, chandelier, and crown altar.
        Vec3 courtWide = local(rot, 10.0, 9.0);
        plan.add(shot("08_court_crown_wide.png", x + courtWide.x, seals.get(3).getY() + 6.2, z + courtWide.z,
                new Vec3(x, seals.get(3).getY() + 3.0, z), 35));
        Vec3 courtClose = local(rot, 3.0, 3.0);
        plan.add(shot("09_court_crown_close.png", x + courtClose.x, seals.get(3).getY() + 2.1, z + courtClose.z,
                new Vec3(x, seals.get(3).getY() + 1.15, z), 25));
        shots = plan;
        observer = player;
        player.setGameMode(GameType.SPECTATOR);
        teleportToShot(level, player, plan.get(0));
        serverReady = true;
    }

    private static void interior(List<Shot> plan, String file, BlockPos center, Rotation rot, BlockPos seal,
                                 double dx, double dz, double eyeUp) {
        Vec3 eye = new Vec3(center.getX() + 0.5 + local(rot, dx, dz).x, seal.getY() + eyeUp,
                center.getZ() + 0.5 + local(rot, dx, dz).z);
        plan.add(new Shot(file, eye, Vec3.atCenterOf(seal), 45));
    }
    private static Shot shot(String file, double ex, double ey, double ez, Vec3 target, int wait) {
        return new Shot(file, new Vec3(ex, ey, ez), target, wait);
    }
    private static Vec3 local(Rotation rot, double x, double z) {
        return switch (rot) {
            case CLOCKWISE_90 -> new Vec3(-z, 0, x);
            case CLOCKWISE_180 -> new Vec3(-x, 0, -z);
            case COUNTERCLOCKWISE_90 -> new Vec3(z, 0, -x);
            default -> new Vec3(x, 0, z);
        };
    }
    private static void teleportToShot(ServerLevel level, ServerPlayer player, Shot shot) {
        Vec3 eye = shot.eye(); Vec3 d = shot.look().subtract(eye);
        float yaw = (float) (Mth.atan2(d.z, d.x) * (180.0 / Math.PI)) - 90.0F;
        float pitch = (float) (-Mth.atan2(d.y, Math.hypot(d.x, d.z)) * (180.0 / Math.PI));
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(level, eye.x, eye.y - player.getEyeHeight(), eye.z, yaw, pitch);
        player.setDeltaMovement(Vec3.ZERO);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || !serverReady || observer == null) return;
        int idx = requestedShot;
        if (idx >= 0 && idx < shots.size()) {
            requestedShot = -1;
            ServerLevel level = observer.server.getLevel(WonderlandLevels.KEY);
            if (level != null) teleportToShot(level, observer, shots.get(idx));
        }
    }

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
    public static final class Client {
        private enum Stage { BOOT, JOIN, CAPTURE, WAIT_SAVE, DONE }
        private static final ExecutorService IO_POOL = Executors.newFixedThreadPool(2);
        private static final List<CompletableFuture<Void>> WRITES = new ArrayList<>();
        private static Stage stage = Stage.BOOT;
        private static int ticks = 0;
        private static int shotIdx = 0;
        private static volatile Path pendingPath = null;
        private static volatile boolean captureArmed = false;

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (!ENABLED || event.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            mc.options.pauseOnLostFocus = false;
            ticks++;
            switch (stage) {
                case BOOT -> {
                    if (mc.screen instanceof AccessibilityOnboardingScreen) { mc.setScreen(new TitleScreen()); return; }
                    if (mc.screen instanceof TitleScreen && ticks >= 15) {
                        try { startWorld(mc); } catch (IOException e) { LOGGER.error("LICH_TOWER_VISUAL boot failed", e); mc.stop(); }
                    }
                }
                case JOIN -> {
                    if (serverReady && mc.level != null && mc.player != null && mc.level.dimension().equals(WonderlandLevels.KEY)) {
                        mc.options.hideGui = true;
                        mc.options.setCameraType(CameraType.FIRST_PERSON);
                        mc.options.renderDistance().set(10);
                        mc.options.fov().set(70);
                        mc.options.gamma().set(0.90D);
                        for (String key : new String[]{"gate","purple","cyan","red","vessel0","feed0","sever","effect0",
                                "vessel1","feed1","effect1","vessel2","feed2","effect2","crown","awaken","optional","shortcut"}) {
                            int w = mc.font.width(Component.translatable("sign.twilight_wonderland.spire." + key));
                            LOGGER.info("LICH_TOWER_VISUAL sign-width {}={}px", key, w);
                        }
                        stage = Stage.CAPTURE; ticks = 0; shotIdx = 0; requestedShot = 0;
                    }
                }
                case CAPTURE -> {
                    LocalPlayer player = mc.player;
                    if (player == null || shotIdx >= shots.size()) { stage = Stage.WAIT_SAVE; ticks = 0; return; }
                    Shot shot = shots.get(shotIdx);
                    Vec3 d = shot.look().subtract(shot.eye());
                    float yaw = (float) (Mth.atan2(d.z, d.x) * (180.0 / Math.PI)) - 90.0F;
                    float pitch = (float) (-Mth.atan2(d.y, Math.hypot(d.x, d.z)) * (180.0 / Math.PI));
                    player.setYRot(yaw); player.setXRot(pitch); player.yRotO = yaw; player.xRotO = pitch;
                    if (ticks == shot.waitTicks()) { pendingPath = outputDir.resolve(shot.file()); captureArmed = true; }
                    else if (ticks >= shot.waitTicks() + 8) {
                        shotIdx++; ticks = 0;
                        if (shotIdx < shots.size()) requestedShot = shotIdx; else stage = Stage.WAIT_SAVE;
                    }
                }
                case WAIT_SAVE -> {
                    if (WRITES.stream().allMatch(CompletableFuture::isDone) || ticks >= 120) {
                        IO_POOL.shutdown(); stage = Stage.DONE; ticks = 0;
                    }
                }
                case DONE -> { if (ticks >= 8) mc.stop(); }
            }
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void onRenderTickEnd(TickEvent.RenderTickEvent event) {
            if (!ENABLED || event.phase != TickEvent.Phase.END || !captureArmed || pendingPath == null) return;
            Path target = pendingPath; captureArmed = false; pendingPath = null;
            NativeImage image = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget());
            WRITES.add(CompletableFuture.runAsync(() -> {
                try {
                    Files.createDirectories(target.getParent());
                    image.writeToFile(target);
                    LOGGER.info("LICH_TOWER_VISUAL saved {}", target);
                } catch (IOException e) { LOGGER.error("LICH_TOWER_VISUAL write error", e); }
                finally { image.close(); }
            }, IO_POOL));
        }

        private static void startWorld(Minecraft mc) throws IOException {
            mc.options.pauseOnLostFocus = false; mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.renderDistance().set(10); mc.options.fov().set(70);
            mc.options.framerateLimit().set(60); mc.options.enableVsync().set(false);
            mc.getTutorial().setStep(TutorialSteps.NONE);
            Path game = mc.gameDirectory.toPath().toAbsolutePath().normalize();
            Path root = Files.createTempDirectory(Files.createDirectories(game.resolve("runs")), "lich-tower-visual-");
            String worldId = root.getFileName().toString();
            outputDir = Files.createDirectories(game.resolve("latest"));
            var storage = LevelStorageSource.createDefault(root.resolve("saves"));
            stage = Stage.JOIN; ticks = 0;
            new WorldOpenFlows(mc, storage).createFreshLevel(worldId,
                    new LevelSettings(worldId, GameType.SPECTATOR, false, Difficulty.PEACEFUL, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(424242L, true, false),
                    reg -> reg.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions());
        }
    }
}
