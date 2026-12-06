package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

/**
 * Serializable Soul-Vessel state for a player's Alice companion (task, health, zero-hour rewind clock,
 * 9-slot pocket-watch satchel, and isolation warning memory).
 */
public final class CompanionRecord {
    public static final int SATCHEL_SLOTS = 9;
    public static final float MAX_HEALTH = 40.0F;
    public static final ResourceLocation DEFAULT_TASK =
            new ResourceLocation(TwilightWonderland.MOD_ID, "idle");

    private ResourceLocation taskId = DEFAULT_TASK;
    private float health = MAX_HEALTH;
    private int rewindTicks;
    private boolean manifested;
    private long lastWarnedRegion = Long.MIN_VALUE;
    private boolean lastWarnedResetPending;
    private SimpleContainer satchel;

    public ResourceLocation taskId() {
        return taskId;
    }

    public void setTaskId(ResourceLocation id) {
        this.taskId = id == null ? DEFAULT_TASK : id;
    }

    public float health() {
        return health;
    }

    public void setHealth(float value) {
        this.health = Mth.clamp(value, 1.0F, MAX_HEALTH);
    }

    public int rewindTicks() {
        return rewindTicks;
    }

    public boolean rewinding() {
        return rewindTicks > 0;
    }

    public void triggerRewind(int cooldownTicks) {
        this.rewindTicks = Math.max(20, cooldownTicks);
        this.health = MAX_HEALTH * 0.5F;
        this.manifested = false;
    }

    /** Returns true on the tick a pending rewind finishes. */
    public boolean tickRewind() {
        if (rewindTicks <= 0) return false;
        rewindTicks--;
        if (rewindTicks == 0) {
            health = Math.max(health, MAX_HEALTH * 0.6F);
            return true;
        }
        return false;
    }

    public void clearRewind() {
        this.rewindTicks = 0;
    }

    public boolean manifested() {
        return manifested;
    }

    public void setManifested(boolean manifested) {
        this.manifested = manifested;
    }

    public SimpleContainer satchel() {
        if (satchel == null) satchel = new SimpleContainer(SATCHEL_SLOTS);
        return satchel;
    }

    public int occupiedSlots() {
        if (satchel == null) return 0;
        int used = 0;
        for (int i = 0; i < satchel.getContainerSize(); i++) {
            if (!satchel.getItem(i).isEmpty()) used++;
        }
        return used;
    }

    public boolean shouldWarnIsolation(long regionKey, boolean resetPending) {
        if (regionKey != lastWarnedRegion || (resetPending && !lastWarnedResetPending)) {
            lastWarnedRegion = regionKey;
            lastWarnedResetPending = resetPending;
            return true;
        }
        lastWarnedResetPending = resetPending;
        return false;
    }

    public void resetIsolationWarning() {
        lastWarnedRegion = Long.MIN_VALUE;
        lastWarnedResetPending = false;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Task", taskId.toString());
        tag.putFloat("Health", health);
        tag.putInt("RewindTicks", rewindTicks);
        tag.putBoolean("Manifested", manifested);
        tag.putLong("LastWarnedRegion", lastWarnedRegion);
        tag.putBoolean("LastWarnedReset", lastWarnedResetPending);
        ListTag items = new ListTag();
        if (satchel != null) {
            for (int i = 0; i < satchel.getContainerSize(); i++) {
                ItemStack stack = satchel.getItem(i);
                if (!stack.isEmpty()) {
                    CompoundTag slotTag = new CompoundTag();
                    slotTag.putByte("Slot", (byte) i);
                    stack.save(slotTag);
                    items.add(slotTag);
                }
            }
        }
        tag.put("Satchel", items);
        return tag;
    }

    public static CompanionRecord load(CompoundTag tag) {
        CompanionRecord record = new CompanionRecord();
        if (tag == null || tag.isEmpty()) return record;
        if (tag.contains("Task", Tag.TAG_STRING)) {
            ResourceLocation parsed = ResourceLocation.tryParse(tag.getString("Task"));
            if (parsed != null) record.taskId = parsed;
        }
        if (tag.contains("Health", Tag.TAG_ANY_NUMERIC)) {
            record.setHealth(tag.getFloat("Health"));
        }
        record.rewindTicks = Math.max(0, tag.getInt("RewindTicks"));
        record.manifested = tag.getBoolean("Manifested");
        if (tag.contains("LastWarnedRegion", Tag.TAG_LONG)) {
            record.lastWarnedRegion = tag.getLong("LastWarnedRegion");
        }
        record.lastWarnedResetPending = tag.getBoolean("LastWarnedReset");
        ListTag items = tag.getList("Satchel", Tag.TAG_COMPOUND);
        if (!items.isEmpty()) {
            SimpleContainer box = record.satchel();
            for (int i = 0; i < items.size(); i++) {
                CompoundTag slotTag = items.getCompound(i);
                int slot = slotTag.getByte("Slot") & 255;
                if (slot < SATCHEL_SLOTS) {
                    box.setItem(slot, ItemStack.of(slotTag));
                }
            }
        }
        return record;
    }
}
