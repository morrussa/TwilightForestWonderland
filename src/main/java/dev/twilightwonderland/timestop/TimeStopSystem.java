package dev.twilightwonderland.timestop;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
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
 *   <li>Rock-solid Vanilla & Twilight Forest compatibility (including multipart bosses like Naga & Hydra).</li>
 *   <li>Deferred damage burst: hits landed on frozen entities accumulate cleanly and detonate
 *       simultaneously when the sphere ends.</li>
 *   <li>Multi-mod safety: players are never tick-frozen (avoids server movement-hack disconnects),
 *       block-entity freezing defaults to OFF, and entity-type exemptions are configurable.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class TimeStopSystem {
    private static final Map<UUID, TimeStopSphere> ACTIVE_BY_OWNER = new HashMap<>();
    private static final Map<UUID, DeferredDamage> DEFERRED_DAMAGE = new HashMap<>();
    private static final ThreadLocal<Boolean> RELEASING_DAMAGE = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static final class DeferredDamage {
        final ResourceKey<Level> dimension;
        final UUID targetId;
        float accumulatedDamage;
        int hitCount;
        @Nullable UUID lastAttackerId;
        Vec3 accumulatedKnockback = Vec3.ZERO;
        long lastHitGameTime = -100L;

        DeferredDamage(ResourceKey<Level> dimension, UUID targetId) {
            this.dimension = dimension;
            this.targetId = targetId;
        }

        void add(float amount, @Nullable UUID attackerId, Vec3 knockback, long now) {
            // Brief 2-tick throttle per tick prevents degenerate per-tick aura stacking while allowing rapid melee/gunfire combos
            if (now == lastHitGameTime && amount < 1.5F) return;
            this.accumulatedDamage = Math.min(2048.0F, this.accumulatedDamage + amount);
            this.hitCount++;
            if (attackerId != null) this.lastAttackerId = attackerId;
            this.accumulatedKnockback = this.accumulatedKnockback.add(knockback);
            this.lastHitGameTime = now;
        }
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

    public static boolean isEntityFrozen(@Nullable Entity entity) {
        if (entity == null || ACTIVE_BY_OWNER.isEmpty()) return false;
        // Players and White Rabbit companions are exempt so movement/network stay responsive
        if (entity instanceof Player || entity instanceof WonderlandCompanion) return false;
        // Unwrap Twilight Forest / Forge multipart entities (Naga segments, Hydra heads) to their parent
        Entity subject = entity instanceof PartEntity<?> part ? part.getParent() : entity;
        if (subject == null || subject instanceof Player) return false;
        if (isExemptByConfig(subject)) return false;

        ResourceKey<Level> dim = subject.level().dimension();
        Vec3 pos = subject.position();
        for (TimeStopSphere sphere : ACTIVE_BY_OWNER.values()) {
            if (sphere.dimension().equals(dim) && sphere.contains(pos)) {
                return true;
            }
        }
        return false;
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

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE_BY_OWNER.isEmpty()) return;
        MinecraftServer server = event.getServer();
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

    private static void endSphere(MinecraftServer server, TimeStopSphere sphere,
                                  @Nullable ServerPlayer owner, boolean manualCancel) {
        if (ACTIVE_BY_OWNER.remove(sphere.ownerId(), sphere)) {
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
                if (!(raw instanceof LivingEntity target) || !target.isAlive() || entry.accumulatedDamage <= 0.0F) {
                    continue;
                }
                ServerPlayer attacker = entry.lastAttackerId != null
                        ? level.getServer().getPlayerList().getPlayer(entry.lastAttackerId) : null;
                DamageSource source = attacker != null
                        ? level.damageSources().playerAttack(attacker)
                        : level.damageSources().magic();

                target.invulnerableTime = 0;
                target.hurt(source, entry.accumulatedDamage);
                if (entry.accumulatedKnockback.lengthSqr() > 1e-4) {
                    Vec3 clamped = entry.accumulatedKnockback.length() > 1.8
                            ? entry.accumulatedKnockback.normalize().scale(1.8)
                            : entry.accumulatedKnockback;
                    target.push(clamped.x, Math.min(0.55, Math.max(0.18, clamped.y)), clamped.z);
                    target.hurtMarked = true;
                }
                level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                        target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                        Math.min(4, 1 + entry.hitCount / 2), 0.3, 0.25, 0.3, 0.0);
                level.sendParticles(ParticleTypes.CRIT,
                        target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                        Math.min(36, 10 + entry.hitCount * 4), 0.42, 0.45, 0.42, 0.18);
                level.sendParticles(ParticleTypes.END_ROD,
                        target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                        Math.min(20, 6 + entry.hitCount * 2), 0.35, 0.4, 0.35, 0.10);
                level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                        target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                        16, 0.35, 0.4, 0.35, 0.08);
                level.playSound(null, target.blockPosition(), SoundEvents.GLASS_BREAK,
                        SoundSource.PLAYERS, 0.85F, 1.32F);
            }
        } finally {
            RELEASING_DAMAGE.set(Boolean.FALSE);
        }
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

        Entity attacker = event.getSource().getEntity();
        UUID attackerId = attacker instanceof ServerPlayer p ? p.getUUID() : null;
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
        entry.add(event.getAmount(), attackerId, kb, level.getGameTime());

        // Cancel before hurtTime / red flash / knockback ever trigger; spawn crisp frozen-impact sparks instead!
        event.setCanceled(true);
        target.invulnerableTime = 0;

        level.sendParticles(ParticleTypes.END_ROD,
                target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                6, 0.28, 0.32, 0.28, 0.03);
        level.sendParticles(ParticleTypes.CRIT,
                target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                5, 0.25, 0.30, 0.25, 0.04);
        float pitch = Math.min(1.9F, 1.05F + entry.hitCount * 0.10F);
        level.playSound(null, target.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 0.68F, pitch);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingKnockBack(LivingKnockBackEvent event) {
        if (!RELEASING_DAMAGE.get() && isEntityFrozen(event.getEntity())) {
            event.setCanceled(true);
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
    }

    private TimeStopSystem() {}
}
