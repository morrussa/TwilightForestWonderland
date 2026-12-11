package dev.twilightwonderland.boat;

import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

public final class PaperBoat extends Boat {
    private static final EntityDataAccessor<Integer> DATA_PAPER_COLOR =
            SynchedEntityData.defineId(PaperBoat.class, EntityDataSerializers.INT);

    // The lightweight folded hull skims higher on the surface than a heavy oak boat.
    private static final float SURFACE_LIFT = 0.32F;

    private float previousLift;
    private float lift;
    private float previousFoldOpen;
    private float foldOpen;
    private float previousSteerLean;
    private float steerLean;
    private float previousGlidePitch;
    private float glidePitch;
    private float lastYaw;
    private boolean yawInitialized;

    public PaperBoat(EntityType<? extends PaperBoat> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(DATA_PAPER_COLOR, PaperBoatColors.UNDYED);
    }

    public int getPaperColor() {
        return PaperBoatColors.sanitize(entityData.get(DATA_PAPER_COLOR));
    }

    public void setPaperColor(int colorId) {
        entityData.set(DATA_PAPER_COLOR, PaperBoatColors.sanitize(colorId));
    }

    @Override
    public void tick() {
        super.tick();
        previousLift = lift;
        boolean floating = isInWater() && !isUnderWater();
        lift = Mth.approach(lift, floating ? SURFACE_LIFT : 0.0F, 0.08F);

        previousFoldOpen = foldOpen;
        foldOpen = Mth.approach(foldOpen, isVehicle() ? 1.0F : 0.0F, 0.14F);

        previousSteerLean = steerLean;
        previousGlidePitch = glidePitch;

        float currentYaw = getYRot();
        float yawDelta = yawInitialized ? Mth.wrapDegrees(currentYaw - lastYaw) : 0.0F;
        lastYaw = currentYaw;
        yawInitialized = true;

        Vec3 motion = getDeltaMovement();
        double horizontalSpeed = Math.hypot(motion.x, motion.z);
        float targetLean = Mth.clamp(-yawDelta * 1.4F, -11.0F, 11.0F);
        float targetPitch = floating ? Mth.clamp((float) horizontalSpeed * 14.0F, 0.0F, 4.5F) : 0.0F;
        steerLean = Mth.lerp(0.22F, steerLean, targetLean);
        glidePitch = Mth.lerp(0.18F, glidePitch, targetPitch);

        if (level().isClientSide() && floating && horizontalSpeed > 0.045D && (tickCount % 3 == 0)) {
            spawnWakeParticles(horizontalSpeed);
        }
    }

    private void spawnWakeParticles(double speed) {
        float rad = getYRot() * Mth.DEG_TO_RAD;
        double sternX = getX() + Mth.sin(rad) * 0.92D;
        double sternZ = getZ() - Mth.cos(rad) * 0.92D;
        double sideX = Mth.cos(rad) * 0.34D;
        double sideZ = Mth.sin(rad) * 0.34D;
        double waterY = getY() + lift + 0.03D;
        level().addParticle(ParticleTypes.SPLASH, sternX + sideX, waterY, sternZ + sideZ, 0.0D, 0.02D, 0.0D);
        level().addParticle(ParticleTypes.SPLASH, sternX - sideX, waterY, sternZ - sideZ, 0.0D, 0.02D, 0.0D);
        if (speed > 0.12D && random.nextFloat() < 0.45F) {
            level().addParticle(ParticleTypes.BUBBLE_POP, sternX, waterY, sternZ, 0.0D, 0.015D, 0.0D);
        }
    }

    public float hullLift(float partialTick) {
        return Mth.lerp(partialTick, previousLift, lift);
    }

    public float foldOpen(float partialTick) {
        return Mth.lerp(partialTick, previousFoldOpen, foldOpen);
    }

    public float steerLean(float partialTick) {
        return Mth.lerp(partialTick, previousSteerLean, steerLean);
    }

    public float glidePitch(float partialTick) {
        return Mth.lerp(partialTick, previousGlidePitch, glidePitch);
    }

    public ItemStack createItemStack() {
        ItemStack stack = new ItemStack(WonderlandItems.PAPER_BOAT.get());
        PaperBoatColors.setColor(stack, getPaperColor());
        return stack;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);

        // Right-clicking with dye tints the origami paper in soft fairy-tale pastel shades.
        if (held.getItem() instanceof DyeItem dyeItem) {
            DyeColor dye = dyeItem.getDyeColor();
            int nextColor = PaperBoatColors.sanitize(dye.getId());
            if (nextColor == getPaperColor()) {
                return InteractionResult.PASS;
            }
            if (!level().isClientSide()) {
                setPaperColor(nextColor);
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
                level().playSound(null, getX(), getY(), getZ(), SoundEvents.DYE_USE, SoundSource.PLAYERS, 0.8F, 1.15F);
                gameEvent(GameEvent.ENTITY_INTERACT, player);
                if (level() instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, createItemStack()),
                            getX(), getY() + lift + 0.35D, getZ(), 8, 0.32D, 0.16D, 0.32D, 0.03D);
                }
            }
            return InteractionResult.sidedSuccess(level().isClientSide());
        }

        // Sneak-interacting with an empty paper boat gently folds it straight back into the player's inventory.
        if (player.isSecondaryUseActive() && !isVehicle()) {
            if (!level().isClientSide()) {
                ItemStack folded = createItemStack();
                level().playSound(null, getX(), getY(), getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.9F, 1.25F);
                if (level() instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, folded),
                            getX(), getY() + lift + 0.25D, getZ(), 10, 0.28D, 0.14D, 0.28D, 0.04D);
                }
                gameEvent(GameEvent.ENTITY_INTERACT, player);
                if (!player.getAbilities().instabuild) {
                    if (!player.getInventory().add(folded)) {
                        player.drop(folded, false);
                    }
                }
                discard();
            }
            return InteractionResult.sidedSuccess(level().isClientSide());
        }

        return super.interact(player, hand);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!level().isClientSide() && !isRemoved() && !isInvulnerableTo(source)) {
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.85F, 0.9F);
        }
        return super.hurt(source, amount);
    }

    @Override
    protected void destroy(DamageSource source) {
        spawnAtLocation(createItemStack());
        if (level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, createItemStack()),
                    getX(), getY() + lift + 0.25D, getZ(), 12, 0.35D, 0.18D, 0.35D, 0.05D);
        }
    }

    @Override
    public void push(Entity entity) {
        super.push(entity);
        // An empty folded paper boat glides lightly across the water when nudged.
        if (!isVehicle() && isInWater() && !isUnderWater() && entity != this) {
            double dx = getX() - entity.getX();
            double dz = getZ() - entity.getZ();
            double dist = Math.hypot(dx, dz);
            if (dist > 0.05D) {
                double impulse = 0.035D;
                setDeltaMovement(getDeltaMovement().add((dx / dist) * impulse, 0.0D, (dz / dist) * impulse));
            }
        }
    }

    @Override
    public Item getDropItem() {
        return WonderlandItems.PAPER_BOAT.get();
    }

    @Override
    public ItemStack getPickResult() {
        return createItemStack();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        int color = getPaperColor();
        if (color != PaperBoatColors.UNDYED) {
            tag.putInt(PaperBoatColors.NBT_COLOR, color);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setPaperColor(tag.contains(PaperBoatColors.NBT_COLOR)
                ? tag.getInt(PaperBoatColors.NBT_COLOR)
                : PaperBoatColors.UNDYED);
    }

    @Override
    protected void checkFallDamage(double movedY, boolean onGround, BlockState state, BlockPos pos) {
        if (onGround) {
            // Skip the wooden hull breaking path; still let Boat record lastYd for water entry.
            resetFallDistance();
        }
        super.checkFallDamage(movedY, onGround, state, pos);
    }

    @Override
    public double getPassengersRidingOffset() {
        return lift;
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
