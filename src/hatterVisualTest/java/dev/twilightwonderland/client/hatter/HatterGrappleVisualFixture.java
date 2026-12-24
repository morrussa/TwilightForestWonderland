package dev.twilightwonderland.client.hatter;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.decor.TeaSeat;
import dev.twilightwonderland.decor.TeaSetting;
import dev.twilightwonderland.decor.WonderlandDecorContent;
import dev.twilightwonderland.town.Capfolk;
import dev.twilightwonderland.town.TownAddress;
import dev.twilightwonderland.worldgen.MushroomTower;
import dev.twilightwonderland.worldgen.WonderlandChunkGenerator;
import dev.twilightwonderland.bond.NpcBondManager;
import dev.twilightwonderland.bond.WonderlandNpc;
import dev.twilightwonderland.client.grapple.GrappleClientState;
import dev.twilightwonderland.client.lake.PastRabbitDialogueScreen;
import dev.twilightwonderland.client.lake.PastRabbitEmbraceCinematicClient;
import dev.twilightwonderland.grapple.GrappleManager;
import dev.twilightwonderland.grapple.GrappleMode;
import dev.twilightwonderland.grapple.GrappleNetwork;
import dev.twilightwonderland.grapple.HatterGrappleHookItem;
import dev.twilightwonderland.hatter.MadHatterDialogue;
import dev.twilightwonderland.hatter.MadHatterEntities;
import dev.twilightwonderland.hatter.MadHatterEntity;
import dev.twilightwonderland.hatter.MadHatterNetwork;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.lake.PastRabbitDialogue;
import dev.twilightwonderland.lake.PastRabbitEncounters;
import dev.twilightwonderland.lake.PastRabbitEntity;
import dev.twilightwonderland.lake.PastRabbitNetwork;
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
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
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
import java.util.concurrent.TimeUnit;

/**
 * Isolated opt-in visual capture suite for reviewing:
 * 1) Mad Hatter 3D model (front, 3/4, left grapple arm, back, animations, dialogue UI)
 * 2) Grapple Hook 1P gauntlet (Swing mode & Seat-Anchor mode, right-hand & left-hand/offhand, HUD reticle + ledge chevron)
 * 3) Live Swing Grapple (rope, embedded 3D claw, pendulum swing + ledge mantle)
 * 4) Live Seat-Anchor Grapple (crimson silk thread, embedded claw + VI beacon, HUD status bar, rapid pull-back)
 * 5) Mad Hatter Lv.3 Tea-for-Two first-person cinematic (high-SEN & low-SEN)
 * 6) Past Rabbit dialogue UI & Lv.3 Sunken Warmth silent embrace cinematic (high-SEN & low-SEN)
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class HatterGrappleVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.hatterVisualTest");
    private static final String TAG = System.getProperty("wonderland.hatterVisualTag", "audit");
    private static final boolean TEA_VISIT = TAG.startsWith("tea_");
    private static final Logger LOGGER = LogUtils.getLogger();

    private enum Stage {
        BOOT,
        JOIN,
        TEA_TRAVEL, TEA_ARRIVE, TEA_GUEST, TEA_RETURN,
        S01_HATTER_FRONT,
        S02_HATTER_LEFT_ARM,
        S03_HATTER_BACK,
        S04_HATTER_OFFER_ANIM,
        S05_HATTER_DIALOGUE_LV0,
        S06_HATTER_DIALOGUE_LV3,
        S07_GRAPPLE_1P_SWING_IDLE,
        S08_GRAPPLE_1P_SEAT_IDLE,
        S09_GRAPPLE_1P_OFFHAND,
        S10_GRAPPLE_3P_HELD,
        S11_GRAPPLE_SWING_ACTIVE,
        S12_GRAPPLE_SEAT_ANCHORED,
        S13_GRAPPLE_SEAT_PULLBACK,
        S14_HATTER_CINEMATIC_HIGH_SEN,
        S15_HATTER_CINEMATIC_LOW_SEN,
        S16_PAST_RABBIT_DIALOGUE_LV3,
        S17_PAST_RABBIT_EMBRACE_HIGH,
        S18_PAST_RABBIT_EMBRACE_LOW,
        FINISH,
        STOPPED
    }

    private static volatile String worldId;
    private static volatile IntegratedServer fixtureServer;
    private static volatile ServerPlayer fixturePlayer;
    private static volatile MadHatterEntity hatter;
    private static volatile PastRabbitEntity pastRabbit;
    private static volatile int floorY;
    private static volatile boolean seeded;
    private static volatile RuntimeException seedFailure;
    private static volatile BlockPos town;
    private static volatile String residents;
    private static volatile boolean ready;

    private static Stage stage = Stage.BOOT;
    private static int age;
    private static long stageSince;
    private static boolean requestedFocus;
    private static Path outputDir;
    private static String pendingCaptureName;
    private static final List<String> LOG = new ArrayList<>();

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
        floorY = y;
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.setDayTime(4000L);
        level.setWeatherParameters(12000, 0, false, false);

        // Clean courtyard floor (x=-18..18, z=-12..24)
        for (int x = -18; x <= 18; x++) {
            for (int z = -12; z <= 24; z++) {
                var blk = ((x + z) & 1) == 0 ? Blocks.SMOOTH_STONE : Blocks.STONE_BRICKS;
                level.setBlockAndUpdate(new BlockPos(x, y - 1, z), blk.defaultBlockState());
            }
        }
        // Grapple test tower / ledge (z=13..16, x=-4..4, height 6 blocks -> top at y+6, clear standing space above)
        for (int x = -4; x <= 4; x++) {
            for (int z = 13; z <= 16; z++) {
                for (int dy = 0; dy < 6; dy++) {
                    var blk = dy == 5 ? Blocks.DARK_OAK_PLANKS
                            : (Math.abs(x) == 4 ? Blocks.POLISHED_DEEPSLATE : Blocks.CALCITE);
                    level.setBlockAndUpdate(new BlockPos(x, y + dy, z), blk.defaultBlockState());
                }
            }
        }
        // Side pillar for swing & seat-anchor demonstration (x=8, z=8, height 9)
        for (int dy = 0; dy < 9; dy++) {
            level.setBlockAndUpdate(new BlockPos(8, y + dy, 8), Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(-8, y + dy, 8), Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState());
        }
        // Overhead beam across x=-8..8 at y+8, z=8
        for (int x = -8; x <= 8; x++) {
            level.setBlockAndUpdate(new BlockPos(x, y + 8, 8), Blocks.DARK_OAK_PLANKS.defaultBlockState());
        }
        // Lanterns for crisp lighting
        for (int x : new int[]{-5, 0, 5}) {
            level.setBlockAndUpdate(new BlockPos(x, y, 5), Blocks.LANTERN.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(x, y, -3), Blocks.LANTERN.defaultBlockState());
        }

        // Spawn Mad Hatter at (0.5, y, 2.5) facing south (-Z toward player at z=-0.5)
        MadHatterEntity h = MadHatterEntities.MAD_HATTER.get().create(level);
        if (h != null) {
            h.setHomePos(new BlockPos(0, y, 2));
            h.moveTo(0.5, y, 2.5, 180.0F, 0.0F);
            h.setYBodyRot(180.0F);
            h.setYHeadRot(180.0F);
            h.setNoAi(false);
            level.addFreshEntity(h);
            hatter = h;
        }

        // Spawn Past Rabbit at (-10.5, y, 2.5) facing toward (-10.5, y, 0.5)
        PastRabbitEntity pr = PastRabbitEncounters.spawnPersonal(player, new Vec3(-10.5, y, 2.5), 180.0F, true);
        pastRabbit = pr;

        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, new ItemStack(WonderlandItems.HATTER_GRAPPLE_HOOK.get()));
        player.getInventory().setItem(1, new ItemStack(WonderlandItems.SEAT_TAG_BROOCH.get()));
        player.getInventory().setItem(2, new ItemStack(WonderlandItems.BRINE_TEAR_KEEPSAKE.get()));
        player.getInventory().setItem(3, new ItemStack(Items.COOKIE, 8));
        player.getInventory().setItem(4, new ItemStack(Items.IRON_SWORD));
        player.getInventory().selected = 4; // Start without holding hook for clean NPC showcase

        PlayerSen.set(player, 100);
        NpcBondManager.setBond(player, WonderlandNpc.MAD_HATTER, 0);
        NpcBondManager.setBond(player, WonderlandNpc.PAST_RABBIT, 85);

        player.teleportTo(level, 0.5, y, -0.3, 0.0F, 6.0F);

        fixtureServer = server;
        fixturePlayer = player;
        seeded = true;
        LOGGER.info("HATTER_VISUAL seeded world={}", worldId);
    }

    private static void startWorld(Minecraft mc) throws IOException {
        mc.options.pauseOnLostFocus = false;
        mc.options.hideGui = false;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.guiScale().set(TAG.contains("scale3") ? 3 : 2);
        mc.resizeDisplay();
        mc.options.renderDistance().set(6);
        mc.options.simulationDistance().set(5);
        mc.options.fov().set(70);
        mc.options.bobView().set(false);
        mc.options.framerateLimit().set(60);
        mc.options.enableVsync().set(false);
        mc.getTutorial().setStep(TutorialSteps.NONE);

        Path game = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        Path root = Files.createTempDirectory(Files.createDirectories(game.resolve("runs")), "hatter-visual-");
        worldId = root.getFileName().toString();
        if (!TAG.matches("[A-Za-z0-9_-]+")) throw new IllegalArgumentException("Invalid visual tag");
        outputDir = Files.exists(game.resolve(TAG)) ? Files.createTempDirectory(game, TAG + "-")
                : Files.createDirectory(game.resolve(TAG));
        var storage = LevelStorageSource.createDefault(root.resolve("saves"));
        LOGGER.info("HATTER_VISUAL starting world={} output={}", worldId, outputDir);
        advance(Stage.JOIN);
        new WorldOpenFlows(mc, storage).createFreshLevel(worldId,
                new LevelSettings(worldId, GameType.SURVIVAL, false, Difficulty.PEACEFUL, false,
                        new GameRules(), WorldDataConfiguration.DEFAULT),
                new WorldOptions(TEA_VISIT ? 424242L : 606060L, TEA_VISIT, false),
                reg -> reg.registryOrThrow(Registries.WORLD_PRESET)
                        .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || stage == Stage.STOPPED) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (stageSince == 0L) stageSince = System.nanoTime();
            long timeout = (TEA_VISIT || stage == Stage.BOOT || stage == Stage.JOIN) ? 180 : 35;
            if (System.nanoTime() - stageSince > TimeUnit.SECONDS.toNanos(timeout)) {
                throw new IllegalStateException("Hatter visual fixture timed out in " + stage);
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
                        advance(TEA_VISIT ? Stage.TEA_TRAVEL : Stage.S01_HATTER_FRONT);
                    }
                }
                return;
            }
            if (player == null || mc.level == null) return;
            runStage(mc, player);
        } catch (Exception ex) {
            LOGGER.error("HATTER_VISUAL FAIL stage=" + stage, ex);
            LOG.add("FAIL " + stage + ": " + ex);
            finish(mc);
        }
    }

    private static void runStage(Minecraft mc, LocalPlayer player) {
        switch (stage) {
            case TEA_TRAVEL -> {
                mc.options.hideGui = true;
                if (age == 1) teaServer(sp -> {
                    var world = sp.server.getLevel(WonderlandLevels.KEY);
                    var structure = world.registryAccess().registryOrThrow(Registries.STRUCTURE)
                            .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, MushroomTower.ID));
                    var nearest = WonderlandChunkGenerator.in(world).findNearestMapStructure(world,
                            HolderSet.direct(structure), BlockPos.ZERO, 40, false);
                    require(nearest != null, "No town");
                    var cp = new ChunkPos(nearest.getFirst());
                    var start = world.getChunk(cp.x, cp.z).getStartForStructure(structure.value());
                    town = cp.getMiddleBlockPosition(start.getBoundingBox().minY() + 12);
                    world.setWeatherParameters(12000, 0, false, false);
                    sp.server.getWorldData().overworldData().setGameTime(5400);
                    sp.getInventory().clearContent();
                    sp.setGameMode(GameType.SPECTATOR);
                    sp.teleportTo(world, town.getX() - 4.9, town.getY() + 48.8 - sp.getEyeHeight(),
                            town.getZ() + 26.6, -115, 19);
                    sp.setDeltaMovement(Vec3.ZERO);
                    PlayerSen.set(sp, 100);
                });
                if (town != null && WonderlandLevels.isWonderland(mc.level) && mc.screen == null) advance(Stage.TEA_ARRIVE);
            }
            case TEA_ARRIVE, TEA_RETURN -> {
                boolean arriving = stage == Stage.TEA_ARRIVE;
                if (arriving) aim(player, -115, 19);
                else aim(player, 56, 18);
                if (age % 100 == 1 && residents != null) LOG.add(stage + " " + residents);
                if (ready) {
                    LOG.add(stage + " " + residents);
                    ready = false;
                    capture(arriving ? "01_residents" : "04_departure");
                    advance(arriving ? Stage.TEA_GUEST : Stage.FINISH);
                } else if (age % 20 == 1) teaServer(sp -> inspectTea(sp, arriving));
            }
            case TEA_GUEST -> {
                if (age == 15) teaServer(sp -> {
                    var level = sp.serverLevel();
                    var chair = town.offset(-2, 46, 23);
                    require(level.isEmptyBlock(chair.east().above()), "Guest place should start bare");
                    sp.setGameMode(GameType.SURVIVAL);
                    sp.teleportTo(level, town.getX() - 3.5, town.getY() + 46, town.getZ() + 23.5, -90, 23);
                    useBlock(sp, chair);
                    require(sp.getVehicle() instanceof TeaSeat, "Guest could not sit");
                });
                if (age > 20 && age < 200) aim(player, -90, 21);
                if (age == 32 || age == 48 || age == 105 || age == 165) teaServer(sp -> {
                    var level = sp.serverLevel();
                    var here = Vec3.atLowerCornerOf(town);
                    var near = level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                            sp.getBoundingBox().inflate(14, 3, 14));
                    LOGGER.info("TEA_GUEST at={} cup={} nearby={}", sp.position().subtract(here),
                            level.getBlockState(town.offset(-1, 47, 23)),
                            near.stream().map(e -> e.getType() + " " + e.position().subtract(here)
                                    + " sees=" + e.hasLineOfSight(sp)).toList());
                });
                if (age == 40) mc.options.hideGui = false;
                if (age == 55) {
                    require(player.getVehicle() instanceof TeaSeat, "Seat not synced");
                    var cup = town.offset(-1, 47, 23);
                    require(mc.level.getBlockState(cup).is(WonderlandDecorContent.TEACUP.get())
                            && mc.level.getBlockEntity(cup) instanceof TeaSetting setting && setting.servings() == 1,
                            "Guest not served");
                    capture("02_first_cup");
                }
                if (age == 62) teaServer(sp -> {
                    var at = town.offset(-1, 47, 23);
                    require(NpcBondManager.bond(sp, WonderlandNpc.SIX_OCLOCK_TOWN) == 2, "First visit goodwill");
                    useBlock(sp, at);
                    require(sp.level().getBlockEntity(at) instanceof TeaSetting cup && cup.servings() == 0, "Did not drink");
                    useBlock(sp, at);
                    require(sp.level().isEmptyBlock(at) && sp.getInventory().countItem(WonderlandDecorContent.TEACUP_ITEM.get()) == 1,
                            "Did not retrieve the cup");
                    sp.stopRiding();
                    sp.getInventory().selected = 8;
                    PlayerSen.set(sp, 10);
                    sp.serverLevel().setBlockAndUpdate(at, WonderlandDecorContent.CHIPPED_CUP.get().defaultBlockState()
                            .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
                });
                if (age == 76) teaServer(sp -> {
                    useBlock(sp, town.offset(-2, 46, 23));
                    require(sp.getVehicle() instanceof TeaSeat, "Repeat visit failed");
                });
                if (age == 105 || age == 130 || age == 165) capture("cup_turn_" + age);
                if (age == 179) teaServer(sp -> {
                    var at = town.offset(-1, 47, 23);
                    var state = sp.level().getBlockState(at);
                    require(state.is(WonderlandDecorContent.CHIPPED_CUP.get())
                            && state.getValue(HorizontalDirectionalBlock.FACING) == Direction.NORTH
                            && sp.level().getBlockEntity(at) instanceof TeaSetting cup && cup.servings() == 1,
                            "Repeat visit changed the keepsake");
                    require(NpcBondManager.bond(sp, WonderlandNpc.SIX_OCLOCK_TOWN) == 2, "Duplicate goodwill");
                    PlayerSen.set(sp, 100);
                });
                if (age == 200) {
                    mc.options.hideGui = true;
                    teaServer(sp -> {
                        sp.stopRiding();
                        sp.setGameMode(GameType.SPECTATOR);
                        sp.teleportTo(sp.serverLevel(), town.getX() + 4.8, town.getY() + 48.5 - sp.getEyeHeight(),
                                town.getZ() + 20.1, 56, 18);
                    });
                }
                if (age > 200) aim(player, 56, 18);
                if (age == 225) capture("03_across_table");
                if (age == 240) {
                    teaServer(sp -> sp.server.getWorldData().overworldData().setGameTime(TownAddress.CYCLE));
                    advance(Stage.TEA_RETURN);
                }
            }
            case S01_HATTER_FRONT -> {
                mc.options.hideGui = true;
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                if (age == 1) {
                    runOnServer(sp -> {
                        pinHatter(0.5, floorY, 2.5, 180.0F, MadHatterEntity.ANIM_IDLE);
                        sp.teleportTo(sp.serverLevel(), 0.5, floorY, -0.15, 0.0F, 6.0F);
                    });
                }
                aim(player, 0.0F, 6.0F);
                if (age == 14) capture("01_hatter_front");
                if (age >= 18) advance(Stage.S02_HATTER_LEFT_ARM);
            }
            case S02_HATTER_LEFT_ARM -> {
                if (age == 1) {
                    runOnServer(sp -> {
                        pinHatter(0.5, floorY, 2.5, 180.0F, MadHatterEntity.ANIM_IDLE);
                        // Stand at her front-left side (+X, -Z) so the left-wrist grapple & hip spool fill frame
                        sp.teleportTo(sp.serverLevel(), 2.1, floorY, 1.35, 54.0F, 12.0F);
                    });
                }
                aim(player, 54.0F, 12.0F);
                if (age == 12) capture("02_hatter_left_grapple_closeup");
                if (age >= 16) advance(Stage.S03_HATTER_BACK);
            }
            case S03_HATTER_BACK -> {
                if (age == 1) {
                    runOnServer(sp -> {
                        pinHatter(0.5, floorY, 2.5, 180.0F, MadHatterEntity.ANIM_IDLE);
                        sp.teleportTo(sp.serverLevel(), 0.5, floorY, 5.1, 180.0F, 8.0F);
                    });
                }
                aim(player, 180.0F, 8.0F);
                if (age == 12) capture("03_hatter_back");
                if (age >= 16) advance(Stage.S04_HATTER_OFFER_ANIM);
            }
            case S04_HATTER_OFFER_ANIM -> {
                if (age == 1) {
                    runOnServer(sp -> {
                        pinHatter(0.5, floorY, 2.5, 180.0F, MadHatterEntity.ANIM_OFFER_TEA);
                        sp.teleportTo(sp.serverLevel(), -0.6, floorY, 0.2, -26.0F, 8.0F);
                    });
                }
                aim(player, -26.0F, 8.0F);
                if (age == 14) capture("04_hatter_offer_tea_anim");
                if (age >= 18) advance(Stage.S05_HATTER_DIALOGUE_LV0);
            }
            case S05_HATTER_DIALOGUE_LV0 -> {
                mc.options.hideGui = false;
                if (age == 1) {
                    runOnServer(sp -> {
                        NpcBondManager.setBond(sp, WonderlandNpc.MAD_HATTER, 0);
                        pinHatter(0.5, floorY, 2.5, 180.0F, MadHatterEntity.ANIM_TALK);
                        sp.teleportTo(sp.serverLevel(), 0.5, floorY, 0.1, 0.0F, 6.0F);
                        MadHatterDialogue.openDialogue(sp, hatter);
                    });
                }
                aim(player, 0.0F, 6.0F);
                if (age == 20) capture("05_hatter_dialogue_lv0");
                if (age >= 24) advance(Stage.S06_HATTER_DIALOGUE_LV3);
            }
            case S06_HATTER_DIALOGUE_LV3 -> {
                if (age == 1) {
                    runOnServer(sp -> {
                        NpcBondManager.setBond(sp, WonderlandNpc.MAD_HATTER, 88);
                        MadHatterDialogue.openDialogue(sp, hatter);
                    });
                }
                if (age == 20) capture("06_hatter_dialogue_lv3");
                if (age >= 24) {
                    if (mc.screen instanceof MadHatterDialogueScreen scr) scr.onClose();
                    advance(Stage.S07_GRAPPLE_1P_SWING_IDLE);
                }
            }
            case S07_GRAPPLE_1P_SWING_IDLE -> {
                mc.options.hideGui = false;
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                if (age == 1) {
                    player.getInventory().selected = 0;
                    runOnServer(sp -> {
                        sp.getInventory().selected = 0;
                        HatterGrappleHookItem.setMode(sp.getMainHandItem(), GrappleMode.SWING);
                        sp.teleportTo(sp.serverLevel(), 2.5, floorY, 2.0, 0.0F, -18.0F);
                    });
                }
                // Aim at top rim of the 6-block tower (z=13, y=floorY+5) so aim-valid + ledge-mantle chevron show!
                aim(player, 0.0F, -18.0F);
                if (age == 16) {
                    LOG.add("S07 aimValid=" + GrappleClientState.aimValid() + " aimLedge=" + GrappleClientState.aimLedgeReady());
                    capture("07_grapple_1p_swing_idle");
                }
                if (age >= 20) advance(Stage.S08_GRAPPLE_1P_SEAT_IDLE);
            }
            case S08_GRAPPLE_1P_SEAT_IDLE -> {
                if (age == 1) {
                    GrappleNetwork.sendAction(GrappleNetwork.ActionType.TOGGLE_MODE, InteractionHand.MAIN_HAND, false, false);
                }
                aim(player, 0.0F, -18.0F);
                if (age == 18) capture("08_grapple_1p_seat_idle");
                if (age >= 22) advance(Stage.S09_GRAPPLE_1P_OFFHAND);
            }
            case S09_GRAPPLE_1P_OFFHAND -> {
                if (age == 1) {
                    runOnServer(sp -> {
                        ItemStack hook = sp.getInventory().getItem(0).copy();
                        HatterGrappleHookItem.setMode(hook, GrappleMode.SWING);
                        sp.getInventory().setItem(0, ItemStack.EMPTY);
                        sp.setItemInHand(InteractionHand.OFF_HAND, hook);
                        sp.getInventory().selected = 4; // sword in main hand, grapple in offhand
                    });
                    player.getInventory().selected = 4;
                }
                aim(player, 0.0F, -18.0F);
                if (age == 16) capture("09_grapple_1p_offhand_with_sword");
                if (age >= 20) advance(Stage.S10_GRAPPLE_3P_HELD);
            }
            case S10_GRAPPLE_3P_HELD -> {
                if (age == 1) {
                    runOnServer(sp -> {
                        ItemStack hook = sp.getOffhandItem().copy();
                        sp.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                        sp.getInventory().setItem(0, hook);
                        sp.getInventory().selected = 0;
                    });
                    player.getInventory().selected = 0;
                }
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                aim(player, 10.0F, 6.0F);
                if (age == 14) capture("10_grapple_3p_held");
                if (age >= 18) {
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    advance(Stage.S11_GRAPPLE_SWING_ACTIVE);
                }
            }
            case S11_GRAPPLE_SWING_ACTIVE -> {
                mc.options.setCameraType(age >= 16 && age < 25 ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON);
                player.getInventory().selected = 0;
                if (age == 1) {
                    runOnServer(sp -> {
                        GrappleManager.forceDetach(sp, true);
                        HatterGrappleHookItem.setMode(sp.getMainHandItem(), GrappleMode.SWING);
                        sp.setDeltaMovement(Vec3.ZERO);
                        sp.teleportTo(sp.serverLevel(), 2.5, floorY, -4.0, 0.0F, -29.5F);
                    });
                }
                if (age < 8) {
                    aim(player, 0.0F, -29.5F);
                }
                if (age == 8) {
                    mc.options.keyUse.setDown(true);
                    mc.options.keyRight.setDown(true);
                }
                if (age == 14) {
                    var st = GrappleClientState.localEntry();
                    LOG.add("S11 swing mid phase=" + (st != null ? st.phase : "null") + " pos=" + player.position());
                    require(GrappleClientState.isLocalSwinging(), "Not swinging");
                    capture("11a_grapple_swing_1p");
                }
                if (age == 18) {
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                }
                if (age == 21) capture("11b_grapple_swing_3p");
                if (age == 25) {
                    mc.options.keyUse.setDown(false);
                    mc.options.keyRight.setDown(false);
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                }
                if (age >= 27 && age <= 31) capture("11_return_" + age);
                if (age >= 46) advance(Stage.S12_GRAPPLE_SEAT_ANCHORED);
            }
            case S12_GRAPPLE_SEAT_ANCHORED -> {
                mc.options.setCameraType(age >= 25 ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON);
                if (age == 1) {
                    runOnServer(sp -> {
                        GrappleManager.forceDetach(sp, true);
                        var st = GrappleManager.stateFor(sp.getUUID());
                        st.cooldownTicks = 0;
                        HatterGrappleHookItem.setMode(sp.getMainHandItem(), GrappleMode.SEAT_ANCHOR);
                        sp.setDeltaMovement(Vec3.ZERO);
                        sp.teleportTo(sp.serverLevel(), 0.5, floorY, 4.0, 0.0F, -10.0F);
                    });
                }
                if (age < 10) {
                    aim(player, 0.0F, -10.0F);
                }
                if (age == 8) {
                    mc.options.keyUse.setDown(true);
                }
                if (age == 14) {
                    // Move away while the original press remains down.
                    runOnServer(sp -> sp.teleportTo(sp.serverLevel(), -4.5, floorY, 4.0, -32.0F, -10.0F));
                }
                if (age >= 15) aim(player, -32.0F, -10.0F);
                if (age == 22) {
                    mc.options.keyUse.setDown(false);
                    require(GrappleClientState.isLocalSeatAnchored(), "Holding use recalled or cancelled the seat");
                    var st = GrappleClientState.localEntry();
                    LOG.add("S12 seat phase=" + (st != null ? st.phase : "null") + " rope=" + (st != null ? st.ropeLength : -1));
                    capture("12a_grapple_seat_anchored_1p");
                }
                if (age == 25) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                if (age == 29) capture("12b_grapple_seat_anchored_3p");
                if (age >= 33) {
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    advance(Stage.S13_GRAPPLE_SEAT_PULLBACK);
                }
            }
            case S13_GRAPPLE_SEAT_PULLBACK -> {
                // Look AWAY from anchor (facing south/west) to prove no-look pullback works & see HUD/hand
                aim(player, 150.0F, 4.0F);
                if (age == 6) {
                    GrappleNetwork.sendAction(GrappleNetwork.ActionType.FIRE_OR_INTERACT, InteractionHand.MAIN_HAND, false, false);
                }
                if (age == 11) {
                    var st = GrappleClientState.localEntry();
                    LOG.add("S13 pullback phase=" + (st != null ? st.phase : "null") + " pos=" + player.position());
                    capture("13_grapple_seat_pullback");
                }
                if (age >= 28) advance(Stage.S14_HATTER_CINEMATIC_HIGH_SEN);
            }
            case S14_HATTER_CINEMATIC_HIGH_SEN -> {
                mc.options.hideGui = false;
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                if (age == 1) {
                    runOnServer(sp -> {
                        GrappleManager.forceDetach(sp, true);
                        PlayerSen.set(sp, 100);
                        NpcBondManager.setBond(sp, WonderlandNpc.MAD_HATTER, 90);
                        pinHatter(0.5, floorY, 2.5, 180.0F, MadHatterEntity.ANIM_IDLE);
                        sp.teleportTo(sp.serverLevel(), 0.5, floorY, 0.35, 0.0F, 5.0F);
                    });
                }
                if (age == 8) {
                    MadHatterNetwork.sendAction(hatter.getId(), MadHatterDialogue.Action.INTIMATE_TEA);
                }
                if (age == 24) capture("14a_hatter_cine_high_approach");
                if (age == 48) capture("14b_turn_cup");
                if (age == 78) {
                    require(MadHatterTeaCinematicClient.isActive(), "Tea scene lost focus");
                    capture("14c_hatter_sip");
                }
                if (age >= 140) {
                    checkCup(player);
                    advance(Stage.S15_HATTER_CINEMATIC_LOW_SEN);
                }
            }
            case S15_HATTER_CINEMATIC_LOW_SEN -> {
                if (age == 1) {
                    runOnServer(sp -> {
                        PlayerSen.set(sp, 10);
                        pinHatter(0.5, floorY, 2.5, 180.0F, MadHatterEntity.ANIM_IDLE);
                        sp.teleportTo(sp.serverLevel(), 0.5, floorY, 0.35, 0.0F, 5.0F);
                    });
                }
                if (age == 10) {
                    MadHatterNetwork.sendAction(hatter.getId(), MadHatterDialogue.Action.INTIMATE_TEA);
                }
                if (age == 48) capture("15a_hatter_cine_low_peak");
                if (age == 79) {
                    require(MadHatterTeaCinematicClient.isActive(), "Second tea scene did not play");
                    capture("15b_hatter_open_eye");
                }
                if (age >= 140) {
                    checkCup(player);
                    advance(Stage.S16_PAST_RABBIT_DIALOGUE_LV3);
                }
            }
            case S16_PAST_RABBIT_DIALOGUE_LV3 -> {
                mc.options.hideGui = false;
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                if (age == 1) {
                    runOnServer(sp -> {
                        PlayerSen.set(sp, 100);
                        NpcBondManager.setBond(sp, WonderlandNpc.PAST_RABBIT, 90);
                        sp.teleportTo(sp.serverLevel(), -10.5, floorY, 0.35, 0.0F, 12.0F);
                        if (pastRabbit != null && pastRabbit.isAlive()) {
                            PastRabbitDialogue.openDialogue(sp, pastRabbit, null);
                        }
                    });
                }
                aim(player, 0.0F, 12.0F);
                if (age == 20) capture("16_past_rabbit_dialogue_lv3");
                if (age >= 24) {
                    if (mc.screen instanceof PastRabbitDialogueScreen scr) scr.onClose();
                    advance(Stage.S17_PAST_RABBIT_EMBRACE_HIGH);
                }
            }
            case S17_PAST_RABBIT_EMBRACE_HIGH -> {
                if (age == 1) {
                    runOnServer(sp -> {
                        PlayerSen.set(sp, 100);
                        sp.teleportTo(sp.serverLevel(), -10.5, floorY, 0.35, 0.0F, 12.0F);
                    });
                }
                if (age == 8 && pastRabbit != null) {
                    PastRabbitNetwork.sendDialogueAction(pastRabbit.getId(), PastRabbitDialogue.Action.INTIMATE_EMBRACE);
                }
                if (age == 26) capture("17a_past_embrace_high_approach");
                if (age == 64) {
                    require(PastRabbitEmbraceCinematicClient.isActive(), "Listen scene lost focus");
                    capture("17b_first_beat");
                }
                if (age >= 146) {
                    require(!PastRabbitEmbraceCinematicClient.isActive(), "Listen scene did not release camera");
                    advance(Stage.S18_PAST_RABBIT_EMBRACE_LOW);
                }
            }
            case S18_PAST_RABBIT_EMBRACE_LOW -> {
                if (age == 1) {
                    runOnServer(sp -> {
                        PlayerSen.set(sp, 10);
                        sp.teleportTo(sp.serverLevel(), -10.5, floorY, 0.35, 0.0F, 12.0F);
                    });
                }
                if (age == 10 && pastRabbit != null) {
                    PastRabbitNetwork.sendDialogueAction(pastRabbit.getId(), PastRabbitDialogue.Action.INTIMATE_EMBRACE);
                }
                if (age == 50) capture("18a_past_embrace_low_peak");
                if (age == 91) {
                    require(PastRabbitEmbraceCinematicClient.isActive(), "Low SEN echo did not play");
                    capture("18b_echo");
                }
                if (age >= 146) {
                    require(!PastRabbitEmbraceCinematicClient.isActive(), "Low SEN scene did not release camera");
                    advance(Stage.FINISH);
                }
            }
            case FINISH -> finish(mc);
            default -> {}
        }
    }

    private static void require(boolean ok, String detail) {
        if (!ok) throw new IllegalStateException(detail);
    }

    private static void checkCup(LocalPlayer player) {
        require(!MadHatterTeaCinematicClient.isActive(), "Tea scene did not release camera");
        require(player.getInventory().countItem(WonderlandItems.HATTER_TEACUP.get()) == 1, "Expected one keepsake cup");
    }

    private static void pinHatter(double x, double y, double z, float yaw, int animState) {
        if (hatter == null || !hatter.isAlive()) return;
        hatter.getNavigation().stop();
        hatter.moveTo(x, y, z, yaw, 0.0F);
        hatter.setYBodyRot(yaw);
        hatter.setYHeadRot(yaw);
        hatter.triggerAnimState(animState, 120, null);
    }

    private static void useBlock(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        level.getBlockState(pos).use(level, player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    private static void teaServer(java.util.function.Consumer<ServerPlayer> action) {
        runOnServer(sp -> {
            try {
                action.accept(sp);
            } catch (RuntimeException ex) {
                seedFailure = ex;
            }
        });
    }

    private static void inspectTea(ServerPlayer player, boolean arriving) {
        var level = player.serverLevel();
        var locals = level.getEntitiesOfClass(Capfolk.class, new AABB(town.above(46)).inflate(65));
        int count = 0;
        StringBuilder report = new StringBuilder("time=").append(level.getGameTime()).append(" locals=").append(locals.size());
        for (var npc : locals) {
            var job = npc.address();
            if (job.activity(5400, false) != TownAddress.Activity.TEA) continue;
            boolean seated = npc.getVehicle() instanceof TeaSeat seat && seat.blockPosition().equals(town.offset(job.chair()));
            report.append(" ").append(job).append(":").append(npc.blockPosition().subtract(town))
                    .append(seated ? " seated" : npc.working() ? " working" : " walking");
            if (arriving ? seated : !npc.isPassenger() && npc.working()
                    && town.offset(job.shop()).closerToCenterThan(npc.position(), 1.8)) count++;
        }
        residents = report.toString();
        LOGGER.info("TEA_AUDIT {}", residents);
        require(level.getGameTime() < (arriving ? 7200 : 10200), "Missed shift: " + residents);
        ready = locals.size() == 7 && count == 3;
    }

    private static void capture(String name) {
        pendingCaptureName = name;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END) return;
        String name = pendingCaptureName;
        if (name == null || outputDir == null) return;
        pendingCaptureName = null;
        Minecraft mc = Minecraft.getInstance();
        try (NativeImage img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            Path target = outputDir.resolve(name + ".png");
            img.writeToFile(target);
            LOG.add("CAPTURED " + target.getFileName());
            LOGGER.info("HATTER_VISUAL captured {}", target);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static void runOnServer(java.util.function.Consumer<ServerPlayer> action) {
        IntegratedServer server = fixtureServer;
        ServerPlayer sp = fixturePlayer;
        if (server != null && sp != null) {
            server.execute(() -> action.accept(sp));
        }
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
        LOGGER.info("HATTER_VISUAL stage -> {}", next);
    }

    private static void finish(Minecraft mc) {
        advance(Stage.STOPPED);
        try {
            if (outputDir != null) {
                Files.write(outputDir.resolve("audit_log.txt"), LOG, StandardCharsets.UTF_8);
            }
        } catch (IOException ex) {
            LOGGER.error("Failed writing audit log", ex);
        }
        mc.options.keyUse.setDown(false);
        mc.options.keyRight.setDown(false);
        if (LOG.stream().noneMatch(line -> line.startsWith("FAIL "))) LOGGER.info("HATTER_VISUAL COMPLETE dir={}", outputDir);
        mc.stop();
    }

    private HatterGrappleVisualFixture() {}
}
