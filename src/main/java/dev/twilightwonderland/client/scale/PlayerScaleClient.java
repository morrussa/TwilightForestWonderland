package dev.twilightwonderland.client.scale;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.scale.PlayerScaleState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Smoothly interpolates and renders player visual scaling driven by the Twin Mushroom Charm.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class PlayerScaleClient {
    private static final Map<UUID, Float> RENDER_SCALES = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> PUSHED_THIS_FRAME = new ConcurrentHashMap<>();

    @SubscribeEvent
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        UUID id = player.getUUID();
        float target = PlayerScaleState.getClientScale(id);
        float current = RENDER_SCALES.getOrDefault(id, target);
        float next = Math.abs(target - current) < 0.005F ? target : Mth.lerp(0.18F, current, target);

        if (Math.abs(next - 1.0F) < 0.004F && Math.abs(target - 1.0F) < 0.004F) {
            RENDER_SCALES.remove(id);
            PUSHED_THIS_FRAME.remove(id);
            return;
        }

        RENDER_SCALES.put(id, next);
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.scale(next, next, next);
        PUSHED_THIS_FRAME.put(id, Boolean.TRUE);
    }

    @SubscribeEvent
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        UUID id = event.getEntity().getUUID();
        if (Boolean.TRUE.equals(PUSHED_THIS_FRAME.remove(id))) {
            event.getPoseStack().popPose();
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        RENDER_SCALES.clear();
        PUSHED_THIS_FRAME.clear();
        PlayerScaleState.clearClient();
    }

    private PlayerScaleClient() {}
}
