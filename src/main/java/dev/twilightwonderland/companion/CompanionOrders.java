package dev.twilightwonderland.companion;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;

import javax.annotation.Nullable;

public final class CompanionOrders {
    private static final double AIM_RANGE = 24.0;

    public static void issue(ServerPlayer player, boolean regroup) {
        if (!player.isAlive() || player.isSpectator()) return;
        WonderlandCompanion rabbit = CompanionVessel.active(player);
        if (rabbit == null || rabbit.level() != player.level()) {
            if (SevenCursesWatch.isEquipped(player)) {
                feedback(player, "absent", ChatFormatting.GRAY, Component.keybind("key.twilight_wonderland.watch_action"));
            }
            return;
        }

        if (regroup) {
            if (rabbit.seated()) {
                CompanionVessel.setTask(player, CompanionTasks.IDLE, null);
            }
            rabbit.clearTacticalAnchor();
            rabbit.tactics().regroup(rabbit, player);
            rabbit.stopCombat();
            acknowledge(player, "regroup", 1.1F);
            return;
        }

        LivingEntity target = aimedTarget(player);
        if (!CompanionAI.canFocus(rabbit, player, target)) {
            feedback(player, "no_target", ChatFormatting.GRAY);
        } else if (!CompanionAI.withinBattleArea(rabbit, player, target, true)
                || (rabbit.seated() && rabbit.combatStyle() == CompanionCombatStyle.MELEE)) {
            feedback(player, "out_of_reach", ChatFormatting.GRAY);
        } else {
            rabbit.tactics().focus(target, rabbit.tickCount);
            rabbit.engage(target);
            acknowledge(player, "focus", 1.55F, target.getDisplayName());
        }
    }

    @Nullable
    private static LivingEntity aimedTarget(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 ray = player.getViewVector(1.0F).scale(AIM_RANGE);
        Vec3 end = player.level().clip(new ClipContext(eye, eye.add(ray),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end,
                player.getBoundingBox().expandTowards(ray).inflate(1.0),
                entity -> !entity.isSpectator() && entity.isPickable(), eye.distanceToSqr(end));
        if (hit == null) return null;
        Entity picked = hit.getEntity();
        if (picked instanceof PartEntity<?> part) picked = part.getParent();
        return picked instanceof LivingEntity living ? living : null;
    }

    static void feedback(ServerPlayer player, String key, ChatFormatting color, Object... args) {
        player.displayClientMessage(Component.translatable("message.twilight_wonderland.companion_order." + key, args)
                .withStyle(color), true);
    }

    private static void acknowledge(ServerPlayer player, String key, float pitch, Object... args) {
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.65F, pitch);
        feedback(player, key, ChatFormatting.LIGHT_PURPLE, args);
    }

    private CompanionOrders() {}
}
