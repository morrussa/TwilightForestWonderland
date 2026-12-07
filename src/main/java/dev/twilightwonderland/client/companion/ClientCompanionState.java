package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class ClientCompanionState {
    private static volatile boolean pocketWatchUnlocked = false;

    public static boolean isPocketWatchUnlocked() {
        return pocketWatchUnlocked;
    }

    public static void setPocketWatchUnlocked(boolean unlocked) {
        pocketWatchUnlocked = unlocked;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        pocketWatchUnlocked = false;
        PocketWatchDragHandler.reset();
    }

    private ClientCompanionState() {}
}
