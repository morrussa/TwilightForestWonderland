package dev.twilightwonderland;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.twilightwonderland.client.forest.ClientForestSkyOverlay;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.decor.WonderlandDecorContent;
import dev.twilightwonderland.lake.WonderlandLakeContent;
import dev.twilightwonderland.sen.PlayerSen;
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
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import twilightforest.init.TFBiomes;
import twilightforest.init.TFBlocks;
import twilightforest.util.LegacyLandmarkPlacements;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Isolated, opt-in visual capture fixture for inspecting Wonderland's refined Twilight-native
 * woodland dressing, dual-SEN atmosphere peeling, and both sky clock styles (Option A: Eclipse
 * Astrolabe Moon &amp; Option B: Star Constellation Dial).
 * Never compiled into a normal release build.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class MagicForestVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.magicForestVisualTest");
    private static final Logger LOGGER = LogUtils.getLogger();

    private record Shot(
            String file,
            Vec3 eyePos,
            Vec3 lookTarget,
            int sen,
            int waitTicks,
            @Nullable WonderlandClientConfig.SkyClockStyle skyStyle,
            int previewTier
    ) {}

    private static volatile boolean serverReady = false;
    private static volatile List<Shot> shots = List.of();
    private static volatile int requestedShot = -1;
    private static volatile ServerPlayer observer = null;
    private static volatile Path outputDir = null;

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!ENABLED || !(event.getEntity() instanceof ServerPlayer player)) return;
        IntegratedServer server = (IntegratedServer) player.getServer();
        ServerLevel wonderland = server.getLevel(WonderlandLevels.KEY);
        if (wonderland == null) return;

        wonderland.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        wonderland.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        wonderland.setWeatherParameters(12000, 0, false, false);

        WonderlandChunkGenerator gen = WonderlandChunkGenerator.in(wonderland);
        if (gen == null) return;
        int sea = gen.getSeaLevel();

        BlockPos forestCenter = findMagicWoodsCenter(wonderland, sea);
        loadSquare(wonderland, forestCenter, 7);

        // Locate natural restrained Woodland micro-details inside the loaded forest
        BlockPos clockPostFocus = findNearestBlock(wonderland, forestCenter, 96, sea - 1, sea + 20,
                state -> state.is(WonderlandDecorContent.ZERO_CLOCK_POST.get()));
        BlockPos fireflyJarFocus = findNearestBlock(wonderland, forestCenter, 96, sea - 1, sea + 20,
                state -> state.is(TFBlocks.FIREFLY_JAR.get()));
        BlockPos wardTearFocus = findNearestBlock(wonderland, forestCenter, 108, sea - 2, sea + 20,
                state -> state.is(WonderlandLakeContent.WARD_DRAIN_GRATE.get()));
        BlockPos roseFocus = findNearestBlock(wonderland, forestCenter, 64, sea - 1, sea + 20,
                state -> state.is(WonderlandDecorContent.PAINTED_ROSE.get()));

        BlockPos heroBase = fireflyJarFocus != null ? fireflyJarFocus : (roseFocus != null ? roseFocus : forestCenter);
        int heroGround = wonderland.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, heroBase.getX(), heroBase.getZ());
        Vec3 heroEye = findCloseEye(wonderland, heroBase, heroGround, 7);
        Vec3 heroLook = new Vec3(heroBase.getX() + 0.5, heroGround + 0.9, heroBase.getZ() + 0.5);

        // Sky camera positioned cleanly above the canopy looking toward 44 deg north elevation
        Vec3 skyEye = new Vec3(heroBase.getX() + 0.5, heroGround + 22.0, heroBase.getZ() + 6.5);
        Vec3 skyLook = skyEye.add(0.0, 23.0, -24.0);

        BlockPos detailBase = wardTearFocus != null
                ? wardTearFocus
                : (clockPostFocus != null ? clockPostFocus : heroBase);
        int detailGround = wonderland.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, detailBase.getX(), detailBase.getZ());
        Vec3 detailEye = findCloseEye(wonderland, detailBase, detailGround, 5);
        Vec3 detailLook = new Vec3(detailBase.getX() + 0.5, detailBase.getY() + 0.6, detailBase.getZ() + 0.5);

        Vec3 overviewEye = new Vec3(heroBase.getX() - 18.0, heroGround + 18.0, heroBase.getZ() + 18.0);
        Vec3 overviewLook = new Vec3(heroBase.getX() + 10.0, heroGround + 2.0, heroBase.getZ() - 10.0);

        List<Shot> plan = new ArrayList<>();
        plan.add(new Shot("01_wonderland_high_sen.png", heroEye, heroLook, 100, 120,
                WonderlandClientConfig.SkyClockStyle.ECLIPSE_DIAL, 0));
        plan.add(new Shot("02_wonderland_low_sen.png", heroEye, heroLook, 10, 150,
                WonderlandClientConfig.SkyClockStyle.ECLIPSE_DIAL, 5));
        plan.add(new Shot("03_sky_optionA_eclipse_tier0_high.png", skyEye, skyLook, 100, 75,
                WonderlandClientConfig.SkyClockStyle.ECLIPSE_DIAL, 0));
        plan.add(new Shot("04_sky_optionA_eclipse_tier3_high.png", skyEye, skyLook, 100, 50,
                WonderlandClientConfig.SkyClockStyle.ECLIPSE_DIAL, 3));
        plan.add(new Shot("05_sky_optionA_eclipse_tier5_low.png", skyEye, skyLook, 10, 95,
                WonderlandClientConfig.SkyClockStyle.ECLIPSE_DIAL, 5));
        plan.add(new Shot("06_sky_optionB_constellation_high.png", skyEye, skyLook, 100, 75,
                WonderlandClientConfig.SkyClockStyle.STAR_CONSTELLATION, 0));
        plan.add(new Shot("07_sky_optionB_constellation_low.png", skyEye, skyLook, 10, 95,
                WonderlandClientConfig.SkyClockStyle.STAR_CONSTELLATION, 4));
        plan.add(new Shot("08_wonderland_micro_detail.png", detailEye, detailLook, 100, 75,
                WonderlandClientConfig.SkyClockStyle.ECLIPSE_DIAL, 0));
        plan.add(new Shot("09_wonderland_overview.png", overviewEye, overviewLook, 100, 75,
                WonderlandClientConfig.SkyClockStyle.ECLIPSE_DIAL, 0));

        shots = plan;
        observer = player;
        player.setGameMode(GameType.SPECTATOR);
        PlayerSen.set(player, plan.get(0).sen());
        teleportToShot(wonderland, player, plan.get(0));
        serverReady = true;
        LOGGER.info("MAGIC_FOREST_VISUAL ready center={} clockPost={} fireflyJar={} wardTear={} rose={}",
                forestCenter, clockPostFocus, fireflyJarFocus, wardTearFocus, roseFocus);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || !serverReady || observer == null) return;
        int idx = requestedShot;
        if (idx >= 0 && idx < shots.size()) {
            requestedShot = -1;
            ServerLevel wonderland = observer.server.getLevel(WonderlandLevels.KEY);
            if (wonderland != null) {
                Shot shot = shots.get(idx);
                PlayerSen.set(observer, shot.sen());
                teleportToShot(wonderland, observer, shot);
            }
        }
    }

    private static BlockPos findMagicWoodsCenter(ServerLevel level, int sea) {
        for (int r = 0; r <= 24; r += 2) {
            for (int dx = -r; dx <= r; dx += 2) {
                for (int dz = -r; dz <= r; dz += 2) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int bx = dx * 16 + 8;
                    int bz = dz * 16 + 8;
                    if (LegacyLandmarkPlacements.blockNearLandmarkCenter(bx, bz, 56)) continue;
                    Holder<Biome> b = level.getBiome(new BlockPos(bx, sea, bz));
                    if (b.is(TFBiomes.FOREST) || b.is(TFBiomes.FIREFLY_FOREST) || b.is(TFBiomes.DENSE_FOREST)) {
                        return new BlockPos(bx, sea, bz);
                    }
                }
            }
        }
        return new BlockPos(8, sea, 8);
    }

    private static BlockPos findNearestBlock(ServerLevel level, BlockPos origin, int radius, int minY, int maxY,
                                             java.util.function.Predicate<BlockState> predicate) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                double hSq = dx * dx + dz * dz;
                if (hSq > radius * radius || hSq >= bestDist) continue;
                for (int y = minY; y <= maxY; y++) {
                    cursor.set(origin.getX() + dx, y, origin.getZ() + dz);
                    if (predicate.test(level.getBlockState(cursor))) {
                        bestDist = hSq;
                        best = cursor.immutable();
                        break;
                    }
                }
            }
        }
        return best;
    }

    private static Vec3 findCloseEye(ServerLevel level, BlockPos focus, int groundY, int dist) {
        int[][] offsets = {
                {-dist, dist}, {dist, dist}, {dist, -dist}, {-dist, -dist},
                {0, dist}, {dist, 0}, {0, -dist}, {-dist, 0}
        };
        for (int[] off : offsets) {
            int x = focus.getX() + off[0];
            int z = focus.getZ() + off[1];
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos eye = new BlockPos(x, y + 3, z);
            if (isClear3x3(level, eye)) {
                return new Vec3(x + 0.5, y + 3.4, z + 0.5);
            }
        }
        return new Vec3(focus.getX() - dist + 0.5, groundY + 3.6, focus.getZ() + dist + 0.5);
    }

    private static boolean isClear3x3(ServerLevel level, BlockPos center) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 1; dy++) {
                    if (!level.getBlockState(center.offset(dx, dy, dz)).isAir()) return false;
                }
            }
        }
        return true;
    }

    private static void loadSquare(ServerLevel level, BlockPos center, int chunkRadius) {
        int baseCx = center.getX() >> 4;
        int baseCz = center.getZ() >> 4;
        for (int cx = baseCx - chunkRadius; cx <= baseCx + chunkRadius; cx++) {
            for (int cz = baseCz - chunkRadius; cz <= baseCz + chunkRadius; cz++) {
                level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, true);
            }
        }
    }

    private static void teleportToShot(ServerLevel level, ServerPlayer player, Shot shot) {
        Vec3 eye = shot.eyePos();
        Vec3 d = shot.lookTarget().subtract(eye);
        float yaw = (float) (Mth.atan2(d.z, d.x) * (180.0 / Math.PI)) - 90.0F;
        float pitch = (float) (-Mth.atan2(d.y, Math.hypot(d.x, d.z)) * (180.0 / Math.PI));
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(level, eye.x, eye.y - player.getEyeHeight(), eye.z, yaw, pitch);
        player.setDeltaMovement(Vec3.ZERO);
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
                    if (mc.screen instanceof AccessibilityOnboardingScreen) {
                        mc.setScreen(new TitleScreen());
                        return;
                    }
                    if (mc.screen instanceof TitleScreen && ticks >= 15) {
                        try {
                            startWorld(mc);
                        } catch (IOException e) {
                            LOGGER.error("MAGIC_FOREST_VISUAL boot failed", e);
                            mc.stop();
                        }
                    }
                }
                case JOIN -> {
                    if (serverReady && mc.level != null && mc.player != null
                            && mc.level.dimension().equals(WonderlandLevels.KEY)) {
                        mc.options.hideGui = true;
                        mc.options.setCameraType(CameraType.FIRST_PERSON);
                        mc.options.renderDistance().set(10);
                        mc.options.fov().set(74);
                        mc.options.gamma().set(0.75D);
                        stage = Stage.CAPTURE;
                        ticks = 0;
                        shotIdx = 0;
                        requestedShot = 0;
                    }
                }
                case CAPTURE -> {
                    LocalPlayer player = mc.player;
                    if (player == null || shotIdx >= shots.size()) {
                        ClientForestSkyOverlay.clearPreviewOverride();
                        stage = Stage.WAIT_SAVE;
                        ticks = 0;
                        return;
                    }
                    Shot shot = shots.get(shotIdx);
                    ClientForestSkyOverlay.setPreviewOverride(shot.skyStyle(), shot.previewTier());
                    Vec3 d = shot.lookTarget().subtract(shot.eyePos());
                    float yaw = (float) (Mth.atan2(d.z, d.x) * (180.0 / Math.PI)) - 90.0F;
                    float pitch = (float) (-Mth.atan2(d.y, Math.hypot(d.x, d.z)) * (180.0 / Math.PI));
                    player.setYRot(yaw);
                    player.setXRot(pitch);
                    player.yRotO = yaw;
                    player.xRotO = pitch;

                    if (ticks == shot.waitTicks()) {
                        pendingPath = outputDir.resolve(shot.file());
                        captureArmed = true;
                    } else if (ticks >= shot.waitTicks() + 8) {
                        shotIdx++;
                        ticks = 0;
                        if (shotIdx < shots.size()) {
                            requestedShot = shotIdx;
                        } else {
                            ClientForestSkyOverlay.clearPreviewOverride();
                            stage = Stage.WAIT_SAVE;
                        }
                    }
                }
                case WAIT_SAVE -> {
                    if (WRITES.stream().allMatch(CompletableFuture::isDone) || ticks >= 100) {
                        IO_POOL.shutdown();
                        stage = Stage.DONE;
                        ticks = 0;
                    }
                }
                case DONE -> {
                    if (ticks >= 8) mc.stop();
                }
            }
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void onRenderTickEnd(TickEvent.RenderTickEvent event) {
            if (!ENABLED || event.phase != TickEvent.Phase.END || !captureArmed || pendingPath == null) return;
            Path target = pendingPath;
            captureArmed = false;
            pendingPath = null;
            NativeImage image = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget());
            WRITES.add(CompletableFuture.runAsync(() -> {
                try {
                    Files.createDirectories(target.getParent());
                    image.writeToFile(target);
                    LOGGER.info("MAGIC_FOREST_VISUAL saved {}", target);
                } catch (IOException e) {
                    LOGGER.error("MAGIC_FOREST_VISUAL write error", e);
                } finally {
                    image.close();
                }
            }, IO_POOL));
        }

        private static void startWorld(Minecraft mc) throws IOException {
            mc.options.pauseOnLostFocus = false;
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.renderDistance().set(10);
            mc.options.fov().set(74);
            mc.options.framerateLimit().set(60);
            mc.options.enableVsync().set(false);
            mc.getTutorial().setStep(TutorialSteps.NONE);

            Path game = mc.gameDirectory.toPath().toAbsolutePath().normalize();
            Path root = Files.createTempDirectory(Files.createDirectories(game.resolve("runs")), "magic-forest-visual-");
            String worldId = root.getFileName().toString();
            outputDir = Files.createDirectories(game.resolve("latest"));

            // Clear stale PNGs from previous capture runs so latest/ reflects only this run
            try (var existing = Files.list(outputDir)) {
                existing.filter(p -> p.getFileName().toString().endsWith(".png"))
                        .forEach(p -> {
                            try {
                                Files.deleteIfExists(p);
                            } catch (IOException ignored) {}
                        });
            }

            var storage = LevelStorageSource.createDefault(root.resolve("saves"));
            stage = Stage.JOIN;
            ticks = 0;
            new WorldOpenFlows(mc, storage).createFreshLevel(worldId,
                    new LevelSettings(worldId, GameType.SPECTATOR, false, Difficulty.PEACEFUL, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(424242L, true, false),
                    reg -> reg.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions());
        }
    }
}
