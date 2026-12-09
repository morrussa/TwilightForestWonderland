package dev.twilightwonderland.companion;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;

/** Live orders and pursuit state for a single manifestation. */
final class CompanionTactics {
    private static final int FOCUS_TICKS = 160;
    private static final int REGROUP_TICKS = 50;
    private static final int NO_PROGRESS_TICKS = 45;

    @Nullable private LivingEntity focus;
    private int focusUntil;
    private int regroupUntil;
    private int ignoreOwnerEventsThrough = -1;
    private int ignoreRabbitEventsThrough = -1;
    private int nextScan;
    private int nextPath;
    @Nullable private LivingEntity unreachable;
    private int unreachableUntil;
    private double bestApproach = Double.POSITIVE_INFINITY;
    private int lastProgress;

    void focus(LivingEntity target, int tick) {
        focus = target;
        focusUntil = tick + FOCUS_TICKS;
        regroupUntil = 0;
        if (unreachable == target) unreachable = null;
        resetMovement();
    }

    @Nullable LivingEntity focus() {
        return focus;
    }

    boolean focusExpired(int tick) {
        return tick >= focusUntil;
    }

    @Nullable LivingEntity clearFocus() {
        LivingEntity previous = focus;
        focus = null;
        focusUntil = 0;
        return previous;
    }

    void regroup(WonderlandCompanion rabbit, ServerPlayer owner) {
        clearOrders(rabbit, owner);
        regroupUntil = rabbit.tickCount + REGROUP_TICKS;
    }

    boolean isRegrouping(WonderlandCompanion rabbit, ServerPlayer owner) {
        if (regroupUntil == 0) return false;
        if (rabbit.tickCount < regroupUntil) return true;
        if (rabbit.tickCount < regroupUntil + 80 && rabbit.distanceToSqr(owner) > 5.5 * 5.5) return true;
        regroupUntil = 0;
        return false;
    }

    void clearOrders(WonderlandCompanion rabbit, @Nullable ServerPlayer owner) {
        clearFocus();
        regroupUntil = 0;
        if (owner != null) ignoreOwnerEventsThrough = owner.tickCount;
        ignoreRabbitEventsThrough = rabbit.tickCount;
        unreachable = null;
        nextScan = 0;
        resetMovement();
    }

    boolean recentOwnerEvent(ServerPlayer owner, int timestamp, int lifetime) {
        return timestamp > ignoreOwnerEventsThrough && owner.tickCount - timestamp < lifetime;
    }

    boolean recentRabbitEvent(WonderlandCompanion rabbit, int timestamp, int lifetime) {
        return timestamp > ignoreRabbitEventsThrough && rabbit.tickCount - timestamp < lifetime;
    }

    boolean shouldScan(int tick) {
        if (tick < nextScan) return false;
        nextScan = tick + 6;
        return true;
    }

    boolean shouldRepath(int tick) {
        if (tick < nextPath) return false;
        nextPath = tick + 8;
        return true;
    }

    void resetMovement() {
        nextPath = 0;
        clearApproach();
    }

    void clearApproach() {
        bestApproach = Double.POSITIVE_INFINITY;
    }

    boolean stalled(int tick, double distance) {
        if (distance < bestApproach - 0.75) {
            bestApproach = distance;
            lastProgress = tick;
        }
        return tick - lastProgress >= NO_PROGRESS_TICKS;
    }

    void abandon(LivingEntity target, int tick) {
        unreachable = target;
        unreachableUntil = tick + 80;
    }

    boolean recentlyUnreachable(LivingEntity target, int tick) {
        if (tick >= unreachableUntil) unreachable = null;
        return unreachable == target;
    }
}
