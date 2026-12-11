package dev.twilightwonderland.combat.revolver;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/** A cylinder snapshot. Occupied slots are contiguous from the next chamber, wrapping around. */
public final class CylinderData {
    private static final String ROUNDS = "ChamberRounds";
    private static final String LEGACY_COUNT = "Chambers";
    private static final String INDEX = "CylinderIndex";
    private static final String SELECTED = "SelectedCartridge";

    private byte[] rounds;
    private int index;
    private int loaded;

    private CylinderData(int capacity, int index) {
        this.rounds = new byte[capacity];
        this.index = index;
    }

    static CylinderData read(@Nullable CompoundTag tag, int capacity) {
        CylinderData cylinder = new CylinderData(capacity, index(tag, capacity));
        if (tag == null) return cylinder;
        if (tag.contains(ROUNDS, Tag.TAG_BYTE_ARRAY)) {
            byte[] stored = tag.getByteArray(ROUNDS);
            // Preserve known rounds in firing order even if a malformed array has gaps.
            for (int offset = 0; offset < capacity; offset++) {
                int slot = cylinder.slot(offset);
                Cartridge round = slot < stored.length ? Cartridge.fromCode(stored[slot]) : null;
                if (round != null) cylinder.seat(round);
            }
        } else {
            int count = Mth.clamp(tag.getInt(LEGACY_COUNT), 0, capacity);
            for (int i = 0; i < count; i++) cylinder.seat(Cartridge.STANDARD);
        }
        return cylinder;
    }

    static int index(@Nullable CompoundTag tag, int capacity) {
        return tag == null ? 0 : Math.floorMod(tag.getInt(INDEX), capacity);
    }

    static Cartridge selected(@Nullable CompoundTag tag) {
        Cartridge cartridge = tag == null ? null : Cartridge.fromId(tag.getString(SELECTED));
        return cartridge == null ? Cartridge.STANDARD : cartridge;
    }

    static void select(CompoundTag tag, Cartridge cartridge) {
        tag.putString(SELECTED, cartridge.id());
    }

    static void stripDynamicTags(CompoundTag tag) {
        tag.remove(ROUNDS);
        tag.remove(LEGACY_COUNT);
        tag.remove(INDEX);
        tag.remove(SELECTED);
    }

    /** Absolute index of the next chamber to fire. */
    public int index() {
        return index;
    }

    public int loaded() {
        return loaded;
    }

    /** Returns null for empty or out-of-range slots. */
    public @Nullable Cartridge chamber(int absoluteSlot) {
        return absoluteSlot >= 0 && absoluteSlot < rounds.length ? Cartridge.fromCode(rounds[absoluteSlot]) : null;
    }

    boolean seat(Cartridge cartridge) {
        if (loaded == rounds.length) return false;
        // The renderer's working slot is next + initially loaded + insertion number.
        rounds[slot(loaded)] = cartridge.code();
        loaded++;
        return true;
    }

    @Nullable Cartridge takeNext() {
        if (loaded == 0) return null;
        Cartridge cartridge = chamber(index);
        rounds[index] = 0;
        index = slot(1);
        loaded--;
        return cartridge;
    }

    void resetIndex() {
        if (index == 0) return;
        byte[] rotated = new byte[rounds.length];
        for (int offset = 0; offset < rotated.length; offset++) rotated[offset] = rounds[slot(offset)];
        rounds = rotated;
        index = 0;
    }

    void write(CompoundTag tag) {
        tag.putByteArray(ROUNDS, rounds.clone());
        tag.putInt(INDEX, index);
        tag.remove(LEGACY_COUNT);
    }

    private int slot(int offset) {
        return (index + offset) % rounds.length;
    }
}
