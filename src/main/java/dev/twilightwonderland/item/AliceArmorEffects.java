package dev.twilightwonderland.item;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.AbsorptionPools;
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
    private static final String LAST_HURT_KEY = "aliceShieldLastHurt";
    private static final int REGEN_INTERVAL = 60;
    private static final float EPSILON = 0.001F;
    private static final Map<UUID, ShieldState> STATES = new HashMap<>();

    private static final class ShieldState {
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
        AbsorptionPools.adjustAlice(player, capacity(worn), 1);
    }

    static void tick(ServerPlayer player, ArmorSet.Worn worn) {
        if (!player.isAlive()) return;
        ShieldState state = state(player);
        float cap = capacity(worn);
        AbsorptionPools.adjustAlice(player, cap, 0);
        long now = gameTime(player);
        if (state.nextRegenTick == 0 || AbsorptionPools.alice(player) >= cap - EPSILON) {
            state.nextRegenTick = now + REGEN_INTERVAL;
            return;
        }

        int delay = worn.legs() == ArmorSet.ALICE ? 100 : 140;
        if (now >= state.lastHurtTick + delay && now >= state.nextRegenTick) {
            AbsorptionPools.adjustAlice(player, cap, worn.hasPair(ArmorSet.ALICE) ? 2 : 1);
            state.nextRegenTick = now + REGEN_INTERVAL;
        }
    }

    static float onHurt(ServerPlayer player, ArmorSet.Worn worn, DamageSource source, float damage) {
        float cap = capacity(worn);
        if (cap <= 0) return damage;
        ShieldState state = state(player);
        AbsorptionPools.adjustAlice(player, cap, 0);
        state.lastHurtTick = gameTime(player);
        return worn.feet() == ArmorSet.ALICE && AbsorptionPools.alice(player) > EPSILON && source.is(DamageTypeTags.IS_FALL)
                ? damage * 0.75F : damage;
    }

    private static long gameTime(ServerPlayer player) {
        return player.server.overworld().getGameTime();
    }

    private static ShieldState state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), id -> {
            CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
            ShieldState state = new ShieldState();
            if (data.contains(LAST_HURT_KEY)) state.lastHurtTick = data.getLong(LAST_HURT_KEY);
            return state;
        });
    }

    public static void writeSnapshot(ServerPlayer player) {
        ShieldState state = STATES.get(player.getUUID());
        if (state == null) return;
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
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
