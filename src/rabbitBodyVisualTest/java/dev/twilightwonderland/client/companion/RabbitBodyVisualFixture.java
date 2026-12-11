package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.timestop.ClientTimeStopState;
import dev.twilightwonderland.companion.CompanionNetwork;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionTasks;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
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
 * Isolated, opt-in visual capture fixture for inspecting every animation and visual detail of:
 * 1) Normal Hug -> Stumble Pass-Through -> Rabbit Body Embodiment
 * 2) COMPAT_ALEX mode (1P hand, 3P front/back/walk/jump/sneak, external accessories)
 * 3) Sedative Syringe revert
 * 4) High-Calibration (Lv.3) Kiss -> Stumble Pass-Through -> Rabbit Body Embodiment
 * 5) FULL_MODEL (OpenYSM-style) mode (1P arm, 3P front head-look, back walk/run/jump/sneak/swing/held-item)
 * 6) Embodied Pocket Watch wild spin & Spherical Time Stop (1P + 3P dome + deferred damage burst)
 * 7) Unobstructed 3rd-person diagnostic view of the White Rabbit's own Hug & Kiss animations
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class RabbitBodyVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.rabbitBodyVisualTest");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long FRAME_STEP_NS = 1_000_000_000L / 30;
    private static final ThreadPoolExecutor WRITER = new ThreadPoolExecutor(2, 2, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(32), job -> {
                Thread t = new Thread(job, "rabbit-visual-png");
                t.setDaemon(true);
                return t;
            }, new ThreadPoolExecutor.CallerRunsPolicy());
    private static final List<CompletableFuture<Void>> WRITES = new ArrayList<>();
    private static final List<String> SOUND_LOG = new CopyOnWriteArrayList<>();
    private static final List<String> SCENE_LOG = new CopyOnWriteArrayList<>();

    private enum Stage {
        BOOT, JOIN,
        S1_HUG_NORMAL_PRE,
        S1_HUG_NORMAL_PLAY,
        S2_COMPAT_ALEX_FP,
        S2_COMPAT_ALEX_3P_FRONT,
        S2_COMPAT_ALEX_3P_BACK_MOTION,
        S3_KISS_HIGH_CAL_PRE,
        S3_KISS_HIGH_CAL_PLAY,
        S4_FULL_MODEL_FP_ARM,
        S4_FULL_MODEL_3P_FRONT,
        S4_FULL_MODEL_3P_BACK_MOTION,
        S5_TIMESTOP_FP_CAST_AND_HIT,
        S5_TIMESTOP_3P_DOME,
        S5_TIMESTOP_RELEASE,
        S6_SYRINGE_REVERT,
        S7_COMPANION_HUG_DIAGNOSTIC,
        S7_COMPANION_KISS_DIAGNOSTIC,
        FINISH, STOPPED
    }

    private static volatile String worldId;
    private static volatile IntegratedServer fixtureServer;
    private static volatile ServerPlayer fixturePlayer;
    private static volatile int arenaY;
    private static volatile boolean seeded;
    private static volatile RuntimeException seedFailure;
    private static volatile int targetHuskId = -1;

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

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!ENABLED || worldId == null || !(event.getEntity() instanceof ServerPlayer player)
                || !(player.server instanceof IntegratedServer server) || server.isPublished()
                || !worldId.equals(server.getWorldData().getLevelName())
                || !server.isSingleplayerOwner(player.getGameProfile())) return;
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
        int y = level.getMinBuildHeight() + 4;
        arenaY = y;
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        // Bright morning light so dark gothic garments, pale lace, blush, and golden dome all read clearly
        level.setDayTime(3500L);
        level.setWeatherParameters(6000, 0, false, false);

        for (int x = -14; x <= 14; x++) {
            for (int z = -8; z <= 22; z++) {
                var floor = Math.abs(x) == 14 || z == -8 || z == 22 ? Blocks.DARK_OAK_PLANKS
                        : ((x + z) & 1) == 0 ? Blocks.SMOOTH_STONE : Blocks.STONE_BRICKS;
                level.setBlockAndUpdate(new BlockPos(x, y - 1, z), floor.defaultBlockState());
            }
        }
        // Subtle gothic backdrop wall so depth & perspective changes during stumble are unmistakably readable
        for (int x = -14; x <= 14; x++) {
            for (int h = 0; h < 6; h++) {
                var wall = h == 0 ? Blocks.POLISHED_DEEPSLATE : h == 5 ? Blocks.DARK_OAK_PLANKS
                        : x % 4 == 0 ? Blocks.STRIPPED_SPRUCE_LOG : Blocks.CALCITE;
                level.setBlockAndUpdate(new BlockPos(x, y + h, 14), wall.defaultBlockState());
            }
        }
        for (int x : new int[]{-6, -2, 2, 6}) {
            level.setBlockAndUpdate(new BlockPos(x, y, 10), Blocks.LANTERN.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(x, y, -2), Blocks.LANTERN.defaultBlockState());
        }

        player.setGameMode(GameType.SURVIVAL);
        player.teleportTo(level, 0.5, y, 0.5, 0.0F, 5.0F);
        player.getInventory().clearContent();
        player.getInventory().selected = 0;

        // Slot 0: Empty (bare hand inspection)
        // Slot 1: White Rabbit's Pocket Watch
        player.getInventory().setItem(1, new ItemStack(WonderlandItems.RABBIT_POCKET_WATCH.get()));
        // Slot 2: Sedative Syringe (reverts rabbit body)
        player.getInventory().setItem(2, new ItemStack(WonderlandItems.SEDATIVE_SYRINGE.get(), 4));
        // Slot 3: Iron Sword (3rd-person held item locator check)
        player.getInventory().setItem(3, new ItemStack(Items.IRON_SWORD));

        // Bond = 30 (Calibration Lv.1 -> Normal Hug)
        CompanionVessel.record(player).setBond(30);
        SevenCursesWatch.tryForceEquip(player, new ItemStack(WonderlandItems.RABBIT_CHARM.get()));
        CompanionVessel.setTask(player, CompanionTasks.GUIDE, null);
        WonderlandCompanion rabbit = CompanionVessel.manifest(player, new Vec3(0.5, y, 2.7));
        if (rabbit != null) {
            rabbit.moveTo(0.5, y, 2.7, 180.0F, 0.0F);
            rabbit.setYBodyRot(180.0F);
            rabbit.setYHeadRot(180.0F);
            rabbit.setTacticalAnchor(new Vec3(0.5, y, 2.7), 600);
        }

        fixtureServer = server;
        fixturePlayer = player;
        seeded = true;
        LOGGER.info("RABBIT_VISUAL seeded world={}", worldId);
    }

    private static void startWorld(Minecraft mc) throws IOException {
        mc.options.pauseOnLostFocus = false;
        mc.options.hideGui = false;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.guiScale().set(2);
        mc.options.renderDistance().set(6);
        mc.options.simulationDistance().set(5);
        mc.options.fov().set(70);
        mc.options.bobView().set(true);
        mc.options.framerateLimit().set(60);
        mc.options.enableVsync().set(false);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        WonderlandClientConfig.RABBIT_BODY_RENDER_MODE.set(WonderlandClientConfig.RabbitBodyRenderMode.COMPAT_ALEX);
        WonderlandClientConfig.RABBIT_BODY_COMPAT_ACCESSORIES.set(true);
        WonderlandClientConfig.RABBIT_BODY_FIRST_PERSON_HAND.set(true);

        Path game = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        Path root = Files.createTempDirectory(Files.createDirectories(game.resolve("runs")), "rabbit-visual-");
        worldId = root.getFileName().toString();
        outputDir = game.resolve("latest");
        if (Files.exists(outputDir)) {
            try (var walk = Files.walk(outputDir)) {
                walk.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (IOException ignored) {}
                });
            }
        }
        framesDir = Files.createDirectories(outputDir.resolve("frames"));
        var storage = LevelStorageSource.createDefault(root.resolve("saves"));
        LOGGER.info("RABBIT_VISUAL starting world={} output={}", worldId, outputDir);
        advance(Stage.JOIN);
        new WorldOpenFlows(mc, storage).createFreshLevel(worldId,
                new LevelSettings(worldId, GameType.SURVIVAL, false, Difficulty.NORMAL, false,
                        new GameRules(), WorldDataConfiguration.DEFAULT),
                new WorldOptions(424242L, false, false),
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
            long timeout = (stage == Stage.BOOT || stage == Stage.JOIN) ? 180 : 30;
            if (System.nanoTime() - stageSince > TimeUnit.SECONDS.toNanos(timeout)) {
                throw new IllegalStateException("Rabbit visual fixture timed out in " + stage);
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
                    if (mc.isWindowActive() && mc.mouseHandler.isMouseGrabbed()
                            && ClientCompanionState.isContractEquipped()
                            && ClientCompanionState.isManifested()) {
                        mc.gui.getChat().clearMessages(true);
                        mc.getToasts().clear();
                        recordStartNs = nextFrameNs = System.nanoTime();
                        recording = true;
                        advance(Stage.S1_HUG_NORMAL_PRE);
                    }
                }
                return;
            }
            if (player == null || mc.level == null) return;
            runStage(mc, player);
        } catch (Exception ex) {
            LOGGER.error("RABBIT_VISUAL FAIL stage=" + stage, ex);
            finish(mc);
        }
    }

    private static void runStage(Minecraft mc, LocalPlayer player) {
        switch (stage) {
            // ===== SCENE 1: Normal Calibration Hug -> Stumble Pass-Through -> Embodiment =====
            case S1_HUG_NORMAL_PRE -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                player.getInventory().selected = 0;
                aim(player, 0.0F, 5.0F);
                if (age >= 18) {
                    runOnServer(sp -> {
                        WonderlandCompanion rabbit = CompanionVessel.active(sp);
                        if (rabbit != null) {
                            rabbit.moveTo(0.5, arenaY, 2.7, 180.0F, 0.0F);
                            rabbit.setYBodyRot(180.0F);
                            rabbit.setYHeadRot(180.0F);
                        }
                        CompanionVessel.startHugEmbrace(sp, rabbit);
                    });
                    advance(Stage.S1_HUG_NORMAL_PLAY);
                }
            }
            case S1_HUG_NORMAL_PLAY -> {
                // Hug duration is 85 ticks (~4.25s); record through 106 ticks (~5.3s) to capture full 152° glance-back & hand reveal!
                if (age >= 106) {
                    advance(Stage.S2_COMPAT_ALEX_FP);
                }
            }

            // ===== SCENE 2: COMPAT_ALEX Mode Inspection =====
            case S2_COMPAT_ALEX_FP -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                player.getInventory().selected = 0;
                aim(player, 0.0F, 8.0F);
                if (age == 14) player.swing(InteractionHand.MAIN_HAND);
                if (age >= 30) {
                    mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                    advance(Stage.S2_COMPAT_ALEX_3P_FRONT);
                }
            }
            case S2_COMPAT_ALEX_3P_FRONT -> {
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                // Pan head slightly left/right and pitch up/down to inspect face, bangs, ears, crown, hair watch
                float yaw = 18.0F * Mth.sin(age * 0.14F);
                float pitch = 10.0F * Mth.sin(age * 0.10F);
                aimSmooth(player, yaw, pitch);
                if (age == 28) player.getInventory().selected = 3; // iron sword
                if (age >= 46) {
                    player.getInventory().selected = 0;
                    aim(player, 0.0F, 6.0F);
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    advance(Stage.S2_COMPAT_ALEX_3P_BACK_MOTION);
                }
            }
            case S2_COMPAT_ALEX_3P_BACK_MOTION -> {
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                // Walk forward -> jump -> sneak to inspect back hair, bustle bow, ribbons, rabbit tail, ear physics
                mc.options.keyUp.setDown(age >= 8 && age < 32);
                mc.options.keyJump.setDown(age >= 24 && age <= 28);
                mc.options.keyShift.setDown(age >= 36 && age < 56);
                if (age >= 60) {
                    releaseMovementKeys(mc);
                    // Reset for Scene 3 (Lv.3 Kiss)
                    runOnServer(sp -> {
                        CompanionVessel.setRabbitBodyDirectly(sp, false);
                        CompanionVessel.record(sp).setBond(CompanionRecord.MAX_BOND);
                        CompanionVessel.commitChanges(sp);
                        sp.teleportTo(sp.serverLevel(), 0.5, arenaY, 0.5, 0.0F, 5.0F);
                        sp.setDeltaMovement(Vec3.ZERO);
                        WonderlandCompanion rabbit = CompanionVessel.manifest(sp, new Vec3(0.5, arenaY, 2.7));
                        if (rabbit != null) {
                            rabbit.moveTo(0.5, arenaY, 2.7, 180.0F, 0.0F);
                            rabbit.setYBodyRot(180.0F);
                            rabbit.setYHeadRot(180.0F);
                            rabbit.setTacticalAnchor(new Vec3(0.5, arenaY, 2.7), 600);
                        }
                    });
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    advance(Stage.S3_KISS_HIGH_CAL_PRE);
                }
            }

            // ===== SCENE 3: High-Calibration (Lv.3) Kiss -> Stumble Pass-Through -> Embodiment =====
            case S3_KISS_HIGH_CAL_PRE -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                player.getInventory().selected = 0;
                aim(player, 0.0F, 5.0F);
                if (age >= 20 && ClientCompanionState.isManifested() && !ClientRabbitBodyState.isLocalPlayerEmbodied()) {
                    runOnServer(sp -> {
                        WonderlandCompanion rabbit = CompanionVessel.active(sp);
                        if (rabbit != null) {
                            rabbit.moveTo(0.5, arenaY, 2.7, 180.0F, 0.0F);
                            rabbit.setYBodyRot(180.0F);
                            rabbit.setYHeadRot(180.0F);
                        }
                        CompanionVessel.startHugEmbrace(sp, rabbit);
                    });
                    advance(Stage.S3_KISS_HIGH_CAL_PLAY);
                }
            }
            case S3_KISS_HIGH_CAL_PLAY -> {
                // Kiss duration is 101 ticks (~5.05s); record through 122 ticks (~6.1s) to capture full retinal fold, glance-back & hand reveal!
                if (age >= 122) {
                    WonderlandClientConfig.RABBIT_BODY_RENDER_MODE.set(WonderlandClientConfig.RabbitBodyRenderMode.FULL_MODEL);
                    player.getInventory().selected = 0;
                    advance(Stage.S4_FULL_MODEL_FP_ARM);
                }
            }

            // ===== SCENE 4: FULL_MODEL (OpenYSM-style) Mode Inspection =====
            case S4_FULL_MODEL_FP_ARM -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                player.getInventory().selected = 0;
                aim(player, 0.0F, 6.0F);
                if (age == 18) player.swing(InteractionHand.MAIN_HAND);
                if (age >= 36) {
                    mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                    advance(Stage.S4_FULL_MODEL_3P_FRONT);
                }
            }
            case S4_FULL_MODEL_3P_FRONT -> {
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                // Inspect facing direction, head yaw/pitch tracking, swing hand, held sword
                float yaw = 30.0F * Mth.sin(age * 0.12F);
                float pitch = 22.0F * Mth.sin(age * 0.09F);
                aimSmooth(player, yaw, pitch);
                if (age == 22) player.swing(InteractionHand.MAIN_HAND);
                if (age == 34) player.getInventory().selected = 3; // iron sword in RightHandLocator
                if (age == 44) player.swing(InteractionHand.MAIN_HAND);
                if (age >= 56) {
                    player.getInventory().selected = 0;
                    aim(player, 0.0F, 5.0F);
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    advance(Stage.S4_FULL_MODEL_3P_BACK_MOTION);
                }
            }
            case S4_FULL_MODEL_3P_BACK_MOTION -> {
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                // Walk (6..26), Sprint (26..48), Jump (42..46), Sneak (54..72)
                mc.options.keyUp.setDown(age >= 6 && age < 48);
                mc.options.keySprint.setDown(age >= 26 && age < 48);
                mc.options.keyJump.setDown(age >= 42 && age <= 46);
                mc.options.keyShift.setDown(age >= 54 && age < 74);
                if (age >= 78) {
                    releaseMovementKeys(mc);
                    // Setup Scene 5: Time Stop arena with a live walking Husk + flying Arrow
                    runOnServer(sp -> {
                        sp.teleportTo(sp.serverLevel(), 0.5, arenaY, 0.5, 0.0F, 6.0F);
                        sp.setDeltaMovement(Vec3.ZERO);
                        Husk husk = EntityType.HUSK.create(sp.serverLevel());
                        if (husk != null) {
                            husk.moveTo(0.5, arenaY, 5.2, 180.0F, 0.0F);
                            husk.setSilent(true);
                            husk.setPersistenceRequired();
                            sp.serverLevel().addFreshEntity(husk);
                            targetHuskId = husk.getId();
                        }
                        Arrow arrow = new Arrow(sp.serverLevel(), -1.5, arenaY + 1.5, 4.2);
                        arrow.setDeltaMovement(0.35, 0.05, 0.0);
                        sp.serverLevel().addFreshEntity(arrow);
                    });
                    player.getInventory().selected = 1; // Pocket Watch!
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    advance(Stage.S5_TIMESTOP_FP_CAST_AND_HIT);
                }
            }

            // ===== SCENE 5: Embodied Pocket Watch Crazy-Spin & Spherical Time Stop =====
            case S5_TIMESTOP_FP_CAST_AND_HIT -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                player.getInventory().selected = 1;
                aim(player, 0.0F, 6.0F);
                // Wait 12 ticks so viewer sees Husk walking, then right-click Pocket Watch to freeze time!
                if (age == 12) press(mc.options.keyUse);
                if (age == 15) release(mc.options.keyUse);
                // Walk closer to frozen Husk and strike it 3 times with sword (slot 3) or watch
                mc.options.keyUp.setDown(age >= 32 && age < 48);
                if (age == 50 || age == 58 || age == 66) {
                    var target = targetHuskId >= 0 ? mc.level.getEntity(targetHuskId) : null;
                    if (target != null && mc.gameMode != null) {
                        mc.gameMode.attack(player, target);
                        player.swing(InteractionHand.MAIN_HAND);
                    }
                }
                if (age >= 74) {
                    releaseMovementKeys(mc);
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    advance(Stage.S5_TIMESTOP_3P_DOME);
                }
            }
            case S5_TIMESTOP_3P_DOME -> {
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                float yaw = 24.0F * Mth.sin(age * 0.10F);
                aimSmooth(player, yaw, 10.0F);
                if (age >= 46) {
                    aim(player, 0.0F, 6.0F);
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    advance(Stage.S5_TIMESTOP_RELEASE);
                }
            }
            case S5_TIMESTOP_RELEASE -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                player.getInventory().selected = 1;
                if (age == 8 && ClientTimeStopState.isLocalPlayerStoppingTime()) {
                    press(mc.options.keyUse);
                }
                if (age == 11) release(mc.options.keyUse);
                if (age >= 36) {
                    player.getInventory().selected = 2; // Sedative Syringe
                    advance(Stage.S6_SYRINGE_REVERT);
                }
            }

            // ===== SCENE 6: Sedative Syringe Revert back to original player body =====
            case S6_SYRINGE_REVERT -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                player.getInventory().selected = 2;
                if (age == 6) {
                    mc.options.keyUse.setDown(true);
                    if (mc.gameMode != null) mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                }
                if (age > 14 && !player.isUsingItem()) {
                    mc.options.keyUse.setDown(false);
                }
                if (age >= 56) {
                    mc.options.keyUse.setDown(false);
                    // Setup Scene 7: Unobstructed diagnostic view of the White Rabbit's own Hug & Kiss animations!
                    runOnServer(sp -> {
                        // Cleanup leftover Husk if alive
                        if (targetHuskId >= 0) {
                            var e = sp.serverLevel().getEntity(targetHuskId);
                            if (e != null) e.discard();
                            targetHuskId = -1;
                        }
                        CompanionVessel.setRabbitBodyDirectly(sp, false);
                        sp.teleportTo(sp.serverLevel(), 0.5, arenaY, 0.5, 0.0F, 6.0F);
                        sp.setDeltaMovement(Vec3.ZERO);
                        WonderlandCompanion rabbit = CompanionVessel.manifest(sp, new Vec3(0.5, arenaY, 2.7));
                        if (rabbit != null) {
                            rabbit.moveTo(0.5, arenaY, 2.7, 180.0F, 0.0F);
                            rabbit.setYBodyRot(180.0F);
                            rabbit.setYHeadRot(180.0F);
                            rabbit.setTacticalAnchor(new Vec3(0.5, arenaY, 2.7), 600);
                        }
                    });
                    player.getInventory().selected = 0;
                    advance(Stage.S7_COMPANION_HUG_DIAGNOSTIC);
                }
            }

            // ===== SCENE 7: Unobstructed Diagnostic View of Companion's Hug & Kiss Model Animations =====
            case S7_COMPANION_HUG_DIAGNOSTIC -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                aim(player, 0.0F, 6.0F);
                if (age == 12) {
                    runOnServer(sp -> {
                        WonderlandCompanion rabbit = CompanionVessel.active(sp);
                        if (rabbit != null) {
                            rabbit.moveTo(0.5, arenaY, 2.7, 180.0F, 0.0F);
                            rabbit.startHugSequence(sp, false, 56);
                        }
                    });
                }
                if (age >= 68) {
                    advance(Stage.S7_COMPANION_KISS_DIAGNOSTIC);
                }
            }
            case S7_COMPANION_KISS_DIAGNOSTIC -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                aim(player, 0.0F, 4.0F);
                if (age == 8) {
                    runOnServer(sp -> {
                        WonderlandCompanion rabbit = CompanionVessel.active(sp);
                        if (rabbit != null) {
                            rabbit.moveTo(0.5, arenaY, 2.5, 180.0F, 0.0F);
                            rabbit.startHugSequence(sp, true, 64);
                        }
                    });
                }
                if (age >= 74) {
                    advance(Stage.FINISH);
                }
            }
            case FINISH -> finish(mc);
            default -> {}
        }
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
        releaseMovementKeys(mc);
        release(mc.options.keyUse);
        WonderlandClientConfig.RABBIT_BODY_RENDER_MODE.set(WonderlandClientConfig.RabbitBodyRenderMode.COMPAT_ALEX);
        CompletableFuture.allOf(WRITES.toArray(CompletableFuture[]::new)).join();
        WRITER.shutdown();
        try {
            if (outputDir != null) {
                Files.write(outputDir.resolve("sounds.tsv"), SOUND_LOG, StandardCharsets.UTF_8);
                Files.write(outputDir.resolve("scenes.tsv"), SCENE_LOG, StandardCharsets.UTF_8);
            }
        } catch (IOException ex) {
            LOGGER.error("Failed writing logs", ex);
        }
        LOGGER.info("RABBIT_VISUAL COMPLETE frames={} sounds={} scenes={} dir={}",
                frameIndex, SOUND_LOG.size(), SCENE_LOG.size(), outputDir);
        mc.stop();
    }

    private static void releaseMovementKeys(Minecraft mc) {
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(false);
        mc.options.keySprint.setDown(false);
    }

    private static void press(KeyMapping key) {
        KeyMapping.set(key.getKey(), true);
        KeyMapping.click(key.getKey());
    }

    private static void release(KeyMapping key) {
        KeyMapping.set(key.getKey(), false);
    }

    private static void aim(LocalPlayer player, float yaw, float pitch) {
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.xRotO = pitch;
    }

    private static void aimSmooth(LocalPlayer player, float yaw, float pitch) {
        player.yRotO = player.getYRot();
        player.xRotO = player.getXRot();
        player.setYRot(yaw);
        player.setXRot(pitch);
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

    private RabbitBodyVisualFixture() {}
}
