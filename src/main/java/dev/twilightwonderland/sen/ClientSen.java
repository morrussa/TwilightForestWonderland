package dev.twilightwonderland.sen;

/** Client-side mirror. Only the server-to-client packet can update it. */
public final class ClientSen {
    private static int value = PlayerSen.DEFAULT_SEN;

    public static int get() {
        return value;
    }

    static void update(int sen) {
        value = sen;
    }

    private ClientSen() {
    }
}
