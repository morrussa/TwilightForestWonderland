package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionNetwork.FocusState;
import dev.twilightwonderland.companion.CompanionTasks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class ClientCompanionState {
    private static volatile WatchState watch = WatchState.EMPTY;
    @Nullable private static ScopedFocus focus;

    public static boolean isPocketWatchUnlocked() {
        return watch.unlocked();
    }

    public static boolean canCraftPocketWatch() {
        return watch.equipped() || watch.unlocked();
    }

    public static boolean isContractEquipped() {
        return watch.equipped();
    }

    public static float watchBasePool() {
        return watch.basePool();
    }

    public static boolean isOneHpWatchActive() {
        return watch.oneHpActive();
    }

    static boolean isManifested() {
        return watch.manifested();
    }

    static boolean isRewinding() {
        return watch.rewinding();
    }

    public static boolean isEmbodiedAsRabbit() {
        return watch.embodied() || ClientRabbitBodyState.isLocalPlayerEmbodied();
    }

    static ResourceLocation currentTask() {
        return watch.taskId();
    }

    @Nullable
    static FocusState activeFocus() {
        return focus != null && focus.isCurrent(Minecraft.getInstance()) ? focus.state() : null;
    }

    public static void setWatchState(boolean equipped, boolean unlocked, boolean manifested, boolean rewinding,
                                     boolean embodied, ResourceLocation taskId, boolean oneHpActive, float basePool,
                                     @Nullable FocusState activeFocus) {
        watch = new WatchState(equipped, unlocked, manifested, rewinding, embodied, taskId, oneHpActive, basePool);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            ClientRabbitBodyState.setEmbodied(mc.player.getUUID(), embodied);
        }
        focus = equipped && manifested && !rewinding && !embodied && activeFocus != null && mc.level != null && mc.player != null
                ? new ScopedFocus(mc.level, mc.player, activeFocus) : null;
    }

    public static void watchCommandResult(long requestId, boolean accepted) {
        PocketWatchPresentation.INSTANCE.resolve(requestId, accepted);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END && focus != null && !focus.isCurrent(Minecraft.getInstance())) {
            focus = null;
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        watch = WatchState.EMPTY;
        focus = null;
        PocketWatchCommandWheel.reset();
    }

    private record ScopedFocus(ClientLevel level, LocalPlayer player, FocusState state) {
        boolean isCurrent(Minecraft mc) {
            return level == mc.level && player == mc.player;
        }
    }

    private record WatchState(boolean equipped, boolean unlocked, boolean manifested, boolean rewinding,
                              boolean embodied, ResourceLocation taskId, boolean oneHpActive, float basePool) {
        private static final WatchState EMPTY = new WatchState(false, false, false, false, false,
                CompanionTasks.IDLE_ID, false, 0.0F);
    }

    private ClientCompanionState() {}
}
