package dev.twilightwonderland;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.FirearmItem;
import dev.twilightwonderland.combat.revolver.GunAttachmentSlot;
import dev.twilightwonderland.combat.revolver.GunAttachments;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import dev.twilightwonderland.combat.revolver.RevolverTiming;
import dev.twilightwonderland.item.WonderlandItems;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.HumanoidArm;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Records the real client in a new private superflat world. Enabled only by the visual-test run. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class RevolverVisualFixture {
    private enum Scene {
        EMPTY(InteractionHand.MAIN_HAND, HumanoidArm.RIGHT, 0, RevolverItem.CAPACITY, false),
        TOP_UP(InteractionHand.MAIN_HAND, HumanoidArm.RIGHT, 4, RevolverItem.CAPACITY, false),
        LEFT_INTERRUPT(InteractionHand.OFF_HAND, HumanoidArm.RIGHT, 2, 3, true),
        LEFT_MAIN(InteractionHand.MAIN_HAND, HumanoidArm.LEFT, 3, RevolverItem.CAPACITY, true),
        DRAW(InteractionHand.MAIN_HAND, HumanoidArm.RIGHT, RevolverItem.CAPACITY, RevolverItem.CAPACITY, false),
        LAST_ROUND(InteractionHand.OFF_HAND, HumanoidArm.RIGHT, 1, 0, true),
        IDLE_FIRE(InteractionHand.MAIN_HAND, HumanoidArm.RIGHT, RevolverItem.CAPACITY, RevolverItem.CAPACITY - 1, false),
        CARTRIDGE_CONTROLS(InteractionHand.MAIN_HAND, HumanoidArm.RIGHT, 0, 0, false);

        final InteractionHand hand;
        final HumanoidArm handedness;
        final int start;
        final int end;
        final boolean tied;

        Scene(InteractionHand hand, HumanoidArm handedness, int start, int end, boolean tied) {
            this.hand = hand;
            this.handedness = handedness;
            this.start = start;
            this.end = end;
            this.tied = tied;
        }

        boolean fires() {
            return this == IDLE_FIRE || this == LAST_ROUND;
        }

        boolean reload() {
            return this != DRAW && this != CARTRIDGE_CONTROLS && !fires();
        }

        int reloadDuration() {
            return RevolverTiming.reloadDuration(RevolverItem.CAPACITY - start);
        }
    }

    private static final boolean ENABLED = Boolean.getBoolean("wonderland.revolverVisualTest");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int READY_TICKS = 58;
    private static final int AMMO = 32;
    private static final int RESERVE_SLOT = 9;
    private static final int INTERRUPT_TICK = RevolverTiming.insertionSeatTick(0) + 2;
    private static final int RELOAD_RETURN_TICKS = 14;
    private static final int SHOT_RETURN_TICKS = RevolverTiming.SETTLE_TICKS + 4;
    private static final long FRAME_STEP = 1_000_000_000L / 60;
    private static final long DEADLINE = System.nanoTime() + TimeUnit.MINUTES.toNanos(5);
    private static final ThreadPoolExecutor PNG = new ThreadPoolExecutor(2, 2, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(12), job -> {
                Thread thread = new Thread(job, "revolver-frame-png");
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.CallerRunsPolicy());
    private static final List<CompletableFuture<Void>> WRITES = new ArrayList<>();

    private static volatile Scene requested = Scene.EMPTY;
    private static volatile String worldId;
    private static volatile IntegratedServer fixtureServer;
    private static volatile ServerState serverState;
    // Only the integrated server thread uses or mutates these two fields.
    private static ServerPlayer observer;
    private static Scene ready;
    private static Path captureRoot;
    private static Path output;
    private static boolean done;
    private static boolean released;
    private static int stable;
    private static int age;
    private static int shotSyncAge = -1;
    private static int frames;
    private static int totalFrames;
    private static long recordingStart;
    private static long inputTime;
    private static long nextFrame;

    private RevolverVisualFixture() {}

    @SubscribeEvent
    public static void place(PlayerEvent.PlayerLoggedInEvent event) {
        String id = worldId;
        if (!ENABLED || id == null || !(event.getEntity() instanceof ServerPlayer player)
                || !(player.server instanceof IntegratedServer server) || server.isPublished()
                || !id.equals(server.getWorldData().getLevelName()) || !server.isSingleplayerOwner(player.getGameProfile())) return;
        var level = player.serverLevel();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.setDayTime(6000L);
        for (int x = -8; x <= 8; x++) {
            for (int z = -4; z <= 14; z++) level.setBlock(new BlockPos(x, 89, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            for (int y = 90; y <= 96; y++) {
                var block = (x * 7 + y * 3) % 5 == 0 ? Blocks.CRACKED_DEEPSLATE_BRICKS : Blocks.DEEPSLATE_BRICKS;
                level.setBlock(new BlockPos(x, y, 11), block.defaultBlockState(), 3);
            }
        }
        for (int x = -6; x <= 6; x += 3) {
            for (int z = 0; z <= 12; z += 3) level.setBlock(new BlockPos(x, 92, z), Blocks.LIGHT.defaultBlockState(), 3);
        }
        player.teleportTo(level, 0.5, 90.0, 2.5, 0.0F, 2.0F);
        player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 12000, 0, false, false, false));
        observer = player;
        fixtureServer = server;
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        ServerPlayer player = observer;
        if (!ENABLED || event.phase != TickEvent.Phase.END || player == null
                || player.isRemoved() || player.server != event.getServer()) return;
        Scene next = requested;
        if (next == Scene.CARTRIDGE_CONTROLS) {
            RevolverControlsFixture.serverTick(player, ready != next);
            ready = next;
            return;
        }
        var inventory = player.getInventory();
        if (ready != next) {
            ItemStack gun = new ItemStack(WonderlandItems.REVOLVER.get());
            if (next.start > 0) {
                // Keep prefilled legacy scenes on the existing old-gun migration path.
                gun.getOrCreateTag().putInt("Chambers", next.start);
                gun.getOrCreateTag().putInt("CylinderIndex", 4);
            }
            if (next.tied) {
                GunAttachments.set(gun, GunAttachmentSlot.UNDERBARREL, new ItemStack(WonderlandItems.SCALPEL.get()));
            }
            inventory.clearContent();
            inventory.selected = 0;
            inventory.setItem(RESERVE_SLOT, new ItemStack(Cartridge.STANDARD.item(), AMMO));
            player.setItemInHand(next.hand, gun);
            if (next == Scene.IDLE_FIRE) player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TORCH));
            ready = next;
        }
        ItemStack gun = player.getItemInHand(ready.hand);
        serverState = new ServerState(ready, player.isShiftKeyDown(), player.isUsingItem(),
                RevolverItem.chambers(gun), inventory.getItem(RESERVE_SLOT).getCount(), FirearmItem.shotSequence(gun));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent event) {
        if (!ENABLED || done || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (System.nanoTime() > DEADLINE) throw new IllegalStateException("Revolver capture timed out: " + requested + " " + serverState);
        if (worldId == null) {
            if (mc.getOverlay() == null && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                startWorld(mc);
            }
            return;
        }
        LocalPlayer player = mc.player;
        ServerState state = serverState;
        Scene scene = requested;
        if (player == null || mc.level == null || mc.gameMode == null || mc.getOverlay() != null
                || mc.getSingleplayerServer() != fixtureServer) return;
        if (scene != Scene.CARTRIDGE_CONTROLS && (mc.screen != null || state == null || state.scene != scene)) return;
        player.setYRot(0.0F);
        player.setXRot(2.0F);
        player.yRotO = 0.0F;
        player.xRotO = 2.0F;
        mc.options.mainHand().set(scene.handedness);
        if (scene == Scene.CARTRIDGE_CONTROLS) {
            if (RevolverControlsFixture.clientTick(mc, player)) finishRun(mc);
            return;
        }
        mc.options.keyShift.setDown(scene.reload());
        if (scene == Scene.DRAW) {
            drawTick(mc, player, state, scene);
            return;
        }
        ItemStack held = player.getItemInHand(scene.hand);
        if (!held.is(WonderlandItems.REVOLVER.get())) return;
        int loaded = RevolverItem.chambers(held);
        int shots = FirearmItem.shotSequence(held);
        int reserve = player.getInventory().getItem(RESERVE_SLOT).getCount();

        if (inputTime == 0) {
            if (!player.onGround() || player.getMainArm() != scene.handedness || player.isShiftKeyDown() != scene.reload()
                    || state.crouching != scene.reload() || player.isUsingItem() || state.using
                    || loaded != scene.start || state.loaded != scene.start || shots != 0 || state.shots != 0
                    || reserve != AMMO || state.reserve != AMMO || RevolverItem.hasScalpel(held) != scene.tied
                    || (scene == Scene.IDLE_FIRE && !player.getOffhandItem().is(Items.TORCH))) return;
            int preroll = scene.reload() ? 6 : 20;
            if (++stable == READY_TICKS - preroll) beginCapture(mc, scene);
            if (stable == READY_TICKS) beginInput(mc, player, scene);
            return;
        }

        age++;
        if (scene == Scene.LEFT_INTERRUPT && !released && player.isUsingItem()
                && player.getTicksUsingItem() >= INTERRUPT_TICK) {
            int useTick = player.getTicksUsingItem();
            long releaseTime = System.nanoTime();
            mc.options.keyUse.setDown(false);
            mc.gameMode.releaseUsingItem(player);
            released = true;
            LOGGER.info("REVOLVER_VISUAL release {} at {} ms (use tick {})", scene, millis(releaseTime - recordingStart), useTick);
        }
        if (!player.isUsingItem()) mc.options.keyUse.setDown(false);
        if (scene.fires() && shotSyncAge < 0 && shots == 1) {
            shotSyncAge = age;
            LOGGER.info("REVOLVER_VISUAL shot_sync {} at {} ms", scene, millis(System.nanoTime() - recordingStart));
        }

        int minAge = scene.reload() ? (scene == Scene.LEFT_INTERRUPT ? INTERRUPT_TICK : scene.reloadDuration()) + RELOAD_RETURN_TICKS
                : Math.max(0, shotSyncAge) + SHOT_RETURN_TICKS;
        if (age < minAge) return;
        int expectedReserve = scene.reload() ? AMMO - (scene.end - scene.start) : AMMO;
        int expectedShots = scene.reload() ? 0 : 1;
        if (!player.isUsingItem() && !state.using && (scene != Scene.LEFT_INTERRUPT || released)
                && state.loaded == scene.end && loaded == scene.end && state.reserve == expectedReserve && reserve == expectedReserve
                && state.shots == expectedShots && shots == expectedShots) {
            finishCapture(scene, state);
        } else if (age > minAge + 45) {
            throw new IllegalStateException("Unexpected revolver outcome: " + state + ", client rounds=" + loaded
                    + ", reserve=" + reserve + ", shots=" + shots + ", released=" + released);
        }
    }

    /** Records the hand-off from an empty hotbar slot through the settled custom draw. */
    private static void drawTick(Minecraft mc, LocalPlayer player, ServerState state, Scene scene) {
        var inventory = player.getInventory();
        if (inputTime == 0) {
            inventory.selected = 1;
            if (!inventory.getItem(0).is(WonderlandItems.REVOLVER.get()) || RevolverItem.chambers(inventory.getItem(0)) != scene.start
                    || player.getMainArm() != scene.handedness || !player.onGround() || player.isUsingItem()) return;
            if (++stable == READY_TICKS - 20) beginCapture(mc, scene);
            if (stable == READY_TICKS) {
                inventory.selected = 0;
                inputTime = System.nanoTime();
                LOGGER.info("REVOLVER_VISUAL input {} at {} ms (draw)", scene, millis(inputTime - recordingStart));
            }
            return;
        }
        age++;
        if (age < 20 || !player.getMainHandItem().is(WonderlandItems.REVOLVER.get())
                || RevolverItem.chambers(player.getMainHandItem()) != scene.end || state.loaded != scene.end) return;
        finishCapture(scene, state);
    }

    private static void startWorld(Minecraft mc) {
        mc.options.pauseOnLostFocus = false;
        mc.options.hideGui = false;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.guiScale().set(2);
        mc.options.renderDistance().set(6);
        mc.options.simulationDistance().set(5);
        mc.options.fov().set(70);
        mc.options.bobView().set(true);
        mc.options.framerateLimit().set(120);
        mc.options.enableVsync().set(false);
        mc.options.toggleCrouch().set(false);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        Path root;
        try {
            var recordings = Files.createDirectories(mc.gameDirectory.toPath().toAbsolutePath().normalize().resolve("recordings"));
            root = Files.createTempDirectory(recordings, "revolver-" + System.currentTimeMillis() + "-");
            captureRoot = Files.createDirectory(root.resolve("captures"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        worldId = root.getFileName().toString();
        var storage = LevelStorageSource.createDefault(root.resolve("saves"));
        LOGGER.info("REVOLVER_VISUAL starting world={} captures={}", storage.getBaseDir().resolve(worldId), captureRoot);
        new WorldOpenFlows(mc, storage).createFreshLevel(worldId,
                new LevelSettings(worldId, GameType.SURVIVAL, false, Difficulty.PEACEFUL, false, new GameRules(), WorldDataConfiguration.DEFAULT),
                new WorldOptions(280016L, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                        .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
    }

    private static void beginCapture(Minecraft mc, Scene scene) {
        beginCapture(mc, scene.name().toLowerCase(Locale.ROOT));
    }

    static void beginCapture(Minecraft mc, String folder) {
        mc.gui.getChat().clearMessages(true);
        mc.getToasts().clear();
        try {
            output = Files.createDirectory(captureRoot.resolve(folder));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        recordingStart = nextFrame = System.nanoTime();
    }

    static long captureMillis() {
        return millis(System.nanoTime() - recordingStart);
    }

    private static void beginInput(Minecraft mc, LocalPlayer player, Scene scene) {
        mc.options.keyUse.setDown(scene.reload());
        inputTime = System.nanoTime();
        LOGGER.info("REVOLVER_VISUAL input {} at {} ms ({}, {})", scene, millis(inputTime - recordingStart), scene.hand, scene.handedness);
        // Both paths send normal use to the integrated server. Keep the key held only for reloads.
        if (!mc.gameMode.useItem(player, scene.hand).consumesAction() || player.isUsingItem() != scene.reload()
                || (scene.reload() && (player.getUsedItemHand() != scene.hand
                || player.getUseItemRemainingTicks() != scene.reloadDuration()))) {
            throw new IllegalStateException("Revolver use did not start as expected: " + scene);
        }
    }

    private static void finishCapture(Scene scene, ServerState state) {
        int captured = frames;
        endCapture(scene.name());
        LOGGER.info("REVOLVER_VISUAL verified {} {} -> {}, reserve {}, shots {}, {} frames in {} ms", scene,
                scene.start, state.loaded, state.reserve, state.shots, captured, captureMillis());
        recordingStart = inputTime = nextFrame = 0;
        age = stable = 0;
        shotSyncAge = -1;
        released = false;
        requested = Scene.values()[scene.ordinal() + 1];
    }

    static void endCapture(String folder) {
        if (frames == 0) throw new IllegalStateException("No framebuffer captures for " + folder);
        totalFrames += frames;
        output = null;
        frames = 0;
    }

    private static void finishRun(Minecraft mc) {
        done = true;
        CompletableFuture.allOf(WRITES.toArray(CompletableFuture[]::new)).join();
        PNG.shutdown();
        LOGGER.info("REVOLVER_VISUAL complete: {} real framebuffer captures in {}", totalFrames, captureRoot);
        mc.options.keyUse.setDown(false);
        mc.options.keyShift.setDown(false);
        mc.stop();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(TickEvent.RenderTickEvent event) {
        if (!ENABLED || done || output == null || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.getOverlay() != null || (mc.screen != null
                && (requested != Scene.CARTRIDGE_CONTROLS || !RevolverControlsFixture.attachmentScreen(mc)))) return;
        long now = System.nanoTime();
        if (now < nextFrame) return;
        nextFrame = Math.max(nextFrame + FRAME_STEP, now + FRAME_STEP / 2);
        long timestamp = millis(now - recordingStart);
        int use = player.isUsingItem() ? player.getTicksUsingItem() : -1;
        int loaded = RevolverItem.chambers(player.getItemInHand(requested.hand));
        Path target = output.resolve(String.format(Locale.ROOT, "%04d_%05dms_t%02d_r%d.png", frames++, timestamp, use, loaded));
        NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget());
        if (requested == Scene.CARTRIDGE_CONTROLS) RevolverControlsFixture.frameCaptured(mc, player, event.renderTickTime);
        WRITES.add(CompletableFuture.runAsync(() -> {
            try (image) {
                image.writeToFile(target);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }, PNG));
    }

    private static long millis(long nanos) {
        return TimeUnit.NANOSECONDS.toMillis(nanos);
    }

    private record ServerState(Scene scene, boolean crouching, boolean using, int loaded, int reserve, int shots) {}
}
