package dev.twilightwonderland.combat.revolver;

public enum GunAttachmentSlot {
    UNDERBARREL("underbarrel");

    private final String id;

    GunAttachmentSlot(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }
}
