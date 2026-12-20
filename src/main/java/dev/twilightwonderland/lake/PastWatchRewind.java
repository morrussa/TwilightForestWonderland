package dev.twilightwonderland.lake;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.lake.WatchTrail.Frame;
import dev.twilightwonderland.timestop.TimeStopSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Replay one real entity, one historical movement per server tick. Never replace or respawn it. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class PastWatchRewind {
    private static final int MAX_TRAILS = 256;
    private static final int COOLDOWN = 240;
    private static final String MESSAGE = "message.twilight_wonderland.past_watch.";
    // Isolated scenes can share a dimension key, coordinates and entity UUIDs.
    private static final Map<ServerLevel, Scene> SCENES = new IdentityHashMap<>();
    private static final Map<UUID, Integer> READY_AT = new HashMap<>();

    private static final class Scene {
        final Map<Entity, WatchTrail> history = new IdentityHashMap<>();
        final Map<Entity, Playback> active = new IdentityHashMap<>();
    }

    private static final class Playback {
        final ServerPlayer owner;
        final Deque<Frame> path;
        Frame current;
        boolean moved;

        Playback(ServerPlayer owner, Entity target, Deque<Frame> path) {
            this.owner = owner;
            this.path = path;
            current = Frame.of(target);
        }
    }

    public static boolean playing(Entity entity) {
        Scene scene = SCENES.get(entity.level());
        return scene != null && scene.active.containsKey(entity);
    }

    private static boolean holding(ServerPlayer player) {
        return player.isAlive() && !player.isRemoved() && !player.isSpectator() && !(player instanceof FakePlayer)
                && PastWatchTarget.holding(player);
    }

    /** The client requests a toggle, never a destination, time, or target ID. */
    public static void toggle(ServerPlayer player) {
        if (!holding(player)) return;
        ServerLevel level = player.serverLevel();
        Scene scene = SCENES.get(level);
        if (scene != null && cancel(scene, player)) return;
        if (player.isUsingItem()) return;
        int now = level.getServer().getTickCount();
        int wait = READY_AT.getOrDefault(player.getUUID(), now) - now;
        if (wait > 0) {
            feedback(player, "cooldown", (wait + 19) / 20);
            return;
        }
        Entity target = PastWatchTarget.pick(player);
        if (target == null || target.level() != level || !available(target) || playing(target)) {
            feedback(player, "no_target");
            return;
        }
        WatchTrail trail = scene == null ? null : scene.history.get(target);
        if (trail == null || !(trail.seen(now) || trail.seen(now - 1))) {
            feedback(player, "no_trail");
            return;
        }
        Deque<Frame> path = trail.reverse(target.position());
        if (path.isEmpty()) {
            feedback(player, "no_trail");
            return;
        }
        if (!clearStep(level, target, path.getFirst().pos())) {
            feedback(player, "blocked");
            return;
        }
        scene.history.remove(target);
        scene.active.put(target, new Playback(player, target, path));
        READY_AT.put(player.getUUID(), now + COOLDOWN);
        PastRabbitNetwork.rewind(target, player, path);
        level.playSound(null, target.blockPosition(), SoundEvents.CONDUIT_ACTIVATE, SoundSource.PLAYERS, 0.7F, 1.45F);
        player.playNotifySound(PocketWatchSounds.LOCK.isPresent()
                ? PocketWatchSounds.LOCK.get() : SoundEvents.UI_BUTTON_CLICK.value(),
                SoundSource.PLAYERS, 0.58F, 0.68F);
        feedback(player, "start", target.getDisplayName());
    }

    private static boolean available(Entity entity) {
        var exemptions = WonderlandConfig.TIME_STOP_EXEMPT_ENTITIES.get();
        return !TimeStopSystem.isEntityFrozen(entity) && (exemptions.isEmpty()
                || !exemptions.contains(String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()))));
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        Scene scene = SCENES.get(level);
        if (scene != null) advance(level, scene);
        int tick = level.getServer().getTickCount();
        if (level == level.getServer().overworld() && tick % 200 == 0) {
            READY_AT.values().removeIf(until -> tick >= until);
        }
        for (ServerPlayer player : level.players()) {
            if (player.serverLevel() != level || !holding(player)) continue;
            if (scene == null) scene = SCENES.computeIfAbsent(level, ignored -> new Scene());
            record(level, scene, player, tick);
        }
        if (scene != null) {
            scene.history.values().removeIf(trail -> !trail.seen(tick));
            if (scene.history.isEmpty() && scene.active.isEmpty()) SCENES.remove(level);
        }
    }

    private static void record(ServerLevel level, Scene scene, ServerPlayer player, int tick) {
        var nearby = player.getBoundingBox().inflate(PastWatchTarget.RANGE + 4);
        for (Entity target : level.getEntities(player, nearby, PastWatchTarget::eligible)) {
            if (scene.active.containsKey(target) || !available(target)) continue;
            WatchTrail trail = scene.history.get(target);
            if (trail == null) {
                if (scene.history.size() >= MAX_TRAILS) continue;
                trail = new WatchTrail();
                scene.history.put(target, trail);
            }
            if (!trail.seen(tick)) trail.record(tick, Frame.of(target));
        }
    }

    private static void advance(ServerLevel level, Scene scene) {
        var iterator = scene.active.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Entity target = entry.getKey();
            Playback replay = entry.getValue();
            ServerPlayer owner = replay.owner;
            boolean live = target.level() == level && PastWatchTarget.eligible(target)
                    && owner.serverLevel() == level && holding(owner) && owner.distanceToSqr(target) <= 48 * 48
                    && target.position().distanceToSqr(replay.current.pos()) < 1.0E-4 && available(target);
            if (live && clearStep(level, target, replay.path.getFirst().pos())) {
                replay.current = replay.path.removeFirst();
                replay.current.apply(target);
                replay.moved = true;
                if (replay.path.size() % 8 == 0) {
                    owner.playNotifySound(PocketWatchSounds.TICK.isPresent()
                            ? PocketWatchSounds.TICK.get() : SoundEvents.UI_BUTTON_CLICK.value(),
                            SoundSource.PLAYERS, 0.28F, 0.74F);
                }
                if (!replay.path.isEmpty()) continue;
            } else if (live) {
                feedback(owner, "blocked");
            }
            iterator.remove();
            release(target, replay);
        }
    }

    private static boolean clearStep(ServerLevel level, Entity target, Vec3 next) {
        Vec3 delta = next.subtract(target.position());
        AABB box = target.getBoundingBox();
        AABB swept = box.expandTowards(delta);
        var border = level.getWorldBorder();
        if (!(delta.lengthSqr() <= WatchTrail.MAX_STEP_SQR)
                || swept.minY < level.getMinBuildHeight() || swept.maxY > level.getMaxBuildHeight()
                || swept.minX < border.getMinX() || swept.maxX > border.getMaxX()
                || swept.minZ < border.getMinZ() || swept.maxZ > border.getMaxZ()
                || !level.hasChunksAt(BlockPos.containing(swept.minX, swept.minY, swept.minZ),
                BlockPos.containing(swept.maxX, swept.maxY, swept.maxZ))) return false;
        // Arrows can be embedded partway into a wall. Like their forward flight, trace their centre line.
        if (target instanceof Projectile) {
            return level.clip(new ClipContext(target.position(), next, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, target)).getType() == HitResult.Type.MISS;
        }
        return level.noCollision(target, box.move(delta))
                && Entity.collideBoundingBox(target, delta, box, level, List.of()).distanceToSqr(delta) < 1.0E-8;
    }

    private static void release(Entity target, Playback replay) {
        if (!target.isRemoved() && target.level() instanceof ServerLevel level) {
            if (replay.moved && target.isAlive() && !target.isVehicle() && !target.isPassenger()
                    && target.position().distanceToSqr(replay.current.pos()) < 1.0E-4) {
                if (target instanceof Mob mob) mob.getNavigation().stop();
                target.setDeltaMovement(target instanceof Projectile ? replay.current.velocity().reverse() : Vec3.ZERO);
                target.hasImpulse = true;
            }
            level.playSound(null, target.blockPosition(), SoundEvents.BUBBLE_COLUMN_BUBBLE_POP,
                    SoundSource.PLAYERS, 0.66F, 0.8F);
        }
        PastRabbitNetwork.rewind(target, replay.owner, List.of());
    }

    private static boolean cancel(Scene scene, ServerPlayer player) {
        var entries = scene.active.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            if (entry.getValue().owner == player) {
                release(entry.getKey(), entry.getValue());
                entries.remove();
                return true;
            }
        }
        return false;
    }

    private static void feedback(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable(MESSAGE + key, args).withStyle(ChatFormatting.AQUA), true);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) SCENES.values().forEach(s -> cancel(s, player));
    }

    @SubscribeEvent
    public static void transfer(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) SCENES.values().forEach(s -> cancel(s, player));
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) SCENES.remove(level);
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        SCENES.clear();
        READY_AT.clear();
    }

    private PastWatchRewind() {}
}
