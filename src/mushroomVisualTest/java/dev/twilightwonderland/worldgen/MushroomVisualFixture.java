package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.town.Capfolk;
import dev.twilightwonderland.town.TownAddress;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Opt-in screenshots of a naturally generated town, in a disposable world. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class MushroomVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.mushroomVisualTest");
    private record View(String name, double x, double y, double z, float yaw, float pitch) {}
    private static final View[] VIEWS = {
            new View("town", -41, 65, 85, -154, 4),
            new View("clock", 16, 56, 55, 159, -9),
            new View("tea", -3.3, 49.1, 30.7, -153, 16),
            new View("bakery", -14.4, 39, 6.5, 90, -13),
            new View("stairs", -2.4, 3, -5.5, -1, -19),
            new View("hat-shop", 25.8, 57.4, -5.5, -121, 7),
            new View("crown", 39, 129, 62, 148, 30),
            new View("front", 4, 41, 92, 178, -11),
            new View("gate", -2.7, 4.6, 23, -165, -13),
            new View("shelves", 69, 57, -54, 49, 0),
            new View("dovecote", -3, 108, 5.5, -139, 0),
            new View("aisle", 5.4, 47.7, 20, 51, 3),
            new View("baker", -25.9, 38.35, 6.5, 90, 12),
            new View("market", -25.9, 38.35, 6.5, 90, 12),
            new View("guests", .5, 47.85, 34.1, 180, 10),
            new View("tea-party", -4.1, 47.8, 32.35, -126, 11),
            new View("post", 4.8, 47.65, 31.8, 134, 12),
            new View("grower", -23, 74.26, 6.55, 90, 8)
    };
    private static volatile int request, arrived = -1;
    private static volatile Path output;
    private static ServerPlayer player;
    private static BlockPos base;
    private static int ticks;
    private static boolean capture;

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (ENABLED && output != null && event.getEntity() instanceof ServerPlayer p) player = p;
    }

    @SubscribeEvent public static void server(TickEvent.ServerTickEvent event) {
        if (!ENABLED || player == null || event.phase != TickEvent.Phase.END || request <= arrived || request >= VIEWS.length) return;
        var world = player.server.getLevel(WonderlandLevels.KEY);
        if (base == null) {
            var holder = world.registryAccess().registryOrThrow(Registries.STRUCTURE)
                    .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, MushroomTower.ID));
            var located = WonderlandChunkGenerator.in(world).findNearestMapStructure(world, HolderSet.direct(holder),
                    BlockPos.ZERO, 40, false);
            if (located == null) throw new AssertionError("No natural mushroom tower");
            var cp = new ChunkPos(located.getFirst());
            var start = world.getChunk(cp.x, cp.z).getStartForStructure(holder.value());
            base = cp.getMiddleBlockPosition(start.getBoundingBox().minY() + 12);
            com.mojang.logging.LogUtils.getLogger().info("MUSHROOM_VISUAL anchor {}", base);
            player.setGameMode(GameType.SPECTATOR);
            world.setWeatherParameters(12000, 0, false, false);
        }
        var view = VIEWS[request];
        if (view.name.equals("baker")) player.setGameMode(GameType.CREATIVE);
        if (view.name.equals("guests")) {
            player.closeContainer();
            player.setGameMode(GameType.SPECTATOR);
        }
        player.teleportTo(world, base.getX() + view.x, base.getY() + view.y - player.getEyeHeight(),
                base.getZ() + view.z, view.yaw, view.pitch);
        player.setDeltaMovement(Vec3.ZERO);
        if (view.name.equals("market")) {
            var baker = world.getEntitiesOfClass(Capfolk.class, new AABB(player.blockPosition()).inflate(5),
                    npc -> npc.address() == TownAddress.BAKER).stream().findFirst().orElseThrow();
            baker.mobInteract(player, InteractionHand.MAIN_HAND);
        }
        arrived = request;
    }

    @SubscribeEvent public static void client(TickEvent.ClientTickEvent event) throws IOException {
        if (!ENABLED || event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        if (output == null) {
            if (mc.screen instanceof AccessibilityOnboardingScreen) mc.setScreen(new TitleScreen());
            if (!(mc.screen instanceof TitleScreen) || ++ticks < 20) return;
            mc.options.renderDistance().set(12);
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(60);
            mc.options.fov().set(70);
            mc.options.hideGui = true;
            mc.getTutorial().setStep(TutorialSteps.NONE);
            output = Files.createTempDirectory(mc.gameDirectory.toPath().toAbsolutePath().normalize(), "town-");
            new WorldOpenFlows(mc, LevelStorageSource.createDefault(output.resolve("saves"))).createFreshLevel("Six",
                    new LevelSettings("Six", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(),
                            WorldDataConfiguration.DEFAULT), new WorldOptions(424242L, true, false),
                    reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL)
                            .value().createWorldDimensions());
            ticks = 0;
            return;
        }
        if (request == VIEWS.length) { if (++ticks > 10) mc.stop(); return; }
        if (arrived != request || mc.player == null || mc.level == null || !WonderlandLevels.isWonderland(mc.level)) return;
        var view = VIEWS[arrived];
        mc.options.hideGui = !view.name.equals("market");
        mc.player.setYRot(view.yaw);
        mc.player.setXRot(view.pitch);
        mc.player.yRotO = view.yaw;
        mc.player.xRotO = view.pitch;
        if (++ticks == (arrived == 0 ? 260 : 48)) capture = true;
    }

    @SubscribeEvent public static void render(TickEvent.RenderTickEvent event) throws IOException {
        if (!ENABLED || !capture || event.phase != TickEvent.Phase.END) return;
        try (var pixels = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
            pixels.writeToFile(output.resolve(VIEWS[arrived].name + ".png"));
        }
        capture = false;
        ticks = 0;
        request++;
    }
}
