package dev.twilightwonderland.item;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Alice regenerates her own contribution to the player's yellow hearts. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class AliceArmorEffects {
    public static final String SHIELD_POOL_KEY = "aliceShieldPool";
    private static final String LAST_HURT_KEY = "aliceShieldLastHurt";
    private static final int REGEN_INTERVAL = 60;
    private static final float EPSILON = 0.001F;
    private static final Map<UUID, ShieldState> STATES = new HashMap<>();

    private static final class ShieldState {
        private float pool;
        private long lastHurtTick = -1000L;
        private long nextRegenTick;
    }

    static float capacity(ArmorSet.Worn worn) {
        return (worn.head() == ArmorSet.ALICE ? 2.0F : 0.0F)
                + (worn.chest() == ArmorSet.ALICE ? 3.0F : 0.0F)
                + (worn.legs() == ArmorSet.ALICE ? 2.0F : 0.0F)
                + (worn.feet() == ArmorSet.ALICE ? 1.0F : 0.0F);
    }

    public static void onWonderlandConsumableUsed(ServerPlayer player) {
        if (!player.isAlive() || player instanceof FakePlayer) return;
        ArmorSet.Worn worn = ArmorSet.inspect(player);
        if (worn.head() != ArmorSet.ALICE) return;
        ShieldState state = state(player);
        float cap = capacity(worn);
        syncPool(player, state, cap);
        refill(player, state, cap, 1.0F);
    }

    static void tick(ServerPlayer player, ArmorSet.Worn worn) {
        if (!player.isAlive()) return;
        ShieldState state = state(player);
        float cap = capacity(worn);
        syncPool(player, state, cap);
        long now = gameTime(player);
        if (state.nextRegenTick == 0 || state.pool >= cap - EPSILON) {
            state.nextRegenTick = now + REGEN_INTERVAL;
            return;
        }

        int delay = worn.legs() == ArmorSet.ALICE ? 100 : 140;
        if (now >= state.lastHurtTick + delay && now >= state.nextRegenTick) {
            refill(player, state, cap, worn.hasPair(ArmorSet.ALICE) ? 2.0F : 1.0F);
            state.nextRegenTick = now + REGEN_INTERVAL;
        }
    }

    static float onHurt(ServerPlayer player, ArmorSet.Worn worn, DamageSource source, float damage) {
        float cap = capacity(worn);
        if (cap <= 0) return damage;
        ShieldState state = state(player);
        syncPool(player, state, cap);
        state.lastHurtTick = gameTime(player);
        return worn.feet() == ArmorSet.ALICE && state.pool > EPSILON && source.is(DamageTypeTags.IS_FALL)
                ? damage * 0.75F : damage;
    }

    /** Called where vanilla spends absorption, before the remainder reaches LivingDamageEvent. */
    public static void onAbsorptionSpent(ServerPlayer player, float remaining) {
        float spent = player.getAbsorptionAmount() - remaining;
        if (spent <= 0 || player instanceof FakePlayer) return;
        ShieldState state = state(player);
        state.pool = Math.max(0.0F, state.pool - spent);
    }

    private static void syncPool(ServerPlayer player, ShieldState state, float cap) {
        if (state.pool <= 0.0F) return;
        float total = player.getAbsorptionAmount();
        float watchPool = SevenCursesWatch.isOneHpActive(player)
                && CompanionVessel.record(player).oneHpInitialized()
                ? CompanionVessel.record(player).watchTempHpPool() : 0.0F;
        state.pool = Math.min(state.pool, Math.max(0.0F, total - watchPool));
        if (state.pool > cap) {
            player.setAbsorptionAmount(total - (state.pool - cap));
            state.pool = cap;
        }
    }

    private static void refill(ServerPlayer player, ShieldState state, float cap, float amount) {
        float added = Math.min(amount, cap - state.pool);
        if (added <= EPSILON) return;
        state.pool += added;
        player.setAbsorptionAmount(player.getAbsorptionAmount() + added);
    }

    private static long gameTime(ServerPlayer player) {
        return player.server.overworld().getGameTime();
    }

    private static ShieldState state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), id -> {
            CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
            ShieldState state = new ShieldState();
            state.pool = Math.max(0.0F, data.getFloat(SHIELD_POOL_KEY));
            if (data.contains(LAST_HURT_KEY)) state.lastHurtTick = data.getLong(LAST_HURT_KEY);
            return state;
        });
    }

    public static void writeSnapshot(ServerPlayer player) {
        ShieldState state = STATES.get(player.getUUID());
        if (state == null) return;
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        data.putFloat(SHIELD_POOL_KEY, state.pool);
        data.putLong(LAST_HURT_KEY, state.lastHurtTick);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
    }

    public static void forgetState(ServerPlayer player) {
        STATES.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            writeSnapshot(player);
            forgetState(player);
        }
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        STATES.clear();
    }

    private AliceArmorEffects() {}
}
