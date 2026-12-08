package dev.twilightwonderland;

import com.mojang.blaze3d.platform.NativeImage;
import dev.twilightwonderland.client.guillotine.GuillotineCinematicClient;
import dev.twilightwonderland.guillotine.GuillotineStructure;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.portal.GuillotineReturn;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.world.components.structures.finalcastle.FinalCastleBossGazeboComponent;
import twilightforest.world.components.structures.finalcastle.FinalCastleMainComponent;
import twilightforest.world.registration.TFGenerationSettings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Isolated, opt-in visual capture fixture for inspecting the Final Castle sanctum,
 * 5-block gothic guillotine model/animations, and full first-person cinematic sequence.
 * Never compiled into a normal release build.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class GuillotineVisualFixture {
    private static final String TAG = System.getProperty("wonderland.guillotineCaptureTag", "pass1");

    private static volatile boolean serverReady = false;
    private static volatile BlockPos guillotineCore = null;
    private static volatile ServerPlayer observer = null;
    private static volatile int requestedPose = -1;
    private static volatile boolean triggerInteractRequested = false;

    private record CameraPose(String file, double dx, double dy, double dz, float yaw, float pitch, boolean hideHud) {}

    // Core is at start.offset(10, 0, 10) facing NORTH (-Z is entrance at z=0, +Z is back)
    private static final List<CameraPose> STATIC_POSES = List.of(
            // 1. Entrance archway looking down crimson carpet toward towering guillotine
            new CameraPose("shot_01_entrance.png", 0.0, 0.2, -10.8, 0.0F, -2.0F, true),
            // 2. 3/4 hero close-up of the gothic guillotine (wood, iron, velvet bench, clock, blade)
            new CameraPose("shot_02_hero_3q.png", 2.9, 0.7, -3.4, 40.0F, -10.0F, true),
            // 3. Rear-side 3/4 showing kneeling bench, lunette cavity, wicker basket & lectern
            new CameraPose("shot_03_side_rear.png", -3.2, 0.5, 2.2, -124.0F, -6.0F, true),
            // 4. Low dramatic upward angle showing crown, 00:00 clock face, pulley, rope & razor blade
            new CameraPose("shot_04_crown_up.png", 0.85, 0.1, -2.4, 18.0F, -38.0F, true),
            // 5. Standing on crimson carpet in front of guillotine, ready to interact (start of cinematic)
            new CameraPose("shot_05_pre_interact.png", 0.0, 0.0, -3.3, 0.0F, -8.0F, false)
    );

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ServerLevel overworld = player.server.getLevel(Level.OVERWORLD);
        ServerLevel forest = player.server.getLevel(TFGenerationSettings.DIMENSION_KEY);
        if (overworld == null || forest == null) return;

        // Stable lighting & weather in both dimensions
        overworld.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
        overworld.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, player.server);
        overworld.setDayTime(1200L); // Crisp bright morning for Overworld wake-up contrast
        overworld.setWeatherParameters(6000, 0, false, false);

        forest.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
        forest.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, player.server);
        forest.setWeatherParameters(6000, 0, false, false);

        // Clean sunlit Overworld wake-up terrace
        BlockPos landing = new BlockPos(0, 120, 0);
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) {
                overworld.setBlock(new BlockPos(x, 119, z),
                        ((x + z) & 1) == 0 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.MOSS_BLOCK.defaultBlockState(), 2);
                for (int y = 120; y <= 130; y++) {
                    overworld.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
        overworld.setBlock(new BlockPos(-3, 120, 4), Blocks.OAK_LEAVES.defaultBlockState(), 2);
        overworld.setBlock(new BlockPos(3, 120, 5), Blocks.POPPY.defaultBlockState(), 2);
        overworld.setBlock(new BlockPos(-2, 120, 5), Blocks.DANDELION.defaultBlockState(), 2);

        // Generate the real Final Castle Boss Gazebo + Wonderland Gothic Guillotine Sanctum in Twilight Forest
        BlockPos start = new BlockPos(128, 150, 128);
        FinalCastleMainComponent keep = new FinalCastleMainComponent(0, start.getX(), 0, start.getZ());
        FinalCastleBossGazeboComponent gazebo = new FinalCastleBossGazeboComponent(1, keep, 0, 0, 0);
        BoundingBox old = gazebo.getBoundingBox();
        gazebo.move(start.getX() - old.minX(), start.getY() - old.minY(), start.getZ() - old.minZ());
        gazebo.addChildren(keep, new StructurePiecesBuilder(), RandomSource.create(0));
        BoundingBox box = gazebo.getBoundingBox();
        for (BlockPos pos : BlockPos.betweenClosed(start.offset(-2, -1, -4), start.offset(22, 14, 22))) {
            forest.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        }
        // Build white castle-brick floor beneath & approach terrace outside entrance
        for (int x = box.minX() - 2; x <= box.maxX() + 2; x++) {
            for (int z = box.minZ() - 4; z <= box.maxZ() + 2; z++) {
                forest.setBlock(new BlockPos(x, box.minY() - 1, z), Blocks.QUARTZ_BRICKS.defaultBlockState(), 2);
            }
        }
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                var clip = new BoundingBox(cx * 16, forest.getMinBuildHeight(), cz * 16,
                        cx * 16 + 15, forest.getMaxBuildHeight() - 1, cz * 16 + 15);
                gazebo.postProcess(forest, forest.structureManager(), forest.getChunkSource().getGenerator(),
                        RandomSource.create(0), clip, new ChunkPos(cx, cz), start);
            }
        }

        BlockPos core = start.offset(10, 0, 10);
        guillotineCore = core;

        // Reset first-time guillotine & apron flags so every capture exercises the authentic first-time sequence
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        data.putBoolean(GuillotineReturn.FIRST_USE_KEY, false);
        data.putInt("aliceArmorRewards", data.getInt("aliceArmorRewards") & ~4);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, data);

        player.getInventory().clearContent();
        player.setRespawnPosition(Level.OVERWORLD, landing, 0.0F, true, false);
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();

        CameraPose first = STATIC_POSES.get(0);
        player.teleportTo(forest, core.getX() + 0.5 + first.dx(), core.getY() + first.dy(), core.getZ() + 0.5 + first.dz(),
                first.yaw(), first.pitch());

        observer = player;
        serverReady = true;
        System.out.println("GUILLOTINE_VISUAL server ready tag=" + TAG + " core=" + core
                + " complete=" + GuillotineStructure.isComplete(forest, core));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || observer == null || observer.isRemoved() || guillotineCore == null) return;
        int poseIdx = requestedPose;
        if (poseIdx >= 0 && poseIdx < STATIC_POSES.size()) {
            requestedPose = -1;
            CameraPose pose = STATIC_POSES.get(poseIdx);
            ServerLevel forest = observer.server.getLevel(TFGenerationSettings.DIMENSION_KEY);
            if (forest != null) {
                boolean isLast = (poseIdx == STATIC_POSES.size() - 1);
                observer.getAbilities().flying = !isLast;
                observer.onUpdateAbilities();
                observer.teleportTo(forest,
                        guillotineCore.getX() + 0.5 + pose.dx(),
                        guillotineCore.getY() + pose.dy(),
                        guillotineCore.getZ() + 0.5 + pose.dz(),
                        pose.yaw(), pose.pitch());
                observer.setDeltaMovement(0, 0, 0);
            }
        }
        if (triggerInteractRequested) {
            triggerInteractRequested = false;
            ServerLevel forest = observer.server.getLevel(TFGenerationSettings.DIMENSION_KEY);
            if (forest != null && observer.serverLevel() == forest) {
                var result = GuillotineStructure.interact(forest, guillotineCore, observer, InteractionHand.MAIN_HAND);
                System.out.println("GUILLOTINE_VISUAL interact result=" + result
                        + " inSequence=" + GuillotineReturn.isInSequence(observer));
            }
        }
    }

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
    public static final class Client {
        private enum Stage {
            WAIT_LOAD,
            STATIC_SHOTS,
            CINEMATIC_PRE,
            CINEMATIC_RECORD,
            WAIT_SAVE,
            DONE
        }

        private static final ExecutorService IO_POOL = Executors.newFixedThreadPool(4);
        private static final List<CompletableFuture<Void>> PENDING_WRITES = new ArrayList<>();

        private static Stage stage = Stage.WAIT_LOAD;
        private static int stageTicks = 0;
        private static int poseIndex = 0;
        private static int frameIndex = 0;
        private static int postCinematicTicks = 0;
        private static boolean sawOverworld = false;
        private static Path pendingCapturePath = null;
        private static boolean pendingCaptureArmed = false;

        private static Path outputRoot(Minecraft mc) {
            return mc.gameDirectory.toPath().resolve("screenshots").resolve("guillotine_" + TAG);
        }

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            mc.options.pauseOnLostFocus = false;
            LocalPlayer player = mc.player;
            if (!serverReady || mc.level == null || player == null) return;

            mc.options.guiScale().set(2);
            mc.options.renderDistance().set(8);
            mc.options.fov().set(70);

            stageTicks++;
            switch (stage) {
                case WAIT_LOAD -> {
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    mc.options.hideGui = true;
                    if (stageTicks >= 70) {
                        stage = Stage.STATIC_SHOTS;
                        stageTicks = 0;
                        poseIndex = 0;
                        requestedPose = 0;
                    }
                }
                case STATIC_SHOTS -> {
                    CameraPose pose = STATIC_POSES.get(poseIndex);
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    mc.options.hideGui = pose.hideHud();
                    player.setYRot(pose.yaw());
                    player.setXRot(pose.pitch());
                    player.yRotO = pose.yaw();
                    player.xRotO = pose.pitch();
                    if (stageTicks == 22) {
                        queueCapture(outputRoot(mc).resolve(pose.file()));
                    } else if (stageTicks >= 28) {
                        poseIndex++;
                        stageTicks = 0;
                        if (poseIndex < STATIC_POSES.size()) {
                            requestedPose = poseIndex;
                        } else {
                            stage = Stage.CINEMATIC_PRE;
                            mc.options.hideGui = false;
                            System.out.println("GUILLOTINE_VISUAL static shots complete, starting cinematic recording");
                        }
                    }
                }
                case CINEMATIC_PRE -> {
                    // Record 5 pre-interaction frames, then trigger real server interaction
                    frameIndex++;
                    queueCapture(outputRoot(mc).resolve("frames").resolve(String.format("frame_%04d.png", frameIndex)));
                    if (stageTicks == 5) {
                        triggerInteractRequested = true;
                        stage = Stage.CINEMATIC_RECORD;
                        stageTicks = 0;
                    }
                }
                case CINEMATIC_RECORD -> {
                    frameIndex++;
                    queueCapture(outputRoot(mc).resolve("frames").resolve(String.format("frame_%04d.png", frameIndex)));
                    boolean inOverworld = mc.level.dimension().equals(Level.OVERWORLD);
                    if (inOverworld && !sawOverworld) {
                        sawOverworld = true;
                        int apronCount = player.getInventory().countItem(WonderlandItems.ALICE_DRESS.get());
                        System.out.println("GUILLOTINE_VISUAL entered Overworld at frame=" + frameIndex
                                + " tick=" + stageTicks + " apronCount=" + apronCount
                                + " cinematicActive=" + GuillotineCinematicClient.isActive()
                                + " screen=" + (mc.screen == null ? "null" : mc.screen.getClass().getSimpleName()));
                    }
                    if (sawOverworld && !GuillotineCinematicClient.isActive()) {
                        postCinematicTicks++;
                        if (postCinematicTicks == 15) {
                            int apronCount = player.getInventory().countItem(WonderlandItems.ALICE_DRESS.get());
                            System.out.println("GUILLOTINE_VISUAL post-wakeup apronCount=" + apronCount);
                        }
                        if (postCinematicTicks >= 30) {
                            stage = Stage.WAIT_SAVE;
                            stageTicks = 0;
                            System.out.println("GUILLOTINE_VISUAL finished recording totalFrames=" + frameIndex);
                        }
                    } else if (stageTicks > 260) {
                        // Safety cutoff
                        stage = Stage.WAIT_SAVE;
                        stageTicks = 0;
                        System.out.println("GUILLOTINE_VISUAL timeout cutoff totalFrames=" + frameIndex);
                    }
                }
                case WAIT_SAVE -> {
                    boolean allDone = PENDING_WRITES.stream().allMatch(CompletableFuture::isDone);
                    if (allDone || stageTicks >= 120) {
                        IO_POOL.shutdown();
                        stage = Stage.DONE;
                        stageTicks = 0;
                        System.out.println("GUILLOTINE_VISUAL all writes flushed, stopping client");
                    }
                }
                case DONE -> {
                    if (stageTicks >= 10) {
                        mc.stop();
                    }
                }
            }
        }

        private static void queueCapture(Path path) {
            pendingCapturePath = path;
            pendingCaptureArmed = true;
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
                    System.err.println("GUILLOTINE_VISUAL failed to write " + target + ": " + e);
                } finally {
                    image.close();
                }
            }, IO_POOL));
        }
    }
}
