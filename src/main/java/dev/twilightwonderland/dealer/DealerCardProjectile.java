package dev.twilightwonderland.dealer;

import dev.twilightwonderland.messenger.MessengerEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Spinning razor playing card thrown by {@link DealerBoss}.
 * Normal crimson cards slice cleanly; gilded Trump Cards glow gold and can be batted back
 * by melee swings, arrows, firearms, or a timed shield block — dealing resonance damage,
 * building poise break, or triggering a backfire during {@link DealerBossAction#DEVILS_WAGER}.
 */
public class DealerCardProjectile extends ThrowableProjectile {
    private static final EntityDataAccessor<Boolean> GOLDEN =
            SynchedEntityData.defineId(DealerCardProjectile.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DEFLECTED =
            SynchedEntityData.defineId(DealerCardProjectile.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> WAGER_CARD =
            SynchedEntityData.defineId(DealerCardProjectile.class, EntityDataSerializers.BOOLEAN);

    private UUID sourceDealerUuid;
    private int lifeTicks;
    private int orbitTicks;
    private double orbitAngle;
    private double orbitRadius = 2.6;

    public DealerCardProjectile(EntityType<? extends DealerCardProjectile> type, Level level) {
        super(type, level);
    }

    public DealerCardProjectile(Level level, LivingEntity shooter, boolean golden, boolean wagerCard) {
        super(MessengerEntities.DEALER_CARD.get(), shooter, level);
        this.sourceDealerUuid = shooter.getUUID();
        this.entityData.set(GOLDEN, golden);
        this.entityData.set(WAGER_CARD, wagerCard);
    }

    public void configureOrbit(double startAngle, double radius, int durationTicks) {
        this.orbitAngle = startAngle;
        this.orbitRadius = radius;
        this.orbitTicks = durationTicks;
    }

    public boolean isGolden() { return entityData.get(GOLDEN); }
    public boolean isDeflected() { return entityData.get(DEFLECTED); }
    public boolean isWagerCard() { return entityData.get(WAGER_CARD); }

    @Override protected void defineSynchedData() {
        entityData.define(GOLDEN, false);
        entityData.define(DEFLECTED, false);
        entityData.define(WAGER_CARD, false);
    }

    @Override protected float getGravity() { return 0.0F; }
    @Override public boolean isPickable() { return isGolden(); }
    @Override public float getPickRadius() { return isGolden() ? 1.25F : 0.35F; }

    @Override
    public void tick() {
        super.tick();
        lifeTicks++;
        if (!level().isClientSide && lifeTicks > 110) {
            discard();
            return;
        }

        if (!level().isClientSide && orbitTicks > 0 && !isDeflected()) {
            orbitTicks--;
            DealerBoss owner = findSourceDealer();
            if (owner == null || !owner.isAlive() || owner.combat().action() != DealerBossAction.DEVILS_WAGER) {
                discard();
                return;
            }
            orbitAngle += 0.14;
            Vec3 center = owner.position().add(0, 1.55, 0);
            Vec3 next = center.add(Math.cos(orbitAngle) * orbitRadius, Math.sin(orbitAngle * 1.5) * 0.28,
                    Math.sin(orbitAngle) * orbitRadius);
            setPos(next.x, next.y, next.z);
            setDeltaMovement(Vec3.ZERO);
            if (orbitTicks == 0) {
                LivingEntity target = owner.getTarget();
                if (target != null && target.isAlive()) {
                    Vec3 dir = target.getEyePosition().subtract(position()).normalize();
                    setDeltaMovement(dir.scale(1.15));
                } else {
                    discard();
                }
            }
        } else if (!level().isClientSide && isDeflected()) {
            DealerBoss owner = findSourceDealer();
            if (owner != null && owner.isAlive()) {
                Vec3 toOwner = owner.position().add(0, 1.45, 0).subtract(position());
                double dist = toOwner.length();
                if (dist > 0.01) {
                    Vec3 desired = toOwner.scale(1.45 / dist);
                    setDeltaMovement(getDeltaMovement().lerp(desired, 0.38));
                }
            }
        }

        if (level().isClientSide) {
            if (isDeflected()) {
                if (tickCount % 2 == 0) {
                    level().addParticle(ParticleTypes.END_ROD, getX(), getY(), getZ(), 0, 0.01, 0);
                }
            } else if (isGolden()) {
                if (tickCount % 4 == 0) {
                    level().addParticle(ParticleTypes.END_ROD, getX(), getY(), getZ(), 0, 0.01, 0);
                }
            } else if (tickCount % 3 == 0) {
                level().addParticle(ParticleTypes.CRIT, getX(), getY(), getZ(), 0, 0, 0);
            }
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || !isGolden() || isDeflected()) return false;
        Entity attacker = source.getEntity();
        if (attacker instanceof DealerBoss) return false;
        deflectBy(attacker);
        return true;
    }

    public void deflectBy(Entity actor) {
        if (level().isClientSide || !isGolden() || isDeflected()) return;
        entityData.set(DEFLECTED, true);
        orbitTicks = 0;
        if (actor != null) setOwner(actor);
        DealerBoss dealer = findSourceDealer();
        Vec3 dir;
        if (dealer != null && dealer.isAlive()) {
            dir = dealer.position().add(0, 1.45, 0).subtract(position()).normalize();
        } else if (actor != null) {
            dir = actor.getLookAngle().normalize();
        } else {
            dir = getDeltaMovement().reverse().normalize();
        }
        setDeltaMovement(dir.scale(1.45));
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 1.0F, 1.35F);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.SHIELD_BLOCK,
                SoundSource.PLAYERS, 0.85F, 1.25F);
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.FLAME, getX(), getY(), getZ(), 10, 0.15, 0.15, 0.15, 0.06);
            sl.sendParticles(ParticleTypes.ENCHANTED_HIT, getX(), getY(), getZ(), 12, 0.2, 0.2, 0.2, 0.08);
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (level().isClientSide) return;
        Entity hit = result.getEntity();
        if (hit instanceof DealerBoss boss) {
            if (!isDeflected()) return;
            boss.onDeflectedTrumpCardHit(this, getOwner());
            discard();
            return;
        }
        if (hit == getOwner() && !isDeflected()) return;
        if (hit instanceof Player player && isGolden() && !isDeflected() && player.isBlocking()) {
            Vec3 toCard = position().subtract(player.getEyePosition()).normalize();
            if (player.getLookAngle().dot(toCard) > 0.2) {
                deflectBy(player);
                return;
            }
        }
        if (hit instanceof LivingEntity living) {
            float dmg = isGolden() ? 9.5F : 6.5F;
            Entity srcOwner = getOwner();
            DamageSource src = srcOwner instanceof LivingEntity l
                    ? damageSources().mobProjectile(this, l)
                    : damageSources().magic();
            living.hurt(src, dmg);
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
                    SoundSource.HOSTILE, 0.75F, 1.45F);
            if (level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.CRIT, getX(), getY(), getZ(), 8, 0.12, 0.12, 0.12, 0.08);
            }
        }
        discard();
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        if (level().isClientSide) return;
        if (orbitTicks > 0 && !isDeflected()) return;
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.ARROW_HIT,
                SoundSource.HOSTILE, 0.45F, 1.65F);
        discard();
    }

    private DealerBoss findSourceDealer() {
        if (sourceDealerUuid == null || !(level() instanceof ServerLevel sl)) return null;
        return sl.getEntity(sourceDealerUuid) instanceof DealerBoss b ? b : null;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (sourceDealerUuid != null) tag.putUUID("SourceDealer", sourceDealerUuid);
        tag.putBoolean("Golden", isGolden());
        tag.putBoolean("Deflected", isDeflected());
        tag.putBoolean("WagerCard", isWagerCard());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("SourceDealer")) sourceDealerUuid = tag.getUUID("SourceDealer");
        entityData.set(GOLDEN, tag.getBoolean("Golden"));
        entityData.set(DEFLECTED, tag.getBoolean("Deflected"));
        entityData.set(WAGER_CARD, tag.getBoolean("WagerCard"));
    }
}
