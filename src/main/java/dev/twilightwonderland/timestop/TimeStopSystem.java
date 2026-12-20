package dev.twilightwonderland.timestop;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.lake.PastWatchRewind;
import dev.twilightwonderland.mixin.LivingEntityHurtInvoker;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.entity.boss.Hydra;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Server-authoritative Spherical Time Stop manager for the Rabbit Pocket Watch when the player
 * inhabits the White Rabbit's body.
 *
 * <p>Freezing movement and deferring damage are separate policies. Raw weapon hits can be
 * dispatched once at thaw. A Forge attack event may already contain a boss's adjusted damage.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class TimeStopSystem {
    private static final int MAX_BANKED_HITS = 24;
    private static final float MAX_ACCUMULATED_DAMAGE = 2048.0F;
    /** Ticks between sequential Time Shatter hits after a sphere ends (0.20 s). */
    public static final int SHATTER_INTERVAL_TICKS = 4;

    // A root and its forks share a dimension key, coordinates and potentially entity UUIDs.
    // Only the actual ServerLevel owns these short-lived tables.
    private static final Map<ServerLevel, Scene> SCENES = new IdentityHashMap<>();

    private static final ClassValue<Boolean> DEFER_ATTACK_EVENT = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            // Dragon phase changes depend on the health delta observed inside hurt(part,...).
            if (EnderDragon.class.isAssignableFrom(type)) return false;
            if (type == Hydra.class || type.getName().startsWith("net.minecraft.")) return true;
            // Forge production uses SRG names; userdev uses official names. Resolve the actual
            // implementation (including inherited mod overrides) only once per entity class.
            for (String name : new String[]{"m_6469_", "hurt"}) {
                try {
                    Class<?> owner = type.getMethod(name, DamageSource.class, float.class).getDeclaringClass();
                    return owner.getName().startsWith("net.minecraft.");
                } catch (NoSuchMethodException ignored) {
                    // Try the other mapping.
                } catch (LinkageError | SecurityException unavailable) {
                    return false; // Optional mod classes in unrelated method signatures may be absent.
                }
            }
            return false;
        }
    };

    private static final class Scene {
        final ServerLevel level;
        final Map<UUID, TimeStopSphere> spheres = new HashMap<>();
        // Entity UUIDs can be reused after removal or respawn. Short-lived live-world state
        // belongs to the actual entity instance, and scenes are already scoped to one ServerLevel.
        final Map<LivingEntity, DeferredDamage> damage = new IdentityHashMap<>();
        final Map<LivingEntity, PendingBurst> bursts = new IdentityHashMap<>();
        final Map<Entity, FrozenAnchor> anchors = new IdentityHashMap<>();

        Scene(ServerLevel level) {
            this.level = level;
        }
    }

    private static final ThreadLocal<Entity> DIRECT_HIT_TARGET = new ThreadLocal<>();

    private record FrozenAnchor(
            UUID ownerId,
            Vec3 pos,
            float yRot,
            float xRot
    ) {}

    private record BankedHit(
            float amount,
            DamageSource source,
            @Nullable Vec3 sourcePos,
            @Nullable PartEntity<?> targetPart,
            boolean validatedHydraHit
    ) {
        DamageSource replaySource(ServerLevel level) {
            Entity direct = source.getDirectEntity();
            Entity cause = source.getEntity();
            // Do not attribute damage to a new player object on reconnect or to another scene.
            if (cause != null && (cause.level() != level || cause instanceof Player && cause.isRemoved())) cause = null;
            if (direct != null && (direct.level() != level || direct instanceof Player && direct.isRemoved())) direct = null;
            if (direct == source.getDirectEntity() && cause == source.getEntity()
                    && (source.getClass() != DamageSource.class || sourcePos == source.getSourcePosition())) return source;
            return new DamageSource(source.typeHolder(), direct, cause, sourcePos);
        }
    }

    private static final class DeferredDamage {
        final List<BankedHit> hits = new ArrayList<>();
        float accumulatedDamage;
        Vec3 accumulatedKnockback = Vec3.ZERO;
        long lastHitGameTime = -100L;
        @Nullable DamageSource acceptedMelee;

        boolean add(float amount, DamageSource source, @Nullable PartEntity<?> targetPart, boolean validatedHydraHit,
                 Vec3 knockback, long now) {
            // Brief throttle prevents degenerate per-tick aura stacking while allowing rapid melee/gunfire combos
            if (now == lastHitGameTime && amount < 1.5F) return false;
            float remainingBudget = Math.max(0.0F, MAX_ACCUMULATED_DAMAGE - this.accumulatedDamage);
            float accepted = Math.min(remainingBudget, amount);
            if (accepted <= 0.0F) return false;

            // Never assign a different attacker's damage or a different part to the last hit.
            if (hits.size() >= MAX_BANKED_HITS) return false;
            this.accumulatedDamage += accepted;
            hits.add(new BankedHit(accepted, source, source.getSourcePosition(), targetPart, validatedHydraHit));
            this.accumulatedKnockback = this.accumulatedKnockback.add(knockback);
            this.lastHitGameTime = now;
            return true;
        }

        int hitCount() {
            return hits.size();
        }
    }

    private static final class PendingBurst {
        final LivingEntity target;
        final Deque<BankedHit> remainingHits = new ArrayDeque<>();
        Vec3 accumulatedKnockback = Vec3.ZERO;
        int totalHits;
        int deliveredHits;
        int cooldownTicks;
        boolean delivering;

        PendingBurst(LivingEntity target) {
            this.target = target;
        }

        void merge(DeferredDamage damage) {
            remainingHits.addAll(damage.hits);
            accumulatedKnockback = accumulatedKnockback.add(damage.accumulatedKnockback);
            totalHits += damage.hits.size();
        }
    }

    /** Records the exact struck entity (e.g. a Forge PartEntity) around Player.attack(). */
    public static void setDirectHitTarget(@Nullable Entity target) {
        DIRECT_HIT_TARGET.set(target);
    }

    public static void clearDirectHitTarget() {
        DIRECT_HIT_TARGET.remove();
    }

    /** Toggles spherical time stop centered on the player (only while in White Rabbit body). */
    public static boolean toggle(ServerPlayer player) {
        if (player == null || player instanceof FakePlayer || !player.isAlive() || player.isSpectator()) return false;
        if (!CompanionVessel.isEmbodiedAsRabbit(player)) return false;
        if (!WonderlandConfig.TIME_STOP_ENABLED.get()) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.timestop_disabled")
                    .withStyle(ChatFormatting.GRAY), true);
            return false;
        }

        if (hasActiveSphere(player.getUUID())) {
            endForOwner(player);
            return true;
        }

        var watchItem = WonderlandItems.RABBIT_POCKET_WATCH.get();
        if (player.getCooldowns().isOnCooldown(watchItem) && !player.getAbilities().instabuild) {
            var rejectSound = PocketWatchSounds.REJECT.isPresent()
                    ? PocketWatchSounds.REJECT.get() : SoundEvents.UI_BUTTON_CLICK.value();
            player.playNotifySound(rejectSound, SoundSource.PLAYERS, 0.50F, 0.86F);
            return false;
        }

        double radius = WonderlandConfig.TIME_STOP_RADIUS.get();
        int duration = WonderlandConfig.TIME_STOP_DURATION_TICKS.get();
        ServerLevel level = player.serverLevel();
        Vec3 center = player.position().add(0.0, 0.9, 0.0);
        TimeStopSphere sphere = new TimeStopSphere(player.getUUID(), level.dimension(), center, radius, duration);
        Scene scene = SCENES.computeIfAbsent(level, Scene::new);
        scene.spheres.put(player.getUUID(), sphere);

        syncScene(scene);
        TimeStopNetwork.broadcastCastAnim(player);

        var lockSound = PocketWatchSounds.LOCK.isPresent()
                ? PocketWatchSounds.LOCK.get() : SoundEvents.AMETHYST_BLOCK_RESONATE;
        level.playSound(null, BlockPos.containing(center), lockSound, SoundSource.PLAYERS, 1.0F, 0.65F);
        level.playSound(null, BlockPos.containing(center), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.75F, 0.55F);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, center.x, center.y, center.z, 36, 0.8, 0.8, 0.8, 0.14);
        level.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z, 22, 0.6, 0.6, 0.6, 0.12);
        return true;
    }

    public static void endForOwner(ServerPlayer player) {
        // Transfers fire after the player has already moved to the destination.
        for (Scene scene : SCENES.values()) {
            TimeStopSphere sphere = scene.spheres.get(player.getUUID());
            if (sphere != null) {
                endSphere(scene, sphere, player);
                return;
            }
        }
    }

    public static boolean hasActiveSphere(UUID ownerId) {
        for (Scene scene : SCENES.values()) {
            if (scene.spheres.containsKey(ownerId)) return true;
        }
        return false;
    }

    @Nullable
    private static TimeStopSphere findFreezingSphere(Scene scene, Entity subject) {
        FrozenAnchor existingAnchor = scene.anchors.get(subject);
        if (existingAnchor != null) {
            TimeStopSphere anchorSphere = scene.spheres.get(existingAnchor.ownerId());
            if (anchorSphere != null) return anchorSphere;
        }

        Vec3 pos = subject.position();
        AABB box = subject.getBoundingBox();
        PartEntity<?>[] parts = subject.isMultipartEntity() ? subject.getParts() : null;
        for (TimeStopSphere sphere : scene.spheres.values()) {
            if (sphere.contains(pos) || sphere.intersects(box)) {
                return sphere;
            }
            if (parts != null) {
                for (PartEntity<?> part : parts) {
                    if (part != null && part.getBbWidth() > 0.0F && part.getBbHeight() > 0.0F
                            && (sphere.contains(part.position()) || sphere.intersects(part.getBoundingBox()))) {
                        return sphere;
                    }
                }
            }
        }
        return null;
    }

    public static boolean isEntityFrozen(@Nullable Entity entity) {
        return frozen(entity, false);
    }

    /** Resolve the sphere and capture the initial pose in one pass on the entity tick path. */
    public static boolean freezeAndAnchor(Entity entity) {
        return frozen(entity, true);
    }

    private static boolean frozen(@Nullable Entity entity, boolean anchor) {
        if (entity == null || entity.level().isClientSide() || SCENES.isEmpty() || entity.isRemoved()) return false;
        Entity subject = entity instanceof PartEntity<?> part ? part.getParent() : entity;
        if (subject == null || subject.isRemoved() || subject instanceof Player || subject instanceof WonderlandCompanion) {
            return false;
        }
        Scene scene = SCENES.get(subject.level());
        if (scene == null || scene.spheres.isEmpty() || WonderlandConfig.watchExempt(subject.getType())) return false;
        TimeStopSphere sphere = findFreezingSphere(scene, subject);
        if (sphere == null) return false;
        if (anchor && !scene.anchors.containsKey(subject)) {
            scene.anchors.put(subject, new FrozenAnchor(sphere.ownerId(), subject.position(),
                    subject.getYRot(), subject.getXRot()));
        }
        return true;
    }

    private static void restoreFrozenAnchorIfDrifted(Entity subject, FrozenAnchor anchor) {
        if (anchor == null) return;
        if (subject.position().distanceToSqr(anchor.pos()) > 1e-4) {
            Vec3 p = anchor.pos();
            subject.setPos(p.x, p.y, p.z);
            subject.xo = subject.xOld = p.x;
            subject.yo = subject.yOld = p.y;
            subject.zo = subject.zOld = p.z;
            subject.setYRot(anchor.yRot());
            subject.yRotO = anchor.yRot();
            subject.setXRot(anchor.xRot());
            subject.xRotO = anchor.xRot();
        }
    }

    public static boolean isBlockPosFrozen(Level level, BlockPos pos) {
        if (level.isClientSide() || SCENES.isEmpty()) return false;
        Scene scene = SCENES.get(level);
        if (scene == null || scene.spheres.isEmpty() || !WonderlandConfig.TIME_STOP_FREEZE_BLOCK_ENTITIES.get()) {
            return false;
        }
        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 0.5;
        double cz = pos.getZ() + 0.5;
        for (TimeStopSphere sphere : scene.spheres.values()) {
            if (sphere.contains(cx, cy, cz)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Pre-hurt banking entry point for direct Wonderland weapons (e.g. Revolver) so struck frozen
     * entities bank their hit and exact PartEntity cleanly without triggering pre-event side effects.
     */
    public static boolean tryBankFrozenHit(@Nullable Entity rawTarget, DamageSource source, float amount) {
        if (rawTarget == null || rawTarget.isRemoved() || source == null || !Float.isFinite(amount) || amount <= 0) return false;
        if (source.is(DamageTypes.GENERIC_KILL)) return false;

        PartEntity<?> directPart = rawTarget instanceof PartEntity<?> part ? part : null;
        Entity unwrapped = directPart != null ? directPart.getParent() : rawTarget;
        if (!(unwrapped instanceof LivingEntity target) || !target.isAlive()) return false;
        if (!(target.level() instanceof ServerLevel level) || !freezeAndAnchor(target)) return false;
        // Raw input hasn't yet run any part, shield or subclass logic. It is safe to dispatch
        // exactly once on thaw, even when the Forge event path for this class is native.
        bankFrozenHit(level, target, directPart, false, source, amount);
        return true;
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Scene scene = SCENES.get(level);
        if (scene == null) return;
        Entity entity = event.getEntity();
        scene.anchors.remove(entity);
        scene.damage.remove(entity);
        scene.bursts.remove(entity);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SCENES.isEmpty()) return;
        // Replayed damage can itself end another cast. Never iterate a live table across hurt().
        for (Scene scene : List.copyOf(SCENES.values())) {
            if (scene.level.getServer() != event.getServer()) continue;
            tickScene(scene);
            if (scene.spheres.isEmpty() && scene.bursts.isEmpty()) SCENES.remove(scene.level, scene);
        }
    }

    private static void tickScene(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        if (!scene.spheres.isEmpty()) {
            boolean sync = false;
            List<TimeStopSphere> expired = new ArrayList<>();
            for (TimeStopSphere sphere : scene.spheres.values()) {
                ServerPlayer owner = server.getPlayerList().getPlayer(sphere.ownerId());
                if (owner == null || owner.serverLevel() != scene.level || !owner.isAlive() || owner.isSpectator()
                        || !CompanionVessel.isEmbodiedAsRabbit(owner)
                        || sphere.tick()) {
                    expired.add(sphere);
                } else if (sphere.remainingTicks() % 20 == 0) {
                    sync = true;
                }
            }

            for (TimeStopSphere sphere : expired) {
                ServerPlayer owner = server.getPlayerList().getPlayer(sphere.ownerId());
                endSphere(scene, sphere, owner);
            }
            if (sync && expired.isEmpty()) syncScene(scene);
        }

        enforceFrozenAnchors(scene);
        tickShatterBursts(scene);
    }

    private static void enforceFrozenAnchors(Scene scene) {
        Iterator<Map.Entry<Entity, FrozenAnchor>> it = scene.anchors.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Entity, FrozenAnchor> entry = it.next();
            Entity entity = entry.getKey();
            FrozenAnchor anchor = entry.getValue();
            if (entity.isRemoved() || !entity.isAlive() || entity.level() != scene.level
                    || !scene.spheres.containsKey(anchor.ownerId())) {
                it.remove();
                continue;
            }
            restoreFrozenAnchorIfDrifted(entity, anchor);
        }
    }

    private static void tickShatterBursts(Scene scene) {
        if (scene.bursts.isEmpty()) return;
        List<PendingBurst> ready = new ArrayList<>();
        var it = scene.bursts.values().iterator();
        while (it.hasNext()) {
            PendingBurst burst = it.next();
            if (burst.delivering) continue;
            if (burst.remainingHits.isEmpty() || !live(scene, burst.target)) {
                it.remove();
                continue;
            }
            if (isEntityFrozen(burst.target) || PastWatchRewind.playing(burst.target)) continue;
            if (burst.cooldownTicks > 0) burst.cooldownTicks--;
            if (burst.cooldownTicks == 0) ready.add(burst);
        }
        for (PendingBurst burst : ready) deliverIfReady(scene, burst);
    }

    private static boolean live(Scene scene, LivingEntity target) {
        return target.level() == scene.level && !target.isRemoved() && target.isAlive();
    }

    private static void deliverIfReady(Scene scene, PendingBurst burst) {
        LivingEntity target = burst.target;
        // Another hit's Forge callbacks can remove a target or open/close a sphere. Recheck at
        // dispatch. There is no global "replaying" exception: only thawed targets can be hit.
        if (scene.bursts.get(target) != burst || burst.delivering || burst.cooldownTicks > 0) return;
        if (!live(scene, target) || burst.remainingHits.isEmpty()) {
            scene.bursts.remove(target);
            return;
        }
        if (isEntityFrozen(target) || PastWatchRewind.playing(target)) return;
        burst.delivering = true;
        try {
            deliverNextShatterHit(scene.level, target, burst);
        } finally {
            burst.delivering = false;
            if (!live(scene, target) || burst.remainingHits.isEmpty()) {
                scene.bursts.remove(target, burst);
            } else {
                burst.cooldownTicks = SHATTER_INTERVAL_TICKS;
            }
        }
    }

    private static void endSphere(Scene scene, TimeStopSphere sphere, @Nullable ServerPlayer owner) {
        if (!scene.spheres.remove(sphere.ownerId(), sphere)) return;
        scene.anchors.values().removeIf(anchor -> anchor.ownerId().equals(sphere.ownerId()));
        ServerLevel level = scene.level;
        syncScene(scene);
        releaseDeferredDamage(scene);
        Vec3 c = sphere.center();
        level.playSound(null, BlockPos.containing(c), SoundEvents.AMETHYST_BLOCK_RESONATE,
                SoundSource.PLAYERS, 0.95F, 1.25F);
        level.playSound(null, BlockPos.containing(c), SoundEvents.BEACON_DEACTIVATE,
                SoundSource.PLAYERS, 0.65F, 1.15F);
        level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 24, 1.2, 1.0, 1.2, 0.08);
        if (owner != null && !owner.getAbilities().instabuild) {
            int cd = WonderlandConfig.TIME_STOP_COOLDOWN_TICKS.get();
            owner.getCooldowns().addCooldown(WonderlandItems.RABBIT_POCKET_WATCH.get(), cd);
        }
    }

    private static void releaseDeferredDamage(Scene scene) {
        if (scene.damage.isEmpty()) return;
        List<PendingBurst> ready = new ArrayList<>();
        var it = scene.damage.entrySet().iterator();
        while (it.hasNext()) {
            var tracked = it.next();
            LivingEntity target = tracked.getKey();
            DeferredDamage entry = tracked.getValue();
            if (!live(scene, target)) {
                it.remove();
                continue;
            }
            if (isEntityFrozen(target)) continue;
            PendingBurst burst = scene.bursts.computeIfAbsent(target, PendingBurst::new);
            burst.merge(entry);
            ready.add(burst);
            it.remove();
        }
        for (PendingBurst burst : ready) deliverIfReady(scene, burst);
    }

    private static void deliverNextShatterHit(ServerLevel level, LivingEntity target, PendingBurst burst) {
        BankedHit hit = burst.remainingHits.pollFirst();
        if (hit == null || hit.amount() <= 0.0F) return;

        DamageSource source = hit.replaySource(level);
        PartEntity<?> struckPart = hit.targetPart();
        if (struckPart != null && (struckPart.getParent() != target || struckPart.isRemoved())) return;
        target.invulnerableTime = 0;
        if (hit.validatedHydraHit()) {
            // Hydra already checked range, open mouth and part armor before LivingAttackEvent.
            if (target.isInvulnerableTo(source)) return;
            if (source.getEntity() instanceof Player player) target.setLastHurtByPlayer(player);
            ((LivingEntityHurtInvoker) target).twilightWonderland$actuallyHurt(source, hit.amount());
            target.hurtTime = 10;
            target.hurtDuration = 10;
            if (target.isDeadOrDying()) target.die(source);
        } else {
            // A refusal (shield, phase, range) is final. Retrying a different part runs
            // the boss's hurt pipeline a second time and can bypass the original refusal.
            Entity recipient = struckPart == null ? target : struckPart;
            if (!recipient.hurt(source, hit.amount())) return;
        }

        burst.deliveredHits++;
        boolean isFinal = burst.remainingHits.isEmpty() || !target.isAlive();
        if (isFinal && target.isAlive() && burst.accumulatedKnockback.lengthSqr() > 1e-4) {
            Vec3 clamped = burst.accumulatedKnockback.length() > 1.8
                    ? burst.accumulatedKnockback.normalize().scale(1.8)
                    : burst.accumulatedKnockback;
            target.push(clamped.x, Math.min(0.55, Math.max(0.18, clamped.y)), clamped.z);
            target.hurtMarked = true;
        }

        double fxY = target.getY() + target.getBbHeight() * 0.55;
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), fxY, target.getZ(),
                isFinal ? Math.min(4, 1 + burst.totalHits / 2) : 1, 0.3, 0.25, 0.3, 0.0);
        level.sendParticles(ParticleTypes.CRIT, target.getX(), fxY, target.getZ(),
                isFinal ? Math.min(28, 10 + burst.totalHits * 2) : 8, 0.42, 0.45, 0.42, 0.18);
        level.sendParticles(ParticleTypes.END_ROD, target.getX(), fxY, target.getZ(),
                isFinal ? Math.min(18, 6 + burst.totalHits) : 5, 0.35, 0.4, 0.35, 0.10);
        if (isFinal) {
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, target.getX(), target.getY() + target.getBbHeight() * 0.5,
                    target.getZ(), 16, 0.35, 0.4, 0.35, 0.08);
        }
        float pitch = Math.min(1.85F, 1.15F + burst.deliveredHits * 0.08F);
        level.playSound(null, target.blockPosition(), SoundEvents.GLASS_BREAK,
                SoundSource.PLAYERS, isFinal ? 0.85F : 0.60F, pitch);
    }

    /**
     * Intercepts attacks on frozen entities BEFORE LivingEntity.hurt sets hurtTime=10 or broadcasts
     * ClientboundHurtAnimationPacket, so frozen mobs never get stuck solid-red while banking deferred damage!
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingAttack(LivingAttackEvent event) {
        if (event.isCanceled() || !Float.isFinite(event.getAmount()) || event.getAmount() <= 0.0F) return;
        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level) || !target.isAlive()) return;
        if (event.getSource().is(DamageTypes.GENERIC_KILL)) return;
        if (!freezeAndAnchor(target)) return;

        // Preserve custom boss and entity hurt() pipelines. They may perform phases, shields,
        // per-tick caps, ownership checks, or damage multipliers before firing this event.
        // Their motion remains frozen, while damage resolves through their native method once.
        if (!DEFER_ATTACK_EVENT.get(target.getClass())) return;
        DamageSource source = event.getSource();
        if (target.isInvulnerableTo(source) || target.isDamageSourceBlocked(source)) return;
        restoreFrozenAnchorIfDrifted(target, SCENES.get(level).anchors.get(target));

        PartEntity<?> directPart = null;
        Entity directTarget = DIRECT_HIT_TARGET.get();
        if (directTarget instanceof PartEntity<?> part && part.getParent() == target) {
            directPart = part;
        }
        boolean melee = (directTarget == target || directPart != null)
                && source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() instanceof ServerPlayer;
        DeferredDamage accepted = bankFrozenHit(level, target, directPart, target instanceof Hydra, source, event.getAmount());
        if (melee && accepted != null) accepted.acceptedMelee = source;

        // Cancel before hurtTime / red flash / knockback ever trigger
        event.setCanceled(true);
    }

    /** Acknowledge only the exact hit accepted above, never a shield block or another mod's veto. */
    public static boolean consumeMeleeReceipt(LivingEntity target, DamageSource source) {
        if (target.level().isClientSide() || SCENES.isEmpty() || DIRECT_HIT_TARGET.get() == null) return false;
        Scene scene = SCENES.get(target.level());
        DeferredDamage entry = scene == null ? null : scene.damage.get(target);
        if (entry == null || entry.acceptedMelee != source) return false;
        entry.acceptedMelee = null;
        return true;
    }

    @Nullable
    private static DeferredDamage bankFrozenHit(ServerLevel level, LivingEntity target, @Nullable PartEntity<?> directPart,
                                                boolean validatedHydraHit, DamageSource source, float amount) {
        Entity attacker = source.getEntity();
        Vec3 kb = Vec3.ZERO;
        if (attacker != null) {
            Vec3 away = target.position().subtract(attacker.position());
            Vec3 horiz = new Vec3(away.x, 0.0, away.z);
            if (horiz.lengthSqr() > 1e-4) {
                kb = horiz.normalize().scale(0.38).add(0.0, 0.10, 0.0);
            }
        }

        Scene scene = SCENES.get(level);
        PendingBurst burst = scene.bursts.get(target);
        DeferredDamage entry = scene.damage.computeIfAbsent(target, ignored -> new DeferredDamage());
        if (burst != null && burst.remainingHits.size() + entry.hitCount() >= MAX_BANKED_HITS) return null;
        if (!entry.add(amount, source, directPart, validatedHydraHit, kb, level.getGameTime())) return null;

        level.sendParticles(ParticleTypes.END_ROD,
                target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                6, 0.28, 0.32, 0.28, 0.03);
        level.sendParticles(ParticleTypes.CRIT,
                target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                5, 0.25, 0.30, 0.25, 0.04);
        float pitch = Math.min(1.9F, 1.05F + entry.hitCount() * 0.10F);
        level.playSound(null, target.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 0.68F, pitch);
        return entry;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingKnockBack(LivingKnockBackEvent event) {
        if (isEntityFrozen(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityTeleport(EntityTeleportEvent event) {
        if (isEntityFrozen(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMobEffectApplicable(MobEffectEvent.Applicable event) {
        if (isEntityFrozen(event.getEntity())) {
            event.setResult(Event.Result.DENY);
        }
    }

    private static List<TimeStopNetwork.ZoneSnapshot> snapshotsFor(@Nullable Scene scene) {
        if (scene == null || scene.spheres.isEmpty()) return List.of();
        List<TimeStopNetwork.ZoneSnapshot> out = new ArrayList<>();
        for (TimeStopSphere s : scene.spheres.values()) {
            out.add(new TimeStopNetwork.ZoneSnapshot(s.ownerId(),
                    s.center().x, s.center().y, s.center().z, s.radius(),
                    s.remainingTicks(), s.maxTicks()));
        }
        return out;
    }

    private static void syncScene(Scene scene) {
        TimeStopNetwork.broadcastSceneZones(scene.level, snapshotsFor(scene));
    }

    private static void syncPlayer(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        TimeStopNetwork.sendZonesToPlayer(player, level.dimension().location(), snapshotsFor(SCENES.get(level)));
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) syncPlayer(player);
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            endForOwner(player);
            syncPlayer(player);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) SCENES.remove(level);
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            endForOwner(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SCENES.clear();
        DIRECT_HIT_TARGET.remove();
    }

    private TimeStopSystem() {}
}
