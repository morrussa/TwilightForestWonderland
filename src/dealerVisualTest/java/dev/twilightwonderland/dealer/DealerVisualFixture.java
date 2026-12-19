package dev.twilightwonderland.dealer;

import com.mojang.logging.LogUtils;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.client.item.DealerScreen;
import dev.twilightwonderland.dealer.Roulette.Scene;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.concurrent.TimeUnit;

/** Opt-in integrated game, actual interaction packets and final framebuffer. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class DealerVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.dealerVisualTest");
    private static final long LIMIT = System.nanoTime() + TimeUnit.MINUTES.toNanos(4);
    private static final BlockPos TABLE = new BlockPos(8, 204, 8);
    private static final EnumSet<Scene> visited = EnumSet.noneOf(Scene.class);
    private static volatile String world;
    private static volatile IntegratedServer server;
    private static Path output;
    private static Scene phase;
    private static int age, step, ready, frame;
    private static boolean closing, resizing;

    @SubscribeEvent
    public static void place(PlayerEvent.PlayerLoggedInEvent e) {
        if (!ENABLED || world == null || !(e.getEntity() instanceof ServerPlayer p)
                || !(p.server instanceof IntegratedServer s) || s.isPublished()
                || !world.equals(s.getWorldData().getLevelName()) || !s.isSingleplayerOwner(p.getGameProfile())) return;
        server = s;
        var level = s.getLevel(WonderlandLevels.KEY);
        level.getChunkAt(TABLE);
        for (int x = -6; x <= 6; ++x) for (int z = -5; z <= 6; ++z) {
            level.setBlock(TABLE.offset(x, -1, z), Blocks.DARK_OAK_PLANKS.defaultBlockState(), 3);
            for (int y = 0; y <= 5; ++y) {
                var block = y == 5 || Math.abs(x) == 6 || z == 6 || z == -5
                        ? Blocks.DEEPSLATE_BRICKS : Blocks.AIR;
                if (y == 2 && Math.abs(x) == 3 && z == 5) block = Blocks.SHROOMLIGHT;
                level.setBlock(TABLE.offset(x, y, z), block.defaultBlockState(), 3);
            }
        }
        level.setBlock(TABLE, Blocks.CARTOGRAPHY_TABLE.defaultBlockState(), 3);
        for (int i = 0; i < 6; ++i) level.setBlock(InvitationItem.candle(TABLE, Direction.SOUTH, i),
                Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.LIT, true), 3);
        p.teleportTo(level, 8.5, 204, 6.5, 0, 20);
        p.giveExperienceLevels(4);
        PlayerSen.set(p, 100);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WonderlandItems.INVITATION.get()));
        p.addItem(new ItemStack(WonderlandItems.RABBIT_POCKET_WATCH.get()));
    }

    @SubscribeEvent
    public static void seed(EntityJoinLevelEvent e) {
        if (ENABLED && server != null && e.getLevel().getServer() == server && e.getEntity() instanceof Dealer d)
            d.shuffle.setSeed(Boolean.getBoolean("wonderland.dealerLiveFirst") ? 18 : 1);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent e) throws IOException {
        if (!ENABLED || e.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (System.nanoTime() > LIMIT) throw new IllegalStateException("Dealer timeout " + phase + "/" + step + "/" + mc.screen);
        if (mc.getOverlay() != null) return;
        if (world == null) {
            if (!(mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) return;
            mc.options.pauseOnLostFocus = false;
            mc.options.guiScale().set(Integer.getInteger("wonderland.dealerScale", 2));
            mc.resizeDisplay();
            mc.options.renderDistance().set(4);
            mc.options.simulationDistance().set(5);
            mc.options.enableVsync().set(false);
            mc.getTutorial().setStep(TutorialSteps.NONE);
            Path root = Files.createTempDirectory(mc.gameDirectory.toPath(), "table-");
            output = Files.createDirectory(root.resolve("captures"));
            world = root.getFileName().toString();
            new WorldOpenFlows(mc, LevelStorageSource.createDefault(root.resolve("saves"))).createFreshLevel(world,
                    new LevelSettings(world, GameType.SURVIVAL, false, Difficulty.PEACEFUL, false,
                            new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(777115L, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            return;
        }
        if (server == null || mc.getSingleplayerServer() != server || mc.player == null || mc.level == null
                || mc.level.dimension() != WonderlandLevels.KEY || mc.gameMode == null) return;
        if (closing && mc.screen == null) {
            if (!visited.containsAll(EnumSet.of(Scene.LOAD, Scene.PLAYER_SELF, Scene.PLAYER_OTHER, Scene.HOUSE_OTHER,
                    Scene.INSPECT, Scene.REVERSE, Scene.EXCHANGE)))
                throw new AssertionError(visited);
            LogUtils.getLogger().info("DEALER_VISUAL PASS {} frames={} {}", visited, frame, output);
            mc.stop();
            return;
        }
        if (mc.screen == null && ready < 65 && mc.player.onGround()) {
            if (++ready == 65) {
                mc.gui.getChat().clearMessages(true);
                mc.getToasts().clear();
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atBottomCenterOf(TABLE.above()), Direction.UP, TABLE, false));
            }
            return;
        }
        if (!DealerScreen.isTableOpen()) return;
        var entities = mc.level.getEntitiesOfClass(Dealer.class, new AABB(TABLE).inflate(3));
        if (entities.isEmpty()) return;
        Scene scene = entities.get(0).scene();
        if (scene != phase) {
            phase = scene;
            visited.add(scene);
            if (mc.player.position().distanceToSqr(new Vec3(8.5, 204, 6.5)) > .1)
                throw new AssertionError("Guest moved during contract: " + mc.player.position());
            age = 0;
            lastAge = -1;
            LogUtils.getLogger().info("DEALER_VISUAL {} player={} eye={}", phase, mc.player.position(),
                    mc.gameRenderer.getMainCamera().getPosition());
        }
        age++;
        if (scene == Scene.TERMS && age == 50) key(mc, GLFW.GLFW_KEY_1);
        if (scene == Scene.TURN && age == 12 && step < 5) {
            String id = switch (step) {
                case 0 -> "peek";
                case 1 -> "self";
                case 2 -> "other";
                case 3 -> "rewind";
                default -> "switch";
            };
            mc.screen.setFocused(button(mc, id));
        }
        if (scene == Scene.TURN && age == 34) {
            switch (step++) {
                case 0 -> click(mc, "peek");
                case 1 -> key(mc, GLFW.GLFW_KEY_1);
                case 2 -> click(mc, "other");
                case 3 -> click(mc, "rewind");
                case 4 -> click(mc, "switch");
                case 5 -> key(mc, GLFW.GLFW_KEY_9);
                case 6 -> {
                    key(mc, GLFW.GLFW_KEY_ESCAPE);
                    mc.options.guiScale().set(3);
                    mc.resizeDisplay();
                    resizing = true;
                }
                case 7 -> key(mc, GLFW.GLFW_KEY_ESCAPE);
                default -> {
                    key(mc, GLFW.GLFW_KEY_ENTER);
                    closing = true;
                }
            }
            age = 0;
            lastAge = -1;
        }
    }

    private static void key(Minecraft mc, int key) {
        if (!mc.screen.keyPressed(key, 0, 0)) throw new AssertionError("Unhandled key " + key);
        if (mc.screen != null) mc.screen.keyReleased(key, 0, 0);
    }

    private static AbstractButton button(Minecraft mc, String id) {
        String label = Component.translatable("dealer.twilight_wonderland." + id).getString();
        for (var child : mc.screen.children()) {
            if (child instanceof AbstractButton b && b.getMessage().getString().equals(label)) return b;
        }
        throw new AssertionError("Missing button " + id);
    }

    private static void click(Minecraft mc, String id) {
        var b = button(mc, id);
        if (!mc.screen.mouseClicked(b.getX() + b.getWidth() / 2, b.getY() + b.getHeight() / 2, 0))
            throw new AssertionError("Missed target " + id);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void record(TickEvent.RenderTickEvent e) throws IOException {
        if (!ENABLED || e.phase != TickEvent.Phase.END || phase == null || !DealerScreen.isTableOpen()) return;
        var mc = Minecraft.getInstance();
        if (age == lastAge) return;
        lastAge = age;
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(output.resolve("%03d-%s-%02d%s.png".formatted(frame++, phase, age, resizing ? "-large" : "")));
        }
    }
    private static int lastAge = -1;
}
