package dev.twilightwonderland;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.twilightwonderland.worldgen.LakeLighthouseStructure;
import dev.twilightwonderland.worldgen.LakeOfTearsRegion;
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
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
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
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Isolated, opt-in visual capture fixture for inspecting all three redesigned Lake of Tears
 * lighthouse styles (Gothic, Classic, Ruined) plus an empty lighthouse-free Lake of Tears.
 * Never compiled into a normal release build.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class LighthouseVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.lighthouseVisualTest");
    private static final Logger LOGGER = LogUtils.getLogger();

    private record Shot(String file, Vec3 eyePos, Vec3 lookTarget, int waitTicks) {}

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
        List<LakeOfTearsRegion> lakes = gen.lakesOfTears();
        LakeOfTearsRegion primary = gen.lakeOfTears();
        LakeOfTearsRegion emptyLake = lakes.stream().filter(l -> !l.hasLighthouse()).findFirst().orElse(null);

        // Place showcase instances of all 3 styles in open water inside the primary Lake of Tears
        // (separated by 80 blocks so each has a clean horizon over dark water!), while keeping
        // the real naturally generated lighthouse at primary.centerAt(sea) intact too!
        BlockPos naturalCenter = primary.centerAt(sea);
        loadSquare(wonderland, naturalCenter, 4);

        BlockPos gothicCenter = naturalCenter.offset(-80, 0, 80);
        BlockPos classicCenter = naturalCenter.offset(80, 0, 80);
        BlockPos ruinedCenter = naturalCenter.offset(0, 0, -90);

        placeShowcaseStyle(wonderland, gothicCenter, LakeLighthouseStructure.Style.GOTHIC);
        placeShowcaseStyle(wonderland, classicCenter, LakeLighthouseStructure.Style.CLASSIC);
        placeShowcaseStyle(wonderland, ruinedCenter, LakeLighthouseStructure.Style.RUINED);

        List<Shot> plan = new ArrayList<>();
        // 1. Gothic Hero (SE 3/4 view showing South pier, East tide shrine, pale gothic tower, blazing lantern & spire)
        plan.add(new Shot("01_gothic_hero.png",
                at(gothicCenter, 34, 23, 38),
                at(gothicCenter, 2, 22, 0), 150));
        // 2. Gothic Pier & Shrine Close-up
        plan.add(new Shot("02_gothic_pier_shrine.png",
                at(gothicCenter, 19, 8, 25),
                at(gothicCenter, 4, 5, 5), 40));
        // 3. Gothic Interior (Mermaid notice alcove + chandelier + spiral start)
        plan.add(new Shot("03_gothic_interior_notice.png",
                at(gothicCenter, 0, 3.8, 4.2),
                at(gothicCenter, 0, 3.4, -5.0), 35));

        // 4. Classic Hero (SE 3/4 view showing red-and-ivory stripes, Keeper's Gable Cottage + chimney, golden copper dome)
        plan.add(new Shot("04_classic_hero.png",
                at(classicCenter, 34, 23, 38),
                at(classicCenter, 2, 22, 0), 80));
        // 5. Classic Cottage & Harbor Pier close-up
        plan.add(new Shot("05_classic_cottage_pier.png",
                at(classicCenter, 22, 9, 24),
                at(classicCenter, 6, 5, 2), 40));

        // 6. Ruined Hero (NE/SE 3/4 view showing storm-torn spire, upper breach, vines, mossy annex ruin, spectral glow)
        plan.add(new Shot("06_ruined_hero.png",
                at(ruinedCenter, 34, 24, -34),
                at(ruinedCenter, 1, 22, 0), 80));
        // 7. Ruined South-East close-up (south pier + ruined annex + overhanging vines)
        plan.add(new Shot("07_ruined_annex_pier.png",
                at(ruinedCenter, 24, 11, 24),
                at(ruinedCenter, 3, 7, 2), 40));

        // 8. Real Naturally Generated Lighthouse (whichever style/rotation seed picked!)
        plan.add(new Shot("08_natural_generated_lighthouse.png",
                at(naturalCenter, 34, 24, 38),
                at(naturalCenter, 0, 22, 0), 80));

        // 9. Real Empty (No-Lighthouse) Lake of Tears center
        if (emptyLake != null) {
            BlockPos emptyCenter = emptyLake.centerAt(sea);
            loadSquare(wonderland, emptyCenter, 4);
            plan.add(new Shot("09_empty_lake_of_tears.png",
                    at(emptyCenter, 32, 20, 32),
                    at(emptyCenter, 0, 0, 0), 80));
        }

        shots = plan;
        observer = player;
        player.setGameMode(GameType.SPECTATOR);
        teleportToShot(wonderland, player, plan.get(0));
        serverReady = true;
        LOGGER.info("LIGHTHOUSE_VISUAL ready lakes={} naturalStyle={} naturalRot={} emptyLake={}",
                lakes.size(), primary.lighthouseStyle(), primary.lighthouseRotation(),
                emptyLake != null ? emptyLake.centerChunk() : "none");
    }

    private static void placeShowcaseStyle(ServerLevel level, BlockPos center, LakeLighthouseStructure.Style style) {
        loadSquare(level, center, 3);
        BlockPos origin = center.offset(-LakeLighthouseStructure.TEMPLATE_CENTER,
                LakeLighthouseStructure.ORIGIN_Y_OFFSET,
                -LakeLighthouseStructure.TEMPLATE_CENTER);
        // Solid underwater reef footing underneath template
        int cx = center.getX(), cz = center.getZ();
        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                if (Math.hypot(dx, dz) > 11.5) continue;
                for (int y = origin.getY() - 1; y >= origin.getY() - 14; y--) {
                    BlockPos p = new BlockPos(cx + dx, y, cz + dz);
                    if (level.getBlockState(p).isFaceSturdy(level, p, Direction.UP)
                            && level.getFluidState(p).isEmpty()) {
                        break;
                    }
                    level.setBlock(p, Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        var template = level.getStructureManager().get(style.templateId()).orElseThrow();
        var settings = new StructurePlaceSettings()
                .setRotation(Rotation.NONE)
                .setRotationPivot(new BlockPos(LakeLighthouseStructure.TEMPLATE_CENTER, 0, LakeLighthouseStructure.TEMPLATE_CENTER))
                .setIgnoreEntities(true)
                .addProcessor(BlockIgnoreProcessor.STRUCTURE_AND_AIR);
        template.placeInWorld(level, origin, origin, settings, RandomSource.create(42L), Block.UPDATE_CLIENTS);
    }

    private static void loadSquare(ServerLevel level, BlockPos center, int chunkRadius) {
        int cx0 = center.getX() >> 4;
        int cz0 = center.getZ() >> 4;
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                level.getChunkSource().getChunk(cx0 + dx, cz0 + dz, ChunkStatus.FULL, true);
            }
        }
    }

    private static Vec3 at(BlockPos center, double dx, double dy, double dz) {
        return new Vec3(center.getX() + 0.5D + dx, center.getY() + dy, center.getZ() + 0.5D + dz);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || !serverReady || observer == null) return;
        int idx = requestedShot;
        if (idx >= 0 && idx < shots.size()) {
            requestedShot = -1;
            ServerLevel wonderland = observer.server.getLevel(WonderlandLevels.KEY);
            if (wonderland != null) {
                teleportToShot(wonderland, observer, shots.get(idx));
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
                            LOGGER.error("LIGHTHOUSE_VISUAL boot failed", e);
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
                        mc.options.fov().set(70);
                        mc.options.gamma().set(0.90D);
                        stage = Stage.CAPTURE;
                        ticks = 0;
                        shotIdx = 0;
                        requestedShot = 0;
                    }
                }
                case CAPTURE -> {
                    LocalPlayer player = mc.player;
                    if (player == null || shotIdx >= shots.size()) {
                        stage = Stage.WAIT_SAVE;
                        ticks = 0;
                        return;
                    }
                    Shot shot = shots.get(shotIdx);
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
                    LOGGER.info("LIGHTHOUSE_VISUAL saved {}", target);
                } catch (IOException e) {
                    LOGGER.error("LIGHTHOUSE_VISUAL write error", e);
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
            mc.options.fov().set(70);
            mc.options.framerateLimit().set(60);
            mc.options.enableVsync().set(false);
            mc.getTutorial().setStep(TutorialSteps.NONE);

            Path game = mc.gameDirectory.toPath().toAbsolutePath().normalize();
            Path root = Files.createTempDirectory(Files.createDirectories(game.resolve("runs")), "lighthouse-visual-");
            String worldId = root.getFileName().toString();
            outputDir = Files.createDirectories(game.resolve("latest"));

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
