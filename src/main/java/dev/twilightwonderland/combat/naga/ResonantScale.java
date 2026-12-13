package dev.twilightwonderland.combat.naga;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;
import twilightforest.entity.boss.Naga;
import twilightforest.init.TFItems;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.UUID;

/** A visible, destroyable warning. Breaking a scale never detonates it or damages blocks. */
public final class ResonantScale extends Entity implements ItemSupplier,GeoEntity {
    private final AnimatableInstanceCache animationCache=GeckoLibUtil.createInstanceCache(this);
    private static final EntityDataAccessor<Integer> FUSE = SynchedEntityData.defineId(ResonantScale.class, EntityDataSerializers.INT);
    private UUID owner;
    private int burst;
    private int lifetime;
    private int flight;
    private boolean dropped;
    public ResonantScale(EntityType<? extends ResonantScale> type, Level level) { super(type, level); }
    public void setOwner(Naga naga) { owner = naga.getUUID(); }
    public void launch(net.minecraft.world.phys.Vec3 target) {
        flight = Math.max(18, (int)Math.ceil(target.subtract(position()).horizontalDistance() / .8));
        var delta = target.subtract(position());
        setDeltaMovement(delta.x / flight, delta.y / flight + 0.06 * (flight - 1) / 2, delta.z / flight);
    }
    public void arm(int ticks, int burst) {
        if (!level().isClientSide && lifetime >= 10 && entityData.get(FUSE) < 0) {
            entityData.set(FUSE, ticks);
            this.burst = burst;
        }
    }
    public int fuse() { return entityData.get(FUSE); }
    public boolean readyForResonance() { return isAlive() && onGround() && lifetime >= 10 && fuse() < 0; }
    @Override protected void defineSynchedData() { entityData.define(FUSE, -1); }
    @Override public void tick() {
        super.tick();
        lifetime++;
        if (level().isClientSide) {
            if (fuse() >= 0) level().addParticle(ParticleTypes.END_ROD, getX(), getY() + 0.4, getZ(), 0, 0.02, 0);
            return;
        }
        if (!onGround()) {
            var velocity = getDeltaMovement();
            // Scale flight collides with terrain, not the owner's hidden locomotion box.
            var allowed = Entity.collideBoundingBox(this, velocity, getBoundingBox(), level(), java.util.List.of());
            setPos(position().add(allowed));
            setOnGround(velocity.y < 0 && Math.abs(allowed.y - velocity.y) > 1e-8);
            horizontalCollision = Math.abs(allowed.x - velocity.x) > 1e-8 || Math.abs(allowed.z - velocity.z) > 1e-8;
            setDeltaMovement(horizontalCollision ? new net.minecraft.world.phys.Vec3(0, velocity.y - .06, 0)
                    : velocity.add(0, -.06, 0));
            if (flight > 0) flight--;
            if (onGround()) {
                flight = 0;
                setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            }
        }
        WonderlandNaga naga = owner != null && ((ServerLevel) level()).getEntity(owner) instanceof WonderlandNaga n ? n : null;
        if (naga == null || !naga.isAlive() || lifetime > 240 || !naga.isOtherEntityWithinHomeArea(this)) {
            discard();
            return;
        }
        if (fuse() >= 0 && onGround()) {
            entityData.set(FUSE, fuse() - 1);
            if (fuse() < 0) {
                var combat = naga.twilightWonderland$combat();
                for (LivingEntity victim : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(1.8)))
                    if (victim.distanceToSqr(this) < 4) combat.scaleHit(victim, position().add(0, 0.4, 0), burst);
                ((ServerLevel) level()).sendParticles(ParticleTypes.POOF, getX(), getY() + 0.3, getZ(), 20, 0.7, 0.4, 0.7, 0.05);
                playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.5F, 0.65F);
                discard();
            }
        }
    }
    @Override public boolean isPickable() { return isAlive(); }
    @Override public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved() || amount <= 0 || source.getEntity() instanceof Naga) return false;
        if (owner != null && level() instanceof ServerLevel level && level.getEntity(owner) instanceof WonderlandNaga naga)
            naga.twilightWonderland$combat().scaleBroken();
        playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.8F, 1.5F);
        if(!dropped){dropped=true;spawnAtLocation(getItem());}
        discard();
        return true;
    }
    @Override public ItemStack getItem() { return new ItemStack(TFItems.NAGA_SCALE.get()); }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache(){return animationCache;}
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers){}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putInt("Age", lifetime);
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) owner = tag.getUUID("Owner");
        // Reloaded transient hazards expire instead of detonating without a warning.
        lifetime = 241;
    }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
}
