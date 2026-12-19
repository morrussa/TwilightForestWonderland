package dev.twilightwonderland.client.lich;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.lich.LichAction;
import dev.twilightwonderland.combat.lich.LichNetwork;
import dev.twilightwonderland.combat.lich.WonderlandLich;
import dev.twilightwonderland.sen.PlayerSen;
import dev.twilightwonderland.worldgen.LichChandelierBlock;
import dev.twilightwonderland.worldgen.LichStudioAnchorBlockEntity;
import dev.twilightwonderland.worldgen.LichStudioEaselBlock;
import dev.twilightwonderland.worldgen.LichStudioStoolBlock;
import dev.twilightwonderland.worldgen.LichStudioSwordBlock;
import dev.twilightwonderland.worldgen.LichTowerBlocks;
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
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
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
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Automated opt-in client visual verification of the grab-only glimpse and surrounding beast poses
 * of the Wonderland Lich into {@code build/verification/lich-cognitive-visual/captures/}.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class LichCognitiveVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.lichCognitiveVisualTest");
    private static final Logger LOGGER = LogUtils.getLogger();

    private enum Stage {
        BOOT,
        JOIN,
        M1_STUDIO_FIRST_SIGHT,
        M2_AWAKEN_DRAW,
        M3_PARRY,
        M4_STAGGER,
        M5_PHASE,
        M6_GRAB_BLINK_PAINTER,
        M7_DEATH,
        M8_REVEALED_PAINTING,
        DONE
    }

    private static volatile String worldId;
    private static volatile IntegratedServer fixtureServer;
    private static volatile ServerPlayer fixturePlayer;
    private static volatile WonderlandLich fixtureLich;
    private static volatile int arenaY;
    private static volatile boolean seeded;
    private static volatile RuntimeException seedFailure;

    private static Stage stage = Stage.BOOT;
    private static int stageAge;
    private static long stageStartNs;
    private static Path capturesDir;
    private static boolean capturedGlimpse;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!ENABLED || worldId == null || !(event.getEntity() instanceof ServerPlayer player)
                || !(player.server instanceof IntegratedServer server) || server.isPublished()
                || !worldId.equals(server.getWorldData().getLevelName())) {
            return;
        }
        server.execute(() -> {
            try {
                seedStudioArena(server, player);
            } catch (RuntimeException ex) {
                seedFailure = ex;
            }
        });
    }

    private static void seedStudioArena(IntegratedServer server, ServerPlayer player) {
        var level = player.serverLevel();
        int y = level.getMinBuildHeight() + 4;
        arenaY = y;
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.setDayTime(13200L);
        level.setWeatherParameters(6000, 0, false, false);

        // Build an authentic Lich Tower top-court studio room slice
        for (int x = -14; x <= 14; x++) {
            for (int z = -10; z <= 10; z++) {
                var floor = ((x + z) & 1) == 0 ? LichTowerBlocks.GILDED_BIRCH_PANELYING.get() : Blocks.BIRCH_PLANKS;
                level.setBlock(new BlockPos(x, y - 1, z), floor.defaultBlockState(), Block.UPDATE_ALL);
                for (int h = 0; h <= 10; h++) {
                    level.setBlock(new BlockPos(x, y + h, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        }
        // West wall backdrop behind the easel and leaning greatsword
        for (int z = -10; z <= 10; z++) {
            for (int h = 0; h <= 8; h++) {
                var wall = (Math.abs(z) % 4 == 0)
                        ? LichTowerBlocks.RUNED_TOWER_PILLAR.get().defaultBlockState()
                        : LichTowerBlocks.TOWER_ASHLAR.get().defaultBlockState();
                level.setBlock(new BlockPos(-10, y + h, z), wall, Block.UPDATE_ALL);
            }
        }
        // Chandelier overhead + surrounding wax candles
        level.setBlock(new BlockPos(0, y + 7, 0), LichTowerBlocks.LICH_CHANDELIER.get().defaultBlockState()
                .setValue(LichChandelierBlock.VARIANT, 0)
                .setValue(LichChandelierBlock.LIT, true), Block.UPDATE_ALL);
        for (int[] c : new int[][]{{-5, -4}, {-5, 4}, {3, -4}, {3, 4}, {-7, -2}, {-7, 2}}) {
            level.setBlock(new BlockPos(c[0], y, c[1]), Blocks.CANDLE.defaultBlockState()
                    .setValue(CandleBlock.CANDLES, 3)
                    .setValue(CandleBlock.LIT, true), Block.UPDATE_ALL);
        }

        // Studio props: anchor at (0,y,0), stool at (-1,y,0), easel at (-3,y,0), leaning sword at (-9,y,-3)
        BlockPos anchor = new BlockPos(0, y, 0);
        level.setBlock(anchor, LichTowerBlocks.LICH_STUDIO_ANCHOR.get().defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(new BlockPos(-1, y, 0), LichTowerBlocks.LICH_STUDIO_STOOL.get().defaultBlockState()
                .setValue(LichStudioStoolBlock.FACING, Direction.WEST)
                .setValue(LichStudioStoolBlock.KNOCKED, false), Block.UPDATE_ALL);
        level.setBlock(new BlockPos(-3, y, 0), LichTowerBlocks.LICH_STUDIO_EASEL.get().defaultBlockState()
                .setValue(LichStudioEaselBlock.FACING, Direction.EAST)
                .setValue(LichStudioEaselBlock.STAGE, LichStudioEaselBlock.Stage.UPRIGHT_PAINTING), Block.UPDATE_ALL);
        level.setBlock(new BlockPos(-9, y, -3), LichTowerBlocks.LICH_STUDIO_SWORD.get().defaultBlockState()
                .setValue(LichStudioSwordBlock.FACING, Direction.WEST), Block.UPDATE_ALL);

        if (level.getBlockEntity(anchor) instanceof LichStudioAnchorBlockEntity be) {
            fixtureLich = be.spawnDormantPainter(level);
        }

        // Even low SEN must not reveal the painter outside the walk blink.
        PlayerSen.set(player, 20);
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().flying = false;
        player.onUpdateAbilities();
        aimPlayer(player, new Vec3(7.5, y, 3.2), new Vec3(-2.0, y + 1.35, -0.4));

        fixtureServer = server;
        fixturePlayer = player;
        seeded = true;
        LOGGER.info("LICH_COGNITIVE_VISUAL seeded world={}", worldId);
    }

    private static void aimPlayer(ServerPlayer player, Vec3 eyeGroundPos, Vec3 lookTarget) {
        Vec3 eye = eyeGroundPos.add(0.0, 1.62, 0.0);
        Vec3 d = lookTarget.subtract(eye);
        double horiz = Math.max(0.001, Math.hypot(d.x, d.z));
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90.0F;
        float pitch = (float) (-(Mth.atan2(d.y, horiz) * Mth.RAD_TO_DEG));
        player.teleportTo(player.serverLevel(), eyeGroundPos.x, eyeGroundPos.y, eyeGroundPos.z, yaw, pitch);
    }

    private static void startWorld(Minecraft mc) throws IOException {
        mc.options.pauseOnLostFocus = false;
        mc.options.hideGui = false;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.guiScale().set(2);
        mc.options.renderDistance().set(6);
        mc.options.fov().set(68);
        mc.getTutorial().setStep(TutorialSteps.NONE);

        Path game = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        Path root = Files.createTempDirectory(Files.createDirectories(game.resolve("runs")), "lich-cog-");
        worldId = root.getFileName().toString();
        capturesDir = Files.createDirectories(game.resolve("captures"));

        var storage = LevelStorageSource.createDefault(root.resolve("saves"));
        advance(Stage.JOIN);
        new WorldOpenFlows(mc, storage).createFreshLevel(worldId,
                new LevelSettings(worldId, GameType.CREATIVE, false, Difficulty.NORMAL, true,
                        new GameRules(), WorldDataConfiguration.DEFAULT),
                new WorldOptions(444221L, false, false),
                reg -> reg.registryOrThrow(Registries.WORLD_PRESET)
                        .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || stage == Stage.DONE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        try {
            if (stageStartNs == 0L) stageStartNs = System.nanoTime();
            if (System.nanoTime() - stageStartNs > TimeUnit.SECONDS.toNanos(160)) {
                throw new IllegalStateException("Timed out in stage " + stage);
            }
            if (seedFailure != null) throw new IllegalStateException("Seed failed", seedFailure);

            if (stage == Stage.BOOT) {
                if (mc.getOverlay() == null && (mc.screen instanceof TitleScreen
                        || mc.screen instanceof AccessibilityOnboardingScreen)) {
                    startWorld(mc);
                }
                return;
            }
            LocalPlayer lp = mc.player;
            if (stage == Stage.JOIN) {
                if (seeded && lp != null && mc.level != null && fixtureServer != null && mc.screen == null && mc.getOverlay() == null) {
                    mc.gui.getChat().clearMessages(true);
                    mc.getToasts().clear();
                    advance(Stage.M1_STUDIO_FIRST_SIGHT);
                }
                return;
            }
            stageAge++;
            runStage(mc);
        } catch (Exception ex) {
            LOGGER.error("LICH_COGNITIVE_VISUAL FAIL stage=" + stage, ex);
            shutdown(mc);
        }
    }

    private static void runStage(Minecraft mc) throws IOException {
        switch (stage) {
            case M1_STUDIO_FIRST_SIGHT -> {
                if (stageAge == 18) {
                    capture(mc, "01_studio_first_sight.png");
                    fixtureServer.execute(() -> {
                        if (fixtureLich != null) {
                            fixtureLich.twilightWonderland$combat().beginStudioAwaken(fixturePlayer);
                            aimPlayer(fixturePlayer, new Vec3(4.5, arenaY, 3.8), new Vec3(-5.0, arenaY + 1.8, -1.6));
                        }
                    });
                    advance(Stage.M2_AWAKEN_DRAW);
                }
            }
            case M2_AWAKEN_DRAW -> {
                // Wait for glance(22t) + blackout(14t) + partway into sword draw(~12t) = ~48t
                if (stageAge == 48) {
                    capture(mc, "02_after_blackout_draw_sword.png");
                    fixtureServer.execute(() -> {
                        if (fixtureLich != null) {
                            fixtureLich.teleportTo(-1.0, arenaY, 0.0);
                            fixtureLich.setYRot(-90.0F);
                            fixtureLich.yBodyRot = -90.0F;
                            fixtureLich.yHeadRot = -90.0F;
                            fixtureLich.setNoAi(false);
                            fixtureLich.twilightWonderland$combat().startAction(LichAction.PARRY_RECOIL);
                            LichNetwork.sync(fixtureLich);
                            aimPlayer(fixturePlayer, new Vec3(2.4, arenaY + 1.0, 0.2), new Vec3(-1.0, arenaY + 3.1, 0.0));
                        }
                    });
                    advance(Stage.M3_PARRY);
                }
            }
            case M3_PARRY -> {
                if (stageAge == 7) {
                    capture(mc, "03_parry_beast.png");
                    fixtureServer.execute(() -> {
                        if (fixtureLich != null) {
                            fixtureLich.twilightWonderland$combat().startAction(LichAction.STAGGER);
                            LichNetwork.sync(fixtureLich);
                            aimPlayer(fixturePlayer, new Vec3(3.4, arenaY, 1.2), new Vec3(-1.0, arenaY + 1.35, 0.0));
                        }
                    });
                    advance(Stage.M4_STAGGER);
                }
            }
            case M4_STAGGER -> {
                if (stageAge == 12) {
                    capture(mc, "04_stagger_beast.png");
                    fixtureServer.execute(() -> {
                        if (fixtureLich != null) {
                            fixtureLich.twilightWonderland$combat().startAction(LichAction.PHASE_TRANSITION);
                            LichNetwork.sync(fixtureLich);
                            aimPlayer(fixturePlayer, new Vec3(4.2, arenaY, 1.8), new Vec3(-1.0, arenaY + 1.9, 0.0));
                        }
                    });
                    advance(Stage.M5_PHASE);
                }
            }
            case M5_PHASE -> {
                if (stageAge == 24) {
                    capture(mc, "05_phase_beast.png");
                    fixtureServer.execute(() -> {
                        if (fixtureLich != null) {
                            fixtureLich.teleportTo(0.0, arenaY, 0.0);
                            fixtureLich.setYRot(-90.0F);
                            fixtureLich.yBodyRot = -90.0F;
                            fixtureLich.yHeadRot = -90.0F;
                            // No real victim is pinned in this fixture; prevent AI from cancelling the walk.
                            fixtureLich.setNoAi(true);
                            fixtureLich.twilightWonderland$combat().startAction(LichAction.GRAB_SLOW_WALK);
                            LichNetwork.sync(fixtureLich);
                            LichNetwork.sendGrabCinematic(fixturePlayer, fixtureLich,
                                    LichNetwork.GrabStage.WALK, 0, false, false);
                        }
                    });
                    advance(Stage.M6_GRAB_BLINK_PAINTER);
                }
            }
            case M6_GRAB_BLINK_PAINTER -> {
                if (stageAge == 20) {
                    if (!capturedGlimpse) throw new IllegalStateException("Missed the walk blink");
                    capture(mc, "06_grab_after_blink_beast.png");
                    fixtureServer.execute(() -> {
                        if (fixtureLich != null) {
                            LichNetwork.sendGrabCinematic(fixturePlayer, fixtureLich,
                                    LichNetwork.GrabStage.RELEASE, 0, false, true);
                            fixtureLich.teleportTo(1.2, arenaY, 2.2);
                        }
                    });
                    advance(Stage.M7_DEATH);
                }
            }
            case M7_DEATH -> {
                // Let the grab release the camera before framing the full fall from one fixed angle.
                if (stageAge == 16) {
                    fixtureServer.execute(() -> aimPlayer(fixturePlayer,
                            new Vec3(5.5, arenaY, -3.4), new Vec3(1.8, arenaY + 1.35, 2.2)));
                } else if (stageAge == 22) {
                    fixtureServer.execute(() -> fixtureLich.hurtFromDeflectedResonance(fixturePlayer, 24.0F));
                } else if (stageAge == 26) {
                    capture(mc, "07_living_hurt.png");
                } else if (stageAge == 38) {
                    fixtureServer.execute(() -> {
                        fixtureLich.setNoAi(false);
                        fixtureLich.hurt(fixturePlayer.serverLevel().damageSources().genericKill(), Float.MAX_VALUE);
                    });
                }
                int deathAge = stageAge - 38;
                switch (deathAge) {
                    case 9 -> capture(mc, "07_death_recoil.png");
                    case 28 -> capture(mc, "07_death_beast.png");
                    case 65 -> capture(mc, "07_death_fallen.png");
                    case 74 -> capture(mc, "07_death_fade.png");
                    case 85 -> capture(mc, "07_death_gone.png");
                }
                if (deathAge == 86) {
                    fixtureServer.execute(() ->
                            aimPlayer(fixturePlayer, new Vec3(-0.3, arenaY, 0.2), new Vec3(-3.0, arenaY + 1.0, 0.0)));
                    advance(Stage.M8_REVEALED_PAINTING);
                }
            }
            case M8_REVEALED_PAINTING -> {
                // After tick 80 of death, the easel stands righted with the Alice-on-Naga painting!
                if (stageAge == 10) {
                    capture(mc, "08_revealed_alice_naga_painting.png");
                    LOGGER.info("LICH_COGNITIVE_VISUAL PASS captures={}", capturesDir);
                    shutdown(mc);
                }
            }
            default -> {
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void captureBlink(TickEvent.RenderTickEvent event) throws IOException {
        if (!ENABLED || event.phase != TickEvent.Phase.END || stage != Stage.M6_GRAB_BLINK_PAINTER
                || capturedGlimpse || fixtureLich == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getEntity(fixtureLich.getId()) instanceof WonderlandLich lich
                && lich.twilightWonderland$combat().action() == LichAction.GRAB_SLOW_WALK) {
            var blink = LichGrabCinematicClient.blinkFor(lich, event.renderTickTime);
            if (blink.showPainter() && blink.eyelidClose() < 0.55F) {
                capture(mc, "06_grab_blink_painter.png");
                capturedGlimpse = true;
            }
        }
    }

    private static void capture(Minecraft mc, String fileName) throws IOException {
        try (NativeImage img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            Path out = capturesDir.resolve(fileName);
            img.writeToFile(out);
            LOGGER.info("LICH_COGNITIVE_VISUAL captured {}", out);
        }
    }

    private static void advance(Stage next) {
        stage = next;
        stageAge = 0;
        stageStartNs = System.nanoTime();
    }

    private static void shutdown(Minecraft mc) {
        stage = Stage.DONE;
        mc.stop();
    }

    private LichCognitiveVisualFixture() {
    }
}
