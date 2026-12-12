package dev.twilightwonderland.timestop;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.mixin.LivingEntityHurtInvoker;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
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
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import twilightforest.entity.boss.Hydra;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Server-authoritative Spherical Time Stop manager for the Rabbit Pocket Watch when the player
 * inhabits the White Rabbit's body.
 *
 * <p>Design goals:
 * <ul>
 *   <li>Rock-solid Vanilla, Twilight Forest, and third-party Boss compatibility (including AABB/PartEntity
 *       intersection for giant multipart bosses like Naga, Hydra, and Cataclysm's Leviathan).</li>
 *   <li>Rapid-fire Time Shatter release: hits landed on frozen entities preserve their original strike
 *       count, damage type, strike position, and target PartEntity, then detonate sequentially so bosses
 *       with per-hit damage caps do not delete the player's accumulated combo while remaining fair to native
 *       DPS caps and phase transitions.</li>
 *   <li>Multi-mod safety: players are never tick-frozen, block-entity freezing defaults to OFF,
 *       entity-type exemptions are configurable, and frozen-entity teleports/self-buffs are cleanly guarded
 *       via standard Forge events and position anchors.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class TimeStopSystem {
    private static final int MAX_BANKED_HITS = 24;
    private static final float MAX_ACCUMULATED_DAMAGE = 2048.0F;
    /** Ticks between sequential Time Shatter hits after a sphere ends (0.20 s). */
    public static final int SHATTER_INTERVAL_TICKS = 4;

    private static final Map<UUID, TimeStopSphere> ACTIVE_BY_OWNER = new HashMap<>();
    private static final Map<UUID, DeferredDamage> DEFERRED_DAMAGE = new HashMap<>();
    private static final Map<UUID, PendingBurst> ACTIVE_SHATTER_BURSTS = new HashMap<>();
    private static final Map<UUID, FrozenAnchor> FROZEN_ANCHORS = new HashMap<>();
    private static final ThreadLocal<Boolean> RELEASING_DAMAGE = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final ThreadLocal<Entity> DIRECT_HIT_TARGET = new ThreadLocal<>();

    private record FrozenAnchor(
            ResourceKey<Level> dimension,
            UUID ownerId,
            Vec3 pos,
            float yRot,
            float xRot
    ) {}

    private record BankedHit(
            float amount,
            @Nullable UUID attackerId,
            @Nullable ResourceKey<DamageType> damageTypeKey,
            @Nullable Vec3 sourcePos,
            @Nullable WeakReference<PartEntity<?>> targetPart,
            boolean alreadyPartValidated
    ) {
        BankedHit withAddedAmount(float extra) {
            return new BankedHit(amount + extra, attackerId, damageTypeKey, sourcePos, targetPart, alreadyPartValidated);
        }
    }

    private static final class DeferredDamage {
        final ResourceKey<Level> dimension;
        final UUID targetId;
        final List<BankedHit> hits = new ArrayList<>();
        float accumulatedDamage;
        Vec3 accumulatedKnockback = Vec3.ZERO;
        long lastHitGameTime = -100L;

        DeferredDamage(ResourceKey<Level> dimension, UUID targetId) {
            this.dimension = dimension;
            this.targetId = targetId;
        }

        void add(float amount, @Nullable UUID attackerId, @Nullable ResourceKey<DamageType> damageTypeKey,
                 @Nullable Vec3 sourcePos, @Nullable PartEntity<?> targetPart, boolean alreadyPartValidated,
                 Vec3 knockback, long now) {
            // Brief throttle prevents degenerate per-tick aura stacking while allowing rapid melee/gunfire combos
            if (now == lastHitGameTime && amount < 1.5F) return;
            float remainingBudget = Math.max(0.0F, MAX_ACCUMULATED_DAMAGE - this.accumulatedDamage);
            float accepted = Math.min(remainingBudget, amount);
            if (accepted <= 0.0F) return;

            this.accumulatedDamage += accepted;
            WeakReference<PartEntity<?>> partRef = targetPart != null ? new WeakReference<>(targetPart) : null;
            if (hits.size() < MAX_BANKED_HITS) {
                hits.add(new BankedHit(accepted, attackerId, damageTypeKey, sourcePos, partRef, alreadyPartValidated));
            } else {
                int lastIdx = hits.size() - 1;
                hits.set(lastIdx, hits.get(lastIdx).withAddedAmount(accepted));
            }
            this.accumulatedKnockback = this.accumulatedKnockback.add(knockback);
            this.lastHitGameTime = now;
        }

        int hitCount() {
            return hits.size();
        }
    }

    private static final class PendingBurst {
        final ResourceKey<Level> dimension;
        final UUID targetId;
        final Deque<BankedHit> remainingHits = new ArrayDeque<>();
        Vec3 accumulatedKnockback;
        int totalHits;
        int deliveredHits;
        int cooldownTicks;

        PendingBurst(ResourceKey<Level> dimension, UUID targetId, List<BankedHit> hits, Vec3 knockback) {
            this.dimension = dimension;
            this.targetId = targetId;
            this.remainingHits.addAll(hits);
            this.accumulatedKnockback = knockback;
            this.totalHits = hits.size();
        }

        void merge(List<BankedHit> extraHits, Vec3 extraKnockback) {
            this.remainingHits.addAll(extraHits);
            this.accumulatedKnockback = this.accumulatedKnockback.add(extraKnockback);
            this.totalHits += extraHits.size();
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

        TimeStopSphere existing = ACTIVE_BY_OWNER.get(player.getUUID());
        if (existing != null) {
            endSphere(player.server, existing, player, true);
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
        ACTIVE_BY_OWNER.put(player.getUUID(), sphere);

        syncDimension(level);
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
        TimeStopSphere sphere = ACTIVE_BY_OWNER.get(player.getUUID());
        if (sphere != null) {
            endSphere(player.server, sphere, player, false);
        }
    }

    public static boolean hasActiveSphere(UUID ownerId) {
        return ACTIVE_BY_OWNER.containsKey(ownerId);
    }

    @Nullable
    private static TimeStopSphere findFreezingSphere(Entity subject) {
        ResourceKey<Level> dim = subject.level().dimension();
        FrozenAnchor existingAnchor = FROZEN_ANCHORS.get(subject.getUUID());
        if (existingAnchor != null && existingAnchor.dimension().equals(dim)) {
            TimeStopSphere anchorSphere = ACTIVE_BY_OWNER.get(existingAnchor.ownerId());
            if (anchorSphere != null && anchorSphere.dimension().equals(dim)) {
                return anchorSphere;
            }
        }

        Vec3 pos = subject.position();
        AABB box = subject.getBoundingBox();
        PartEntity<?>[] parts = subject.isMultipartEntity() ? subject.getParts() : null;
        for (TimeStopSphere sphere : ACTIVE_BY_OWNER.values()) {
            if (!sphere.dimension().equals(dim)) continue;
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
        if (entity == null || ACTIVE_BY_OWNER.isEmpty()) return false;
        // Players and White Rabbit companions are exempt so movement/network stay responsive
        if (entity instanceof Player || entity instanceof WonderlandCompanion) return false;
        // Unwrap Twilight Forest / Forge multipart entities (Naga segments, Hydra heads, Leviathan parts)
        Entity subject = entity instanceof PartEntity<?> part ? part.getParent() : entity;
        if (subject == null || subject instanceof Player || subject instanceof WonderlandCompanion) return false;
        if (isExemptByConfig(subject)) return false;

        return findFreezingSphere(subject) != null;
    }

    /** Captures a frozen entity's initial world pose so external pre-hurt teleports cannot move it while frozen. */
    public static void recordFrozenAnchor(@Nullable Entity entity) {
        if (entity == null || entity.level().isClientSide() || ACTIVE_BY_OWNER.isEmpty()) return;
        Entity subject = entity instanceof PartEntity<?> part ? part.getParent() : entity;
        if (subject == null || subject instanceof Player || subject instanceof WonderlandCompanion) return;
        if (FROZEN_ANCHORS.containsKey(subject.getUUID())) return;
        TimeStopSphere sphere = findFreezingSphere(subject);
        if (sphere == null) return;
        FROZEN_ANCHORS.put(subject.getUUID(), new FrozenAnchor(
                subject.level().dimension(),
                sphere.ownerId(),
                subject.position(),
                subject.getYRot(),
                subject.getXRot()
        ));
    }

    private static void restoreFrozenAnchorIfDrifted(Entity subject) {
        FrozenAnchor anchor = FROZEN_ANCHORS.get(subject.getUUID());
        if (anchor == null || !anchor.dimension().equals(subject.level().dimension())) return;
        if (!ACTIVE_BY_OWNER.containsKey(anchor.ownerId())) return;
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
        if (ACTIVE_BY_OWNER.isEmpty() || !WonderlandConfig.TIME_STOP_FREEZE_BLOCK_ENTITIES.get()) {
            return false;
        }
        ResourceKey<Level> dim = level.dimension();
        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 0.5;
        double cz = pos.getZ() + 0.5;
        for (TimeStopSphere sphere : ACTIVE_BY_OWNER.values()) {
            if (sphere.dimension().equals(dim) && sphere.contains(cx, cy, cz)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isExemptByConfig(Entity entity) {
        List<? extends String> exempt = WonderlandConfig.TIME_STOP_EXEMPT_ENTITIES.get();
        if (exempt.isEmpty()) return false;
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        return key != null && exempt.contains(key.toString());
    }

    /**
     * Pre-hurt banking entry point for direct Wonderland weapons (e.g. Revolver) so struck frozen
     * entities bank their hit and exact PartEntity cleanly without triggering pre-event side effects.
     */
    public static boolean tryBankFrozenHit(@Nullable Entity rawTarget, DamageSource source, float amount) {
        if (RELEASING_DAMAGE.get() || rawTarget == null || source == null || amount <= 0.0F) return false;
        if (source.is(DamageTypes.GENERIC_KILL)) return false;

        PartEntity<?> directPart = rawTarget instanceof PartEntity<?> part ? part : null;
        Entity unwrapped = directPart != null ? directPart.getParent() : rawTarget;
        if (!(unwrapped instanceof LivingEntity target) || !target.isAlive()) return false;
        if (target.level().isClientSide() || !(target.level() instanceof ServerLevel level)) return false;
        if (!isEntityFrozen(target)) return false;

        recordFrozenAnchor(target);
        bankFrozenHit(level, target, directPart, false, source, amount);
        return true;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (ACTIVE_BY_OWNER.isEmpty() && ACTIVE_SHATTER_BURSTS.isEmpty() && FROZEN_ANCHORS.isEmpty()) return;

        MinecraftServer server = event.getServer();
        if (!ACTIVE_BY_OWNER.isEmpty()) {
            Set<ResourceKey<Level>> dirtyDims = new HashSet<>();
            List<TimeStopSphere> expired = new ArrayList<>();

            for (TimeStopSphere sphere : ACTIVE_BY_OWNER.values()) {
                ServerPlayer owner = server.getPlayerList().getPlayer(sphere.ownerId());
                if (owner == null || !owner.isAlive() || owner.isSpectator()
                        || !CompanionVessel.isEmbodiedAsRabbit(owner)
                        || sphere.tick()) {
                    expired.add(sphere);
                } else if (sphere.remainingTicks() % 20 == 0) {
                    dirtyDims.add(sphere.dimension());
                }
            }

            for (TimeStopSphere sphere : expired) {
                ServerPlayer owner = server.getPlayerList().getPlayer(sphere.ownerId());
                endSphere(server, sphere, owner, false);
            }

            for (ResourceKey<Level> dim : dirtyDims) {
                ServerLevel level = server.getLevel(dim);
                if (level != null) syncDimension(level);
            }
        }

        enforceFrozenAnchors(server);
        tickShatterBursts(server);
    }

    private static void enforceFrozenAnchors(MinecraftServer server) {
        if (FROZEN_ANCHORS.isEmpty()) return;
        Iterator<Map.Entry<UUID, FrozenAnchor>> it = FROZEN_ANCHORS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, FrozenAnchor> entry = it.next();
            FrozenAnchor anchor = entry.getValue();
            if (!ACTIVE_BY_OWNER.containsKey(anchor.ownerId())) {
                it.remove();
                continue;
            }
            ServerLevel level = server.getLevel(anchor.dimension());
            if (level == null) {
                it.remove();
                continue;
            }
            Entity entity = level.getEntity(entry.getKey());
            if (entity == null || !entity.isAlive()) {
                it.remove();
                continue;
            }
            restoreFrozenAnchorIfDrifted(entity);
        }
    }

    private static void tickShatterBursts(MinecraftServer server) {
        if (ACTIVE_SHATTER_BURSTS.isEmpty()) return;
        List<PendingBurst> ready = new ArrayList<>();
        Iterator<Map.Entry<UUID, PendingBurst>> it = ACTIVE_SHATTER_BURSTS.entrySet().iterator();
        while (it.hasNext()) {
            PendingBurst burst = it.next().getValue();
            ServerLevel level = server.getLevel(burst.dimension);
            if (level == null || burst.remainingHits.isEmpty()) {
                it.remove();
                continue;
            }
            Entity raw = level.getEntity(burst.targetId);
            if (!(raw instanceof LivingEntity target) || !target.isAlive()) {
                it.remove();
                continue;
            }
            // If another Time Stop re-freezes the target mid-barrage, suspend remaining shatter hits
            if (isEntityFrozen(target)) {
                burst.cooldownTicks = Math.max(1, burst.cooldownTicks);
                continue;
            }
            if (burst.cooldownTicks > 0) {
                burst.cooldownTicks--;
                continue;
            }
            ready.add(burst);
        }

        if (ready.isEmpty()) return;
        RELEASING_DAMAGE.set(Boolean.TRUE);
        try {
            for (PendingBurst burst : ready) {
                ServerLevel level = server.getLevel(burst.dimension);
                if (level == null) {
                    ACTIVE_SHATTER_BURSTS.remove(burst.targetId);
                    continue;
                }
                Entity raw = level.getEntity(burst.targetId);
                if (!(raw instanceof LivingEntity target) || !target.isAlive()) {
                    ACTIVE_SHATTER_BURSTS.remove(burst.targetId);
                    continue;
                }
                deliverNextShatterHit(level, target, burst);
                if (!target.isAlive() || burst.remainingHits.isEmpty()) {
                    ACTIVE_SHATTER_BURSTS.remove(burst.targetId);
                } else {
                    burst.cooldownTicks = SHATTER_INTERVAL_TICKS;
                }
            }
        } finally {
            RELEASING_DAMAGE.set(Boolean.FALSE);
        }
    }

    private static void endSphere(MinecraftServer server, TimeStopSphere sphere,
                                  @Nullable ServerPlayer owner, boolean manualCancel) {
        if (ACTIVE_BY_OWNER.remove(sphere.ownerId(), sphere)) {
            FROZEN_ANCHORS.entrySet().removeIf(e -> e.getValue().ownerId().equals(sphere.ownerId()));
            ServerLevel level = server.getLevel(sphere.dimension());
            if (level != null) {
                syncDimension(level);
                releaseDeferredDamageInSphere(level, sphere);
                Vec3 c = sphere.center();
                level.playSound(null, BlockPos.containing(c), SoundEvents.AMETHYST_BLOCK_RESONATE,
                        SoundSource.PLAYERS, 0.95F, 1.25F);
                level.playSound(null, BlockPos.containing(c), SoundEvents.BEACON_DEACTIVATE,
                        SoundSource.PLAYERS, 0.65F, 1.15F);
                level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 24, 1.2, 1.0, 1.2, 0.08);
            }
            if (owner != null && !owner.getAbilities().instabuild) {
                int cd = WonderlandConfig.TIME_STOP_COOLDOWN_TICKS.get();
                owner.getCooldowns().addCooldown(WonderlandItems.RABBIT_POCKET_WATCH.get(), cd);
            }
        }
    }

    private static void releaseDeferredDamageInSphere(ServerLevel level, TimeStopSphere sphere) {
        if (DEFERRED_DAMAGE.isEmpty()) return;
        List<DeferredDamage> toRelease = new ArrayList<>();
        Iterator<Map.Entry<UUID, DeferredDamage>> it = DEFERRED_DAMAGE.entrySet().iterator();
        while (it.hasNext()) {
            DeferredDamage entry = it.next().getValue();
            if (!entry.dimension.equals(sphere.dimension())) continue;
            Entity raw = level.getEntity(entry.targetId);
            if (raw == null || !raw.isAlive()) {
                it.remove();
                continue;
            }
            // Only detonate if no other active sphere still freezes this target
            if (!isEntityFrozen(raw)) {
                toRelease.add(entry);
                it.remove();
            }
        }
        if (toRelease.isEmpty()) return;

        RELEASING_DAMAGE.set(Boolean.TRUE);
        try {
            for (DeferredDamage entry : toRelease) {
                Entity raw = level.getEntity(entry.targetId);
                if (!(raw instanceof LivingEntity target) || !target.isAlive() || entry.hits.isEmpty()) {
                    continue;
                }
                PendingBurst existing = ACTIVE_SHATTER_BURSTS.get(entry.targetId);
                PendingBurst burst;
                if (existing != null && existing.dimension.equals(entry.dimension)) {
                    existing.merge(entry.hits, entry.accumulatedKnockback);
                    burst = existing;
                } else {
                    burst = new PendingBurst(entry.dimension, entry.targetId, entry.hits, entry.accumulatedKnockback);
                }

                // Detonate the first strike immediately on resume so single-hit kills and instant feedback trigger right away
                deliverNextShatterHit(level, target, burst);
                if (target.isAlive() && !burst.remainingHits.isEmpty()) {
                    burst.cooldownTicks = SHATTER_INTERVAL_TICKS;
                    ACTIVE_SHATTER_BURSTS.put(entry.targetId, burst);
                } else {
                    ACTIVE_SHATTER_BURSTS.remove(entry.targetId);
                }
            }
        } finally {
            RELEASING_DAMAGE.set(Boolean.FALSE);
        }
    }

    private static void deliverNextShatterHit(ServerLevel level, LivingEntity target, PendingBurst burst) {
        BankedHit hit = burst.remainingHits.pollFirst();
        if (hit == null || hit.amount() <= 0.0F) return;

        ServerPlayer attacker = hit.attackerId() != null
                ? level.getServer().getPlayerList().getPlayer(hit.attackerId()) : null;
        DamageSource source = buildReplaySource(level, attacker, hit);

        target.invulnerableTime = 0;
        PartEntity<?> struckPart = hit.targetPart() != null ? hit.targetPart().get() : null;
        if (hit.alreadyPartValidated() && (target instanceof Hydra || target instanceof EnderDragon)) {
            // attackEntityFromPart already applied range/open-mouth/armor-multiplier checks before LivingAttackEvent;
            // finish through LivingEntity.actuallyHurt so parent.hurt() does not drop it and part armor is not applied twice.
            if (!target.isInvulnerableTo(source)) {
                if (attacker != null) {
                    target.setLastHurtByPlayer(attacker);
                }
                ((LivingEntityHurtInvoker) target).twilightWonderland$actuallyHurt(source, hit.amount());
                target.hurtTime = 10;
                target.hurtDuration = 10;
                if (target.isDeadOrDying()) {
                    target.die(source);
                }
            }
        } else if (struckPart != null && struckPart.isAlive() && struckPart.getParent() == target) {
            struckPart.hurt(source, hit.amount());
        } else {
            boolean landed = target.hurt(source, hit.amount());
            if (!landed && target.isAlive() && target.isMultipartEntity()) {
                PartEntity<?> fallback = nearestPart(target, hit.sourcePos());
                if (fallback != null) {
                    fallback.hurt(source, hit.amount());
                }
            }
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

    private static DamageSource buildReplaySource(ServerLevel level, @Nullable ServerPlayer attacker, BankedHit hit) {
        Holder<DamageType> typeHolder = resolveDamageType(level, hit.damageTypeKey(), attacker != null);
        if (hit.sourcePos() != null) {
            return new DamageSource(typeHolder, attacker, attacker, hit.sourcePos());
        }
        if (attacker != null) {
            return new DamageSource(typeHolder, attacker, attacker);
        }
        return new DamageSource(typeHolder);
    }

    private static Holder<DamageType> resolveDamageType(ServerLevel level, @Nullable ResourceKey<DamageType> key, boolean hasAttacker) {
        var registry = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        if (key != null) {
            var holder = registry.getHolder(key);
            if (holder.isPresent()) return holder.get();
        }
        return registry.getHolderOrThrow(hasAttacker ? DamageTypes.PLAYER_ATTACK : DamageTypes.MAGIC);
    }

    @Nullable
    private static PartEntity<?> nearestPart(LivingEntity parent, @Nullable Vec3 reference) {
        PartEntity<?>[] parts = parent.getParts();
        if (parts == null || parts.length == 0) return null;
        Vec3 ref = reference != null ? reference : parent.position();
        PartEntity<?> best = null;
        double bestDistSqr = Double.MAX_VALUE;
        for (PartEntity<?> part : parts) {
            if (part == null || !part.isAlive() || part.getBbWidth() <= 0.0F || part.getBbHeight() <= 0.0F) continue;
            double d = part.position().distanceToSqr(ref);
            if (d < bestDistSqr) {
                bestDistSqr = d;
                best = part;
            }
        }
        return best;
    }

    /**
     * Intercepts attacks on frozen entities BEFORE LivingEntity.hurt sets hurtTime=10 or broadcasts
     * ClientboundHurtAnimationPacket, so frozen mobs never get stuck solid-red while banking deferred damage!
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingAttack(LivingAttackEvent event) {
        if (RELEASING_DAMAGE.get() || event.isCanceled() || event.getAmount() <= 0.0F) return;
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide() || !(target.level() instanceof ServerLevel level)) return;
        if (event.getSource().is(DamageTypes.GENERIC_KILL)) return;
        if (!isEntityFrozen(target)) return;

        recordFrozenAnchor(target);
        restoreFrozenAnchorIfDrifted(target);

        PartEntity<?> directPart = null;
        Entity directTarget = DIRECT_HIT_TARGET.get();
        if (directTarget instanceof PartEntity<?> part && part.getParent() == target) {
            directPart = part;
        }
        bankFrozenHit(level, target, directPart, true, event.getSource(), event.getAmount());

        // Cancel before hurtTime / red flash / knockback ever trigger
        event.setCanceled(true);
        target.invulnerableTime = 0;
    }

    private static void bankFrozenHit(ServerLevel level, LivingEntity target, @Nullable PartEntity<?> directPart,
                                      boolean alreadyPartValidated, DamageSource source, float amount) {
        Entity attacker = source.getEntity();
        UUID attackerId = attacker instanceof ServerPlayer p ? p.getUUID() : null;
        Vec3 sourcePos = source.getSourcePosition();
        if (sourcePos == null && attacker != null) {
            sourcePos = attacker.position();
        }
        ResourceKey<DamageType> damageTypeKey = source.typeHolder().unwrapKey().orElse(null);

        Vec3 kb = Vec3.ZERO;
        if (attacker != null) {
            Vec3 away = target.position().subtract(attacker.position());
            Vec3 horiz = new Vec3(away.x, 0.0, away.z);
            if (horiz.lengthSqr() > 1e-4) {
                kb = horiz.normalize().scale(0.38).add(0.0, 0.10, 0.0);
            }
        }

        DeferredDamage entry = DEFERRED_DAMAGE.computeIfAbsent(target.getUUID(),
                id -> new DeferredDamage(level.dimension(), id));
        entry.add(amount, attackerId, damageTypeKey, sourcePos, directPart, alreadyPartValidated, kb, level.getGameTime());

        level.sendParticles(ParticleTypes.END_ROD,
                target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                6, 0.28, 0.32, 0.28, 0.03);
        level.sendParticles(ParticleTypes.CRIT,
                target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                5, 0.25, 0.30, 0.25, 0.04);
        float pitch = Math.min(1.9F, 1.05F + entry.hitCount() * 0.10F);
        level.playSound(null, target.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 0.68F, pitch);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingKnockBack(LivingKnockBackEvent event) {
        if (!RELEASING_DAMAGE.get() && isEntityFrozen(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityTeleport(EntityTeleportEvent event) {
        if (!RELEASING_DAMAGE.get() && isEntityFrozen(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMobEffectApplicable(MobEffectEvent.Applicable event) {
        if (!RELEASING_DAMAGE.get() && isEntityFrozen(event.getEntity())) {
            event.setResult(Event.Result.DENY);
        }
    }

    private static List<TimeStopNetwork.ZoneSnapshot> snapshotsFor(ResourceKey<Level> dim) {
        List<TimeStopNetwork.ZoneSnapshot> out = new ArrayList<>();
        for (TimeStopSphere s : ACTIVE_BY_OWNER.values()) {
            if (s.dimension().equals(dim)) {
                out.add(new TimeStopNetwork.ZoneSnapshot(s.ownerId(),
                        s.center().x, s.center().y, s.center().z, s.radius(),
                        s.remainingTicks(), s.maxTicks()));
            }
        }
        return out;
    }

    private static void syncDimension(ServerLevel level) {
        TimeStopNetwork.broadcastDimensionZones(level, snapshotsFor(level.dimension()));
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerLevel level = player.serverLevel();
            TimeStopNetwork.sendZonesToPlayer(player, level.dimension().location(), snapshotsFor(level.dimension()));
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerLevel level = player.serverLevel();
            TimeStopNetwork.sendZonesToPlayer(player, level.dimension().location(), snapshotsFor(level.dimension()));
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            endForOwner(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE_BY_OWNER.clear();
        DEFERRED_DAMAGE.clear();
        ACTIVE_SHATTER_BURSTS.clear();
        FROZEN_ANCHORS.clear();
        DIRECT_HIT_TARGET.remove();
    }

    private TimeStopSystem() {}
}
