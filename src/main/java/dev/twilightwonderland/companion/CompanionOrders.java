package dev.twilightwonderland.companion;

import dev.twilightwonderland.companion.CompanionNetwork.WatchCommand;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;

import javax.annotation.Nullable;
import java.util.UUID;

public final class CompanionOrders {
    private static final double AIM_RANGE = 24.0;
    private static final String MESSAGE = "message.twilight_wonderland.companion_order.";

    static boolean issue(ServerPlayer player, WatchCommand command, @Nullable UUID preview) {
        WonderlandCompanion rabbit = CompanionVessel.active(player);
        if (rabbit == null || !rabbit.belongsTo(player) || rabbit.level() != player.level()) {
            player.displayClientMessage(Component.translatable(MESSAGE + "absent").withStyle(ChatFormatting.GRAY), true);
            return false;
        }

        return switch (command) {
            case FOCUS -> issueFocus(player, rabbit, preview);
            case CLEAR_FOCUS -> finishFocus(player, rabbit, "cleared");
            case REGROUP -> {
                if (rabbit.seated()) {
                    CompanionVessel.setTask(player, CompanionTasks.IDLE, null);
                }
                rabbit.clearTacticalAnchor();
                rabbit.tactics().regroup(rabbit, player);
                rabbit.stopCombat();
                CompanionVessel.publishWatchState(player);
                chime(player, 1.1F);
                player.displayClientMessage(Component.translatable(MESSAGE + "regroup").withStyle(ChatFormatting.LIGHT_PURPLE), true);
                yield true;
            }
            default -> throw new IllegalArgumentException("Not a tactical order: " + command);
        };
    }

    private static boolean issueFocus(ServerPlayer player, WonderlandCompanion rabbit, @Nullable UUID preview) {
        LivingEntity target = aimedTarget(player);
        if (target == null || !CompanionAI.canFocus(rabbit, player, target)) {
            rejectFocus(player, rabbit, "no_target");
        } else if (!target.getUUID().equals(preview)) {
            rejectFocus(player, rabbit, "aim_changed");
        } else if (!canReachFocus(rabbit, player, target)) {
            rejectFocus(player, rabbit, "out_of_reach");
        } else {
            rabbit.tactics().focus(target, rabbit.tickCount);
            rabbit.engage(target);
            CompanionVessel.publishWatchState(player);
            chime(player, 1.55F);
            feedback(player, rabbit, Component.translatable(MESSAGE + "focus", target.getDisplayName()), ChatFormatting.LIGHT_PURPLE);
            return true;
        }
        return false;
    }

    @Nullable
    static LivingEntity activeFocus(WonderlandCompanion rabbit, ServerPlayer player) {
        LivingEntity target = rabbit.tactics().focus();
        if (target == null) return null;
        if (rabbit.tactics().focusExpired(rabbit.tickCount)) {
            finishFocus(player, rabbit, "expired");
        } else if (!CompanionAI.validTarget(rabbit, player, target) || !canReachFocus(rabbit, player, target)) {
            finishFocus(player, rabbit, "lost");
        } else {
            return target;
        }
        return null;
    }

    static boolean finishFocus(ServerPlayer player, WonderlandCompanion rabbit, String reason) {
        LivingEntity target = rabbit.tactics().clearFocus();
        if (target == null) return false;
        CompanionVessel.publishWatchState(player);
        feedback(player, rabbit, Component.translatable(MESSAGE + reason, target.getDisplayName()), ChatFormatting.GRAY);
        return true;
    }

    private static boolean canReachFocus(WonderlandCompanion rabbit, ServerPlayer player, LivingEntity target) {
        return !(rabbit.seated() && rabbit.combatStyle() == CompanionCombatStyle.MELEE)
                && CompanionAI.withinBattleArea(rabbit, player, target, true);
    }

    private static void rejectFocus(ServerPlayer player, WonderlandCompanion rabbit, String reason) {
        Component message = Component.translatable(MESSAGE + reason);
        LivingEntity previous = rabbit.tactics().focus();
        if (previous != null && !rabbit.tactics().focusExpired(rabbit.tickCount)
                && CompanionAI.validTarget(rabbit, player, previous) && canReachFocus(rabbit, player, previous)) {
            message = Component.translatable(MESSAGE + "kept_focus", message, previous.getDisplayName());
        }
        feedback(player, rabbit, message, ChatFormatting.GRAY);
    }

    @Nullable
    public static LivingEntity aimedTarget(Player player) {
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

    private static void feedback(ServerPlayer player, WonderlandCompanion rabbit, Component message, ChatFormatting color) {
        Component text = message.copy().withStyle(color);
        if (!CompanionNetwork.sendOrderSpeech(player, rabbit, text)) {
            player.displayClientMessage(text, true);
        }
    }

    private static void chime(ServerPlayer player, float pitch) {
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.65F, pitch);
    }

    private CompanionOrders() {}
}
