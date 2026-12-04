package dev.twilightwonderland;

import com.google.gson.Gson;
import dev.twilightwonderland.combat.naga.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.entity.boss.Naga;
import twilightforest.init.TFEntities;
import java.util.*;
import java.nio.file.Files;

/** Disposable, opt-in arena. Not compiled into the normal mod. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class NagaRebuildVisualFixture {
    private static final String RUN = Long.toString(System.currentTimeMillis());
    private static volatile int tick;
    private static Naga naga;
    private static Cow target;
    private static ServerPlayer observer;
    private static final List<Object> serverFrames = new ArrayList<>();
    private static volatile List<Object> completedServerFrames = List.of();
    private static NagaCombat combat() { return ((NagaAccess) naga).twilightWonderland$combat(); }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        observer = player;
        var level = player.serverLevel();
        for (var old : level.getEntitiesOfClass(Naga.class, new AABB(40, 60, 30, 175, 112, 190))) old.discard();
        for (var old : level.getEntitiesOfClass(Cow.class, new AABB(40, 60, 30, 175, 112, 190))) if (old.isNoAi()) old.discard();
        level.setDayTime(6000); level.setWeatherParameters(0, 100000, false, false);
        for (int x = 50; x <= 160; x++) for (int z = 40; z <= 180; z++) {
            level.setBlock(new BlockPos(x, 64, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
            for (int y = 65; y <= 84; y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        }
        player.setGameMode(GameType.CREATIVE);
        naga = TFEntities.NAGA.get().create(level);
        naga.setNoAi(true); naga.moveTo(100, 65, 110, 0, 0); level.addFreshEntity(naga);
        target = EntityType.COW.create(level); target.setNoAi(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000); target.setHealth(1000);
        target.moveTo(100, 65, 114.5, 0, 0); level.addFreshEntity(target); naga.setTarget(target);
        camera(new Vec3(132, 84, 143), new Vec3(100, 69, 99));
        System.out.println("NAGA_REBUILD_RUN=" + RUN);
    }
    private static void camera(Vec3 eye, Vec3 point) {
        Vec3 delta = point.subtract(eye);
        observer.teleportTo(observer.serverLevel(), eye.x, eye.y - observer.getEyeHeight(), eye.z,
                (float) Math.toDegrees(Math.atan2(-delta.x, delta.z)),
                (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
        observer.getAbilities().flying = true; observer.onUpdateAbilities();
    }
    private static void frameBody() {
        if (!combat().hasPose()) return;
        AABB bounds = new AABB(naga.position(), naga.position());
        for (var part : combat().poses()) bounds = bounds.minmax(new AABB(part.center(), part.center()));
        bounds = bounds.minmax(target.getBoundingBox());
        Vec3 center = bounds.getCenter();
        double radius = Math.max(14, Math.max(bounds.getXsize(), bounds.getZsize()) * .5 + 5);
        camera(center.add(radius * 1.8, radius * 1.25 + 4, radius * 2.0), center);
    }
    private static void begin(NagaAction action) {
        System.out.println("NAGA_REBUILD_START " + action + " accepted=" + combat().start(action));
    }
    @SubscribeEvent public static void server(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || naga == null || observer == null || tick >= 1036) return;
        tick++;
        if (tick == 60) begin(NagaAction.BITE);
        if (tick == 145) begin(NagaAction.TAIL);
        if (tick == 240) begin(NagaAction.SCATTER);
        if (tick == 325) begin(NagaAction.RESONATE);
        if (tick == 415) { target.setPos(naga.position().add(0, 0, 10)); begin(NagaAction.CHARGE); }
        if (tick == 525) {
            target.setPos(naga.position().add(0, 0, 24)); naga.setNoAi(false);
            camera(new Vec3(135, 85, 162), new Vec3(100, 69, 118));
        }
        if (tick == 770) target.setPos(naga.position().add(-12, 0, 14));
        if (tick == 1000) { naga.setNoAi(true); combat().cancel(); }
        var c = combat();
        if (tick == 25 || tick == 530 || tick == 775) frameBody();
        if (tick % 2 == 0 && c.hasPose()) {
            List<double[]> parts = c.poses().stream().map(p -> new double[]{p.center().x, p.center().y, p.center().z, p.yaw(), p.pitch()}).toList();
            serverFrames.add(Map.of("run", RUN, "tick", tick, "action", c.action().name(), "age", c.age(),
                    "phase", c.recovering() ? "interrupted" : c.action().phase(c.age()),
                    "root", new double[]{naga.getX(), naga.getY(), naga.getZ()}, "parts", parts,
                    "supported", NagaTerrain.clear(naga, c.poses(), true), "targetHealth", target.getHealth()));
        }
        if (tick % 100 == 0) System.out.println("NAGA_REBUILD tick=" + tick + " action=" + c.action() + " root=" + naga.position() + " hp=" + target.getHealth());
        if (tick == 1036) completedServerFrames = List.copyOf(serverFrames);
    }
    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
    public static final class Client {
        private static int lastShot = -1;
        private static boolean saved;
        private static final List<Object> captures = new ArrayList<>(), frames = new ArrayList<>();
        @SubscribeEvent public static void render(TickEvent.RenderTickEvent event) {
            var mc = Minecraft.getInstance();
            if (event.phase != TickEvent.Phase.END || saved || mc.level == null || naga == null
                    || !(mc.level.getEntity(naga.getId()) instanceof Naga n)) return;
            var c = ((NagaAccess) n).twilightWonderland$combat();
            var parts = c.renderPoses(event.renderTickTime).stream()
                    .map(p -> new double[]{p.center().x, p.center().y, p.center().z, p.yaw(), p.pitch()}).toList();
            if (!parts.isEmpty()) frames.add(Map.of("run", RUN, "tick", tick, "action", c.action().name(),
                    "age", c.renderAge(event.renderTickTime), "parts", parts, "sequence", c.sequence()));
        }
        @SubscribeEvent public static void client(TickEvent.ClientTickEvent event) {
            var mc = Minecraft.getInstance();
            if (event.phase != TickEvent.Phase.END || mc.level == null || mc.player == null || naga == null) return;
            mc.options.hideGui = true; mc.options.pauseOnLostFocus = false;
            mc.options.fov().set(48); mc.options.framerateLimit().set(60);
            int captureTick = tick;
            if (captureTick >= 30 && captureTick <= 1030 && captureTick % 4 == 0 && captureTick != lastShot) {
                lastShot = captureTick;
                String file = "naga-rebuild-" + RUN + "-%04d.png".formatted(captureTick);
                var entity = mc.level.getEntity(naga.getId());
                if (!(entity instanceof Naga n)) return;
                var c = ((NagaAccess) n).twilightWonderland$combat();
                captures.add(Map.of("run", RUN, "tick", captureTick, "file", file, "action", c.action().name(),
                        "age", c.age(), "phase", c.recovering() ? "interrupted" : c.action().phase(c.age())));
                Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), message -> {});
            }
            var serverSnapshot = completedServerFrames;
            if (!serverSnapshot.isEmpty() && !saved) {
                saved = true;
                try {
                    var directory = mc.gameDirectory.toPath();
                    Files.writeString(directory.resolve("naga-rebuild-server.json"), new Gson().toJson(serverSnapshot));
                    Files.writeString(directory.resolve("naga-rebuild-client.json"), new Gson().toJson(frames));
                    Files.writeString(directory.resolve("naga-rebuild-captures.json"), new Gson().toJson(captures));
                } catch (Exception e) { throw new IllegalStateException(e); }
                System.out.println("NAGA_REBUILD_DONE frames=" + frames.size());
                mc.stop();
            }
        }
    }
}
