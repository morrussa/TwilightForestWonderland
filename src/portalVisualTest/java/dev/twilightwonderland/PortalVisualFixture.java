package dev.twilightwonderland;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.twilightwonderland.portal.PortalKind;
import dev.twilightwonderland.portal.PortalShape;
import dev.twilightwonderland.portal.WonderlandBlocks;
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
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Isolated, opt-in visual capture fixture for inspecting both redesigned Wonderland portals
 * (Fairytale White Portal and Blood Pool Red Portal) across daylight, twilight/night,
 * standard 2x2 pools, and irregular L-shaped pools. Never compiled into normal builds.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class PortalVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.portalVisualTest");
    private static final Logger LOGGER = LogUtils.getLogger();

    private record Shot(String file, Vec3 eyePos, Vec3 lookTarget, long dayTime, int waitTicks) {}

    private static volatile boolean serverReady = false;
    private static volatile List<Shot> shots = List.of();
    private static volatile int requestedShot = -1;
    private static volatile ServerPlayer observer = null;
    private static volatile Path outputDir = null;

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!ENABLED || !(event.getEntity() instanceof ServerPlayer player)) return;
        IntegratedServer server = (IntegratedServer) player.getServer();
        ServerLevel overworld = server.overworld();

        overworld.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        overworld.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        overworld.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        overworld.setWeatherParameters(12000, 0, false, false);
        overworld.setDayTime(5500L);

        // Place directly on the natural sunlit Superflat ground level so skyLight = 15 naturally!
        int groundY = overworld.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, 0, 0) - 1;
        BlockPos base = new BlockPos(0, groundY, 0);
        for (int dx = -16; dx <= 16; dx++) {
            for (int dz = -14; dz <= 16; dz++) {
                overworld.setBlock(base.offset(dx, -1, dz), Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
                overworld.setBlock(base.offset(dx, 0, dz), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
                for (int dy = 1; dy <= 4; dy++) {
                    overworld.setBlock(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        }

        // Standard 2x2 White Fairytale Portal on left (x = -4..-3, z = 0..1)
        BlockPos whiteOrigin = base.offset(-4, 0, 0);
        PortalShape.createReturn(overworld, whiteOrigin, PortalKind.RABBIT, false);

        // Standard 2x2 Blood Pool Portal on right (x = 2..3, z = 0..1)
        BlockPos bloodOrigin = base.offset(2, 0, 0);
        PortalShape.createReturn(overworld, bloodOrigin, PortalKind.BLOOD, false);

        // Irregular 5-cell L-shaped White & Blood Pools further back (z = -7..-5) to verify seamless connectivity
        placeLShapedPool(overworld, base.offset(-5, 0, -7), PortalKind.RABBIT);
        placeLShapedPool(overworld, base.offset(2, 0, -7), PortalKind.BLOOD);

        Vec3 whiteCenter = new Vec3(whiteOrigin.getX() + 1.0, whiteOrigin.getY() + 0.85, whiteOrigin.getZ() + 1.0);
        Vec3 bloodCenter = new Vec3(bloodOrigin.getX() + 1.0, bloodOrigin.getY() + 0.85, bloodOrigin.getZ() + 1.0);
        Vec3 midCenter = whiteCenter.add(bloodCenter).scale(0.5);

        List<Shot> plan = new ArrayList<>();
        // 1. Both 2x2 portals side-by-side in crisp sunlit daylight
        plan.add(new Shot("01_side_by_side_day.png",
                new Vec3(midCenter.x, base.getY() + 4.2, midCenter.z + 6.2),
                midCenter, 5500L, 95));
        // 2. White Fairytale Portal intimate angled close-up (daylight)
        plan.add(new Shot("02_white_closeup_day.png",
                new Vec3(whiteCenter.x - 1.35, base.getY() + 2.55, whiteCenter.z + 2.35),
                whiteCenter.add(0, -0.08, 0), 5500L, 55));
        // 3. Blood Pool intimate angled close-up (daylight)
        plan.add(new Shot("03_blood_closeup_day.png",
                new Vec3(bloodCenter.x + 1.35, base.getY() + 2.55, bloodCenter.z + 2.35),
                bloodCenter.add(0, -0.08, 0), 5500L, 55));
        // 4. Steep top-down close-up of Blood Pool to inspect swirling depth, wet sheen, bubbles & rim stains
        plan.add(new Shot("04_blood_topdown_day.png",
                new Vec3(bloodCenter.x + 0.35, base.getY() + 3.15, bloodCenter.z + 1.35),
                bloodCenter.add(0, -0.15, 0), 5500L, 45));
        // 5. Steep top-down close-up of White Portal to inspect sky-well depth, 00:00 filigree, pearlescent foam
        plan.add(new Shot("05_white_topdown_day.png",
                new Vec3(whiteCenter.x - 0.35, base.getY() + 3.15, whiteCenter.z + 1.35),
                whiteCenter.add(0, -0.15, 0), 5500L, 45));
        // 6. Side-by-side at Twilight / Night (14500L) to check glow contrast & ominous atmosphere
        plan.add(new Shot("06_side_by_side_night.png",
                new Vec3(midCenter.x, base.getY() + 4.2, midCenter.z + 6.2),
                midCenter, 14500L, 60));
        // 7. White Portal at Night
        plan.add(new Shot("07_white_night.png",
                new Vec3(whiteCenter.x - 1.35, base.getY() + 2.55, whiteCenter.z + 2.35),
                whiteCenter.add(0, -0.05, 0), 14500L, 50));
        // 8. Blood Pool at Night
        plan.add(new Shot("08_blood_night.png",
                new Vec3(bloodCenter.x + 1.35, base.getY() + 2.55, bloodCenter.z + 2.35),
                bloodCenter.add(0, -0.05, 0), 14500L, 50));
        // 9. Irregular L-shaped pools in daylight (verifying seamless connectivity & filigree clipping)
        plan.add(new Shot("09_lshape_pools_day.png",
                new Vec3(midCenter.x, base.getY() + 5.2, base.getZ() - 1.5),
                new Vec3(midCenter.x, base.getY() + 0.8, base.getZ() - 6.0), 5500L, 55));

        shots = plan;
        observer = player;
        player.setGameMode(GameType.SPECTATOR);
        teleportToShot(overworld, player, plan.get(0));
        serverReady = true;
        LOGGER.info("PORTAL_VISUAL ready with {} shots", plan.size());
    }

    private static void placeLShapedPool(ServerLevel level, BlockPos origin, PortalKind kind) {
        Set<BlockPos> cells = new LinkedHashSet<>();
        cells.add(origin);
        cells.add(origin.east());
        cells.add(origin.east(2));
        cells.add(origin.south());
        cells.add(origin.south().east());
        BlockState portal = (kind == PortalKind.RABBIT ? WonderlandBlocks.RABBIT_PORTAL : WonderlandBlocks.BLOOD_PORTAL)
                .get().defaultBlockState();
        BlockState decoA = kind == PortalKind.RABBIT ? Blocks.LILY_OF_THE_VALLEY.defaultBlockState() : Blocks.POPPY.defaultBlockState();
        BlockState decoB = kind == PortalKind.RABBIT ? Blocks.AZURE_BLUET.defaultBlockState() : Blocks.FERN.defaultBlockState();

        for (BlockPos c : cells) {
            level.setBlock(c, portal, Block.UPDATE_CLIENTS);
            for (BlockPos n : new BlockPos[]{c.north(), c.south(), c.west(), c.east()}) {
                if (!cells.contains(n)) {
                    level.setBlock(n, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                    level.setBlock(n.above(), ((n.getX() + n.getZ()) & 1) == 0 ? decoA : decoB, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || !serverReady || observer == null) return;
        int idx = requestedShot;
        if (idx >= 0 && idx < shots.size()) {
            requestedShot = -1;
            ServerLevel overworld = observer.server.overworld();
            teleportToShot(overworld, observer, shots.get(idx));
        }
    }

    private static void teleportToShot(ServerLevel level, ServerPlayer player, Shot shot) {
        level.setDayTime(shot.dayTime());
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
                            LOGGER.error("PORTAL_VISUAL boot failed", e);
                            mc.stop();
                        }
                    }
                }
                case JOIN -> {
                    if (serverReady && mc.level != null && mc.player != null) {
                        mc.options.hideGui = true;
                        mc.options.setCameraType(CameraType.FIRST_PERSON);
                        mc.options.renderDistance().set(8);
                        mc.options.fov().set(65);
                        mc.options.gamma().set(0.80D);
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
                    } else if (ticks >= shot.waitTicks() + 6) {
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
                    LOGGER.info("PORTAL_VISUAL saved {}", target);
                } catch (IOException e) {
                    LOGGER.error("PORTAL_VISUAL write error", e);
                } finally {
                    image.close();
                }
            }, IO_POOL));
        }

        private static void startWorld(Minecraft mc) throws IOException {
            mc.options.pauseOnLostFocus = false;
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.renderDistance().set(8);
            mc.options.fov().set(65);
            mc.options.framerateLimit().set(60);
            mc.options.enableVsync().set(false);
            mc.getTutorial().setStep(TutorialSteps.NONE);

            Path game = mc.gameDirectory.toPath().toAbsolutePath().normalize();
            Path root = Files.createTempDirectory(Files.createDirectories(game.resolve("runs")), "portal-visual-");
            String worldId = root.getFileName().toString();
            outputDir = Files.createDirectories(game.resolve("latest"));

            var storage = LevelStorageSource.createDefault(root.resolve("saves"));
            stage = Stage.JOIN;
            ticks = 0;
            new WorldOpenFlows(mc, storage).createFreshLevel(worldId,
                    new LevelSettings(worldId, GameType.SPECTATOR, false, Difficulty.PEACEFUL, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(123456L, false, false),
                    reg -> reg.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
        }
    }
}
