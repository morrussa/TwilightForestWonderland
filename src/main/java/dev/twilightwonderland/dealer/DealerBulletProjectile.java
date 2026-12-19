package dev.twilightwonderland.dealer;

import dev.twilightwonderland.combat.revolver.RevolverSounds;
import dev.twilightwonderland.messenger.MessengerEntities;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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

/**
 * Luminous cursed revolver bullet fired by {@link DealerBoss}.
 * Can be dodged laterally, absorbed by shields, or cleanly parried within the initial 10-tick shield raise
 * window for zero damage + poise build-up against the Dealer.
 */
public class DealerBulletProjectile extends ThrowableProjectile {
    private static final EntityDataAccessor<Boolean> GOLDEN_WAGER =
            SynchedEntityData.defineId(DealerBulletProjectile.class, EntityDataSerializers.BOOLEAN);
    private int lifeTicks;

    public DealerBulletProjectile(EntityType<? extends DealerBulletProjectile> type, Level level) {
        super(type, level);
    }

    public DealerBulletProjectile(Level level, LivingEntity shooter, boolean goldenWager) {
        super(MessengerEntities.DEALER_BULLET.get(), shooter, level);
        entityData.set(GOLDEN_WAGER, goldenWager);
    }

    public boolean isGoldenWager() { return entityData.get(GOLDEN_WAGER); }

    @Override protected void defineSynchedData() {
        entityData.define(GOLDEN_WAGER, false);
    }

    @Override protected float getGravity() { return 0.0F; }

    @Override
    public void tick() {
        super.tick();
        lifeTicks++;
        if (!level().isClientSide && lifeTicks > 45) {
            discard();
            return;
        }
        if (level().isClientSide) {
            if (tickCount % 2 == 0) {
                level().addParticle(isGoldenWager() ? ParticleTypes.FLAME : ParticleTypes.SOUL_FIRE_FLAME,
                        getX(), getY(), getZ(), 0, 0, 0);
            }
            if (tickCount % 3 == 0) {
                level().addParticle(ParticleTypes.SMOKE, getX(), getY(), getZ(), 0, 0.01, 0);
            }
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (level().isClientSide) return;
        Entity hit = result.getEntity();
        Entity shooter = getOwner();
        if (hit == shooter) return;
        if (hit instanceof Player player && player.isBlocking()) {
            Vec3 toBullet = position().subtract(player.getEyePosition()).normalize();
            if (player.getLookAngle().dot(toBullet) > 0.15) {
                boolean perfectParry = player.getTicksUsingItem() <= 10;
                level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        perfectParry ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.SHIELD_BLOCK,
                        SoundSource.PLAYERS, 1.0F, perfectParry ? 1.4F : 0.95F);
                if (level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.CRIT, getX(), getY(), getZ(), 14, 0.2, 0.2, 0.2, 0.12);
                }
                if (perfectParry && shooter instanceof DealerBoss boss) {
                    boss.onPerfectShieldParry(player);
                } else if (isGoldenWager()) {
                    player.disableShield(true);
                }
                discard();
                return;
            }
        }
        if (hit instanceof LivingEntity living) {
            float dmg = isGoldenWager() ? 16.0F : 10.0F;
            DamageSource src = shooter instanceof LivingEntity l
                    ? damageSources().mobProjectile(this, l)
                    : damageSources().magic();
            if (living.hurt(src, dmg)) {
                level().playSound(null, getX(), getY(), getZ(), RevolverSounds.HIT_ENTITY.get(),
                        SoundSource.HOSTILE, 0.85F, isGoldenWager() ? 0.78F : 0.96F);
                if (living instanceof ServerPlayer sp) {
                    PlayerSen.set(sp, Math.max(0, PlayerSen.get(sp) - (isGoldenWager() ? 6 : 2)));
                }
            }
        }
        discard();
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        if (level().isClientSide) return;
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.SMOKE, getX(), getY(), getZ(), 8, 0.1, 0.1, 0.1, 0.03);
            sl.sendParticles(ParticleTypes.CRIT, getX(), getY(), getZ(), 6, 0.12, 0.12, 0.12, 0.08);
        }
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.BASALT_BREAK, SoundSource.HOSTILE, 0.55F, 1.4F);
        discard();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("GoldenWager", isGoldenWager());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(GOLDEN_WAGER, tag.getBoolean("GoldenWager"));
    }
}
