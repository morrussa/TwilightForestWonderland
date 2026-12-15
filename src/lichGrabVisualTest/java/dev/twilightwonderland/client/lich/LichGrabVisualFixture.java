package dev.twilightwonderland.client.lich;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.lich.LichAction;
import dev.twilightwonderland.combat.lich.LichEntities;
import dev.twilightwonderland.combat.lich.WonderlandLich;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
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
 * Isolated, opt-in in-game visual recorder for the Wonderland Lich grab &amp; execution sequence.
 * Captures:
 * 1) Full 1st-person execution on the player (with Spacebar struggle recoil tests + blood pool aftermath)
 * 2) Unobstructed side-angle observer view of the Lich executing a peer-height humanoid target.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class LichGrabVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.lichGrabVisualTest");
    private static final String TAG = System.getProperty("wonderland.lichGrabTag", "pass1");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long FRAME_STEP_NS = 1_000_000_000L / 30;
    private static final ThreadPoolExecutor WRITER = new ThreadPoolExecutor(2, 2, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(48), job -> {
                Thread t = new Thread(job, "lich-grab-png");
                t.setDaemon(true);
                return t;
            }, new ThreadPoolExecutor.CallerRunsPolicy());
    private static final List<CompletableFuture<Void>> WRITES = new ArrayList<>();
    private static final List<String> SOUND_LOG = new CopyOnWriteArrayList<>();
    private static final List<String> SCENE_LOG = new CopyOnWriteArrayList<>();

    private enum Stage {
        BOOT,
        JOIN,
        S1_FP_PRE,
        S1_FP_GRAB_ACTIVE,
        S1_FP_AFTERMATH,
        S2_OBSERVER_PRE,
        S2_OBSERVER_GRAB,
        FINISH,
        STOPPED
    }

    private static volatile String worldId;
    private static volatile IntegratedServer fixtureServer;
    private static volatile ServerPlayer fixturePlayer;
    private static volatile WonderlandLich scene1Lich;
    private static volatile WonderlandLich scene2Lich;
    private static volatile Husk scene2Victim;
    private static volatile int arenaY;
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
    private static boolean sawGrabActive;
    private static int strugglePulseTicks;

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
        int y = level.getMinBuildHeight() + 4;
        arenaY = y;
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        // Atmospheric twilight dusk with warm sanctum lanterns so dark armor, runes & blood all read clearly!
        level.setDayTime(12350L);
        level.setWeatherParameters(6000, 0, false, false);

        // Gothic Lich Tower sanctum floor (light-mid stone brick checkerboard so dark blood pools & cloak pop)
        for (int x = -14; x <= 14; x++) {
            for (int z = -14; z <= 14; z++) {
                boolean border = Math.abs(x) >= 13 || Math.abs(z) >= 13;
                var floor = border ? Blocks.POLISHED_DEEPSLATE
                        : ((x + z) & 1) == 0 ? Blocks.STONE_BRICKS : Blocks.POLISHED_ANDESITE;
                level.setBlockAndUpdate(new BlockPos(x, y - 1, z), floor.defaultBlockState());
                for (int h = 0; h <= 9; h++) {
                    level.setBlockAndUpdate(new BlockPos(x, y + h, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
        // Gothic sanctum pillars & perimeter low walls with warm lanterns for crisp rim lighting
        int[] pillars = {-9, -4, 4, 9};
        for (int px : pillars) {
            for (int pz : new int[]{-9, 9}) {
                for (int h = 0; h < 7; h++) {
                    level.setBlockAndUpdate(new BlockPos(px, y + h, pz),
                            (h == 0 || h == 6 ? Blocks.CHISELED_STONE_BRICKS : Blocks.DEEPSLATE_BRICKS).defaultBlockState());
                }
                level.setBlockAndUpdate(new BlockPos(px, y + 7, pz), Blocks.LANTERN.defaultBlockState());
                level.setBlockAndUpdate(new BlockPos(px, y + 2, pz > 0 ? pz - 1 : pz + 1), Blocks.LANTERN.defaultBlockState());
            }
        }
        for (int x = -9; x <= 9; x += 6) {
            level.setBlockAndUpdate(new BlockPos(x, y, -11), Blocks.LANTERN.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(x, y, 11), Blocks.LANTERN.defaultBlockState());
        }
        for (int z = -6; z <= 6; z += 6) {
            level.setBlockAndUpdate(new BlockPos(-11, y, z), Blocks.LANTERN.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(11, y, z), Blocks.LANTERN.defaultBlockState());
        }

        // Normal 20 HP HUD (clean 1-row authentic survival bar!); fixture silently keeps player alive above 6 HP during recording
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        player.setHealth(player.getMaxHealth());
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 2400, 1, false, false));
        player.teleportTo(level, 0.5, y, 0.5, 0.0F, -10.0F);

        WonderlandLich lich = LichEntities.WONDERLAND_LICH.get().create(level);
        if (lich != null) {
            lich.moveTo(0.5, y, 3.3, 180.0F, 0.0F);
            lich.setYBodyRot(180.0F);
            lich.setYHeadRot(180.0F);
            lich.setShieldStrength(3);
            lich.setTarget(player);
            level.addFreshEntity(lich);
            scene1Lich = lich;
        }

        fixtureServer = server;
        fixturePlayer = player;
        seeded = true;
        LOGGER.info("LICH_GRAB_VISUAL seeded tag={} world={}", TAG, worldId);
    }

    private static void startWorld(Minecraft mc) throws IOException {
        mc.options.pauseOnLostFocus = false;
        mc.options.hideGui = false;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.guiScale().set(2);
        mc.options.renderDistance().set(6);
        mc.options.simulationDistance().set(5);
        mc.options.fov().set(72);
        mc.options.bobView().set(true);
        mc.options.framerateLimit().set(60);
        mc.options.enableVsync().set(false);
        mc.getTutorial().setStep(TutorialSteps.NONE);

        Path game = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        Path root = Files.createTempDirectory(Files.createDirectories(game.resolve("runs")), "lich-grab-");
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
        LOGGER.info("LICH_GRAB_VISUAL starting world={} output={}", worldId, outputDir);
        advance(Stage.JOIN);
        new WorldOpenFlows(mc, storage).createFreshLevel(worldId,
                new LevelSettings(worldId, GameType.SURVIVAL, false, Difficulty.NORMAL, false,
                        new GameRules(), WorldDataConfiguration.DEFAULT),
                new WorldOptions(777115L, false, false),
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
                throw new IllegalStateException("Lich grab visual fixture timed out in " + stage);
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
                    if (mc.isWindowActive() && mc.mouseHandler.isMouseGrabbed()) {
                        mc.gui.getChat().clearMessages(true);
                        mc.getToasts().clear();
                        recordStartNs = nextFrameNs = System.nanoTime();
                        recording = true;
                        advance(Stage.S1_FP_PRE);
                    }
                }
                return;
            }
            if (player == null || mc.level == null) return;
            runStage(mc, player);
        } catch (Exception ex) {
            LOGGER.error("LICH_GRAB_VISUAL FAIL stage=" + stage, ex);
            finish(mc);
        }
    }

    private static void runStage(Minecraft mc, LocalPlayer player) {
        switch (stage) {
            case S1_FP_PRE -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                aim(player, 0.0F, -14.0F);
                if (age == 14) {
                    sawGrabActive = false;
                    runOnServer(sp -> {
                        if (scene1Lich != null && scene1Lich.isAlive()) {
                            scene1Lich.moveTo(0.5, arenaY, 2.75, 180.0F, 0.0F);
                            scene1Lich.twilightWonderland$combat().forceStartGrabForFixture(sp);
                        }
                    });
                    advance(Stage.S1_FP_GRAB_ACTIVE);
                }
            }
            case S1_FP_GRAB_ACTIVE -> {
                if (LichGrabCinematicClient.isActive()) {
                    sawGrabActive = true;
                }
                // Silently prevent death so the full 3-stomp execution + rip-out completes while preserving authentic 20-HP HUD.
                if (age % 5 == 0) {
                    runOnServer(sp -> {
                        if (sp.getHealth() < 10.0F) {
                            sp.setHealth(14.0F);
                        }
                    });
                }
                // Simulate 2 organic Spacebar struggle jolts during WALK and 2 during EXECUTE
                // (not enough to escape, so we verify both struggle hand-recoil AND the full execution!).
                boolean tapStruggle = (age == 68 || age == 76 || age == 134 || age == 142);
                if (tapStruggle) {
                    strugglePulseTicks = 2;
                }
                if (strugglePulseTicks > 0) {
                    mc.options.keyJump.setDown(true);
                    strugglePulseTicks--;
                } else {
                    mc.options.keyJump.setDown(false);
                }

                if ((sawGrabActive && !LichGrabCinematicClient.isActive() && age > 100) || age >= 235) {
                    mc.options.keyJump.setDown(false);
                    advance(Stage.S1_FP_AFTERMATH);
                }
            }
            case S1_FP_AFTERMATH -> {
                // Smoothly glance down slightly at the lingering ground blood pool & towering Lich, then prep Scene 2
                if (age == 1) {
                    runOnServer(sp -> {
                        if (scene1Lich != null && scene1Lich.isAlive()) {
                            scene1Lich.setTarget(null);
                        }
                    });
                }
                if (age <= 24) {
                    float pitch = player.getXRot() + 1.15F;
                    aim(player, player.getYRot(), Math.min(34.0F, pitch));
                }
                if (age >= 36) {
                    runOnServer(sp -> {
                        var level = sp.serverLevel();
                        if (scene1Lich != null) {
                            scene1Lich.discard();
                            scene1Lich = null;
                        }
                        sp.removeAllEffects();
                        sp.setHealth(sp.getMaxHealth());
                        sp.setGameMode(GameType.CREATIVE);
                        sp.getAbilities().flying = true;
                        sp.onUpdateAbilities();
                        // Position player as a clean 3/4 side-angle observer watching Lich execute an armored dummy!
                        sp.teleportTo(level, -4.6, arenaY + 1.6, 1.0, -56.0F, 8.0F);

                        Husk dummy = EntityType.HUSK.create(level);
                        if (dummy != null) {
                            var hp = dummy.getAttribute(Attributes.MAX_HEALTH);
                            if (hp != null) hp.setBaseValue(240.0);
                            dummy.setHealth(240.0F);
                            dummy.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
                            dummy.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
                            dummy.moveTo(0.5, arenaY, 3.2, 0.0F, 0.0F);
                            dummy.setNoAi(false);
                            level.addFreshEntity(dummy);
                            scene2Victim = dummy;
                        }
                        WonderlandLich lich2 = LichEntities.WONDERLAND_LICH.get().create(level);
                        if (lich2 != null && dummy != null) {
                            lich2.moveTo(0.5, arenaY, 5.5, 180.0F, 0.0F);
                            lich2.setYBodyRot(180.0F);
                            lich2.setYHeadRot(180.0F);
                            lich2.setShieldStrength(0);
                            lich2.setTarget(dummy);
                            level.addFreshEntity(lich2);
                            scene2Lich = lich2;
                        }
                    });
                    advance(Stage.S2_OBSERVER_PRE);
                }
            }
            case S2_OBSERVER_PRE -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                aimAtObserverPair(player);
                if (age == 12) {
                    runOnServer(sp -> {
                        if (scene2Lich != null && scene2Victim != null && scene2Lich.isAlive() && scene2Victim.isAlive()) {
                            scene2Lich.twilightWonderland$combat().forceStartGrabForFixture(scene2Victim);
                        }
                    });
                    advance(Stage.S2_OBSERVER_GRAB);
                }
            }
            case S2_OBSERVER_GRAB -> {
                aimAtObserverPair(player);
                boolean done = scene2Lich != null && age > 90
                        && scene2Lich.twilightWonderland$combat().action() == LichAction.IDLE;
                if (done || age >= 230) {
                    advance(Stage.FINISH);
                }
            }
            case FINISH -> finish(mc);
            default -> {
            }
        }
    }

    private static void aimAtObserverPair(LocalPlayer player) {
        WonderlandLich lich = scene2Lich;
        Husk victim = scene2Victim;
        if (lich == null && victim == null) return;
        double tx = lich != null && victim != null ? (lich.getX() + victim.getX()) * 0.5
                : (lich != null ? lich.getX() : victim.getX());
        double ty = arenaY + 1.45;
        double tz = lich != null && victim != null ? (lich.getZ() + victim.getZ()) * 0.5
                : (lich != null ? lich.getZ() : victim.getZ());
        double dx = tx - player.getX();
        double dy = ty - player.getEyeY();
        double dz = tz - player.getZ();
        double horiz = Math.max(0.001, Math.hypot(dx, dz));
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx))) - 90.0F;
        float pitch = (float) (-Math.toDegrees(Math.atan2(dy, horiz)));
        aim(player, yaw, pitch);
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
        mc.options.keyJump.setDown(false);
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
        LOGGER.info("LICH_GRAB_VISUAL COMPLETE tag={} frames={} sounds={} dir={}",
                TAG, frameIndex, SOUND_LOG.size(), outputDir);
        mc.stop();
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

    private LichGrabVisualFixture() {}
}
