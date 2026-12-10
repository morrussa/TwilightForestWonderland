package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionOrders;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionTasks;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.companion.WonderlandCompanion;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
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
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWScrollCallback;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/** Opt-in, singleplayer visual fixture. The world and screenshots are unique to this launch. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class PocketWatchVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.pocketWatchVisualTest");
    private static final Logger LOGGER = LogUtils.getLogger();
    // One signed notch per event; the wheel starts with no sector selected.
    private static final int FOCUS = 2, FOLLOW = 4, GUARD = 5, DEPLOY = -2;

    private enum Stage {
        BOOT, JOIN, CLOSED, FOLLOW_SELECTED, FOLLOW_APPLY, GUARD_SELECTED, GUARD_APPLY,
        FOCUS_PREVIEW, FOCUS_APPLY, DEPLOY_SELECT, DEPLOY_READY, DEPLOY_ACCEPTED, COOLDOWN,
        INVALID_SELECT, DEPLOY_INVALID, DEPLOY_CANCELLED, SWAP_OFFHAND, OFFHAND_SELECTED,
        OFFHAND_APPLY, SWAP_MAIN, DROP_SELECT, DROPPED, FINISH, STOPPED
    }

    private record ServerView(ResourceLocation task, int rabbitId, int enemyId, Vec3 anchor,
                              boolean cooldown, InteractionHand watchHand, boolean droppedWatch) {}
    private record Capture(String name, Stage next) {}

    // Only the integrated server thread owns these entities. The client reads immutable snapshots.
    private static ServerPlayer observer;
    private static int enemyId;
    private static volatile ServerView serverView;
    private static volatile RuntimeException seedFailure;
    private static volatile String fixtureId;
    private static volatile IntegratedServer fixtureServer;

    private static Stage stage = Stage.BOOT;
    private static boolean requestedFocus;
    private static int age;
    private static long stageSince;
    private static Path output;
    private static Capture pendingCapture;
    private static int captures;
    private static Vec3 acceptedAnchor;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!ENABLED || fixtureId == null || !(event.getEntity() instanceof ServerPlayer player)
                || !(player.server instanceof IntegratedServer server) || server.isPublished()
                || !fixtureId.equals(server.getWorldData().getLevelName())
                || !server.isSingleplayerOwner(player.getGameProfile())) return;

        server.execute(() -> {
            try {
                seed(server, player);
            } catch (RuntimeException failure) {
                seedFailure = failure;
            }
        });
    }

    private static void seed(IntegratedServer server, ServerPlayer player) {
        var level = player.serverLevel();
        int y = level.getMinBuildHeight() + 4; // Top of the standard superflat grass layer.
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.setDayTime(6000L);
        level.setWeatherParameters(6000, 0, false, false);

        for (int x = -10; x <= 10; x++) {
            for (int z = -5; z <= 20; z++) {
                var floor = Math.abs(x) == 10 || z == -5 || z == 20 ? Blocks.SPRUCE_PLANKS
                        : Math.abs(x) <= 2 ? Blocks.POLISHED_ANDESITE : Blocks.STONE_BRICKS;
                level.setBlockAndUpdate(new BlockPos(x, y - 1, z), floor.defaultBlockState());
            }
        }
        for (int x = -10; x <= 10; x++) {
            for (int h = 0; h < 4; h++) {
                var backdrop = h == 0 ? Blocks.MOSSY_STONE_BRICKS : h == 3 ? Blocks.SPRUCE_PLANKS
                        : x % 5 == 0 ? Blocks.STRIPPED_SPRUCE_LOG : Blocks.GRAY_TERRACOTTA;
                level.setBlockAndUpdate(new BlockPos(x, y + h, 20), backdrop.defaultBlockState());
            }
        }

        player.teleportTo(level, 0.5, y, 0.5, 0.0F, 3.0F);
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WonderlandItems.RABBIT_POCKET_WATCH.get()));
        CompanionVessel.record(player).setBond(CompanionRecord.MAX_BOND);
        require(SevenCursesWatch.tryForceEquip(player, new ItemStack(WonderlandItems.RABBIT_CHARM.get())),
                "Could not equip the White Rabbit contract");
        require(CompanionVessel.hasUnlockedPocketWatch(player), "Deploy did not unlock");
        // Start on a different task so that selecting FOLLOW must change the server task.
        CompanionVessel.setTask(player, CompanionTasks.GUIDE, null);
        require(CompanionVessel.manifest(player, new Vec3(-1.25, y, 2.5)) != null, "White Rabbit did not manifest");

        // Outside automatic Guard range, but visible and within the explicit Focus ray.
        var enemy = EntityType.HUSK.create(level);
        require(enemy != null, "Could not create the Focus target");
        enemy.moveTo(0.5, y, 14.5, 180.0F, 0.0F);
        enemy.setNoAi(true);
        enemy.setSilent(true);
        enemy.setPersistenceRequired();
        require(level.addFreshEntity(enemy), "Could not spawn the Focus target");
        enemyId = enemy.getId();
        observer = player;
        fixtureServer = server;
        LOGGER.info("POCKET_WATCH_VISUAL seeded world={}", fixtureId);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || observer == null
                || observer.isRemoved() || observer.server != event.getServer()) return;
        var rabbit = CompanionVessel.active(observer);
        var hand = isWatch(observer.getMainHandItem()) ? InteractionHand.MAIN_HAND
                : isWatch(observer.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
        boolean dropped = hand == null && !observer.serverLevel().getEntitiesOfClass(ItemEntity.class,
                observer.getBoundingBox().inflate(6), item -> isWatch(item.getItem())).isEmpty();
        serverView = new ServerView(CompanionVessel.record(observer).taskId(), rabbit == null ? -1 : rabbit.getId(),
                enemyId, rabbit == null ? null : rabbit.activeAnchorPos(),
                observer.getCooldowns().isOnCooldown(WonderlandItems.RABBIT_POCKET_WATCH.get()), hand, dropped);
    }

    private static void createWorld(Minecraft mc) throws IOException {
        mc.options.pauseOnLostFocus = false;
        mc.options.hideGui = false;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.guiScale().set(2);
        mc.options.renderDistance().set(6);
        mc.options.simulationDistance().set(5);
        mc.options.bobView().set(false);
        mc.options.fov().set(70);
        mc.options.discreteMouseScroll().set(true);
        mc.options.mouseWheelSensitivity().set(1.0D);
        mc.getTutorial().setStep(TutorialSteps.NONE);

        Path game = mc.gameDirectory.toPath();
        Path root = Files.createTempDirectory(Files.createDirectories(game.resolve("fixture-worlds")), "pocket-watch-");
        fixtureId = root.getFileName().toString();
        output = Files.createDirectory(Files.createDirectories(game.resolve("screenshots")).resolve(fixtureId));
        var storage = LevelStorageSource.createDefault(root.resolve("saves"));
        LOGGER.info("POCKET_WATCH_VISUAL starting world={} screenshots={}",
                storage.getBaseDir().resolve(fixtureId).toAbsolutePath(), output.toAbsolutePath());

        advance(Stage.JOIN);
        new WorldOpenFlows(mc, storage).createFreshLevel(fixtureId,
                new LevelSettings(fixtureId, GameType.SURVIVAL, false, Difficulty.NORMAL, false,
                        new GameRules(), WorldDataConfiguration.DEFAULT),
                new WorldOptions(280016L, false, false),
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                        .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
        require(mc.getSingleplayerServer() != null, "Minecraft could not open the fresh fixture world");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void clientTick(TickEvent.ClientTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || stage == Stage.STOPPED) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (stageSince == 0L) stageSince = System.nanoTime();
            long timeout = stage == Stage.BOOT || stage == Stage.JOIN ? 180 : 12;
            if (System.nanoTime() - stageSince >= TimeUnit.SECONDS.toNanos(timeout)) {
                throw new IllegalStateException("Timed out in " + stage + " (window active=" + mc.isWindowActive()
                        + ", mouse grabbed=" + mc.mouseHandler.isMouseGrabbed() + ", server=" + serverView + ")");
            }
            if (seedFailure != null) throw new IllegalStateException("Server seeding failed", seedFailure);
            if (pendingCapture != null) return;

            age++;
            if (stage == Stage.BOOT) {
                if (mc.getOverlay() == null && (mc.screen instanceof TitleScreen
                        || mc.screen instanceof AccessibilityOnboardingScreen)) createWorld(mc);
                return;
            }

            ServerView view = serverView;
            LocalPlayer player = mc.player;
            if (stage == Stage.JOIN) {
                if (player != null && mc.level != null && fixtureServer != null
                        && mc.getSingleplayerServer() == fixtureServer && mc.screen == null && mc.getOverlay() == null) {
                    if (mc.isWindowActive()) {
                        if (!mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse();
                    } else if (!requestedFocus) {
                        // Request ordinary window focus; never bypass the production input guard.
                        requestedFocus = true;
                        GLFW.glfwFocusWindow(mc.getWindow().getWindow());
                    }
                    if (view != null && mc.isWindowActive() && mc.mouseHandler.isMouseGrabbed()
                            && taskIs(view, CompanionTasks.GUIDE_ID) && ClientCompanionState.isContractEquipped()
                            && ClientCompanionState.isPocketWatchUnlocked() && ClientCompanionState.isManifested()
                            && hasWatch(player, view, InteractionHand.MAIN_HAND)
                            && mc.level.getEntity(view.rabbitId()) instanceof WonderlandCompanion
                            && mc.level.getEntity(view.enemyId()) != null) advance(Stage.CLOSED);
                }
                return;
            }

            require(mc.getSingleplayerServer() == fixtureServer && player != null && mc.level != null
                    && mc.screen == null && mc.getOverlay() == null
                    && mc.isWindowActive() && mc.mouseHandler.isMouseGrabbed(), "Lost the fixture world or window focus");
            runStage(mc, player, view);
        } catch (Exception failure) {
            fail(mc, failure);
        }
    }

    private static void runStage(Minecraft mc, LocalPlayer player, ServerView view) {
        switch (stage) {
            case DEPLOY_SELECT, DEPLOY_READY, DEPLOY_ACCEPTED, COOLDOWN -> aim(player, -15.0F, 17.0F);
            case INVALID_SELECT, DEPLOY_INVALID -> aim(player, -15.0F, -25.0F);
            case DEPLOY_CANCELLED -> aim(player, 20.0F, 16.0F);
            default -> aim(player, 0.0F, 3.0F);
        }

        switch (stage) {
            case CLOSED -> {
                if (age >= 55) {
                    mc.gui.getChat().clearMessages(true);
                    capture("01_closed", Stage.FOLLOW_SELECTED);
                }
            }
            case FOLLOW_SELECTED -> {
                if (wheel(mc, FOLLOW)) capture("02_follow_selected", Stage.FOLLOW_APPLY);
            }
            case FOLLOW_APPLY -> {
                if (age == 1) release(mc.options.keyUse);
                if (taskIs(view, CompanionTasks.IDLE_ID)) advance(Stage.GUARD_SELECTED);
            }
            case GUARD_SELECTED -> {
                if (wheel(mc, GUARD)) capture("03_guard_selected", Stage.GUARD_APPLY);
            }
            case GUARD_APPLY -> {
                if (age == 1) release(mc.options.keyUse);
                if (taskIs(view, CompanionTasks.GUARD_ID)) advance(Stage.FOCUS_PREVIEW);
            }
            case FOCUS_PREVIEW -> {
                if (wheel(mc, FOCUS)) {
                    var aimed = CompanionOrders.aimedTarget(player);
                    require(PocketWatchCommandWheel.isPreviewingFocus(mc) && aimed != null && aimed.getId() == view.enemyId(),
                            "Focus did not preview the demo husk");
                    capture("04_focus_preview", Stage.FOCUS_APPLY);
                }
            }
            case FOCUS_APPLY -> {
                if (age == 1) release(mc.options.keyUse);
                var focus = ClientCompanionState.activeFocus();
                if (focus != null && focus.targetId() == view.enemyId()) advance(Stage.DEPLOY_SELECT);
            }
            case DEPLOY_SELECT, INVALID_SELECT -> {
                if (wheel(mc, DEPLOY)) {
                    release(mc.options.keyUse);
                    advance(stage == Stage.DEPLOY_SELECT ? Stage.DEPLOY_READY : Stage.DEPLOY_INVALID);
                }
            }
            case DEPLOY_READY -> {
                if (age == 4) scroll(mc, -1); // Range adjustment goes through the same wheel callback.
                if (age >= 10) {
                    require(PocketWatchDragHandler.hasValidTarget() && view.anchor() == null,
                            "Deploy must have a valid preview, not yet committed");
                    capture("05_deploy_ready", Stage.DEPLOY_ACCEPTED);
                }
            }
            case DEPLOY_ACCEPTED -> {
                if (age == 1) press(mc.options.keyUse);
                if (age == 4) release(mc.options.keyUse);
                // An actual server anchor and vanilla cooldown, never a fabricated result packet.
                var rabbit = mc.level.getEntity(view.rabbitId());
                if (age >= 4 && view.anchor() != null && view.cooldown() && coolingDown(player)
                        && rabbit != null && rabbit.distanceToSqr(view.anchor()) <= 1.0D
                        && !PocketWatchDragHandler.isDragging()) {
                    acceptedAnchor = view.anchor();
                    LOGGER.info("POCKET_WATCH_VISUAL deploy accepted anchor={}", acceptedAnchor);
                    capture("06_deploy_accepted", Stage.COOLDOWN);
                }
            }
            case COOLDOWN -> {
                if (!view.cooldown() && !coolingDown(player)) advance(Stage.INVALID_SELECT);
            }
            case DEPLOY_INVALID -> {
                if (age >= 9) {
                    require(PocketWatchDragHandler.isDragging() && !PocketWatchDragHandler.hasValidTarget(),
                            "Deploy should have no valid landing when aimed into the sky");
                    capture("07_deploy_invalid", Stage.DEPLOY_CANCELLED);
                }
            }
            case DEPLOY_CANCELLED -> {
                // Restore a different valid landing before cancelling, so an accidental commit would be observable.
                if (age == 3) {
                    require(PocketWatchDragHandler.hasValidTarget(), "Could not restore a valid preview to cancel");
                    click(mc.options.keyAttack);
                }
                if (age >= 6) {
                    require(!PocketWatchDragHandler.isDragging(), "Attack did not cancel Deploy");
                    require(acceptedAnchor.equals(view.anchor()) && !view.cooldown() && !coolingDown(player),
                            "Cancel unexpectedly changed the server landing or cooldown");
                    capture("08_deploy_cancelled", Stage.SWAP_OFFHAND);
                }
            }
            case SWAP_OFFHAND, SWAP_MAIN -> {
                if (age == 1) click(mc.options.keySwapOffhand);
                var hand = stage == Stage.SWAP_OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                if (age >= 4 && hasWatch(player, view, hand)) {
                    advance(hand == InteractionHand.OFF_HAND ? Stage.OFFHAND_SELECTED : Stage.DROP_SELECT);
                }
            }
            case OFFHAND_SELECTED -> {
                require(hasWatch(player, view, InteractionHand.OFF_HAND), "Offhand watch was not equipped");
                if (wheel(mc, FOLLOW)) capture("09_offhand_follow_selected", Stage.OFFHAND_APPLY);
            }
            case OFFHAND_APPLY -> {
                if (age == 1) release(mc.options.keyUse);
                if (taskIs(view, CompanionTasks.IDLE_ID)) advance(Stage.SWAP_MAIN);
            }
            case DROP_SELECT -> {
                if (wheel(mc, GUARD)) {
                    click(mc.options.keyDrop); // Drop while still holding Use and pointing at Guard.
                    advance(Stage.DROPPED);
                }
            }
            case DROPPED -> {
                require(mc.options.keyUse.isDown(), "Use was released before the drop capture");
                if (age >= 7 && view.droppedWatch() && view.watchHand() == null
                        && !isWatch(player.getMainHandItem()) && !isWatch(player.getOffhandItem())) {
                    require(taskIs(view, CompanionTasks.IDLE_ID), "Dropping the watch issued a command");
                    capture("10_dropped_watch", Stage.FINISH);
                }
            }
            case FINISH -> {
                if (age == 1) release(mc.options.keyUse);
                if (age >= 8) {
                    require(taskIs(view, CompanionTasks.IDLE_ID), "Release after dropping the watch issued a command");
                    LOGGER.info("POCKET_WATCH_VISUAL PASS captures={} directory={}", captures, output.toAbsolutePath());
                    stop(mc);
                }
            }
            default -> throw new IllegalStateException("Unexpected stage " + stage);
        }
    }

    private static boolean wheel(Minecraft mc, int notches) {
        if (age == 1) press(mc.options.keyUse);
        if (age == 4) scroll(mc, notches);
        return age >= 12;
    }

    private static void press(KeyMapping binding) {
        KeyMapping.set(binding.getKey(), true);
        click(binding); // Minecraft.handleKeybinds dispatches the real Forge interaction event.
    }

    private static void click(KeyMapping binding) {
        KeyMapping.click(binding.getKey());
    }

    private static void release(KeyMapping binding) {
        KeyMapping.set(binding.getKey(), false);
    }

    private static void scroll(Minecraft mc, int notches) {
        long window = mc.getWindow().getWindow();
        // GLFW has no getter. Restore immediately and call Minecraft's own registered callback.
        GLFWScrollCallback callback = GLFW.glfwSetScrollCallback(window, null);
        require(callback != null, "Minecraft scroll callback is not installed");
        GLFW.glfwSetScrollCallback(window, callback);
        int slot = mc.player.getInventory().selected;
        for (int i = 0; i < Math.abs(notches); i++) callback.invoke(window, 0.0D, Integer.signum(notches));
        require(mc.player.getInventory().selected == slot, "Pocket Watch did not consume the wheel scroll");
    }

    private static boolean taskIs(ServerView view, ResourceLocation task) {
        return task.equals(view.task()) && task.equals(ClientCompanionState.currentTask());
    }

    private static boolean coolingDown(LocalPlayer player) {
        return player.getCooldowns().isOnCooldown(WonderlandItems.RABBIT_POCKET_WATCH.get());
    }

    private static boolean hasWatch(LocalPlayer player, ServerView view, InteractionHand hand) {
        return hand == view.watchHand() && isWatch(player.getItemInHand(hand));
    }

    private static boolean isWatch(ItemStack stack) {
        return stack.is(WonderlandItems.RABBIT_POCKET_WATCH.get());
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
    }

    private static void capture(String name, Stage next) {
        pendingCapture = new Capture(name, next);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void renderTick(TickEvent.RenderTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || pendingCapture == null) return;
        Minecraft mc = Minecraft.getInstance();
        var frame = pendingCapture;
        Path target = output.resolve(frame.name() + ".png");
        // Ten stills, not a frame stream: finish the write before driving another input.
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(target);
            captures++;
            LOGGER.info("POCKET_WATCH_VISUAL captured {} ({}x{})", target.getFileName(), image.getWidth(), image.getHeight());
            pendingCapture = null;
            advance(frame.next());
        } catch (Exception failure) {
            fail(mc, failure);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static void fail(Minecraft mc, Exception failure) {
        LOGGER.error("POCKET_WATCH_VISUAL FAIL stage=" + stage + " captures=" + captures + " directory=" + output, failure);
        stop(mc);
    }

    private static void stop(Minecraft mc) {
        advance(Stage.STOPPED);
        pendingCapture = null;
        release(mc.options.keyUse);
        mc.stop();
    }

    private PocketWatchVisualFixture() {}
}
