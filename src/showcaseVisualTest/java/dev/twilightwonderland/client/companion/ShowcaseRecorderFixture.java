package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.FirearmItem;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionTasks;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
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
import net.minecraft.world.item.ItemStack;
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
import org.lwjgl.glfw.GLFWKeyCallback;
import org.lwjgl.glfw.GLFWScrollCallback;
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

/** Opt-in showcase recorder capturing real 1280x720 frames + live PlaySoundSourceEvent timestamps. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class ShowcaseRecorderFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.showcaseRecord");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long FRAME_STEP_NS = 1_000_000_000L / 30;
    private static final ThreadPoolExecutor WRITER = new ThreadPoolExecutor(2, 2, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(24), job -> {
                Thread t = new Thread(job, "showcase-png");
                t.setDaemon(true);
                return t;
            }, new ThreadPoolExecutor.CallerRunsPolicy());
    private static final List<CompletableFuture<Void>> WRITES = new ArrayList<>();
    private static final List<String> SOUND_LOG = new CopyOnWriteArrayList<>();

    private enum Stage {
        BOOT, JOIN,
        WATCH_IDLE_SWAY,
        WATCH_WHEEL_SCROLL,
        WATCH_FOCUS_CONFIRM,
        WATCH_DEPLOY_SELECT,
        WATCH_DEPLOY_SWEEP,
        WATCH_DEPLOY_CONFIRM,
        WATCH_OFFHAND,
        SWITCH_TO_REVOLVER,
        REVOLVER_FIRE_AND_DRY,
        REVOLVER_RELOAD,
        REVOLVER_WHEEL,
        REVOLVER_FINAL_SHOT,
        FINISH, STOPPED
    }

    private static volatile String worldId;
    private static volatile IntegratedServer fixtureServer;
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
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        // Atmospheric twilight dusk lighting so emissive watch jewel & revolver muzzle flash both pop.
        level.setDayTime(12600L);
        level.setWeatherParameters(6000, 0, false, false);

        for (int x = -12; x <= 12; x++) {
            for (int z = -6; z <= 22; z++) {
                var floor = Math.abs(x) == 12 || z == -6 || z == 22 ? Blocks.DARK_OAK_PLANKS
                        : Math.abs(x) <= 2 ? Blocks.POLISHED_DEEPSLATE : Blocks.STONE_BRICKS;
                level.setBlockAndUpdate(new BlockPos(x, y - 1, z), floor.defaultBlockState());
            }
        }
        for (int x = -12; x <= 12; x++) {
            for (int h = 0; h < 5; h++) {
                var wall = h == 0 ? Blocks.MOSSY_STONE_BRICKS : h == 4 ? Blocks.DARK_OAK_PLANKS
                        : x % 4 == 0 ? Blocks.STRIPPED_DARK_OAK_LOG : Blocks.DEEPSLATE_BRICKS;
                level.setBlockAndUpdate(new BlockPos(x, y + h, 22), wall.defaultBlockState());
            }
        }
        for (int x : new int[]{-6, 0, 6}) {
            level.setBlockAndUpdate(new BlockPos(x, y, 16), Blocks.LANTERN.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(x, y, 8), Blocks.LANTERN.defaultBlockState());
        }

        player.teleportTo(level, 0.5, y, 0.5, 0.0F, 3.0F);
        player.getInventory().clearContent();
        player.getInventory().selected = 0;

        // Slot 0: White Rabbit's Pocket Watch
        player.getInventory().setItem(0, new ItemStack(WonderlandItems.RABBIT_POCKET_WATCH.get()));

        // Slot 1: Revolver preloaded with 2 rounds (so we fire 2, dry-fire 1, then do a full 6-round reload!)
        ItemStack revolver = new ItemStack(WonderlandItems.REVOLVER.get());
        revolver.getOrCreateTag().putInt("Chambers", 2);
        FirearmItem.selectCartridge(revolver, Cartridge.STANDARD);
        player.getInventory().setItem(1, revolver);

        // Ammo reserves in inventory
        player.getInventory().setItem(9, new ItemStack(Cartridge.STANDARD.item(), 32));
        player.getInventory().setItem(10, new ItemStack(Cartridge.TRACER.item(), 16));
        player.getInventory().setItem(11, new ItemStack(Cartridge.SCATTER.item(), 16));

        CompanionVessel.record(player).setBond(CompanionRecord.MAX_BOND);
        SevenCursesWatch.tryForceEquip(player, new ItemStack(WonderlandItems.RABBIT_CHARM.get()));
        CompanionVessel.setTask(player, CompanionTasks.GUIDE, null);
        CompanionVessel.manifest(player, new Vec3(-1.5, y, 3.0));

        var target = EntityType.HUSK.create(level);
        if (target != null) {
            target.moveTo(0.5, y, 13.5, 180.0F, 0.0F);
            target.setNoAi(true);
            target.setSilent(true);
            target.setPersistenceRequired();
            level.addFreshEntity(target);
        }

        fixtureServer = server;
        seeded = true;
        LOGGER.info("SHOWCASE seeded world={}", worldId);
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
        mc.options.discreteMouseScroll().set(true);
        mc.options.mouseWheelSensitivity().set(1.0D);
        mc.getTutorial().setStep(TutorialSteps.NONE);

        Path game = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        Path root = Files.createTempDirectory(Files.createDirectories(game.resolve("runs")), "showcase-");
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
        LOGGER.info("SHOWCASE starting world={} output={}", worldId, outputDir);
        advance(Stage.JOIN);
        new WorldOpenFlows(mc, storage).createFreshLevel(worldId,
                new LevelSettings(worldId, GameType.SURVIVAL, false, Difficulty.NORMAL, false,
                        new GameRules(), WorldDataConfiguration.DEFAULT),
                new WorldOptions(280016L, false, false),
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
        String ogg = sound.getLocation().toString();
        String id = inst.getLocation().toString();
        float vol = inst.getVolume();
        float pitch = inst.getPitch();
        SOUND_LOG.add(String.format(Locale.ROOT, "%d\t%s\t%.4f\t%.4f\t%s", ms, ogg, vol, pitch, id));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || stage == Stage.STOPPED) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (stageSince == 0L) stageSince = System.nanoTime();
            long timeout = (stage == Stage.BOOT || stage == Stage.JOIN) ? 180 : 25;
            if (System.nanoTime() - stageSince > TimeUnit.SECONDS.toNanos(timeout)) {
                throw new IllegalStateException("Showcase timed out in " + stage);
            }
            if (seedFailure != null) throw new IllegalStateException("Seed failed", seedFailure);
            age++;

            if (stage == Stage.BOOT) {
                if (mc.getOverlay() == null && (mc.screen instanceof TitleScreen
                        || mc.screen instanceof AccessibilityOnboardingScreen)) startWorld(mc);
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
                            && ClientCompanionState.isPocketWatchUnlocked()
                            && ClientCompanionState.isManifested()
                            && player.getMainHandItem().is(WonderlandItems.RABBIT_POCKET_WATCH.get())) {
                        mc.gui.getChat().clearMessages(true);
                        mc.getToasts().clear();
                        recordStartNs = nextFrameNs = System.nanoTime();
                        recording = true;
                        advance(Stage.WATCH_IDLE_SWAY);
                    }
                }
                return;
            }
            if (player == null || mc.level == null) return;
            runShowcase(mc, player);
        } catch (Exception ex) {
            LOGGER.error("SHOWCASE FAIL stage=" + stage, ex);
            finish(mc);
        }
    }

    private static void runShowcase(Minecraft mc, LocalPlayer player) {
        switch (stage) {
            // 1. Pocket Watch idle look sway (shows smooth locomotion inertia & breathing)
            case WATCH_IDLE_SWAY -> {
                float yaw = 14.0F * Mth.sin(age * 0.14F);
                float pitch = 3.0F + 4.0F * Mth.sin(age * 0.10F);
                aimSmooth(player, yaw, pitch);
                if (age >= 32) {
                    aim(player, 0.0F, 3.0F);
                    advance(Stage.WATCH_WHEEL_SCROLL);
                }
            }
            // 2. Open watch -> staggered lift & spring lid open -> scroll across sectors to FOCUS
            case WATCH_WHEEL_SCROLL -> {
                aim(player, 0.0F, 3.0F);
                if (age == 1) press(mc.options.keyUse);
                if (age == 14) scroll(mc, 1); // TOGGLE (0)
                if (age == 22) scroll(mc, 1); // FOCUS (1) -> locks onto Husk!
                if (age == 32) scroll(mc, 2); // FOLLOW (3)
                if (age == 40) scroll(mc, 1); // GUARD (4)
                if (age == 48) scroll(mc, -3); // back to FOCUS (1) -> lock sound + glowing jewel!
                if (age >= 64) advance(Stage.WATCH_FOCUS_CONFIRM);
            }
            // 3. Release on FOCUS -> server ACCEPTED -> chime + pitch nod + early lid snap close
            case WATCH_FOCUS_CONFIRM -> {
                aim(player, 0.0F, 3.0F);
                if (age == 1) release(mc.options.keyUse);
                if (age >= 28) advance(Stage.WATCH_DEPLOY_SELECT);
            }
            // 4. Open wheel -> select DEPLOY -> release into world landing projection
            case WATCH_DEPLOY_SELECT -> {
                aim(player, -14.0F, 16.0F);
                if (age == 1) press(mc.options.keyUse);
                if (age == 10) scroll(mc, -2); // DEPLOY
                if (age == 20) {
                    release(mc.options.keyUse);
                    advance(Stage.WATCH_DEPLOY_SWEEP);
                }
            }
            // 5. Sweep camera smoothly during Deploy -> shows 60Hz interpolated ground dial + forward-tilted watch
            case WATCH_DEPLOY_SWEEP -> {
                float t = Mth.clamp(age / 36.0F, 0.0F, 1.0F);
                float yaw = Mth.lerp(t, -18.0F, 16.0F);
                float pitch = Mth.lerp(t, 18.0F, 14.0F);
                aimSmooth(player, yaw, pitch);
                if (age >= 40) advance(Stage.WATCH_DEPLOY_CONFIRM);
            }
            // 6. Click right-click to confirm teleport landing -> confirm chime + close snap
            case WATCH_DEPLOY_CONFIRM -> {
                aim(player, 16.0F, 14.0F);
                if (age == 1) press(mc.options.keyUse);
                if (age == 4) release(mc.options.keyUse);
                if (age >= 28) advance(Stage.WATCH_OFFHAND);
            }
            // 7. Quick off-hand swap -> open watch in off-hand -> scroll -> close -> swap back
            case WATCH_OFFHAND -> {
                aim(player, 0.0F, 3.0F);
                if (age == 1) click(mc.options.keySwapOffhand);
                if (age == 10) press(mc.options.keyUse);
                if (age == 18) scroll(mc, 4); // FOLLOW
                if (age == 28) release(mc.options.keyUse);
                if (age == 48) click(mc.options.keySwapOffhand);
                if (age >= 56) advance(Stage.SWITCH_TO_REVOLVER);
            }
            // 8. Switch hotbar to Revolver -> 360-degree Western draw spin + spin.ogg!
            case SWITCH_TO_REVOLVER -> {
                aim(player, 0.0F, 2.0F);
                if (age == 1) player.getInventory().selected = 1;
                if (age >= 26) advance(Stage.REVOLVER_FIRE_AND_DRY);
            }
            // 9. Fire 2 rounds + 1 dry fire click!
            case REVOLVER_FIRE_AND_DRY -> {
                aim(player, 0.0F, 2.0F);
                if (age == 1) mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                if (age == 18) mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                if (age == 36) mc.gameMode.useItem(player, InteractionHand.MAIN_HAND); // dry click!
                if (age >= 54) advance(Stage.REVOLVER_RELOAD);
            }
            // 10. Crouch + full 6-round reload (open -> ejector rod + brass casings -> 6x seat -> close!)
            case REVOLVER_RELOAD -> {
                aim(player, 0.0F, 2.0F);
                if (age < 10) mc.options.keyShift.setDown(true);
                if (age == 8) {
                    mc.options.keyUse.setDown(true);
                    mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                }
                if (age > 16 && !player.isUsingItem()) {
                    mc.options.keyUse.setDown(false);
                    mc.options.keyShift.setDown(false);
                    if (age >= 115 || RevolverItem.chambers(player.getMainHandItem()) >= RevolverItem.CAPACITY) {
                        advance(Stage.REVOLVER_WHEEL);
                    }
                }
            }
            // 11. Hold V (Revolver Control Wheel) -> scroll cartridges (wheel_tick) -> release (cock!)
            case REVOLVER_WHEEL -> {
                aim(player, 0.0F, 2.0F);
                if (age == 4) sendKey(mc, GLFW.GLFW_KEY_V, GLFW.GLFW_PRESS);
                if (age == 18) scroll(mc, 1); // TRACER
                if (age == 26) scroll(mc, 1); // SCATTER
                if (age == 36) sendKey(mc, GLFW.GLFW_KEY_V, GLFW.GLFW_RELEASE);
                if (age >= 50) advance(Stage.REVOLVER_FINAL_SHOT);
            }
            // 12. Fire 1 final shot and settle cleanly
            case REVOLVER_FINAL_SHOT -> {
                aim(player, 0.0F, 2.0F);
                if (age == 4) mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                if (age >= 28) advance(Stage.FINISH);
            }
            case FINISH -> finish(mc);
            default -> {}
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
        Path target = framesDir.resolve(String.format(Locale.ROOT, "%05d_%06dms.png", frameIndex++, ms));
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
        release(mc.options.keyUse);
        mc.options.keyShift.setDown(false);
        CompletableFuture.allOf(WRITES.toArray(CompletableFuture[]::new)).join();
        WRITER.shutdown();
        try {
            if (outputDir != null) {
                Files.write(outputDir.resolve("sounds.tsv"), SOUND_LOG, StandardCharsets.UTF_8);
            }
        } catch (IOException ex) {
            LOGGER.error("Failed writing sounds.tsv", ex);
        }
        LOGGER.info("SHOWCASE COMPLETE frames={} sounds={} dir={}", frameIndex, SOUND_LOG.size(), outputDir);
        mc.stop();
    }

    private static void press(KeyMapping key) {
        KeyMapping.set(key.getKey(), true);
        KeyMapping.click(key.getKey());
    }

    private static void click(KeyMapping key) {
        KeyMapping.click(key.getKey());
    }

    private static void release(KeyMapping key) {
        KeyMapping.set(key.getKey(), false);
    }

    private static void scroll(Minecraft mc, int notches) {
        long window = mc.getWindow().getWindow();
        GLFWScrollCallback cb = GLFW.glfwSetScrollCallback(window, null);
        if (cb == null) return;
        GLFW.glfwSetScrollCallback(window, cb);
        for (int i = 0; i < Math.abs(notches); i++) cb.invoke(window, 0.0D, Integer.signum(notches));
    }

    private static void sendKey(Minecraft mc, int key, int action) {
        long window = mc.getWindow().getWindow();
        GLFWKeyCallback cb = GLFW.glfwSetKeyCallback(window, null);
        if (cb == null) return;
        GLFW.glfwSetKeyCallback(window, cb);
        cb.invoke(window, key, GLFW.glfwGetKeyScancode(key), action, 0);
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
    }

    private ShowcaseRecorderFixture() {}
}
