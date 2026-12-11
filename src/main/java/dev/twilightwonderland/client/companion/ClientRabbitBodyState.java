package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side registry of players currently inhabiting the White Rabbit's body
 * (tracked for both the local player and all visible remote players in multiplayer).
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class ClientRabbitBodyState {
    public static final ResourceLocation ALEX_SKIN_TEXTURE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/rabbit_body_alex.png");
    public static final ResourceLocation ACCESSORIES_TEXTURE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/rabbit_body_accessories.png");

    private static final Set<UUID> EMBODIED_PLAYERS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Integer> TIMESTOP_CAST_TICKS = new ConcurrentHashMap<>();

    public static boolean isEmbodied(@Nullable Player player) {
        return player != null && EMBODIED_PLAYERS.contains(player.getUUID());
    }

    public static boolean isEmbodied(@Nullable UUID playerId) {
        return playerId != null && EMBODIED_PLAYERS.contains(playerId);
    }

    public static boolean isLocalPlayerEmbodied() {
        Minecraft mc = Minecraft.getInstance();
        return isEmbodied(mc.player);
    }

    public static void setEmbodied(UUID playerId, boolean embodied) {
        if (playerId == null) return;
        if (embodied) {
            EMBODIED_PLAYERS.add(playerId);
        } else {
            EMBODIED_PLAYERS.remove(playerId);
            TIMESTOP_CAST_TICKS.remove(playerId);
        }
    }

    public static void triggerTimeStopCastAnim(UUID playerId, int ticks) {
        if (playerId == null || ticks <= 0) return;
        TIMESTOP_CAST_TICKS.put(playerId, ticks);
    }

    public static int timeStopCastTicks(UUID playerId) {
        return TIMESTOP_CAST_TICKS.getOrDefault(playerId, 0);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || TIMESTOP_CAST_TICKS.isEmpty()) return;
        Iterator<Map.Entry<UUID, Integer>> it = TIMESTOP_CAST_TICKS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> entry = it.next();
            int next = entry.getValue() - 1;
            if (next <= 0) {
                it.remove();
            } else {
                entry.setValue(next);
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        EMBODIED_PLAYERS.clear();
        TIMESTOP_CAST_TICKS.clear();
        RabbitPlayerGeoRenderer.clearCache();
    }

    private ClientRabbitBodyState() {}
}
