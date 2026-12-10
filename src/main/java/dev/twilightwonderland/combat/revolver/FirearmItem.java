package dev.twilightwonderland.combat.revolver;

import com.google.common.collect.Multimap;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;

public abstract class FirearmItem extends WeaponItem {
    private static final String CHAMBERS = "Chambers";
    private static final String CYLINDER = "CylinderIndex";
    private static final String FIRED = "ShotSequence";
    private static final String LAST_SHOT = "LastShotTick";
    private static final String RELOAD = "ReloadSession";
    private static final String PLANNED_ROUNDS = "PlannedRounds";
    private static final String SEATED_ROUNDS = "SeatedRounds";

    private final FirearmProfile profile;

    protected FirearmItem(FirearmProfile profile) {
        this.profile = profile;
    }

    public final FirearmProfile profile() {
        return profile;
    }

    public FirearmProfile.Tuning tuning(ItemStack gun) {
        FirearmProfile.Tuning tuning = profile.tuning();
        for (GunAttachmentSlot slot : profile.slots()) {
            ItemStack installed = GunAttachments.get(gun, slot);
            if (installed.getItem() instanceof GunAttachment attachment) tuning = attachment.tune(tuning, installed);
        }
        return tuning;
    }

    public int loaded(ItemStack stack) {
        return Mth.clamp(stored(stack, CHAMBERS), 0, profile.capacity());
    }

    public int cylinderIndex(ItemStack stack) {
        return Math.floorMod(stored(stack, CYLINDER), profile.capacity());
    }

    public int reloadCommitted(ItemStack stack) {
        CompoundTag reload = stack.getTagElement(RELOAD);
        return reload == null ? 0 : Mth.clamp(reload.getInt(SEATED_ROUNDS), 0, plannedRounds(reload));
    }

    public static int shotSequence(ItemStack stack) {
        return stored(stack, FIRED);
    }

    public static float shotAge(ItemStack stack, long gameTime, float partialTick) {
        var tag = stack.getTag();
        if (tag == null || !tag.contains(LAST_SHOT, Tag.TAG_LONG)) return Float.POSITIVE_INFINITY;
        long age = gameTime - tag.getLong(LAST_SHOT);
        if (age < -1 || age >= RevolverTiming.SETTLE_TICKS) return Float.POSITIVE_INFINITY;
        return Math.max(0.0F, age + partialTick);
    }

    public float spreadDegrees(ItemStack stack, Player player, float partialTick) {
        return RevolverTiming.spreadDegrees(player.onGround(), player.isSprinting(),
                shotAge(stack, player.level().getGameTime(), partialTick));
    }

    public int reserveAmmo(Player player) {
        return player.getInventory().countItem(profile.ammunition());
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        if (slotChanged || oldStack.getItem() != newStack.getItem() || oldStack.getCount() != newStack.getCount()) return true;
        if (ItemStack.isSameItemSameTags(oldStack, newStack)) return false;
        // A shot or reload updates NBT, but does not replace the visible item in the player's hand.
        return !Objects.equals(equippedTags(oldStack), equippedTags(newStack));
    }

    private static CompoundTag equippedTags(ItemStack stack) {
        CompoundTag original = stack.getTag();
        if (original == null) return null;
        CompoundTag visible = original.copy();
        visible.remove(CHAMBERS);
        visible.remove(CYLINDER);
        visible.remove(FIRED);
        visible.remove(LAST_SHOT);
        visible.remove(RELOAD);
        return visible.isEmpty() ? null : visible;
    }

    private static int stored(ItemStack stack, String key) {
        return stack.hasTag() ? stack.getTag().getInt(key) : 0;
    }

    @Override
    public boolean canContinueUsing(ItemStack oldStack, ItemStack newStack) {
        // Inventory sync may replace the active stack, but switching to another gun must not inherit its reload.
        return oldStack == newStack || (newStack.is(this)
                && (oldStack.getTagElement(RELOAD) == null || newStack.getTagElement(RELOAD) != null));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (player.isUsingItem()) return InteractionResultHolder.fail(stack);
            int missing = profile.capacity() - loaded(stack);
            int rounds = player.getAbilities().instabuild ? missing : Math.min(missing, reserveAmmo(player));
            if (rounds == 0) {
                stack.removeTagKey(RELOAD);
                return InteractionResultHolder.fail(stack);
            }

            // Predict on the client too: vanilla snapshots getUseDuration when use starts, before slot sync.
            CompoundTag reload = new CompoundTag();
            reload.putInt(PLANNED_ROUNDS, rounds);
            stack.addTagElement(RELOAD, reload);
            player.startUsingItem(hand);
            if (player.getUseItem() != stack) {
                stack.removeTagKey(RELOAD);
                return InteractionResultHolder.fail(stack);
            }
            return InteractionResultHolder.consume(stack);
        }
        if (level instanceof ServerLevel server) {
            int count = loaded(stack);
            if (count == 0) {
                player.getCooldowns().addCooldown(this, 8);
                server.playSound(null, player, RevolverSounds.DRY.get(), SoundSource.PLAYERS, 0.62F, 1.0F);
            } else {
                FirearmProfile.Tuning shot = tuning(stack);
                float spread = spreadDegrees(stack, player, 0.0F);
                var data = stack.getOrCreateTag();
                data.putInt(CHAMBERS, count - 1);
                data.putInt(CYLINDER, (cylinderIndex(stack) + 1) % profile.capacity());
                data.putInt(FIRED, shotSequence(stack) + 1);
                data.putLong(LAST_SHOT, server.getGameTime());
                player.getCooldowns().addCooldown(this, shot.cycleTicks());
                fire(server, player, hand, shot, spread);
                player.awardStat(Stats.ITEM_USED.get(this));
            }
        }
        // The first-person kick is driven by the server-confirmed shot, not a melee swing.
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        int planned = plannedRounds(stack.getTagElement(RELOAD));
        return RevolverTiming.reloadDuration(planned > 0 ? planned : profile.capacity());
    }

    private int plannedRounds(CompoundTag reload) {
        return reload == null ? 0 : Mth.clamp(reload.getInt(PLANNED_ROUNDS), 0, profile.capacity());
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remainingTicks) {
        if (!(level instanceof ServerLevel server) || !(user instanceof Player player)) return;
        CompoundTag reload = stack.getTagElement(RELOAD);
        int planned = plannedRounds(reload);
        if (planned == 0) {
            user.stopUsingItem();
            return;
        }

        // Vanilla calls onUseTick before decrementing remainingTicks.
        int duration = RevolverTiming.reloadDuration(planned);
        int elapsed = duration - remainingTicks + 1;
        if (elapsed == RevolverTiming.cylinderOpenedTick()) {
            server.playSound(null, player, RevolverSounds.OPEN.get(), SoundSource.PLAYERS, 0.57F, 1.0F);
        }

        int seated = reload.getInt(SEATED_ROUNDS);
        if (seated == planned && elapsed == RevolverTiming.cylinderClosedTick(duration)) {
            server.playSound(null, player, RevolverSounds.CLOSE.get(), SoundSource.PLAYERS, 0.65F, 1.0F);
        }
        if (seated < 0 || seated >= planned || elapsed != RevolverTiming.insertionSeatTick(seated)) return;
        int count = loaded(stack);
        if (count == profile.capacity() || (!player.getAbilities().instabuild && !takeRound(player))) {
            user.stopUsingItem();
            return;
        }
        stack.getOrCreateTag().putInt(CHAMBERS, count + 1);
        reload.putInt(SEATED_ROUNDS, seated + 1);
        server.playSound(null, player, RevolverSounds.SEAT.get(), SoundSource.PLAYERS, 0.42F, 1.0F);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        CompoundTag reload = stack.getTagElement(RELOAD);
        int planned = plannedRounds(reload);
        stack.removeTagKey(RELOAD);
        if (level instanceof ServerLevel && user instanceof Player
                && planned > 0 && reload.getInt(SEATED_ROUNDS) == planned) {
            stack.getOrCreateTag().putInt(CYLINDER, 0);
        }
        return stack;
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity user, int remainingTicks) {
        stack.removeTagKey(RELOAD);
    }

    private boolean takeRound(Player player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(profile.ammunition()) && !inventory.removeItem(slot, 1).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private void fire(ServerLevel level, Player player, InteractionHand hand, FirearmProfile.Tuning shot, float spread) {
        Vec3 eye = player.getEyePosition();
        Vec3 forward = player.getLookAngle();
        Vec3 aim = spread > 0.0F ? RevolverTiming.sampleDirection(forward, spread,
                level.getRandom().nextDouble(), level.getRandom().nextDouble()) : forward;
        var block = level.clip(new ClipContext(eye, eye.add(aim.scale(shot.range())),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 end = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(level, player, eye, end,
                new AABB(eye, end).inflate(1.0), entity -> entity.isPickable() && !entity.isSpectator());
        boolean damaged = false;
        if (hit != null) {
            Entity target = hit.getEntity();
            if (!(target instanceof Player other) || player.canHarmPlayer(other)) {
                damaged = target.hurt(new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                        .getHolderOrThrow(profile.damageType()), player), shot.damage());
            }
            end = hit.getLocation();
        }
        level.playSound(null, player, profile.report().get(), SoundSource.PLAYERS, 0.91F, 1.0F);
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        double side = arm == HumanoidArm.RIGHT ? 0.24 : -0.24;
        Vec3 lateral = new Vec3(-forward.z, 0.0, forward.x).normalize().scale(side);
        Vec3 muzzle = eye.add(forward.scale(Math.min(0.85, eye.distanceTo(end)))).add(lateral).add(0.0, -0.17, 0.0);
        RevolverFeedback.queueSmoke(level, muzzle);
        if (damaged) RevolverFeedback.hitEntity(level, player, end);
        else if (hit == null && block.getType() == HitResult.Type.BLOCK) RevolverFeedback.hitBlock(level, player, block);
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        if (slot == EquipmentSlot.MAINHAND) {
            double damage = 0.0;
            for (GunAttachmentSlot mount : profile.slots()) {
                ItemStack installed = GunAttachments.get(stack, mount);
                if (installed.getItem() instanceof GunAttachment attachment) damage += attachment.meleeBonus(installed);
            }
            if (damage != 0.0) return meleeModifiers(damage, -2.4);
        }
        return super.getAttributeModifiers(slot, stack);
    }
}
