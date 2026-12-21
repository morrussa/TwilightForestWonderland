package dev.twilightwonderland.morrow;

import com.mojang.logging.LogUtils;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.item.WonderlandItems;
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
import net.minecraft.world.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Only compiled for -PmorrowVisualTest. Exercise the real key route before framing the generated streets. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class MorrowVisualFixture {
    private static final boolean ENABLED = Boolean.getBoolean("wonderland.morrowVisualTest");
    private record View(String name, double x, double eye, double z, float yaw, float pitch, int waitTicks) {}
    private static final View[] VIEWS = {
            new View("street", .5, 161.62, 3, 180, -15, 135),
            new View("home", -7.1, 161.62, -8.1, 127, 9, 33),
            new View("bridge", 0.5, 162, -49, 180, -28, 65),
            new View("belfry", 2.6, 165, -119, 166, -61, 52),
            new View("dial", 43, 246, -56, 149, 2, 66),
            new View("court", 116, 169, 17, -144, 21, 82),
            new View("office", 1, 164, 142, 178, -13, 80),
            new View("swings", -137.2, 161.66, 17.7, 18, -10, 80),
            new View("lookout", -138.5, 171.62, 31.8, -4, 15, 75),
            new View("city", -53, 199, 23, -140, 13, 95),
            new View("west_walk", -4, 166, 2, 91, 19, 50),
            new View("blue_line", 9, 169, -207, 175, -4, 95),
            new View("bell_stop", 26, 189, -286, 146, 6, 100),
            new View("gate_stop", -271, 161, -14, 75, 6, 95),
            new View("chalk", 292, 193, -27, -63, 28, 130),
            new View("ashwood", -5, 166, 321, -26, -7, 115),
            new View("lost_office", 18.5, 173, 41.5, 156, 12, 155),
            new View("lost_office_back", .5, 168, -32, 0, 4, 45),
            new View("lost_office_hall", .5, 162, 6.5, 180, -11, 36),
            new View("key", .5, 161.62, -20, 180, 6, 34),
            new View("glass_sword", .5, 161.62, -20, 180, 6, 25),
            new View("fortification_scepter", .5, 161.62, -20, 180, 6, 25),
            new View("lifedrain_scepter", .5, 161.62, -20, 180, 6, 25),
            new View("portrait", .5, 161.62, -20, 180, 6, 88),
    };
    private static final int FIRST_HELD = VIEWS.length - 5;
    private static volatile int request = -1, arrived = -1;
    private static ServerPlayer visitor;
    private static int serverAge;
    private static Path output;
    private static int ticks;
    private static boolean capture;
    private static String image;

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!ENABLED || output == null || !(event.getEntity() instanceof ServerPlayer p)) return;
        visitor = p;
    }

    @SubscribeEvent
    public static void server(TickEvent.ServerTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || visitor == null) return;
        var p = visitor;
        if (++serverAge == 25) {
            var forest = p.server.getLevel(WonderlandLevels.KEY);
            int y = forest.getMaxBuildHeight() - 2;
            for (int x = 2; x <= 6; x++) for (int z = 2; z <= 6; z++)
                forest.setBlockAndUpdate(new BlockPos(x, y - 1, z), Blocks.BIRCH_PLANKS.defaultBlockState());
            p.teleportTo(forest, 4.5, y, 4.5, 180, 0);
            SevenCursesWatch.tryForceEquip(p, WonderlandItems.RABBIT_CHARM.get().getDefaultInstance());
            var rec = CompanionVessel.record(p);
            rec.setBond(39);
            CompanionVessel.commitChanges(p);
            if (rec.morrowKeyGranted()) throw new AssertionError("Key before tier II");
            rec.addBond(1);
            CompanionVessel.commitChanges(p);
            int slot = p.getInventory().findSlotMatchingItem(WonderlandItems.MORROW_KEY.get().getDefaultInstance());
            if (slot < 0 || !rec.morrowKeyGranted()) throw new AssertionError("Missing tier II gift");
            var selected = p.getMainHandItem();
            p.setItemInHand(InteractionHand.MAIN_HAND, p.getInventory().getItem(slot));
            p.getInventory().setItem(slot, selected);
        }
        if (serverAge == 80) {
            if (!WonderlandLevels.isWonderland(p.level())) throw new AssertionError("Height alone triggered travel");
            var result = p.getMainHandItem().use(p.level(), p, InteractionHand.MAIN_HAND);
            if (!result.getResult().consumesAction() || !Morrow.in(p.level())
                    || !p.getMainHandItem().is(WonderlandItems.MORROW_KEY.get())) throw new AssertionError("Key transfer failed");
            LogUtils.getLogger().info("MORROW_VISUAL tier 39 -> 40, no auto travel, right click and retained key OK");
            request = 0;
        }
        if (request <= arrived || request < 0 || request >= VIEWS.length) return;
        var view = VIEWS[request];
        boolean draw = view.name.equals("portrait");
        boolean held = request >= FIRST_HELD;
        p.setGameMode(held ? GameType.CREATIVE : GameType.SPECTATOR);
        int dx = 0, dz = 0;
        if (view.name.startsWith("lost_office")) {
            var world = p.serverLevel();
            var holder = world.registryAccess().registryOrThrow(Registries.STRUCTURE)
                    .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, LostTimeOffice.ID));
            var hit = world.getChunkSource().getGenerator().findNearestMapStructure(
                    world, HolderSet.direct(holder), MorrowTravel.SPAWN, 12, false);
            if (hit == null) throw new AssertionError("Missing lost office");
            var chunk = new ChunkPos(hit.getFirst());
            dx = chunk.getMiddleBlockX();
            dz = chunk.getMiddleBlockZ();
            LogUtils.getLogger().info("MORROW_VISUAL office centre {}, {}", dx, dz);
        }
        p.teleportTo(p.serverLevel(), dx + view.x, view.eye - p.getEyeHeight(), dz + view.z, view.yaw, view.pitch);
        p.setDeltaMovement(Vec3.ZERO);
        if (held) {
            var item = switch (view.name) {
                case "key" -> WonderlandItems.MORROW_KEY.get();
                case "portrait" -> WonderlandItems.PAINTER_CHARCOAL.get();
                default -> net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID,
                                "altered_" + view.name));
            };
            p.setItemInHand(InteractionHand.MAIN_HAND, item.getDefaultInstance());
            p.getAbilities().flying = false;
            p.onUpdateAbilities();
        }
        if (draw) {
            p.setAbsorptionAmount(20);
            var target = EntityType.IRON_GOLEM.create(p.serverLevel());
            target.setNoAi(true);
            target.moveTo(.5, 160, -26.5, 0, 0);
            p.serverLevel().addFreshEntity(target);
        }
        arrived = request;
    }

    @SubscribeEvent
    public static void client(TickEvent.ClientTickEvent event) throws IOException {
        if (!ENABLED || event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        if (output == null) {
            if (mc.screen instanceof AccessibilityOnboardingScreen) mc.setScreen(new TitleScreen());
            if (!(mc.screen instanceof TitleScreen) || ++ticks < 20) return;
            mc.options.renderDistance().set(12);
            mc.options.fov().set(70);
            mc.options.framerateLimit().set(60);
            mc.options.enableVsync().set(false);
            mc.options.hideGui = true;
            mc.getTutorial().setStep(TutorialSteps.NONE);
            Path root = mc.gameDirectory.toPath().toAbsolutePath().normalize();
            output = Files.createTempDirectory(root, "morrow-");
            var saves = LevelStorageSource.createDefault(output.resolve("saves"));
            new WorldOpenFlows(mc, saves).createFreshLevel("Morrow",
                    new LevelSettings("Morrow", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(424242L, true, false), reg -> reg.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions());
            ticks = 0;
            return;
        }
        if (request >= VIEWS.length) { if (++ticks >= 15) mc.stop(); return; }
        if (arrived < 0 || arrived != request || mc.player == null || mc.level == null || !Morrow.in(mc.level)) return;
        var view = VIEWS[arrived];
        mc.options.hideGui = arrived < FIRST_HELD;
        mc.player.setYRot(view.yaw); mc.player.setXRot(view.pitch);
        mc.player.yRotO = view.yaw; mc.player.xRotO = view.pitch;
        int t = ++ticks - view.waitTicks;
        if (view.name.equals("portrait")) {
            if (t == -40) {
                mc.options.hideGui = false;
                mc.options.keyUse.setDown(true);
                mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            }
            if (t == -26 || t == -8) shot(t == -26 ? "gesture" : "grip");
            if (t == -3) mc.options.keyUse.setDown(false);
        }
        if (t == 0) shot(view.name);
        if (t >= 6 && !capture) { ticks = 0; request++; }
    }

    private static void shot(String name) { image = name; capture = true; }

    @SubscribeEvent
    public static void render(TickEvent.RenderTickEvent event) throws IOException {
        if (!ENABLED || !capture || event.phase != TickEvent.Phase.END) return;
        capture = false;
        try (var pixels = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
            pixels.writeToFile(output.resolve(image + ".png"));
            LogUtils.getLogger().info("MORROW_VISUAL {} {}", output, image);
        }
    }
}
