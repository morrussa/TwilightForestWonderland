package dev.twilightwonderland;

import com.google.gson.GsonBuilder;
import dev.twilightwonderland.isolation.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.*;
import java.util.*;

/** Opt-in integrated-client probe. Real client packets, terrain rebuilds and rendered screenshots. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class IsolationClientCompatibilityFixture {
    private static final BlockPos MARKER = new BlockPos(8, 222, 4);
    private static final List<Map<String, Object>> checks = new ArrayList<>();
    private static ServerPlayer observer;
    private static IsolationService service;
    private static ForkLevel privateLevel;
    private static volatile int phase = -1, acknowledged = -1, publicEntity = -1, privateEntity = -1;
    private static volatile String failure;
    private static long started;
    private static volatile boolean moving;

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        observer = player;
        started = System.nanoTime();
        try {
            service = IsolationService.get(player.server);
            scene(service.root, Blocks.GOLD_BLOCK);
            publicEntity = stand(service.root);
            observer.setGameMode(GameType.CREATIVE);
            observer.getAbilities().flying = true;
            observer.onUpdateAbilities();
            observer.teleportTo(service.root, 8.5, 222, -6.5, 0, 8);
            phase = 0;
        } catch (Throwable error) { failure = error.toString(); }
    }
    private static void scene(ServerLevel level, Block marker) {
        for (int x = 0; x <= 16; x++) for (int z = -10; z <= 8; z++) {
            level.setBlock(new BlockPos(x, 219, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
            for (int y = 220; y <= 227; y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 3);
        }
        for (int x = 4; x <= 12; x++) for (int y = 220; y <= 225; y++)
            level.setBlock(new BlockPos(x, y, 4), marker.defaultBlockState(), 3);
        level.setBlock(new BlockPos(3, 220, 2), Blocks.GLOWSTONE.defaultBlockState(), 3);
    }
    private static int stand(ServerLevel level) {
        ArmorStand stand = EntityType.ARMOR_STAND.create(level);
        stand.moveTo(11.5, 220, 1.5, 0, 0);
        level.addFreshEntity(stand);
        return stand.getId();
    }
    @SubscribeEvent public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || observer == null || failure != null || phase < 0 || phase >= 5) return;
        if (System.nanoTime() - started > 120_000_000_000L) { failure = "Timed out waiting for real client phase " + phase; return; }
        try {
            if (moving) {
                boolean arrived = phase % 2 == 0 ? observer.serverLevel() == privateLevel : observer.serverLevel() == service.root;
                if (arrived) {
                    observer.getAbilities().flying = true;
                    observer.onUpdateAbilities();
                    observer.connection.teleport(8.5, 222, -6.5, 0, 8);
                    phase++;
                    moving = false;
                }
                return;
            }
            if (acknowledged != phase) return;
            if (phase == 4) { phase = 5; return; }
            if (phase % 2 == 0) {
                Set<ForkLevel> before = new HashSet<>(IsolationService.levels(observer.server));
                // Permit the explicit diagnostic transfer even if fixture terrain setup created slow tick samples.
                double admission = dev.twilightwonderland.config.WonderlandConfig.ISOLATION_ADMISSION_MS.get();
                dev.twilightwonderland.config.WonderlandConfig.ISOLATION_ADMISSION_MS.set(1000d);
                boolean accepted;
                try { accepted = service.enter(observer, true); }
                finally { dev.twilightwonderland.config.WonderlandConfig.ISOLATION_ADMISSION_MS.set(admission); }
                if (!accepted) throw new IllegalStateException("Fixture fork was not accepted");
                privateLevel = IsolationService.levels(observer.server).stream().filter(level -> !before.contains(level)).findFirst().orElseThrow();
                scene(privateLevel, Blocks.EMERALD_BLOCK);
                privateEntity = stand(privateLevel);
            } else if (!service.leave(observer)) throw new IllegalStateException("Fixture return was not accepted");
            moving = true;
        } catch (Throwable error) { failure = error.toString(); }
    }

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
    public static final class Client {
        private static net.minecraft.client.multiplayer.ClientLevel previous;
        private static int stable, lastPhase = -1;
        private static boolean screenshotPending, finished;
        @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END || finished) return;
            Minecraft mc = Minecraft.getInstance();
            mc.options.pauseOnLostFocus = false;
            mc.options.renderDistance().set(6);
            mc.options.guiScale().set(2);
            if (failure != null || phase == 5) { finish(mc); return; }
            int current = phase;
            if (current < 0 || mc.level == null || mc.player == null || moving || acknowledged == current) return;
            if (lastPhase != current) { stable = 0; screenshotPending = false; lastPhase = current; }
            boolean isolated = current % 2 == 1;
            Block expected = isolated ? Blocks.EMERALD_BLOCK : Blocks.GOLD_BLOCK;
            int expectedEntity = isolated ? privateEntity : publicEntity;
            int forbiddenEntity = isolated ? publicEntity : privateEntity;
            boolean matches = WonderlandLevels.isWonderland(mc.level) && mc.level.getBlockState(MARKER).is(expected)
                    && mc.level.getEntity(expectedEntity) != null
                    && (forbiddenEntity < 0 || mc.level.getEntity(forbiddenEntity) == null)
                    && (current == 0 || mc.level != previous);
            if (!matches) { stable = 0; return; }
            if (++stable < 40 || screenshotPending) return;
            screenshotPending = true;
            String image = String.format(Locale.ROOT, "isolation-compat-%02d.png", current);
            checks.add(Map.of("phase", current, "terrain", isolated ? "emerald" : "gold",
                    "newClientLevel", current == 0 || mc.level != previous, "entityIsolation", true, "screenshot", image));
            previous = mc.level;
            Screenshot.grab(mc.gameDirectory, image, mc.getMainRenderTarget(), message -> {
                System.out.println("ISOLATION_COMPAT captured " + image);
                acknowledged = current;
            });
        }
        private static void finish(Minecraft mc) {
            finished = true;
            Map<String, Object> report = new LinkedHashMap<>();
            report.put("profile", System.getProperty("wonderland.compatProfile"));
            report.put("passed", failure == null && checks.size() == 5);
            report.put("failure", failure);
            report.put("phases", checks);
            report.put("mods", ModList.get().getMods().stream().map(mod -> Map.of("id", mod.getModId(),
                    "version", mod.getVersion().toString())).toList());
            try {
                Files.writeString(mc.gameDirectory.toPath().resolve("isolation-compat-client.json"),
                        new GsonBuilder().setPrettyPrinting().create().toJson(report));
            } catch (Exception e) { throw new RuntimeException(e); }
            System.out.println("ISOLATION_COMPAT " + report.get("passed") + " " + failure);
            mc.stop();
        }
    }
}
