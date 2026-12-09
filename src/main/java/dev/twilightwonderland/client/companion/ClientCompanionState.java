package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionTasks;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class ClientCompanionState {
    private static volatile WatchState watch = WatchState.EMPTY;

    public static boolean isPocketWatchUnlocked() {
        return watch.unlocked();
    }

    public static boolean canCraftPocketWatch() {
        return watch.equipped() || watch.unlocked();
    }

    static boolean isContractEquipped() {
        return watch.equipped();
    }

    static boolean isManifested() {
        return watch.manifested();
    }

    static boolean isRewinding() {
        return watch.rewinding();
    }

    static ResourceLocation currentTask() {
        return watch.taskId();
    }

    public static void setWatchState(boolean equipped, boolean unlocked, boolean manifested, boolean rewinding,
                                     ResourceLocation taskId) {
        watch = new WatchState(equipped, unlocked, manifested, rewinding, taskId);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        watch = WatchState.EMPTY;
        PocketWatchCommandWheel.reset();
    }

    private record WatchState(boolean equipped, boolean unlocked, boolean manifested, boolean rewinding,
                              ResourceLocation taskId) {
        private static final WatchState EMPTY = new WatchState(false, false, false, false, CompanionTasks.IDLE_ID);
    }

    private ClientCompanionState() {}
}
