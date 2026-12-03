package dev.twilightwonderland.sen;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class PlayerSen {
    private static final String DATA_KEY = TwilightWonderland.MOD_ID;
    private static final String SEN_KEY = "sen";
    public static final int DEFAULT_SEN = 100;

    public static int get(Player player) {
        CompoundTag data = player.getPersistentData().getCompound(DATA_KEY);
        return data.contains(SEN_KEY) ? Mth.clamp(data.getInt(SEN_KEY), 0, 100) : DEFAULT_SEN;
    }

    public static void set(ServerPlayer player, int value) {
        CompoundTag data = player.getPersistentData().getCompound(DATA_KEY);
        data.putInt(SEN_KEY, Mth.clamp(value, 0, 100));
        player.getPersistentData().put(DATA_KEY, data);
        sync(player);
    }

    public static void sync(ServerPlayer player) {
        if (player.connection != null) SenNetwork.send(player, get(player));
    }

    @SubscribeEvent
    public static void clonePlayer(PlayerEvent.Clone event) {
        event.getEntity().getPersistentData().put(DATA_KEY,
                event.getOriginal().getPersistentData().getCompound(DATA_KEY).copy());
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }

    @SubscribeEvent
    public static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }

    private PlayerSen() {
    }
}
