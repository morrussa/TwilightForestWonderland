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
 * Serializable Soul-Vessel state for a player's Cursed Watch & Alice companion:
 * task, health, 10-minute "Future Rabbit" mutation timer, progression curse-reversal mask,
 * future-leak dialogue sealing state, and 9-slot pocket-watch satchel.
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
    private int progressMask;
    private boolean futureIncidentSeen;
    private boolean futureLeakSealed;
    private boolean futureDialoguePrompted;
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
        this.health = MAX_HEALTH * 0.6F;
        this.manifested = false;
        this.futureIncidentSeen = true;
    }

    /** Returns true on the tick the 10-minute Future Rabbit mutation ends and reverts to normal. */
    public boolean tickRewind() {
        if (rewindTicks <= 0) return false;
        rewindTicks--;
        if (rewindTicks == 0) {
            health = MAX_HEALTH;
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

    public int progressMask() {
        return progressMask;
    }

    public boolean setProgressMask(int mask) {
        int clamped = mask & 0x3F;
        if (this.progressMask == clamped) return false;
        this.progressMask = clamped;
        return true;
    }

    public boolean hasStage(int stageOrdinal) {
        return (progressMask & (1 << stageOrdinal)) != 0;
    }

    public boolean futureIncidentSeen() {
        return futureIncidentSeen;
    }

    public void setFutureIncidentSeen(boolean seen) {
        this.futureIncidentSeen = seen;
    }

    public boolean futureLeakSealed() {
        return futureLeakSealed;
    }

    public void setFutureLeakSealed(boolean sealed) {
        this.futureLeakSealed = sealed;
        this.futureDialoguePrompted = true;
    }

    public boolean futureDialoguePrompted() {
        return futureDialoguePrompted;
    }

    public void setFutureDialoguePrompted(boolean prompted) {
        this.futureDialoguePrompted = prompted;
    }

    public boolean shouldOfferFutureDialogue() {
        return futureIncidentSeen && !futureDialoguePrompted && !futureLeakSealed;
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
        tag.putInt("ProgressMask", progressMask);
        tag.putBoolean("FutureSeen", futureIncidentSeen);
        tag.putBoolean("FutureSealed", futureLeakSealed);
        tag.putBoolean("FuturePrompted", futureDialoguePrompted);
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
        record.progressMask = tag.getInt("ProgressMask") & 0x3F;
        record.futureIncidentSeen = tag.getBoolean("FutureSeen");
        record.futureLeakSealed = tag.getBoolean("FutureSealed");
        record.futureDialoguePrompted = tag.getBoolean("FuturePrompted");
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
