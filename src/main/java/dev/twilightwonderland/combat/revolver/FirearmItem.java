package dev.twilightwonderland.combat.revolver;

import com.google.common.collect.Multimap;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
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
import net.minecraft.world.phys.Vec3;

public abstract class FirearmItem extends WeaponItem {
    private static final String CHAMBERS = "Chambers";
    private static final String CYLINDER = "CylinderIndex";
    private static final String FIRED = "ShotSequence";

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

    public static int shotSequence(ItemStack stack) {
        return stored(stack, FIRED);
    }

    private static int stored(ItemStack stack, String key) {
        return stack.hasTag() ? stack.getTag().getInt(key) : 0;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (player.isUsingItem() || loaded(stack) == profile.capacity()
                    || (!player.getAbilities().instabuild && !hasAmmo(player))) {
                return InteractionResultHolder.fail(stack);
            }
            player.startUsingItem(hand);
            if (level instanceof ServerLevel server) {
                server.playSound(null, player, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.PLAYERS, 0.34F, 1.7F);
            }
            return InteractionResultHolder.consume(stack);
        }
        if (level instanceof ServerLevel server) {
            int count = loaded(stack);
            if (count == 0) {
                player.getCooldowns().addCooldown(this, 8);
                server.playSound(null, player, SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.6F, 0.76F);
            } else {
                FirearmProfile.Tuning shot = tuning(stack);
                var data = stack.getOrCreateTag();
                data.putInt(CHAMBERS, count - 1);
                data.putInt(CYLINDER, (cylinderIndex(stack) + 1) % profile.capacity());
                data.putInt(FIRED, shotSequence(stack) + 1);
                player.getCooldowns().addCooldown(this, shot.cycleTicks());
                fire(server, player, hand, shot);
                player.awardStat(Stats.ITEM_USED.get(this));
            }
        }
        // The first-person kick is driven by the server-confirmed shot, not a melee swing.
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return tuning(stack).reloadTicks();
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (!(level instanceof ServerLevel server) || !(user instanceof Player player)) return stack;
        int count = loaded(stack);
        int space = profile.capacity() - count;
        int rounds = player.getAbilities().instabuild ? space : takeAmmo(player, space);
        if (rounds > 0) {
            stack.getOrCreateTag().putInt(CHAMBERS, count + rounds);
            stack.getOrCreateTag().putInt(CYLINDER, 0);
            server.playSound(null, player, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 0.45F, 1.65F);
        }
        return stack;
    }

    private boolean hasAmmo(Player player) {
        return player.getInventory().hasAnyMatching(stack -> stack.is(profile.ammunition()));
    }

    private int takeAmmo(Player player, int amount) {
        int remaining = amount;
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize() && remaining > 0; slot++) {
            ItemStack ammo = inventory.getItem(slot);
            if (!ammo.is(profile.ammunition())) continue;
            int used = Math.min(remaining, ammo.getCount());
            inventory.removeItem(slot, used);
            remaining -= used;
        }
        return amount - remaining;
    }

    private void fire(ServerLevel level, Player player, InteractionHand hand, FirearmProfile.Tuning shot) {
        Vec3 eye = player.getEyePosition();
        Vec3 aim = player.getLookAngle();
        Vec3 end = level.clip(new ClipContext(eye, eye.add(aim.scale(shot.range())),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(level, player, eye, end,
                new AABB(eye, end).inflate(1.0), entity -> entity.isPickable() && !entity.isSpectator());
        if (hit != null) {
            Entity target = hit.getEntity();
            if (!(target instanceof Player other) || player.canHarmPlayer(other)) {
                target.hurt(new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                        .getHolderOrThrow(profile.damageType()), player), shot.damage());
            }
            end = hit.getLocation();
        }
        level.playSound(null, player, profile.report(), SoundSource.PLAYERS, 0.85F, 0.94F);
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        double side = arm == HumanoidArm.RIGHT ? 0.24 : -0.24;
        Vec3 lateral = new Vec3(-aim.z, 0.0, aim.x).normalize().scale(side);
        Vec3 spark = eye.add(aim.scale(Math.min(0.85, eye.distanceTo(end)))).add(lateral).add(0.0, -0.17, 0.0);
        level.sendParticles(ParticleTypes.SMOKE, spark.x, spark.y, spark.z, 4, 0.035, 0.035, 0.035, 0.02);
        level.sendParticles(ParticleTypes.CRIT, end.x, end.y, end.z, 3, 0.05, 0.05, 0.05, 0.02);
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
