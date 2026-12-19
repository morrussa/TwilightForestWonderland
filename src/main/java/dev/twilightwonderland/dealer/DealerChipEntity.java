package dev.twilightwonderland.dealer;

import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.messenger.MessengerEntities;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.network.NetworkHooks;

import java.util.UUID;

/**
 * Glowing roulette chip mine tossed onto the floor by {@link DealerBoss}.
 * After 26 ticks (1.3s), it bursts for magic damage and a -4 SEN chill.
 * Counterplay: striking or shooting a chip before it detonates "cashes it in",
 * neutralizing the blast and granting +4 SEN and 4s of Speed I.
 */
public class DealerChipEntity extends Entity {
    public static final int FUSE_TICKS = 26;
    private static final double BLAST_RADIUS = 2.6;
    private static final EntityDataAccessor<Integer> AGE =
            SynchedEntityData.defineId(DealerChipEntity.class, EntityDataSerializers.INT);

    private UUID ownerUuid;

    public DealerChipEntity(EntityType<? extends DealerChipEntity> type, Level level) {
        super(type, level);
    }

    public DealerChipEntity(Level level, double x, double y, double z, UUID ownerUuid) {
        super(MessengerEntities.DEALER_CHIP.get(), level);
        this.ownerUuid = ownerUuid;
        setPos(x, y, z);
    }

    public int fuseAge() { return entityData.get(AGE); }
    public float fuseProgress() { return Math.min(1.0F, fuseAge() / (float) FUSE_TICKS); }

    @Override protected void defineSynchedData() { entityData.define(AGE, 0); }
    @Override public boolean isPickable() { return true; }
    @Override public float getPickRadius() { return 0.45F; }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        int age = fuseAge() + 1;
        entityData.set(AGE, age);
        if (age == 6 || age == 14 || age == 20) {
            level().playSound(null, getX(), getY(), getZ(), PocketWatchSounds.TICK.get(),
                    SoundSource.HOSTILE, 0.75F, 0.95F + age * 0.025F);
        }
        if (age % 3 == 0 && level() instanceof ServerLevel sl) {
            double r = 0.5 + fuseProgress() * 1.4;
            for (int i = 0; i < 6; i++) {
                double a = (i / 6.0) * Math.PI * 2.0 + age * 0.2;
                sl.sendParticles(ParticleTypes.FLAME, getX() + Math.cos(a) * r, getY() + 0.12,
                        getZ() + Math.sin(a) * r, 1, 0, 0.02, 0, 0);
            }
        }
        if (age >= FUSE_TICKS) {
            detonate();
        }
    }

    private void detonate() {
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.FLAME, getX(), getY() + 0.25, getZ(), 22, 0.9, 0.35, 0.9, 0.06);
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 0.25, getZ(), 14, 0.8, 0.4, 0.8, 0.05);
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.25, getZ(), 10, 0.6, 0.3, 0.6, 0.03);
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 0.9F, 0.78F);
            Entity owner = ownerUuid != null ? sl.getEntity(ownerUuid) : null;
            AABB box = getBoundingBox().inflate(BLAST_RADIUS, 1.6, BLAST_RADIUS);
            for (LivingEntity target : sl.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e.isAlive() && !(e instanceof DealerBoss))) {
                if (target.distanceToSqr(this) > BLAST_RADIUS * BLAST_RADIUS) continue;
                DamageSource src = owner instanceof LivingEntity l
                        ? damageSources().indirectMagic(this, l)
                        : damageSources().magic();
                if (target.hurt(src, 8.0F) && target instanceof ServerPlayer sp) {
                    PlayerSen.set(sp, Math.max(0, PlayerSen.get(sp) - 4));
                }
            }
        }
        discard();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved()) return false;
        Entity attacker = source.getEntity();
        if (attacker instanceof DealerBoss) return false;
        // Counterplay: cash in the chip before detonation for +4 SEN & Speed I!
        if (attacker instanceof ServerPlayer sp) {
            PlayerSen.set(sp, Math.min(100, PlayerSen.get(sp) + 4));
            sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 80, 0, false, true));
        }
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 0.25, getZ(), 14, 0.35, 0.3, 0.35, 0.06);
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.PLAYERS, 0.9F, 1.45F);
        }
        discard();
        return true;
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) ownerUuid = tag.getUUID("Owner");
        entityData.set(AGE, tag.getInt("Age"));
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
        tag.putInt("Age", fuseAge());
    }

    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
