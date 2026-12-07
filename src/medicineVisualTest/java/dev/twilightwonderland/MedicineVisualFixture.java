package dev.twilightwonderland;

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
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;

/** Explicit fixture flag only; never compiled into a normal release. */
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

        // Clean midtone courtyard with soft natural backdrop so glass, white plastic, crimson fluid and skin all read clearly.
        for (int x = -8; x <= 8; x++) {
            for (int z = -4; z <= 16; z++) {
                level.setBlock(new BlockPos(x, 119, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
                for (int y = 120; y <= 130; y++) {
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

        player.setGameMode(GameType.CREATIVE);
        player.teleportTo(level, 0.5, 120.0, 2.5, 0.0F, 6.0F);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, new ItemStack(WonderlandItems.SEDATIVE_SYRINGE.get(), 8));
        player.getInventory().setItem(1, new ItemStack(WonderlandItems.SEDATIVE_TABLETS.get(), 16));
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
        private static final int[] SYRINGE_TICKS = {2, 6, 10, 13, 16, 21, 26, 30, 34};
        private static final int[] TABLET_TICKS = {3, 7, 11, 14, 17, 20, 24, 28, 33, 38};

        private enum Stage {
            WAIT_LOAD,
            SYRINGE_IDLE,
            SYRINGE_USE,
            SYRINGE_POST,
            TABLETS_SWITCH,
            TABLETS_IDLE,
            TABLETS_USE,
            TABLETS_POST,
            DONE
        }

        private static Stage stage = Stage.WAIT_LOAD;
        private static int stageTicks = 0;
        private static String pendingShot = null;
        private static final Set<Integer> capturedUseTicks = new HashSet<>();
        private static int shutdownTicks = 0;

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
                        stage = Stage.SYRINGE_IDLE;
                        stageTicks = 0;
                    }
                }
                case SYRINGE_IDLE -> {
                    if (stageTicks == 15) {
                        pendingShot = TAG + "-00-syringe-idle.png";
                    } else if (stageTicks >= 22) {
                        capturedUseTicks.clear();
                        mc.options.keyUse.setDown(true);
                        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                        stage = Stage.SYRINGE_USE;
                        stageTicks = 0;
                        System.out.println("MEDICINE_VISUAL start syringe use");
                    }
                }
                case SYRINGE_USE -> {
                    mc.options.keyUse.setDown(true);
                    if (player.isUsingItem() && player.getUseItem().getItem() instanceof SedativeItem) {
                        int elapsed = player.getUseItem().getUseDuration() - player.getUseItemRemainingTicks();
                        for (int target : SYRINGE_TICKS) {
                            if (elapsed == target && capturedUseTicks.add(target)) {
                                pendingShot = String.format("%s-01-syringe-t%02d.png", TAG, target);
                                System.out.printf("MEDICINE_VISUAL queue %s (elapsed=%d/%d)%n",
                                        pendingShot, elapsed, player.getUseItem().getUseDuration());
                            }
                        }
                    } else if (stageTicks > 10) {
                        mc.options.keyUse.setDown(false);
                        stage = Stage.SYRINGE_POST;
                        stageTicks = 0;
                    }
                }
                case SYRINGE_POST -> {
                    mc.options.keyUse.setDown(false);
                    if (stageTicks == 2) {
                        pendingShot = TAG + "-02-syringe-post.png";
                    } else if (stageTicks >= 16) {
                        clearCooldownRequested = true;
                        player.getCooldowns().removeCooldown(WonderlandItems.SEDATIVE_SYRINGE.get());
                        player.getCooldowns().removeCooldown(WonderlandItems.SEDATIVE_TABLETS.get());
                        player.getInventory().selected = 1;
                        stage = Stage.TABLETS_SWITCH;
                        stageTicks = 0;
                    }
                }
                case TABLETS_SWITCH -> {
                    player.getInventory().selected = 1;
                    player.getCooldowns().removeCooldown(WonderlandItems.SEDATIVE_TABLETS.get());
                    if (stageTicks >= 20) {
                        stage = Stage.TABLETS_IDLE;
                        stageTicks = 0;
                    }
                }
                case TABLETS_IDLE -> {
                    if (stageTicks == 5) {
                        pendingShot = TAG + "-10-tablets-idle.png";
                    } else if (stageTicks >= 12) {
                        capturedUseTicks.clear();
                        mc.options.keyUse.setDown(true);
                        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                        stage = Stage.TABLETS_USE;
                        stageTicks = 0;
                        System.out.println("MEDICINE_VISUAL start tablets use");
                    }
                }
                case TABLETS_USE -> {
                    mc.options.keyUse.setDown(true);
                    if (player.isUsingItem() && player.getUseItem().getItem() instanceof SedativeItem) {
                        int elapsed = player.getUseItem().getUseDuration() - player.getUseItemRemainingTicks();
                        for (int target : TABLET_TICKS) {
                            if (elapsed == target && capturedUseTicks.add(target)) {
                                pendingShot = String.format("%s-11-tablets-t%02d.png", TAG, target);
                                System.out.printf("MEDICINE_VISUAL queue %s (elapsed=%d/%d)%n",
                                        pendingShot, elapsed, player.getUseItem().getUseDuration());
                            }
                        }
                    } else if (stageTicks > 10) {
                        mc.options.keyUse.setDown(false);
                        stage = Stage.TABLETS_POST;
                        stageTicks = 0;
                    }
                }
                case TABLETS_POST -> {
                    mc.options.keyUse.setDown(false);
                    if (stageTicks == 3) {
                        pendingShot = TAG + "-12-tablets-post.png";
                    } else if (stageTicks >= 20) {
                        stage = Stage.DONE;
                        shutdownTicks = 0;
                        System.out.println("MEDICINE_VISUAL all frames captured, stopping client");
                    }
                }
                case DONE -> {
                    shutdownTicks++;
                    if (shutdownTicks >= 15) {
                        mc.stop();
                    }
                }
            }
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void afterGuiRender(RenderGuiEvent.Post event) {
            if (pendingShot == null) return;
            String filename = pendingShot;
            pendingShot = null;
            Minecraft mc = Minecraft.getInstance();
            Screenshot.grab(mc.gameDirectory, filename, mc.getMainRenderTarget(),
                    msg -> System.out.println("MEDICINE_VISUAL saved " + filename));
        }
    }
}
