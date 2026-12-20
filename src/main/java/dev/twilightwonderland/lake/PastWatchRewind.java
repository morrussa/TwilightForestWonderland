package dev.twilightwonderland.lake;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.mixin.ArrowInGroundAccessor;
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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.entity.EntityTypeTest;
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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Replay one real entity, one historical movement per server tick. Never replace or respawn it. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class PastWatchRewind {
    private static final EntityTypeTest<Entity, Entity> ALL = EntityTypeTest.forClass(Entity.class);
    private static final int COOLDOWN = 240;
    private static final String MESSAGE = "message.twilight_wonderland.past_watch.";
    // Isolated scenes can share a dimension key, coordinates and entity UUIDs.
    private static final Map<ServerLevel, Scene> SCENES = new IdentityHashMap<>();
    private static final Map<UUID, Integer> READY_AT = new HashMap<>();

    private static final class Scene {
        final WatchTrail.Pool pool = new WatchTrail.Pool();
        final Map<Entity, WatchTrail> history = new IdentityHashMap<>();
        final Map<Entity, Playback> active = new IdentityHashMap<>();
        final Set<Entity> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        final ArrayList<Entity> nearby = new ArrayList<>();
        final ArrayList<Entity> moving = new ArrayList<>();
        final ArrayList<Entity> movingDrops = new ArrayList<>();
        final ArrayList<Entity> stationary = new ArrayList<>();
        final ArrayDeque<Entity> idle = new ArrayDeque<>();
        final Predicate<Entity> eligible = e -> !active.containsKey(e) && PastWatchTarget.eligible(e) && available(e);
        final Predicate<Entity> unique = e -> visited.add(e) && eligible.test(e);

        void collect(ServerLevel level, ServerPlayer player) {
            var box = player.getBoundingBox().inflate(PastWatchTarget.RANGE + 4);
            level.getEntities(ALL, box, level.players().size() > 1 ? unique : eligible, nearby);
        }

        void record(int tick) {
            // Keep existing trips first, regardless of player order or the order of Forge's section scan.
            for (int i = 0; i < nearby.size(); i++) {
                Entity target = nearby.get(i);
                WatchTrail trail = history.get(target);
                if (trail == null) {
                    // A grounded drop can have residual vertical velocity even when resting on a block.
                    boolean inMotion = target.position().distanceToSqr(target.xo, target.yo, target.zo) > 1.0E-5
                            || (!target.onGround() && target.getDeltaMovement().lengthSqr() > 1.0E-5);
                    if (!inMotion) stationary.add(target);
                    else if (target instanceof ItemEntity) movingDrops.add(target);
                    else moving.add(target);
                } else {
                    sample(trail, tick, target);
                    if (trail.idle()) {
                        if (target instanceof ItemEntity) idle.addFirst(target);
                        else idle.addLast(target);
                    }
                }
            }
            nearby.clear();
            visited.clear();
            var it = history.values().iterator();
            while (it.hasNext()) {
                WatchTrail trail = it.next();
                if (!trail.seen(tick)) {
                    it.remove();
                    pool.release(trail);
                }
            }
            // Moving mobs, falling blocks and projectiles win ties against a burst of dropped items.
            admit(moving, tick, true);
            admit(movingDrops, tick, true);
            admit(stationary, tick, false);
            idle.clear();
        }

        private void admit(ArrayList<Entity> arrivals, int tick, boolean displaceIdle) {
            for (int i = 0; i < arrivals.size(); i++) {
                WatchTrail trail = pool.acquire();
                if (trail == null && displaceIdle && !idle.isEmpty()) {
                    pool.release(history.remove(idle.removeFirst()));
                    trail = pool.acquire();
                }
                if (trail == null) break;
                Entity target = arrivals.get(i);
                history.put(target, trail);
                sample(trail, tick, target);
            }
            arrivals.clear();
        }
    }

    private static final class Playback {
        final ServerPlayer owner;
        final WatchTrail trail;
        final WatchTrail.Cursor path;
        Vec3 current;
        boolean moved;

        Playback(ServerPlayer owner, Entity target, WatchTrail trail, WatchTrail.Cursor path) {
            this.owner = owner;
            this.trail = trail;
            this.path = path;
            current = target.position();
        }
    }

    public static boolean playing(Entity entity) {
        if (SCENES.isEmpty()) return false;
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
        WatchTrail.Cursor path = trail.reverse(target.position());
        if (path == null) {
            feedback(player, "no_trail");
            return;
        }
        if (!clearStep(level, target, path.position())) {
            feedback(player, "blocked");
            return;
        }
        scene.history.remove(target);
        scene.active.put(target, new Playback(player, target, trail, path));
        READY_AT.put(player.getUUID(), now + COOLDOWN);
        PastRabbitNetwork.rewind(target, player, path.coordinates());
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
        if (scene != null && !scene.active.isEmpty()) advance(level, scene);
        int tick = level.getServer().getTickCount();
        if (level == level.getServer().overworld() && tick % 200 == 0) {
            READY_AT.values().removeIf(until -> tick >= until);
        }
        boolean watching = false;
        for (ServerPlayer player : level.players()) {
            if (player.serverLevel() != level || !holding(player)) continue;
            if (scene == null) scene = SCENES.computeIfAbsent(level, ignored -> new Scene());
            watching = true;
            scene.collect(level, player);
        }
        if (scene != null) {
            if (!watching && scene.active.isEmpty()) SCENES.remove(level);
            else scene.record(tick);
        }
    }

    private static void sample(WatchTrail trail, int tick, Entity target) {
        trail.record(tick, target.position(), target instanceof Projectile ? target.getDeltaMovement() : null,
                target.getYRot(), target.getXRot(), target.getYHeadRot(),
                target instanceof Mob mob ? mob.yBodyRot : target.getYRot(), target.onGround(), target.fallDistance);
    }

    private static void apply(Entity target, WatchTrail.Cursor path, Vec3 next) {
        target.setOldPosAndRot();
        target.setPos(next);
        target.setYRot(path.yaw());
        target.setXRot(path.pitch());
        target.setYHeadRot(path.head());
        target.setYBodyRot(path.body());
        target.setOnGround(path.grounded());
        target.fallDistance = path.fallDistance();
        if (target instanceof AbstractArrow arrow) {
            // Clear embed state only after a real, unobstructed step away from the impact.
            ((ArrowInGroundAccessor) arrow).twilightWonderland$setInGround(false);
        }
        target.setDeltaMovement(Vec3.ZERO);
        // Force the vanilla tracker to send this step even for 20-tick projectiles and drops.
        target.hasImpulse = true;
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
                    && target.position().distanceToSqr(replay.current) < 1.0E-4 && available(target);
            Vec3 next = live ? replay.path.position() : null;
            if (live && clearStep(level, target, next)) {
                apply(target, replay.path, next);
                replay.current = next;
                replay.path.advance();
                replay.moved = true;
                if (replay.path.remaining() % 8 == 0) {
                    owner.playNotifySound(PocketWatchSounds.TICK.isPresent()
                            ? PocketWatchSounds.TICK.get() : SoundEvents.UI_BUTTON_CLICK.value(),
                            SoundSource.PLAYERS, 0.28F, 0.74F);
                }
                if (replay.path.remaining() != 0) continue;
            } else if (live) {
                feedback(owner, "blocked");
            }
            iterator.remove();
            release(scene, target, replay);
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

    private static void release(Scene scene, Entity target, Playback replay) {
        if (!target.isRemoved() && target.level() instanceof ServerLevel level) {
            if (replay.moved && target.isAlive() && !target.isVehicle() && !target.isPassenger()
                    && target.position().distanceToSqr(replay.current) < 1.0E-4) {
                if (target instanceof Mob mob) mob.getNavigation().stop();
                target.setDeltaMovement(target instanceof Projectile ? replay.path.reversedLastVelocity() : Vec3.ZERO);
                target.hasImpulse = true;
            }
            level.playSound(null, target.blockPosition(), SoundEvents.BUBBLE_COLUMN_BUBBLE_POP,
                    SoundSource.PLAYERS, 0.66F, 0.8F);
        }
        scene.pool.release(replay.trail);
        PastRabbitNetwork.stopRewind(target, replay.owner);
    }

    private static boolean cancel(Scene scene, ServerPlayer player) {
        var entries = scene.active.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            if (entry.getValue().owner == player) {
                release(scene, entry.getKey(), entry.getValue());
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
