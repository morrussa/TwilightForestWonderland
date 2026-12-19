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
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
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
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Opt-in real-client visual verification for the complete AWAKEN glove-peel cutscene
 * and every major DealerBoss combat choreography beat (EMERGE, CLAW_COMBO, CLAW_LUNGE,
 * REVOLVER_DRAW, FAN_HAMMER, CARD_FAN, CHIP_TOSS, RELOAD, PHASE_SHIFT, DEVILS_WAGER,
 * STAGGER, PARRY_RECOIL, DEATH).
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class DealerBossVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.dealerBossVisualTest");
    private static final boolean AWAKEN_ONLY = Boolean.getBoolean("wonderland.dealerAwakenOnly");
    private static final long LIMIT = System.nanoTime() + TimeUnit.MINUTES.toNanos(4);
    private static final BlockPos TABLE = new BlockPos(8, 204, 8);

    private record ShotSpec(String label, DealerBossAction action, int phase, int captureTick, boolean killForDeath) {}

    private static final List<ShotSpec> BOSS_SHOTS = List.of(
            new ShotSpec("boss_emerge", DealerBossAction.EMERGE, 1, 7, false),
            new ShotSpec("boss_idle", DealerBossAction.IDLE, 1, 10, false),
            new ShotSpec("boss_claw_combo_hit1", DealerBossAction.CLAW_COMBO, 1, 12, false),
            new ShotSpec("boss_claw_combo_hit2", DealerBossAction.CLAW_COMBO, 1, 28, false),
            new ShotSpec("boss_claw_lunge", DealerBossAction.CLAW_LUNGE, 1, 11, false),
            new ShotSpec("boss_revolver_draw_aim", DealerBossAction.REVOLVER_DRAW, 1, 12, false),
            new ShotSpec("boss_revolver_draw_recoil", DealerBossAction.REVOLVER_DRAW, 1, 16, false),
            new ShotSpec("boss_fan_hammer", DealerBossAction.FAN_HAMMER, 2, 13, false),
            new ShotSpec("boss_card_fan_windup", DealerBossAction.CARD_FAN, 2, 10, false),
            new ShotSpec("boss_card_fan_release", DealerBossAction.CARD_FAN, 2, 16, false),
            new ShotSpec("boss_chip_toss", DealerBossAction.CHIP_TOSS, 1, 16, false),
            new ShotSpec("boss_reload", DealerBossAction.RELOAD, 1, 15, false),
            new ShotSpec("boss_phase_shift", DealerBossAction.PHASE_SHIFT, 2, 31, false),
            new ShotSpec("boss_devils_wager", DealerBossAction.DEVILS_WAGER, 2, 34, false),
            new ShotSpec("boss_stagger", DealerBossAction.STAGGER, 2, 10, false),
            new ShotSpec("boss_parry_recoil", DealerBossAction.PARRY_RECOIL, 1, 5, false),
            new ShotSpec("boss_death_bow", DealerBossAction.DEATH, 2, 30, true)
    );

    private static volatile String world;
    private static volatile IntegratedServer server;
    private static Path output;
    private static int stage = 0; // 0=boot, 1=summon, 2=provoke, 3=awaken, 4=boss showcase, 5=done
    private static int readyTicks;
    private static int awakenTick;
    private static int shotIndex;
    private static int shotTimer;
    private static int frameIndex;
    private static boolean pendingShot;
    private static String pendingShotName;

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!ENABLED || world == null || !(e.getEntity() instanceof ServerPlayer p)
                || !(p.server instanceof IntegratedServer s) || s.isPublished()
                || !world.equals(s.getWorldData().getLevelName()) || !s.isSingleplayerOwner(p.getGameProfile())) return;
        server = s;
        var level = s.getLevel(WonderlandLevels.KEY);
        level.getChunkAt(TABLE);
        // Well-lit gothic arena room (large enough for combat showcase + clear visibility)
        for (int x = -10; x <= 10; ++x) {
            for (int z = -10; z <= 10; ++z) {
                level.setBlock(TABLE.offset(x, -1, z), Blocks.DARK_OAK_PLANKS.defaultBlockState(), 3);
                for (int y = 0; y <= 7; ++y) {
                    boolean wall = y == 7 || Math.abs(x) == 10 || Math.abs(z) == 10;
                    var block = wall ? Blocks.DEEPSLATE_BRICKS : Blocks.AIR;
                    if (wall && y == 3 && ((Math.abs(x) == 5 && Math.abs(z) == 10) || (Math.abs(z) == 5 && Math.abs(x) == 10))) {
                        block = Blocks.SHROOMLIGHT;
                    }
                    if (y == 7 && Math.abs(x) <= 4 && Math.abs(z) <= 4 && (x % 4 == 0) && (z % 4 == 0)) {
                        block = Blocks.SHROOMLIGHT;
                    }
                    level.setBlock(TABLE.offset(x, y, z), block.defaultBlockState(), 3);
                }
            }
        }
        level.setBlock(TABLE, Blocks.CARTOGRAPHY_TABLE.defaultBlockState(), 3);
        for (int i = 0; i < 6; ++i) {
            level.setBlock(InvitationItem.candle(TABLE, Direction.SOUTH, i),
                    Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.LIT, true), 3);
        }
        p.teleportTo(level, 8.5, 204, 6.5, 0, 20);
        p.giveExperienceLevels(4);
        PlayerSen.set(p, 100);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WonderlandItems.INVITATION.get()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent e) throws IOException {
        if (!ENABLED || e.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (System.nanoTime() > LIMIT) {
            throw new IllegalStateException("DealerBoss visual timeout stage=" + stage + " shot=" + shotIndex);
        }
        if (mc.getOverlay() != null) return;

        if (world == null) {
            if (!(mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) return;
            mc.options.pauseOnLostFocus = false;
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
            mc.options.renderDistance().set(4);
            mc.options.simulationDistance().set(5);
            mc.options.enableVsync().set(false);
            mc.getTutorial().setStep(TutorialSteps.NONE);
            Path root = mc.gameDirectory.toPath().resolve("captures_run");
            if (Files.exists(root)) {
                try (var walk = Files.walk(root)) {
                    walk.sorted((a, b) -> b.compareTo(a)).forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored) {} });
                }
            }
            output = Files.createDirectories(root.resolve("captures"));
            Path savesDir = Files.createTempDirectory(mc.gameDirectory.toPath(), "boss-world-");
            world = savesDir.getFileName().toString();
            new WorldOpenFlows(mc, LevelStorageSource.createDefault(savesDir.resolve("saves"))).createFreshLevel(world,
                    new LevelSettings(world, GameType.SURVIVAL, false, Difficulty.NORMAL, false,
                            new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(777115L, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            return;
        }

        if (server == null || mc.getSingleplayerServer() != server || mc.player == null || mc.level == null
                || mc.level.dimension() != WonderlandLevels.KEY || mc.gameMode == null) return;

        if (stage == 0) {
            if (mc.screen == null && mc.player.onGround() && ++readyTicks == 50) {
                mc.gui.getChat().clearMessages(true);
                mc.getToasts().clear();
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atBottomCenterOf(TABLE.above()), Direction.UP, TABLE, false));
                stage = 1;
            }
            return;
        }

        if (stage == 1) {
            if (!DealerScreen.isTableOpen()) return;
            var dealers = mc.level.getEntitiesOfClass(Dealer.class, new AABB(TABLE).inflate(4));
            if (!dealers.isEmpty() && dealers.get(0).scene() == Scene.TERMS) {
                // Click/press strike (or hurt Dealer on server) to trigger AWAKEN!
                server.execute(() -> {
                    var sl = server.getLevel(WonderlandLevels.KEY);
                    var sp = server.getPlayerList().getPlayers().get(0);
                    var sd = sl.getEntitiesOfClass(Dealer.class, new AABB(TABLE).inflate(4));
                    if (!sd.isEmpty()) {
                        sd.get(0).hurt(sp.damageSources().playerAttack(sp), 1.0F);
                    }
                });
                stage = 2;
                awakenTick = 0;
            }
            return;
        }

        if (stage == 2) {
            var dealers = mc.level.getEntitiesOfClass(Dealer.class, new AABB(TABLE).inflate(4));
            if (!dealers.isEmpty() && dealers.get(0).scene() == Scene.AWAKEN) {
                awakenTick++;
                if (AWAKEN_ONLY) {
                    if (awakenTick == 48) queueShot("01_r_approach_t48");
                    if (awakenTick == 51) queueShot("02_r_pinch_t51");
                    if (awakenTick == 56) queueShot("03_r_tug1_t56");
                    if (awakenTick == 61) queueShot("04_r_slide_mid_t61");
                    if (awakenTick == 63) queueShot("05_r_pop_clear_t63");
                    if (awakenTick == 66) queueShot("06_r_claw_splay_flick_t66");
                    if (awakenTick == 70) queueShot("07_r_dropped_l_approach_t70");
                    if (awakenTick == 74) queueShot("08_l_claw_pinch_t74");
                    if (awakenTick == 78) queueShot("09_l_tug1_t78");
                    if (awakenTick == 82) queueShot("10_l_slide_mid_t82");
                    if (awakenTick == 85) queueShot("11_l_pop_clear_t85");
                    if (awakenTick == 87) queueShot("12_l_claw_splay_flick_t87");
                    if (awakenTick == 96) queueShot("13_table_plant_whisper_t96");
                } else {
                    if (awakenTick == 15) queueShot("01_awaken_slump");
                    if (awakenTick == 60) queueShot("02_awaken_peel_right_glove");
                    if (awakenTick == 82) queueShot("03_awaken_peel_left_glove");
                    if (awakenTick == 104) queueShot("04_awaken_whisper_line");
                    if (awakenTick == 122) queueShot("05_awaken_stand_curtain");
                }
            }
            var bosses = mc.level.getEntitiesOfClass(DealerBoss.class, new AABB(TABLE).inflate(8));
            if (!bosses.isEmpty()) {
                if (AWAKEN_ONLY) {
                    LogUtils.getLogger().info("DEALER_AWAKEN_VISUAL PASS frames={} dir={}", frameIndex, output);
                    stage = 4;
                    mc.stop();
                    return;
                }
                stage = 3;
                shotIndex = 0;
                shotTimer = 0;
                // Position player at clean 5.8-block studio framing in front of boss, invulnerable for showcase
                server.execute(() -> {
                    var sl = server.getLevel(WonderlandLevels.KEY);
                    var sp = server.getPlayerList().getPlayers().get(0);
                    sp.setInvulnerable(true);
                    sl.setBlock(TABLE, Blocks.AIR.defaultBlockState(), 3);
                    for (int i = 0; i < 6; ++i) {
                        sl.setBlock(InvitationItem.candle(TABLE, Direction.SOUTH, i), Blocks.AIR.defaultBlockState(), 3);
                    }
                    var sb = sl.getEntitiesOfClass(DealerBoss.class, new AABB(TABLE).inflate(8));
                    if (!sb.isEmpty()) {
                        DealerBoss b = sb.get(0);
                        b.moveTo(8.5, 204.0, 10.2, 180.0F, 0.0F);
                        b.yBodyRot = 180.0F;
                        b.yHeadRot = 180.0F;
                        b.setDeltaMovement(Vec3.ZERO);
                    }
                    sp.teleportTo(sl, 8.5, 204.0, 4.6, 0.0F, 8.0F);
                });
            }
            return;
        }

        if (stage == 3) {
            if (shotIndex >= BOSS_SHOTS.size()) {
                LogUtils.getLogger().info("DEALER_BOSS_VISUAL PASS frames={} dir={}", frameIndex, output);
                stage = 4;
                mc.stop();
                return;
            }
            ShotSpec spec = BOSS_SHOTS.get(shotIndex);
            if (shotTimer == 0) {
                server.execute(() -> {
                    var sl = server.getLevel(WonderlandLevels.KEY);
                    var sp = server.getPlayerList().getPlayers().get(0);
                    var sb = sl.getEntitiesOfClass(DealerBoss.class, new AABB(TABLE).inflate(16));
                    if (sb.isEmpty()) return;
                    DealerBoss b = sb.get(0);
                    // Clear leftover projectiles/chips from prior shots so each beat is crystal clear
                    for (var old : sl.getEntitiesOfClass(DealerCardProjectile.class, new AABB(TABLE).inflate(20))) old.discard();
                    for (var old : sl.getEntitiesOfClass(DealerBulletProjectile.class, new AABB(TABLE).inflate(20))) old.discard();
                    for (var old : sl.getEntitiesOfClass(DealerChipEntity.class, new AABB(TABLE).inflate(20))) old.discard();
                    b.moveTo(8.5, 204.0, 10.2, 180.0F, 0.0F);
                    b.yBodyRot = 180.0F;
                    b.yHeadRot = 180.0F;
                    b.setDeltaMovement(Vec3.ZERO);
                    b.setTarget(sp);
                    b.combat().forcePhase(spec.phase);
                    b.combat().resetDecisionCooldown(999);
                    sp.teleportTo(sl, 8.5, 204.0, spec.action == DealerBossAction.CLAW_LUNGE ? 3.2 : 4.6, 0.0F, 7.0F);
                    if (spec.killForDeath) {
                        b.setHealth(1.0F);
                        b.hurt(sp.damageSources().genericKill(), 1000.0F);
                    } else if (spec.action == DealerBossAction.IDLE) {
                        b.combat().startAction(DealerBossAction.IDLE);
                    } else {
                        b.combat().startAction(spec.action);
                    }
                });
            }
            shotTimer++;
            if (shotTimer == spec.captureTick + 2) {
                queueShot("%02d_%s".formatted(frameIndex + 1, spec.label));
            }
            if (shotTimer >= spec.captureTick + 5) {
                shotIndex++;
                shotTimer = 0;
            }
        }
    }

    private static void queueShot(String name) {
        pendingShot = true;
        pendingShotName = name;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(TickEvent.RenderTickEvent e) throws IOException {
        if (!ENABLED || e.phase != TickEvent.Phase.END || !pendingShot) return;
        pendingShot = false;
        var mc = Minecraft.getInstance();
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(output.resolve(pendingShotName + ".png"));
            frameIndex++;
        }
    }
}
