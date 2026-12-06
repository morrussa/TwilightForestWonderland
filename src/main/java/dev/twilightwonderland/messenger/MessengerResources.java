package dev.twilightwonderland.messenger;

/** Avoid spawning an attacking entity while the in-progress model delivery is incomplete. */
public final class MessengerResources {
    public static boolean packaged() {
        for (String form : new String[]{"maiden", "beast"}) {
            String name = "rabbit_messenger_" + form;
            for (String path : new String[]{"geo/" + name + ".geo.json",
                    "animations/" + name + ".animation.json", "textures/entity/" + name + ".png"})
                if (MessengerResources.class.getResource("/assets/twilight_wonderland/" + path) == null) return false;
        }
        return true;
    }
    private MessengerResources() {}
}
