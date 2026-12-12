package dev.twilightwonderland.combat.revolver;

import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

public enum Cartridge {
    STANDARD("standard", 0xFFC6CDD5, 1),
    TRACER("tracer", 0xFFFFCB58, 2),
    SCATTER("scatter", 0xFFCF7B65, 3),
    BLANK("blank", 0xFFAD7655, 4),
    BRINE("brine", 0xFF7FE8FF, 5);

    private static final Cartridge[] KINDS = values();
    private final String id;
    private final int color;
    // Persisted independently of enum order; zero denotes an empty chamber.
    private final byte code;

    Cartridge(String id, int color, int code) {
        this.id = id;
        this.color = color;
        this.code = (byte) code;
    }

    public Item item() {
        // Do not touch the item registry while the enum or firearm profile is initialized.
        return switch (this) {
            case STANDARD -> WonderlandItems.STANDARD_CARTRIDGE.get();
            case TRACER -> WonderlandItems.TRACER_CARTRIDGE.get();
            case SCATTER -> WonderlandItems.SCATTER_CARTRIDGE.get();
            case BLANK -> WonderlandItems.BLANK_CARTRIDGE.get();
            case BRINE -> dev.twilightwonderland.lake.WonderlandLakeContent.BRINE_CARTRIDGE.get();
        };
    }

    public int color() {
        return color;
    }

    public String id() {
        return id;
    }

    byte code() {
        return code;
    }

    static @Nullable Cartridge fromCode(byte code) {
        if (code == 0) return null;
        for (Cartridge kind : KINDS) if (kind.code == code) return kind;
        return null;
    }

    static @Nullable Cartridge fromId(String id) {
        for (Cartridge kind : KINDS) if (kind.id.equals(id)) return kind;
        return null;
    }
}
