package dev.twilightwonderland;

import com.mojang.blaze3d.platform.NativeImage;
import dev.twilightwonderland.item.SedativeItem;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Isolated, opt-in visual recording fixture for first-person syringe injection
 * and tablet-taking animations. Captures continuous per-tick frames at RenderTickEvent.END
 * so both hand geometry and FirstPersonController overlays are included.
 * Never compiled into a normal release build.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class MedicineVisualFixture {
    private static final String TAG = System.getProperty("wonderland.medicineCaptureTag", "baseline");
    private static volatile boolean serverReady;
    private static volatile boolean clearCooldownRequested;
    private static ServerPlayer observer;

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ServerLevel level = player.server.getLevel(Level.OVERWORLD);
        if (level == null) return;
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, player.server);
        level.setDayTime(6000L);
        level.setWeatherParameters(6000, 0, false, false);

        // Clean well-lit courtyard with midtone backdrop so glass, white plastic, crimson fluid and skin all read clearly.
        for (int x = -8; x <= 8; x++) {
            for (int z = -4; z <= 16; z++) {
                level.setBlock(new BlockPos(x, 119, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
                for (int y = 120; y <= 145; y++) {
                    level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
        // Subtle darker midtone backdrop wall ahead at z=12 so translucent glass and white tablets stand out clearly.
        for (int x = -6; x <= 6; x++) {
            for (int y = 120; y <= 125; y++) {
                var block = ((x + y) & 1) == 0 ? Blocks.SPRUCE_PLANKS : Blocks.DEEPSLATE_BRICKS;
                if (y == 120 || y == 125) block = Blocks.MOSSY_STONE_BRICKS;
                level.setBlock(new BlockPos(x, y, 12), block.defaultBlockState(), 3);
            }
        }
        // Invisible level-15 light blocks for crisp, even illumination on first-person hands & glass barrel.
        for (int x = -4; x <= 4; x += 2) {
            for (int z = 0; z <= 10; z += 2) {
                level.setBlock(new BlockPos(x, 122, z), Blocks.LIGHT.defaultBlockState(), 3);
            }
        }

        player.setGameMode(GameType.CREATIVE);
        player.teleportTo(level, 0.5, 120.0, 2.5, 0.0F, 6.0F);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, new ItemStack(WonderlandItems.SEDATIVE_SYRINGE.get(), 8));
        player.getInventory().setItem(1, new ItemStack(WonderlandItems.SEDATIVE_TABLETS.get(), 1));
        player.getInventory().selected = 0;
        player.getCooldowns().removeCooldown(WonderlandItems.SEDATIVE_SYRINGE.get());
        player.getCooldowns().removeCooldown(WonderlandItems.SEDATIVE_TABLETS.get());
        observer = player;
        serverReady = true;
        System.out.println("MEDICINE_VISUAL server ready tag=" + TAG);
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || observer == null || observer.isRemoved()) return;
        if (clearCooldownRequested) {
            clearCooldownRequested = false;
            observer.getCooldowns().removeCooldown(WonderlandItems.SEDATIVE_SYRINGE.get());
            observer.getCooldowns().removeCooldown(WonderlandItems.SEDATIVE_TABLETS.get());
        }
    }

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
    public static final class Client {
        private enum Stage {
            WAIT_LOAD,
            SYRINGE_IDLE,
            SYRINGE_USE,
            SYRINGE_POST,
            TABLETS_SWITCH,
            TABLETS_IDLE,
            TABLETS_USE,
            TABLETS_POST,
            WAIT_SAVE,
            DONE
        }

        private static final ExecutorService IO_POOL = Executors.newFixedThreadPool(4);
        private static final List<CompletableFuture<Void>> PENDING_WRITES = new ArrayList<>();

        private static Stage stage = Stage.WAIT_LOAD;
        private static int stageTicks = 0;
        private static int syringeFrame = 0;
        private static int tabletsFrame = 0;
        private static Path pendingCapturePath = null;
        private static boolean pendingCaptureArmed = false;

        private static Path outputRoot(Minecraft mc) {
            return mc.gameDirectory.toPath().resolve("screenshots").resolve("medicine_" + TAG);
        }

        private static void queueCapture(Path path) {
            pendingCapturePath = path;
            pendingCaptureArmed = true;
        }

        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            mc.options.pauseOnLostFocus = false;
            LocalPlayer player = mc.player;
            if (!serverReady || mc.level == null || player == null || mc.gameMode == null) return;

            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.guiScale().set(2);
            mc.options.renderDistance().set(6);
            mc.options.fov().set(70);
            player.setYRot(0.0F);
            player.setXRot(6.0F);
            player.yRotO = 0.0F;
            player.xRotO = 6.0F;

            stageTicks++;
            switch (stage) {
                case WAIT_LOAD -> {
                    player.getInventory().selected = 0;
                    if (stageTicks >= 60) {
                        mc.gui.getChat().clearMessages(true);
                        stage = Stage.SYRINGE_IDLE;
                        stageTicks = 0;
                        syringeFrame = 0;
                    }
                }
                case SYRINGE_IDLE -> {
                    if (stageTicks >= 10) {
                        syringeFrame++;
                        queueCapture(outputRoot(mc).resolve("syringe")
                                .resolve(String.format("frame_%04d.png", syringeFrame)));
                    }
                    if (stageTicks >= 22) {
                        mc.options.keyUse.setDown(true);
                        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                        stage = Stage.SYRINGE_USE;
                        stageTicks = 0;
                        System.out.println("MEDICINE_VISUAL start syringe use at frame=" + syringeFrame);
                    }
                }
                case SYRINGE_USE -> {
                    mc.options.keyUse.setDown(true);
                    syringeFrame++;
                    queueCapture(outputRoot(mc).resolve("syringe")
                            .resolve(String.format("frame_%04d.png", syringeFrame)));
                    if (!player.isUsingItem() && stageTicks > 10) {
                        mc.options.keyUse.setDown(false);
                        stage = Stage.SYRINGE_POST;
                        stageTicks = 0;
                        System.out.println("MEDICINE_VISUAL finished syringe use at frame=" + syringeFrame);
                    } else if (stageTicks > 80) {
                        mc.options.keyUse.setDown(false);
                        stage = Stage.SYRINGE_POST;
                        stageTicks = 0;
                    }
                }
                case SYRINGE_POST -> {
                    mc.options.keyUse.setDown(false);
                    syringeFrame++;
                    queueCapture(outputRoot(mc).resolve("syringe")
                            .resolve(String.format("frame_%04d.png", syringeFrame)));
                    if (stageTicks >= 22) {
                        clearCooldownRequested = true;
                        player.getCooldowns().removeCooldown(WonderlandItems.SEDATIVE_SYRINGE.get());
                        player.getCooldowns().removeCooldown(WonderlandItems.SEDATIVE_TABLETS.get());
                        player.getInventory().selected = 1;
                        stage = Stage.TABLETS_SWITCH;
                        stageTicks = 0;
                        System.out.println("MEDICINE_VISUAL syringe sequence complete totalFrames=" + syringeFrame);
                    }
                }
                case TABLETS_SWITCH -> {
                    player.getInventory().selected = 1;
                    player.getCooldowns().removeCooldown(WonderlandItems.SEDATIVE_TABLETS.get());
                    if (stageTicks >= 22) {
                        stage = Stage.TABLETS_IDLE;
                        stageTicks = 0;
                        tabletsFrame = 0;
                    }
                }
                case TABLETS_IDLE -> {
                    tabletsFrame++;
                    queueCapture(outputRoot(mc).resolve("tablets")
                            .resolve(String.format("frame_%04d.png", tabletsFrame)));
                    if (stageTicks >= 12) {
                        mc.options.keyUse.setDown(true);
                        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                        stage = Stage.TABLETS_USE;
                        stageTicks = 0;
                        System.out.println("MEDICINE_VISUAL start tablets use at frame=" + tabletsFrame);
                    }
                }
                case TABLETS_USE -> {
                    mc.options.keyUse.setDown(true);
                    tabletsFrame++;
                    queueCapture(outputRoot(mc).resolve("tablets")
                            .resolve(String.format("frame_%04d.png", tabletsFrame)));
                    if (!player.isUsingItem() && stageTicks > 10) {
                        mc.options.keyUse.setDown(false);
                        stage = Stage.TABLETS_POST;
                        stageTicks = 0;
                        System.out.println("MEDICINE_VISUAL finished tablets use at frame=" + tabletsFrame);
                    } else if (stageTicks > 90) {
                        mc.options.keyUse.setDown(false);
                        stage = Stage.TABLETS_POST;
                        stageTicks = 0;
                    }
                }
                case TABLETS_POST -> {
                    mc.options.keyUse.setDown(false);
                    tabletsFrame++;
                    queueCapture(outputRoot(mc).resolve("tablets")
                            .resolve(String.format("frame_%04d.png", tabletsFrame)));
                    if (stageTicks >= 22) {
                        stage = Stage.WAIT_SAVE;
                        stageTicks = 0;
                        System.out.println("MEDICINE_VISUAL tablets sequence complete totalFrames=" + tabletsFrame);
                    }
                }
                case WAIT_SAVE -> {
                    boolean allDone = PENDING_WRITES.stream().allMatch(CompletableFuture::isDone);
                    if (allDone || stageTicks >= 120) {
                        IO_POOL.shutdown();
                        stage = Stage.DONE;
                        stageTicks = 0;
                        System.out.println("MEDICINE_VISUAL all writes flushed, stopping client");
                    }
                }
                case DONE -> {
                    if (stageTicks >= 10) {
                        mc.stop();
                    }
                }
            }
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void onRenderTickEnd(TickEvent.RenderTickEvent event) {
            if (event.phase != TickEvent.Phase.END || !pendingCaptureArmed || pendingCapturePath == null) return;
            Path target = pendingCapturePath;
            pendingCaptureArmed = false;
            pendingCapturePath = null;

            Minecraft mc = Minecraft.getInstance();
            NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget());
            PENDING_WRITES.add(CompletableFuture.runAsync(() -> {
                try {
                    Files.createDirectories(target.getParent());
                    image.writeToFile(target);
                } catch (IOException e) {
                    System.err.println("MEDICINE_VISUAL failed to write " + target + ": " + e);
                } finally {
                    image.close();
                }
            }, IO_POOL));
        }
    }
}
