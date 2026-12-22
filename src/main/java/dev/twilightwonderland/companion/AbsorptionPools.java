package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.player.PlayerStateLifecycle;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;

/**
 * Vanilla owns the single absorption total. These are claims on it, not additional hit points.
 * Unclaimed hearts belong to other mods. Only a hit spends regenerating shields first; a targeted
 * withdrawal (expiry, unequip, relic cost) must never look like damage to the other sources.
 */
public final class AbsorptionPools {
    private static final String ALICE = "aliceShieldPool";
    private static final String LOCKET = "locketAbsorptionPool";
    private static final String EFFECT = "absorptionEffectPool";

    private static CompoundTag data(ServerPlayer player) {
        var root = player.getPersistentData();
        if (!root.contains(TwilightWonderland.MOD_ID)) root.put(TwilightWonderland.MOD_ID, new CompoundTag());
        return root.getCompound(TwilightWonderland.MOD_ID);
    }

    static float watch(ServerPlayer player) {
        var rec = CompanionVessel.record(player);
        return rec.oneHpInitialized() ? Math.min(rec.watchBaseHpPool(), RuleFortyTwo.ordinary(player)) : 0;
    }

    static void setWatch(ServerPlayer player, float next) {
        var rec = CompanionVessel.record(player);
        float other = RuleFortyTwo.ordinary(player) - watch(player);
        rec.setOneHpInitialized(true);
        rec.setWatchBaseHpPool(next);
        RuleFortyTwo.setOrdinary(player, other + rec.watchBaseHpPool());
        CompanionVessel.publishWatchState(player);
    }

    public static float alice(ServerPlayer player) {
        return data(player).getFloat(ALICE);
    }

    public static void adjustAlice(ServerPlayer player, float cap, float refill) {
        adjust(player, ALICE, cap, refill);
    }

    public static void refillLocket(ServerPlayer player, float cap, float refill) {
        adjust(player, LOCKET, cap, refill);
    }

    private static void adjust(ServerPlayer player, String key, float cap, float refill) {
        CompoundTag data = data(player);
        float old = data.getFloat(key);
        if (!Float.isFinite(old) || old < 0) old = 0;
        float next = Math.min(cap, old + refill);
        if (next == old) return;
        data.putFloat(key, next);
        RuleFortyTwo.setOrdinary(player, RuleFortyTwo.ordinary(player) - old + next);
    }

    /** Called before Player.actuallyHurt writes the vanilla remainder, including fully absorbed hits. */
    public static void beforeHit(ServerPlayer player, float remaining) {
        if (player instanceof FakePlayer || remaining >= player.getAbsorptionAmount()) return;
        float ordinary = RuleFortyTwo.ordinary(player);
        // The emergency loan is on top of all ordinary hearts. The setter below accounts for it.
        float spent = ordinary - Math.max(0, remaining);
        if (spent <= 0) return;
        float watch = watch(player);
        var hit = SevenCursesWatch.allocatePoolDamage(spent, ordinary - watch, watch);
        var data = data(player);
        float left = spend(data, ALICE, hit.temporarySpent());
        left = spend(data, LOCKET, left);
        spend(data, EFFECT, left);
        // Unclaimed hearts and finally the watch are reconciled against the actual new total.
    }

    private static float spend(CompoundTag data, String key, float amount) {
        float balance = data.getFloat(key);
        if (balance <= 0 || amount <= 0) return amount;
        float paid = Math.min(balance, amount);
        data.putFloat(key, balance - paid);
        return amount - paid;
    }

    /** Also catch a third party clearing absorption and granting fresh hearts in the same tick. */
    public static void afterSet(ServerPlayer player) {
        if (player instanceof FakePlayer || PlayerStateLifecycle.isRestoring(player)) return;
        RuleFortyTwo.observeTotal(player);
        var rec = CompanionVessel.record(player);
        float ordinary = RuleFortyTwo.ordinary(player);
        if (rec.oneHpInitialized() && rec.watchBaseHpPool() > ordinary) {
            rec.setWatchBaseHpPool(ordinary);
            CompanionVessel.publishWatchState(player);
        }
        var data = data(player);
        float available = ordinary - (rec.oneHpInitialized() ? rec.watchBaseHpPool() : 0);
        available = clamp(data, ALICE, available);
        available = clamp(data, LOCKET, available);
        clamp(data, EFFECT, available);
    }

    private static float clamp(CompoundTag data, String key, float available) {
        float balance = data.getFloat(key);
        float kept = Float.isFinite(balance) ? Math.min(available, Math.max(0, balance)) : 0;
        if (kept != balance) data.putFloat(key, kept);
        return available - kept;
    }

    public static void effectAdded(ServerPlayer player, float amount) {
        data(player).putFloat(EFFECT, amount);
    }

    public static void removeEffect(ServerPlayer player, float vanillaTarget) {
        var data = data(player);
        // Old saves have no effect ledger. In that case, at least protect known equipment balances.
        float ordinary = RuleFortyTwo.ordinary(player);
        float available = Math.max(0, ordinary - watch(player) - data.getFloat(ALICE) - data.getFloat(LOCKET));
        float left = data.contains(EFFECT) ? data.getFloat(EFFECT) : player.getAbsorptionAmount() - vanillaTarget;
        data.remove(EFFECT);
        RuleFortyTwo.setOrdinary(player, ordinary - Math.min(available, left));
    }

    public static void clearOnDeath(CompoundTag data) {
        data.remove(ALICE);
        data.remove(LOCKET);
        data.remove(EFFECT);
    }

    private AbsorptionPools() {}
}
