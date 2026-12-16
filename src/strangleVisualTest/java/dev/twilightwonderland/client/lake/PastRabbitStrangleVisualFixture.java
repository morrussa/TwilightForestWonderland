package dev.twilightwonderland.client.lake;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.lake.AbyssalBellLanternBlock;
import dev.twilightwonderland.lake.PastRabbitEncounters;
import dev.twilightwonderland.lake.PastRabbitEntity;
import dev.twilightwonderland.lake.TearCrystalClusterBlock;
import dev.twilightwonderland.lake.WardDrainGrateBlock;
import dev.twilightwonderland.lake.WonderlandLakeContent;
import dev.twilightwonderland.sen.PlayerSen;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundSourceEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Isolated, opt-in in-game visual recorder for the Past Rabbit ("23:59") vessel-hijack
 * strangulation cinematic inside a faithful Ward-115 Sunken Sanctum sub-floor vault.
 *
 * <p>Captures:
 * 1) Scene 1 (FULL_MODEL): Brief 3P confirmation of White Rabbit vessel -> 1P approach & recoil ->
 *    real right-click with Lily of the Valley -> full 10.8s strangle with anti-control struggle ->
 *    post-strangle delayed whisper & chest resonance aftermath.
 * 2) Scene 2 (COMPAT_ALEX default): Empty-handed front-facing approach -> full 10.8s strangle
 *    without struggle for side-by-side comparison of default COMPAT_ALEX arms & dissolve transition.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class PastRabbitStrangleVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.strangleVisualTest");
    private static final String TAG = System.getProperty("wonderland.strangleCaptureTag", "pass1");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long FRAME_STEP_NS = 1_000_000_000L / 30;
    private static final ThreadPoolExecutor WRITER = new ThreadPoolExecutor(2, 2, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(48), job -> {
                Thread t = new Thread(job, "strangle-visual-png");
                t.setDaemon(true);
                return t;
            }, new ThreadPoolExecutor.CallerRunsPolicy());
    private static final List<CompletableFuture<Void>> WRITES = new ArrayList<>();
    private static final List<String> SOUND_LOG = new CopyOnWriteArrayList<>();
    private static final List<String> SCENE_LOG = new CopyOnWriteArrayList<>();
    private static final List<String> CHECKS = new CopyOnWriteArrayList<>();

    private enum Stage {
        BOOT,
        JOIN,
        S1_VESSEL_3P,
        S1_APPROACH_FP,
        S1_STRANGLE_FULL,
        S1_AFTERMATH,
        S2_ALEX_PRE,
        S2_STRANGLE_ALEX,
        FINISH,
        STOPPED
    }

    private static volatile String worldId;
    private static volatile IntegratedServer fixtureServer;
    private static volatile ServerPlayer fixturePlayer;
    private static volatile PastRabbitEntity activePastRabbit;
    private static volatile int vaultFloorY;
    private static volatile boolean seeded;
    private static volatile RuntimeException seedFailure;

    private static Stage stage = Stage.BOOT;
    private static int age;
    private static long stageSince;
    private static boolean requestedFocus;
    private static Path outputDir;
    private static Path framesDir;
    private static long recordStartNs;
    private static long nextFrameNs;
    private static int frameIndex;
    private static boolean recording;
    private static boolean sawStrangleActive;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!ENABLED || worldId == null || !(event.getEntity() instanceof ServerPlayer player)
                || !(player.server instanceof IntegratedServer server) || server.isPublished()
                || !worldId.equals(server.getWorldData().getLevelName())
                || !server.isSingleplayerOwner(player.getGameProfile())) {
            return;
        }
        server.execute(() -> {
            try {
                seed(server, player);
            } catch (RuntimeException ex) {
                seedFailure = ex;
            }
        });
    }

    private static void seed(IntegratedServer server, ServerPlayer player) {
        var level = player.serverLevel();
        int y = level.getMinBuildHeight() + 6;
        vaultFloorY = y;
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.setDayTime(18000L);
        level.setWeatherParameters(6000, 0, false, false);

        // Build faithful Ward-115 Sunken Sanctum sub-floor dry air-bell vault (x=-5..5, z=-5..5, interior y..y+2)
        BlockState quartz = Blocks.QUARTZ_BRICKS.defaultBlockState();
        BlockState deepslate = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
        BlockState calcite = Blocks.CALCITE.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();

        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= 5; z++) {
                level.setBlockAndUpdate(new BlockPos(x, y - 1, z), quartz);
                for (int dy = 0; dy <= 2; dy++) {
                    boolean wall = Math.abs(x) == 5 || Math.abs(z) == 5;
                    level.setBlockAndUpdate(new BlockPos(x, y + dy, z), wall ? deepslate : air);
                }
                level.setBlockAndUpdate(new BlockPos(x, y + 3, z),
                        (Math.abs(x) <= 2 && Math.abs(z) <= 2) ? calcite : deepslate);
            }
        }
        // Central Ward-115 drain grate overhead
        level.setBlockAndUpdate(new BlockPos(0, y + 3, 0), WonderlandLakeContent.WARD_DRAIN_GRATE.get().defaultBlockState()
                .setValue(WardDrainGrateBlock.OPEN, true)
                .setValue(WardDrainGrateBlock.WATERLOGGED, false));

        // Exact Ward-115 vault lighting & props from SunkenSanctumStructure
        BlockState bellLantern = WonderlandLakeContent.ABYSSAL_BELL_LANTERN.get().defaultBlockState()
                .setValue(AbyssalBellLanternBlock.HANGING, true)
                .setValue(AbyssalBellLanternBlock.WATERLOGGED, false);
        level.setBlockAndUpdate(new BlockPos(0, y + 2, -3), bellLantern);
        level.setBlockAndUpdate(new BlockPos(0, y + 2, 3), bellLantern);

        BlockState crystalUp = WonderlandLakeContent.TEAR_CRYSTAL_CLUSTER.get().defaultBlockState()
                .setValue(TearCrystalClusterBlock.FACING, Direction.UP)
                .setValue(TearCrystalClusterBlock.WATERLOGGED, false);
        level.setBlockAndUpdate(new BlockPos(-3, y, 3), crystalUp);
        level.setBlockAndUpdate(new BlockPos(3, y, 3), crystalUp);

        level.setBlockAndUpdate(new BlockPos(0, y, 4), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.NORTH));
        level.setBlockAndUpdate(new BlockPos(-4, y, 1), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.EAST));
        level.setBlockAndUpdate(new BlockPos(4, y, 1), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.WEST));

        // Survival player embodied as White Rabbit holding a gentle Lily of the Valley
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, new ItemStack(Items.LILY_OF_THE_VALLEY, 2));
        player.getInventory().selected = 0;
        player.setHealth(player.getMaxHealth());
        PlayerSen.set(player, 75);

        CompanionRecord rec = CompanionVessel.record(player);
        rec.resetPastRabbitState();
        rec.setBond(60);
        CompanionVessel.setRabbitBodyDirectly(player, true);
        CompanionVessel.commitChanges(player);

        player.teleportTo(level, 0.5, y, -0.6, 0.0F, 8.0F);
        // Spawn Past Rabbit seated in the vault facing away (authentic Ward-115 encounter orientation)
        activePastRabbit = PastRabbitEncounters.spawnPersonal(player, new Vec3(0.5, y, 2.35), 0.0F, true);

        fixtureServer = server;
        fixturePlayer = player;
        seeded = true;
        LOGGER.info("STRANGLE_VISUAL seeded tag={} world={}", TAG, worldId);
    }

    private static void startWorld(Minecraft mc) throws IOException {
        mc.options.pauseOnLostFocus = false;
        mc.options.hideGui = false;
        mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        mc.options.guiScale().set(2);
        mc.options.renderDistance().set(6);
        mc.options.simulationDistance().set(5);
        mc.options.fov().set(72);
        mc.options.bobView().set(true);
        mc.options.framerateLimit().set(60);
        mc.options.enableVsync().set(false);
        mc.getTutorial().setStep(TutorialSteps.NONE);

        // Start Scene 1 in FULL_MODEL so the full Geo White Rabbit body & lace-sleeved arms are visible
        WonderlandClientConfig.RABBIT_BODY_RENDER_MODE.set(WonderlandClientConfig.RabbitBodyRenderMode.FULL_MODEL);
        WonderlandClientConfig.RABBIT_BODY_COMPAT_ACCESSORIES.set(true);
        WonderlandClientConfig.RABBIT_BODY_FIRST_PERSON_HAND.set(true);
        WonderlandClientConfig.CINEMATIC_POST_PROCESSING.set(true);
        WonderlandClientConfig.CINEMATIC_BLUR_INTENSITY.set(1.0D);

        Path game = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        Path root = Files.createTempDirectory(Files.createDirectories(game.resolve("runs")), "strangle-visual-");
        worldId = root.getFileName().toString();
        outputDir = game.resolve("latest_" + TAG);
        if (Files.exists(outputDir)) {
            try (var walk = Files.walk(outputDir)) {
                walk.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (IOException ignored) {}
                });
            }
        }
        framesDir = Files.createDirectories(outputDir.resolve("frames"));
        var storage = LevelStorageSource.createDefault(root.resolve("saves"));
        LOGGER.info("STRANGLE_VISUAL starting world={} output={}", worldId, outputDir);
        advance(Stage.JOIN);
        new WorldOpenFlows(mc, storage).createFreshLevel(worldId,
                new LevelSettings(worldId, GameType.SURVIVAL, false, Difficulty.NORMAL, false,
                        new GameRules(), WorldDataConfiguration.DEFAULT),
                new WorldOptions(1152359L, false, false),
                reg -> reg.registryOrThrow(Registries.WORLD_PRESET)
                        .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
    }

    @SubscribeEvent
    public static void onSoundPlayed(PlaySoundSourceEvent event) {
        if (!ENABLED || !recording) return;
        long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - recordStartNs);
        var inst = event.getSound();
        var sound = inst.getSound();
        if (sound == null) return;
        SOUND_LOG.add(String.format(Locale.ROOT, "%d\t%s\t%.4f\t%.4f\t%s",
                ms, sound.getLocation(), inst.getVolume(), inst.getPitch(), inst.getLocation()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || stage == Stage.STOPPED) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (stageSince == 0L) stageSince = System.nanoTime();
            long timeout = (stage == Stage.BOOT || stage == Stage.JOIN) ? 180 : 95;
            if (System.nanoTime() - stageSince > TimeUnit.SECONDS.toNanos(timeout)) {
                throw new IllegalStateException("Strangle visual fixture timed out in " + stage);
            }
            if (seedFailure != null) throw new IllegalStateException("Seed failed", seedFailure);
            age++;

            if (stage == Stage.BOOT) {
                if (mc.getOverlay() == null && (mc.screen instanceof TitleScreen
                        || mc.screen instanceof AccessibilityOnboardingScreen)) {
                    startWorld(mc);
                }
                return;
            }
            LocalPlayer player = mc.player;
            if (stage == Stage.JOIN) {
                if (seeded && player != null && mc.level != null && fixtureServer != null
                        && mc.getSingleplayerServer() == fixtureServer && mc.screen == null && mc.getOverlay() == null) {
                    if (mc.isWindowActive()) {
                        if (!mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse();
                    } else if (!requestedFocus) {
                        requestedFocus = true;
                        GLFW.glfwFocusWindow(mc.getWindow().getWindow());
                    }
                    if ((mc.isWindowActive() && mc.mouseHandler.isMouseGrabbed()) || age >= 25) {
                        mc.gui.getChat().clearMessages(true);
                        mc.getToasts().clear();
                        recordStartNs = nextFrameNs = System.nanoTime();
                        recording = true;
                        advance(Stage.S1_VESSEL_3P);
                    }
                }
                return;
            }
            if (player == null || mc.level == null) return;
            runStage(mc, player);
        } catch (Exception ex) {
            LOGGER.error("STRANGLE_VISUAL FAIL stage=" + stage, ex);
            finish(mc);
        }
    }

    private static void runStage(Minecraft mc, LocalPlayer player) {
        switch (stage) {
            case S1_VESSEL_3P -> {
                // Brief 1.1s 3rd-person confirmation that player is wearing White Rabbit's FULL_MODEL vessel
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                aim(player, 0.0F, 6.0F);
                if (age >= 22) {
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    advance(Stage.S1_APPROACH_FP);
                }
            }
            case S1_APPROACH_FP -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                player.getInventory().selected = 0; // Lily of the Valley
                // Gently approach Past Rabbit while sneaking so her embodied recoil pose reads clearly
                boolean walking = age >= 6 && player.getZ() < 0.95D;
                mc.options.keyShift.setDown(walking);
                mc.options.keyUp.setDown(walking);
                aim(player, 0.0F, 18.0F);
                if (!walking && age >= 46) {
                    releaseKeys(mc);
                    sawStrangleActive = false;
                    // Real client-side right-click interaction on PastRabbitEntity!
                    PastRabbitEntity target = findLocalPastRabbit(mc);
                    if (target != null && mc.gameMode != null) {
                        mc.gameMode.interact(player, target, InteractionHand.MAIN_HAND);
                    } else {
                        runOnServer(sp -> {
                            if (activePastRabbit != null && activePastRabbit.isAlive()) {
                                activePastRabbit.beginVesselStrangle(sp, sp.getMainHandItem());
                            }
                        });
                    }
                    advance(Stage.S1_STRANGLE_FULL);
                }
            }
            case S1_STRANGLE_FULL -> {
                if (PastRabbitStrangleCinematicClient.isActive()) {
                    sawStrangleActive = true;
                }
                // Simulate authentic player anti-control resistance twice during the head-close suffocation:
                // Pulse 1 ~8.40s..9.15s (age 168..183), Pulse 2 ~11.10s..11.85s (age 222..237)
                boolean resist1 = age >= 168 && age <= 183;
                boolean resist2 = age >= 222 && age <= 237;
                mc.options.keyDown.setDown(resist1 || resist2);
                mc.options.keyJump.setDown(age == 171 || age == 177 || age == 225 || age == 231);
                if (resist1 && age % 3 == 0) {
                    player.setYRot(player.getYRot() + (age % 6 == 0 ? -7.0F : 7.0F));
                    player.setXRot(player.getXRot() - 5.0F);
                } else if (resist2 && age % 3 == 0) {
                    player.setYRot(player.getYRot() + (age % 6 == 0 ? 8.0F : -8.0F));
                    player.setXRot(player.getXRot() - 6.0F);
                }
                if ((sawStrangleActive && !PastRabbitStrangleCinematicClient.isActive() && age > 180) || age >= 420) {
                    releaseKeys(mc);
                    advance(Stage.S1_AFTERMATH);
                }
            }
            case S1_AFTERMATH -> {
                // The cinematic has released: the corpse must still be lying on the wet tiles. Look down
                // at it, right-click the body itself to take its loot, then turn away until nobody can see
                // it and turn back to prove it only vanished once it left every viewer's sight.
                if (age == 18) {
                    aim(player, 0.0F, 42.0F);
                }
                if (age == 30) {
                    PastRabbitEntity corpse = findLocalPastRabbit(mc);
                    CHECKS.add("age30_before_loot	entityPresent=" + (corpse != null)
                            + "	corpseState=" + (corpse != null ? corpse.corpseState() : -1)
                            + "	salt=" + player.getInventory().countItem(WonderlandLakeContent.TEAR_SALT_CRYSTAL.get()));
                    if (corpse != null && mc.gameMode != null) {
                        mc.gameMode.interact(player, corpse, InteractionHand.MAIN_HAND);
                    }
                }
                if (age == 36) {
                    PastRabbitEntity corpse = findLocalPastRabbit(mc);
                    CHECKS.add("age36_after_loot	entityPresent=" + (corpse != null)
                            + "	corpseState=" + (corpse != null ? corpse.corpseState() : -1)
                            + "	salt=" + player.getInventory().countItem(WonderlandLakeContent.TEAR_SALT_CRYSTAL.get()));
                    mc.getToasts().clear();
                }
                if (age == 44) {
                    // Turn completely away from the body and wait. The server should count her as unseen,
                    // run the quiet dissolve out of sight, and remove her.
                    aim(player, 180.0F, 0.0F);
                }
                if (age == 118) {
                    // Turn back to where the corpse lay: nothing but wet porcelain and a spent life.
                    aim(player, 0.0F, 42.0F);
                }
                if (age == 144) {
                    PastRabbitEntity corpse = findLocalPastRabbit(mc);
                    CHECKS.add("age144_after_unseen	entityPresent=" + (corpse != null));
                }
                // Stay long enough to also capture the delayed 3s whisper and the 7s chest resonance.
                if (age >= 175) {
                    CHECKS.add("age175_final	salt=" + player.getInventory().countItem(WonderlandLakeContent.TEAR_SALT_CRYSTAL.get()));
                    // Prepare Scene 2: default COMPAT_ALEX mode, front-facing, empty-handed, zero struggle
                    WonderlandClientConfig.RABBIT_BODY_RENDER_MODE.set(WonderlandClientConfig.RabbitBodyRenderMode.COMPAT_ALEX);
                    runOnServer(sp -> {
                        CompanionRecord rec = CompanionVessel.record(sp);
                        rec.resetPastRabbitState();
                        CompanionVessel.commitChanges(sp);
                        PlayerSen.set(sp, 75);
                        sp.getInventory().clearContent();
                        sp.getInventory().selected = 0;
                        sp.teleportTo(sp.serverLevel(), 0.5, vaultFloorY, 0.9, 0.0F, 18.0F);
                        sp.setDeltaMovement(Vec3.ZERO);
                        activePastRabbit = PastRabbitEncounters.spawnPersonal(
                                sp, new Vec3(0.5, vaultFloorY, 2.35), 180.0F, true);
                    });
                    mc.gui.getChat().clearMessages(true);
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    advance(Stage.S2_ALEX_PRE);
                }
            }
            case S2_ALEX_PRE -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                aim(player, 0.0F, 18.0F);
                if (age == 22) {
                    sawStrangleActive = false;
                    PastRabbitEntity target = findLocalPastRabbit(mc);
                    if (target != null && mc.gameMode != null) {
                        mc.gameMode.interact(player, target, InteractionHand.MAIN_HAND);
                    } else {
                        runOnServer(sp -> {
                            if (activePastRabbit != null && activePastRabbit.isAlive()) {
                                activePastRabbit.beginVesselStrangle(sp, ItemStack.EMPTY);
                            }
                        });
                    }
                    advance(Stage.S2_STRANGLE_ALEX);
                }
            }
            case S2_STRANGLE_ALEX -> {
                if (PastRabbitStrangleCinematicClient.isActive()) {
                    sawStrangleActive = true;
                }
                if ((sawStrangleActive && !PastRabbitStrangleCinematicClient.isActive() && age > 180) || age >= 420) {
                    advance(Stage.FINISH);
                }
            }
            case FINISH -> finish(mc);
            default -> {
            }
        }
    }

    private static PastRabbitEntity findLocalPastRabbit(Minecraft mc) {
        if (mc.level == null || activePastRabbit == null) return null;
        var entity = mc.level.getEntity(activePastRabbit.getId());
        return entity instanceof PastRabbitEntity rabbit ? rabbit : null;
    }

    private static void runOnServer(java.util.function.Consumer<ServerPlayer> action) {
        IntegratedServer server = fixtureServer;
        ServerPlayer sp = fixturePlayer;
        if (server != null && sp != null) {
            server.execute(() -> action.accept(sp));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (!ENABLED || !recording || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getOverlay() != null) return;
        long now = System.nanoTime();
        if (now < nextFrameNs) return;
        nextFrameNs = Math.max(nextFrameNs + FRAME_STEP_NS, now + FRAME_STEP_NS / 3);
        long ms = TimeUnit.NANOSECONDS.toMillis(now - recordStartNs);
        Path target = framesDir.resolve(String.format(Locale.ROOT, "%05d_%06dms_%s.png", frameIndex++, ms, stage.name()));
        NativeImage img = Screenshot.takeScreenshot(mc.getMainRenderTarget());
        WRITES.add(CompletableFuture.runAsync(() -> {
            try (img) {
                img.writeToFile(target);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }, WRITER));
    }

    private static void finish(Minecraft mc) {
        recording = false;
        advance(Stage.STOPPED);
        releaseKeys(mc);
        WonderlandClientConfig.RABBIT_BODY_RENDER_MODE.set(WonderlandClientConfig.RabbitBodyRenderMode.COMPAT_ALEX);
        CompletableFuture.allOf(WRITES.toArray(CompletableFuture[]::new)).join();
        WRITER.shutdown();
        try {
            if (outputDir != null) {
                Files.write(outputDir.resolve("sounds.tsv"), SOUND_LOG, StandardCharsets.UTF_8);
                Files.write(outputDir.resolve("scenes.tsv"), SCENE_LOG, StandardCharsets.UTF_8);
                Files.write(outputDir.resolve("checks.tsv"), CHECKS, StandardCharsets.UTF_8);
            }
        } catch (IOException ex) {
            LOGGER.error("Failed writing logs", ex);
        }
        LOGGER.info("STRANGLE_VISUAL COMPLETE tag={} frames={} sounds={} scenes={} dir={}",
                TAG, frameIndex, SOUND_LOG.size(), SCENE_LOG.size(), outputDir);
        mc.stop();
    }

    private static void releaseKeys(Minecraft mc) {
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(false);
    }

    private static void aim(LocalPlayer player, float yaw, float pitch) {
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.xRotO = pitch;
    }

    private static void advance(Stage next) {
        stage = next;
        age = 0;
        stageSince = System.nanoTime();
        if (recording) {
            long ms = TimeUnit.NANOSECONDS.toMillis(stageSince - recordStartNs);
            SCENE_LOG.add(ms + "\t" + next.name());
        }
    }

    private PastRabbitStrangleVisualFixture() {}
}
