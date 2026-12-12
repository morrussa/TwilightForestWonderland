package dev.twilightwonderland;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.twilightwonderland.decor.WonderlandDecorContent;
import dev.twilightwonderland.decor.WonderlandSwingBlock;
import dev.twilightwonderland.worldgen.BrokenSwingMemorialStructure;
import dev.twilightwonderland.worldgen.PaperBoatJettyStructure;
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
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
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
 * Isolated, opt-in visual capture fixture for inspecting naturally generated
 * Paper-Boat Jetties and Broken-Chain Swing Memorials in Wonderland.
 * Never compiled into a normal release build.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class DarkFairyTaleVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.darkFairyTaleVisualTest");
    private static final Logger LOGGER = LogUtils.getLogger();

    private record Shot(String file, Vec3 eyePos, Vec3 lookTarget) {}

    private static volatile boolean serverReady = false;
    private static volatile List<Shot> shots = List.of();
    private static volatile int requestedShot = -1;
    private static volatile ServerPlayer observer = null;
    private static volatile Path outputDir = null;

    private static volatile BlockPos swingBlockWorldPos = null;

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

        var reg = wonderland.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var jettyHolder = reg.getHolderOrThrow(PaperBoatJettyStructure.KEY);
        var swingHolder = reg.getHolderOrThrow(BrokenSwingMemorialStructure.KEY);

        // 1. Locate & fully load a real Lake of Tears shoreline Paper-Boat Jetty
        var lake = gen.lakeOfTears();
        var jettySite = PaperBoatJettyStructure.lakeShoreSites(lake, wonderland.getSeed()).get(0);
        var jettyStart = wonderland.getChunkSource()
                .getChunk(jettySite.chunk().x, jettySite.chunk().z, ChunkStatus.STRUCTURE_STARTS, true)
                .getStartForStructure(jettyHolder.value());
        if (jettyStart == null || !jettyStart.isValid()) {
            LOGGER.error("WORLDGEN_VISUAL failed to find Lake of Tears jetty start");
            return;
        }
        var jettyPiece = (PaperBoatJettyStructure.JettyPiece) jettyStart.getPieces().get(0);
        loadArea(wonderland, jettyPiece.getBoundingBox(), 2);

        // 2. Locate & fully load a real woodland Broken-Chain Swing & Scraped Memorial
        var swingLoc = gen.findNearestMapStructure(wonderland, HolderSet.direct(swingHolder),
                new BlockPos(0, gen.getSeaLevel(), 0), 120, false);
        if (swingLoc == null) {
            LOGGER.error("WORLDGEN_VISUAL failed to locate BrokenSwingMemorial");
            return;
        }
        ChunkPos swingChunk = new ChunkPos(swingLoc.getFirst());
        var swingStart = wonderland.getChunkSource()
                .getChunk(swingChunk.x, swingChunk.z, ChunkStatus.STRUCTURE_STARTS, true)
                .getStartForStructure(swingHolder.value());
        if (swingStart == null || !swingStart.isValid()) {
            LOGGER.error("WORLDGEN_VISUAL failed to find BrokenSwingMemorial start");
            return;
        }
        var swingPiece = (BrokenSwingMemorialStructure.MemorialPiece) swingStart.getPieces().get(0);
        loadArea(wonderland, swingPiece.getBoundingBox(), 2);

        BlockPos ja = jettyPiece.anchor();
        Direction jf = jettyPiece.facing();
        BlockPos sa = swingPiece.anchor();
        Direction sf = swingPiece.facing();
        swingBlockWorldPos = localBlockPos(sa, sf, 0, 1, -1);

        List<Shot> plan = new ArrayList<>();
        // Jetty shots (showing waterlogged Tear Reeds + PaperBoats + dock)
        plan.add(new Shot("01_jetty_reeds_approach.png",
                localVec(ja, jf, -2.5, 2.4, -5.4),
                localVec(ja, jf, 0.3, 1.0, 3.5)));
        plan.add(new Shot("02_jetty_reeds_cove.png",
                localVec(ja, jf, -6.4, 2.4, 7.6),
                localVec(ja, jf, -1.5, 0.8, 1.8)));

        // Broken-Chain Swing (custom block) + Scraped Memorial shots
        plan.add(new Shot("03_swing_broken_hero.png",
                localVec(sa, sf, -0.5, 2.3, 4.4),
                localVec(sa, sf, 0.0, 2.5, -1.0)));
        plan.add(new Shot("04_swing_glade_overview.png",
                localVec(sa, sf, -5.8, 5.2, 5.4),
                localVec(sa, sf, 0.4, 1.8, 0.4)));
        // Shot 5 (index 4): automatically repairs the swing right before capture so we verify BOTH broken & intact!
        plan.add(new Shot("05_swing_repaired_hero.png",
                localVec(sa, sf, -0.5, 2.3, 4.4),
                localVec(sa, sf, 0.0, 2.5, -1.0)));

        shots = plan;
        observer = player;
        player.setGameMode(GameType.SPECTATOR);
        teleportToShot(wonderland, player, plan.get(0));
        serverReady = true;
        LOGGER.info("WORLDGEN_VISUAL ready jetty={} facing={} swing={} facing={}", ja, jf, sa, sf);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || !serverReady || observer == null) return;
        int idx = requestedShot;
        if (idx >= 0 && idx < shots.size()) {
            requestedShot = -1;
            ServerLevel wonderland = observer.server.getLevel(WonderlandLevels.KEY);
            if (wonderland != null) {
                if (idx == 4 && swingBlockWorldPos != null) {
                    var st = wonderland.getBlockState(swingBlockWorldPos);
                    if (st.is(WonderlandDecorContent.WONDERLAND_SWING.get())) {
                        wonderland.setBlock(swingBlockWorldPos, st.setValue(WonderlandSwingBlock.BROKEN, false), 3);
                    }
                }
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

    private static void loadArea(ServerLevel level, BoundingBox box, int chunkMargin) {
        int minCx = (box.minX() >> 4) - chunkMargin;
        int maxCx = (box.maxX() >> 4) + chunkMargin;
        int minCz = (box.minZ() >> 4) - chunkMargin;
        int maxCz = (box.maxZ() >> 4) + chunkMargin;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, true);
            }
        }
    }

    private static BlockPos localBlockPos(BlockPos anchor, Direction facing, int lx, int ly, int lz) {
        return switch (facing) {
            case SOUTH -> anchor.offset(lx, ly, lz);
            case WEST -> anchor.offset(-lz, ly, lx);
            case NORTH -> anchor.offset(-lx, ly, -lz);
            case EAST -> anchor.offset(lz, ly, -lx);
            default -> anchor.offset(lx, ly, lz);
        };
    }

    private static Vec3 localVec(BlockPos anchor, Direction facing, double lx, double ly, double lz) {
        double cx = anchor.getX() + 0.5D;
        double cz = anchor.getZ() + 0.5D;
        double wx = switch (facing) {
            case SOUTH -> cx + lx;
            case WEST -> cx - lz;
            case NORTH -> cx - lx;
            case EAST -> cx + lz;
            default -> cx + lx;
        };
        double wz = switch (facing) {
            case SOUTH -> cz + lz;
            case WEST -> cz + lx;
            case NORTH -> cz - lz;
            case EAST -> cz - lx;
            default -> cz + lz;
        };
        return new Vec3(wx, anchor.getY() + ly, wz);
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
                            LOGGER.error("WORLDGEN_VISUAL boot failed", e);
                            mc.stop();
                        }
                    }
                }
                case JOIN -> {
                    if (serverReady && mc.level != null && mc.player != null
                            && mc.level.dimension().equals(WonderlandLevels.KEY)) {
                        mc.options.hideGui = true;
                        mc.options.setCameraType(CameraType.FIRST_PERSON);
                        mc.options.renderDistance().set(8);
                        mc.options.fov().set(70);
                        mc.options.gamma().set(0.85D);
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

                    // Give extra chunk-mesh rebuild frames on the first shot of each structure (0 and 2).
                    int waitTicks = (shotIdx == 0 || shotIdx == 2) ? 80 : 30;
                    if (ticks == waitTicks) {
                        pendingPath = outputDir.resolve(shot.file());
                        captureArmed = true;
                    } else if (ticks >= waitTicks + 8) {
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
                    LOGGER.info("WORLDGEN_VISUAL saved {}", target);
                } catch (IOException e) {
                    LOGGER.error("WORLDGEN_VISUAL write error", e);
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
            mc.options.fov().set(70);
            mc.options.framerateLimit().set(60);
            mc.options.enableVsync().set(false);
            mc.getTutorial().setStep(TutorialSteps.NONE);

            Path game = mc.gameDirectory.toPath().toAbsolutePath().normalize();
            Path root = Files.createTempDirectory(Files.createDirectories(game.resolve("runs")), "worldgen-visual-");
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
