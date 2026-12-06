package dev.twilightwonderland.client.isolation;

import net.minecraft.client.Minecraft;

public final class IsolationClient {
    private static boolean reset;
    public static void prepare() {
        reset = true;
        Minecraft.getInstance().getSoundManager().stop();
    }
    public static boolean resetPending() { return reset; }
    public static void completed() { reset = false; }
    private IsolationClient() {}
}
