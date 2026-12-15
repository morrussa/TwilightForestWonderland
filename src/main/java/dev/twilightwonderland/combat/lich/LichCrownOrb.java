package dev.twilightwonderland.combat.lich;

import dev.twilightwonderland.worldgen.LichSealBlock;
import dev.twilightwonderland.worldgen.WardPrismBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import twilightforest.entity.boss.Lich;
import twilightforest.entity.monster.LichMinion;
import twilightforest.init.TFSounds;

import java.util.UUID;

/**
 * Interactive Twilight Forest Lich projectile: can be batted back by melee, arrows, firearms,
 * or a timed shield block. Deflected orbs gain golden resonance and soft-home toward the master
 * Lich to shatter Fortification Shields or interrupt {@link LichAction#EXCALIBUR_BEAM}.
 */
public class LichCrownOrb extends ThrowableProjectile {
    private static final EntityDataAccessor<Boolean> DEFLECTED =
            SynchedEntityData.defineId(LichCrownOrb.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> COUNTER_ORB =
            SynchedEntityData.defineId(LichCrownOrb.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> FROM_CLONE =
            SynchedEntityData.defineId(LichCrownOrb.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> PUZZLE_ORB =
            SynchedEntityData.defineId(LichCrownOrb.class, EntityDataSerializers.BOOLEAN);

    private UUID sourceLichUuid;
    private int lifeTicks;
    private int orbitTicks;
    private double orbitAngle;
    private double orbitRadius = 3.2;
    private int prismBounces;
    private BlockPos lastPrismPos;

    public LichCrownOrb(EntityType<? extends LichCrownOrb> type, Level level) {
        super(type, level);
    }

    public LichCrownOrb(Level level, LivingEntity shooter, boolean counterOrb, boolean fromClone) {
        super(LichEntities.CROWN_ORB.get(), shooter, level);
        this.sourceLichUuid = shooter.getUUID();
        this.entityData.set(COUNTER_ORB, counterOrb);
        this.entityData.set(FROM_CLONE, fromClone);
    }

    public void configureOrbit(double startAngle, double radius, int orbitDurationTicks) {
        this.orbitAngle = startAngle;
        this.orbitRadius = radius;
        this.orbitTicks = orbitDurationTicks;
    }

    public boolean isDeflected() {
        return this.entityData.get(DEFLECTED);
    }

    public boolean isCounterOrb() {
        return this.entityData.get(COUNTER_ORB);
    }

    public static LichCrownOrb spawnPuzzleOrb(ServerLevel level, Vec3 pos, Vec3 dir) {
        LichCrownOrb orb = new LichCrownOrb(LichEntities.CROWN_ORB.get(), level);
        orb.setPos(pos.x, pos.y, pos.z);
        orb.entityData.set(COUNTER_ORB, true);
        orb.entityData.set(PUZZLE_ORB, true);
        orb.setDeltaMovement(dir.normalize().scale(0.48));
        return orb;
    }

    public boolean isPuzzleOrb() {
        return this.entityData.get(PUZZLE_ORB);
    }

    public boolean isFromClone() {
        return this.entityData.get(FROM_CLONE);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DEFLECTED, false);
        this.entityData.define(COUNTER_ORB, false);
        this.entityData.define(FROM_CLONE, false);
        this.entityData.define(PUZZLE_ORB, false);
    }

    @Override
    protected float getGravity() {
        return 0.0F;
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public float getPickRadius() {
        return 1.35F;
    }

    @Override
    public void tick() {
        if (!level().isClientSide && isCounterOrb() && !isDeflected() && orbitTicks > 0) {
            WonderlandLich master = findSourceLich();
            if (master == null || master.twilightWonderland$combat().action() != LichAction.EXCALIBUR_BEAM) {
                discard();
                return;
            }
        }
        super.tick();
        this.lifeTicks++;
        if (!level().isClientSide && this.lifeTicks > (isPuzzleOrb() ? 220 : 180)) {
            discard();
            return;
        }

        if (!level().isClientSide && isPuzzleOrb() && level() instanceof ServerLevel sl) {
            if (tickPuzzleOrbInteractions(sl)) {
                return;
            }
        }

        // Orbit around the master Lich during Excalibur Beam charge so players have a fair window to deflect it.
        if (!level().isClientSide && !isDeflected() && this.orbitTicks > 0) {
            this.orbitTicks--;
            WonderlandLich master = findSourceLich();
            if (master == null || !master.isAlive()) {
                discard();
                return;
            }
            this.orbitAngle += 0.12;
            Vec3 desired = master.position().add(
                    Math.cos(this.orbitAngle) * this.orbitRadius,
                    1.75 + Math.sin(this.orbitAngle * 1.5) * 0.35,
                    Math.sin(this.orbitAngle) * this.orbitRadius);
            setDeltaMovement(desired.subtract(position()).scale(0.45));
            if (this.orbitTicks == 0) {
                LivingEntity target = master.getTarget();
                if (target != null && target.isAlive()) {
                    Vec3 dir = target.getEyePosition().subtract(position()).normalize();
                    setDeltaMovement(dir.scale(0.85));
                } else {
                    discard();
                }
            }
        }

        // Deflected orb gently homes toward the master Lich so counter-play feels crisp and reliable.
        if (!level().isClientSide && isDeflected()) {
            WonderlandLich master = findSourceLich();
            if (master != null && master.isAlive()) {
                Vec3 toMaster = master.position().add(0, master.getBbHeight() * 0.55, 0).subtract(position());
                double dist = toMaster.length();
                if (dist > 0.05) {
                    Vec3 current = getDeltaMovement();
                    double speed = Math.max(1.35, current.length());
                    Vec3 blended = current.normalize().scale(0.62).add(toMaster.normalize().scale(0.38)).normalize();
                    setDeltaMovement(blended.scale(speed));
                }
            }
        }

        if (level().isClientSide) {
            spawnTrailParticles();
        }
    }

    private void spawnTrailParticles() {
        if (isDeflected()) {
            level().addParticle(ParticleTypes.END_ROD, getX(), getY(), getZ(), 0, 0.01, 0);
            level().addParticle(ParticleTypes.CRIT, getX(), getY(), getZ(), 0, 0, 0);
        } else if (isCounterOrb()) {
            level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY(), getZ(), 0, 0.02, 0);
            level().addParticle(ParticleTypes.ENCHANTED_HIT, getX(), getY(), getZ(), 0, 0, 0);
        } else {
            level().addParticle(ParticleTypes.WITCH, getX(), getY(), getZ(), 0, 0.01, 0);
            level().addParticle(ParticleTypes.PORTAL, getX(), getY(), getZ(), 0, 0, 0);
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide) {
            return true;
        }
        Entity attacker = source.getEntity();
        if (attacker == null || attacker instanceof Lich || attacker instanceof LichMinion) {
            return false;
        }
        deflectBy(attacker);
        return true;
    }

    public void deflectBy(Entity deflector) {
        if (level().isClientSide) {
            return;
        }
        this.entityData.set(DEFLECTED, true);
        this.orbitTicks = 0;
        this.lifeTicks = Math.min(this.lifeTicks, 40);
        if (deflector instanceof LivingEntity living) {
            setOwner(living);
        }

        Vec3 look = deflector.getLookAngle().normalize();
        WonderlandLich master = findSourceLich();
        Vec3 launchDir = look;
        if (isPuzzleOrb() && level() instanceof ServerLevel sl) {
            BlockPos wardSeal = LichSealBlock.findNearestSeal(sl, blockPosition(), 1, 22, 4);
            if (wardSeal != null) {
                Vec3 toSeal = Vec3.atCenterOf(wardSeal).add(0, 0.35, 0).subtract(position()).normalize();
                if (look.dot(toSeal) > 0.72) {
                    launchDir = look.scale(0.30).add(toSeal.scale(0.70)).normalize();
                }
            }
            this.lastPrismPos = null;
            setDeltaMovement(launchDir.scale(1.15));
        } else {
            if (master != null && master.isAlive()) {
                Vec3 toMaster = master.position().add(0, master.getBbHeight() * 0.55, 0).subtract(position()).normalize();
                // Generous aim assist within ~42 degrees so batting orbs feels heroic rather than finicky.
                if (look.dot(toMaster) > 0.72) {
                    launchDir = look.scale(0.35).add(toMaster.scale(0.65)).normalize();
                }
            }
            setDeltaMovement(launchDir.scale(1.55));
        }
        this.hurtMarked = true;
        playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.3F, 1.55F);
        playSound(SoundEvents.SHIELD_BLOCK, 0.9F, 1.35F);
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.FLASH, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
            sl.sendParticles(ParticleTypes.END_ROD, getX(), getY(), getZ(), 14, 0.25, 0.25, 0.25, 0.12);
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (level().isClientSide) {
            return;
        }
        Entity hit = result.getEntity();
        if (hit instanceof LichCrownOrb) {
            return;
        }
        if (isDeflected()) {
            if (hit instanceof WonderlandLich lich) {
                if (lich.isShadowClone()) {
                    lich.hurt(damageSources().indirectMagic(this, getOwner()), 40.0F);
                } else {
                    lich.twilightWonderland$combat().onDeflectedOrbHit(this, getOwner());
                }
                discard();
                return;
            }
            if (hit == getOwner()) {
                return;
            }
        } else {
            if (hit instanceof Lich || hit instanceof LichMinion) {
                return;
            }
            // Timed shield block by a player reflects the orb straight back!
            if (hit instanceof Player player && player.isBlocking()) {
                Vec3 facing = player.getViewVector(1.0F);
                Vec3 incoming = position().subtract(player.getEyePosition()).normalize();
                if (facing.dot(incoming) > 0.15) {
                    deflectBy(player);
                    player.level().playSound(null, player.blockPosition(), SoundEvents.SHIELD_BLOCK,
                            player.getSoundSource(), 1.0F, 1.35F);
                    return;
                }
            }
        }

        if (isPuzzleOrb()) {
            if (hit instanceof Player player) {
                if (player.isBlocking()) {
                    deflectBy(player);
                    player.level().playSound(null, player.blockPosition(), SoundEvents.SHIELD_BLOCK,
                            player.getSoundSource(), 1.0F, 1.35F);
                    return;
                }
                player.displayClientMessage(Component.translatable("message.twilight_wonderland.ward_orb.hint"), true);
                playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.85F, 1.25F);
                if (level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY(), getZ(), 10, 0.2, 0.2, 0.2, 0.05);
                }
                discard();
            }
            return;
        }

        if (hit instanceof LivingEntity living) {
            float dmg = isFromClone() ? 6.0F : (isCounterOrb() ? 13.0F : 11.0F);
            DamageSource src = damageSources().indirectMagic(this, getOwner());
            if (living.hurt(src, dmg)) {
                if (!isFromClone()) {
                    living.addEffect(new MobEffectInstance(MobEffects.WITHER, 70, 0));
                }
            }
            playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.95F, 1.1F);
        }
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.WITCH, getX(), getY(), getZ(), 12, 0.2, 0.2, 0.2, 0.08);
        }
        discard();
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        if (!level().isClientSide && isPuzzleOrb() && level() instanceof ServerLevel sl) {
            BlockPos hitPos = result.getBlockPos();
            BlockState hitState = sl.getBlockState(hitPos);
            if (hitState.getBlock() instanceof WardPrismBlock) {
                if (redirectThroughPrism(sl, hitPos, hitState)) {
                    return;
                }
            }
            if (hitState.getBlock() instanceof LichSealBlock && hitState.getValue(LichSealBlock.TIER) == 1) {
                LichSealBlock.hitWardSealWithOrb(sl, hitPos, getOwner() instanceof Player p ? p : null);
                discard();
                return;
            }
        }
        super.onHitBlock(result);
        if (!level().isClientSide) {
            if (level() instanceof ServerLevel sl) {
                sl.sendParticles(isDeflected() ? ParticleTypes.END_ROD : ParticleTypes.WITCH,
                        getX(), getY(), getZ(), 10, 0.18, 0.18, 0.18, 0.06);
            }
            discard();
        }
    }

    private boolean tickPuzzleOrbInteractions(ServerLevel sl) {
        BlockPos cur = blockPosition();
        for (BlockPos scan : BlockPos.betweenClosed(cur.offset(-1, -1, -1), cur.offset(1, 1, 1))) {
            BlockState state = sl.getBlockState(scan);
            if (state.getBlock() instanceof LichSealBlock && state.getValue(LichSealBlock.TIER) == 1
                    && !state.getValue(LichSealBlock.LIT)) {
                Vec3 center = new Vec3(scan.getX() + 0.5, scan.getY() + 0.85, scan.getZ() + 0.5);
                if (position().distanceToSqr(center) <= 1.25) {
                    LichSealBlock.hitWardSealWithOrb(sl, scan.immutable(), getOwner() instanceof Player p ? p : null);
                    discard();
                    return true;
                }
            } else if (state.getBlock() instanceof WardPrismBlock && !scan.equals(lastPrismPos)) {
                Vec3 center = new Vec3(scan.getX() + 0.5, scan.getY() + 0.72, scan.getZ() + 0.5);
                if (position().distanceToSqr(center) <= 0.58) {
                    redirectThroughPrism(sl, scan.immutable(), state);
                    return false;
                }
            }
        }
        return false;
    }

    private boolean redirectThroughPrism(ServerLevel sl, BlockPos prismPos, BlockState prismState) {
        if (prismPos.equals(lastPrismPos)) return true;
        if (prismBounces >= 12) {
            discard();
            return false;
        }
        this.prismBounces++;
        this.lastPrismPos = prismPos.immutable();
        this.lifeTicks = 0;
        Vec3 dir = WardPrismBlock.aimDirection(prismState.getValue(WardPrismBlock.ROTATION));
        setPos(prismPos.getX() + 0.5 + dir.x * 0.45, prismPos.getY() + 0.72, prismPos.getZ() + 0.5 + dir.z * 0.45);
        setDeltaMovement(dir.scale(0.55));
        this.hurtMarked = true;
        playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.25F, 1.0F + prismBounces * 0.12F);
        sl.sendParticles(ParticleTypes.END_ROD, prismPos.getX() + 0.5, prismPos.getY() + 0.9, prismPos.getZ() + 0.5,
                10, 0.15, 0.15, 0.15, 0.04);
        return true;
    }

    private WonderlandLich findSourceLich() {
        if (sourceLichUuid == null || !(level() instanceof ServerLevel sl)) {
            return null;
        }
        Entity e = sl.getEntity(sourceLichUuid);
        return e instanceof WonderlandLich lich ? lich : null;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (sourceLichUuid != null) {
            tag.putUUID("SourceLich", sourceLichUuid);
        }
        tag.putBoolean("Deflected", isDeflected());
        tag.putBoolean("CounterOrb", isCounterOrb());
        tag.putBoolean("FromClone", isFromClone());
        tag.putBoolean("PuzzleOrb", isPuzzleOrb());
        tag.putInt("LifeTicks", lifeTicks);
        tag.putInt("OrbitTicks", orbitTicks);
        tag.putInt("PrismBounces", prismBounces);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("SourceLich")) {
            sourceLichUuid = tag.getUUID("SourceLich");
        }
        this.entityData.set(DEFLECTED, tag.getBoolean("Deflected"));
        this.entityData.set(COUNTER_ORB, tag.getBoolean("CounterOrb"));
        this.entityData.set(FROM_CLONE, tag.getBoolean("FromClone"));
        this.entityData.set(PUZZLE_ORB, tag.getBoolean("PuzzleOrb"));
        this.lifeTicks = tag.getInt("LifeTicks");
        this.orbitTicks = tag.getInt("OrbitTicks");
        this.prismBounces = tag.getInt("PrismBounces");
    }
}
