package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * Serializable Soul-Vessel state for a player's Zero-Hour Watch & White Rabbit companion:
 * task, health, 10-minute "Future Rabbit" meltdown timer, temporary syringe sedation state,
 * progression reversal mask, calibration (bond 0-100), archive mask, and 9-slot satchel.
 */
public final class CompanionRecord {
    public static final int SATCHEL_SLOTS = 27;
    public static final int EQUIPMENT_SLOTS = 6;
    public static final EquipmentSlot[] EQUIPMENT_ORDER = {
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND,
            EquipmentSlot.OFFHAND
    };
    public static final float MAX_HEALTH = 40.0F;
    public static final int MAX_BOND = 100;
    public static final int CALIBRATION_LV1 = 15;
    public static final int CALIBRATION_LV2 = 40;
    public static final int CALIBRATION_LV3 = 75;
    public static final ResourceLocation DEFAULT_TASK =
            new ResourceLocation(TwilightWonderland.MOD_ID, "idle");

    private ResourceLocation taskId = DEFAULT_TASK;
    private CompanionTargetStrategy targetStrategy = CompanionTargetStrategy.BALANCED;
    private CompanionCombatStyle combatStyle = CompanionCombatStyle.MELEE;
    private boolean pickupEnabled = true;
    private boolean teleportWatchUnlocked;
    private boolean commandWatchGranted;
    private boolean morrowKeyGranted;
    private float health = MAX_HEALTH;
    private int rewindTicks;
    private int sedationTicks;
    private boolean strongSedation;
    private int phaseInvulnTicks;
    private boolean rewindSuppressedOnce;
    private boolean rewindSurvivedClean;
    private int syncBoostTicks;
    // A manifested rabbit may still be waiting for a safe place to spawn. A hug is
    // transient and belongs to that entity, never to the persistent vessel.
    private enum Vessel { STORED, MANIFESTED, EMBODIED, SLAIN }
    private Vessel vessel = Vessel.STORED;
    private int progressMask;
    private int bond;
    private int archiveMask;
    private boolean futureIncidentSeen;
    private boolean calibrationHintShown;
    private boolean lichGrabFailed;
    private boolean lichGrabHintShown;
    private boolean oneHpInitialized;
    /**
     * Persistent health reserve converted by the pocket watch. The old field/key names are kept
     * as migration aliases because existing worlds already contain WatchTempHp.
     */
    private float watchBaseHpPool;
    private boolean pastRabbitMet;
    private boolean pastRabbitSlain;
    private boolean pastRabbitEmbodiedSeen;
    private boolean pastWatchClaimed;
    private boolean pastRabbitConfronted;
    private boolean pastRabbitStrangledInVessel;
    private int pastRabbitStrangleConfrontStep;
    private int pastWatchMuteTicks;
    private long lastWarnedRegion = Long.MIN_VALUE;
    private boolean lastWarnedResetPending;
    private SimpleContainer satchel;
    private SimpleContainer equipment;
    private ListTag curiosInventory = new ListTag();

    public ResourceLocation taskId() {
        return taskId;
    }

    public void setTaskId(ResourceLocation id) {
        this.taskId = id == null ? DEFAULT_TASK : id;
    }

    public CompanionTargetStrategy targetStrategy() {
        return targetStrategy;
    }

    public void setTargetStrategy(CompanionTargetStrategy strategy) {
        this.targetStrategy = strategy == null ? CompanionTargetStrategy.BALANCED : strategy;
    }

    public CompanionCombatStyle combatStyle() {
        return combatStyle;
    }

    public void setCombatStyle(CompanionCombatStyle style) {
        this.combatStyle = style == null ? CompanionCombatStyle.MELEE : style;
    }

    public boolean pickupEnabled() {
        return pickupEnabled;
    }

    public void setPickupEnabled(boolean enabled) {
        this.pickupEnabled = enabled;
    }

    /** Claims the starter watch once, independently of the calibration unlock. */
    boolean claimCommandWatchGrant() {
        if (whiteRabbitSlain() || commandWatchGranted) return false;
        commandWatchGranted = true;
        return true;
    }

    /** Claims the hidden Morrow entrance gift once. */
    public boolean morrowKeyGranted() { return morrowKeyGranted; }

    boolean claimMorrowKeyGrant() {
        if (whiteRabbitSlain() || morrowKeyGranted || bond < CALIBRATION_LV2) return false;
        morrowKeyGranted = true;
        return true;
    }

    /** Latches the landing unlock when calibration meets the configured threshold. */
    boolean unlockPocketWatchLanding(int threshold) {
        if (teleportWatchUnlocked || !hasUnlockedPocketWatch(threshold)) return false;
        teleportWatchUnlocked = true;
        return true;
    }

    public boolean hasUnlockedPocketWatch(int threshold) {
        return !whiteRabbitSlain() && (teleportWatchUnlocked || bond >= Math.max(0, threshold));
    }

    public static int equipmentSlotIndex(EquipmentSlot slot) {
        for (int i = 0; i < EQUIPMENT_ORDER.length; i++) {
            if (EQUIPMENT_ORDER[i] == slot) return i;
        }
        return -1;
    }

    public float health() {
        return health;
    }

    public void setHealth(float value) {
        this.health = whiteRabbitSlain() ? 0 : Mth.clamp(value, 1.0F, MAX_HEALTH);
    }

    public int rewindTicks() {
        return rewindTicks;
    }

    public boolean rewinding() {
        return rewindTicks > 0;
    }

    public int sedationTicks() {
        return sedationTicks;
    }

    public boolean sedated() {
        return sedationTicks > 0;
    }

    public boolean strongSedation() {
        return sedationTicks > 0 && strongSedation;
    }

    public int phaseInvulnTicks() {
        return phaseInvulnTicks;
    }

    public boolean phaseInvulnerable() {
        return phaseInvulnTicks > 0;
    }

    public void startPhaseInvulnerability(int ticks) {
        this.phaseInvulnTicks = Math.max(this.phaseInvulnTicks, Math.max(0, ticks));
    }

    public boolean calibrationHintShown() {
        return calibrationHintShown;
    }

    public void markCalibrationHintShown() {
        this.calibrationHintShown = true;
    }

    public boolean rememberLichGrabFailure() {
        if (lichGrabFailed) return false;
        lichGrabFailed = true;
        return true;
    }

    public boolean hasLichGrabHint() {
        return lichGrabFailed && !lichGrabHintShown;
    }

    public void markLichGrabHintShown() {
        lichGrabHintShown = true;
    }

    public boolean oneHpInitialized() {
        return oneHpInitialized;
    }

    public void setOneHpInitialized(boolean initialized) {
        this.oneHpInitialized = initialized;
    }

    public float watchTempHpPool() {
        return watchBaseHpPool();
    }

    public void setWatchTempHpPool(float value) {
        setWatchBaseHpPool(value);
    }

    public float watchBaseHpPool() {
        return watchBaseHpPool;
    }

    public void setWatchBaseHpPool(float value) {
        this.watchBaseHpPool = Float.isFinite(value) ? Math.max(0, value) : 0;
    }

    public int reversedCount() {
        return Integer.bitCount(progressMask);
    }

    public boolean rewindSuppressedOnce() {
        return rewindSuppressedOnce;
    }

    public boolean rewindSurvivedClean() {
        return rewindSurvivedClean;
    }

    public int syncBoostTicks() {
        return syncBoostTicks;
    }

    public void setSyncBoostTicks(int ticks) {
        this.syncBoostTicks = Math.max(0, ticks);
    }

    public void triggerRewind(int cooldownTicks) {
        if (whiteRabbitSlain()) return;
        this.rewindTicks = Math.max(20, cooldownTicks);
        this.sedationTicks = 0;
        this.strongSedation = false;
        this.rewindSuppressedOnce = false;
        this.rewindSurvivedClean = true;
        this.syncBoostTicks = 0;
        this.health = MAX_HEALTH * 0.6F;
        this.vessel = Vessel.STORED;
        this.futureIncidentSeen = true;
    }

    /**
     * Applies chemical sedation (always suppresses hallucinations for sedationDurationTicks; during
     * an active meltdown, an injection also cuts remaining meltdown time by 40% once).
     *
     * @return true if this call shortened an active meltdown timer.
     */
    public boolean applySedation(int sedationDurationTicks) {
        return applySedation(sedationDurationTicks, true);
    }

    public boolean applySedation(int sedationDurationTicks, boolean injection) {
        boolean shortened = false;
        if (rewinding() && injection && !rewindSuppressedOnce) {
            rewindTicks = Math.min(rewindTicks, Math.max(100, (int) Math.ceil(rewindTicks * 0.60)));
            rewindSuppressedOnce = true;
            shortened = true;
        }
        int clamped = Math.max(0, sedationDurationTicks);
        if (clamped > 0) {
            if (injection) {
                strongSedation = true;
            } else if (sedationTicks <= 0) {
                strongSedation = false;
            }
            sedationTicks = Math.max(sedationTicks, clamped);
        }
        return shortened;
    }

    public void markRewindDeath() {
        if (rewinding()) {
            this.rewindSurvivedClean = false;
        }
    }

    /** Ticks auxiliary timers (sedation, phase invulnerability & Lv.3 deep-sync boost). */
    public void tickAuxiliary() {
        if (sedationTicks > 0) {
            sedationTicks--;
            if (sedationTicks == 0) {
                strongSedation = false;
            }
        }
        if (phaseInvulnTicks > 0) phaseInvulnTicks--;
        if (syncBoostTicks > 0) syncBoostTicks--;
        if (pastWatchMuteTicks > 0) pastWatchMuteTicks--;
    }

    /** Returns true on the tick the 10-minute Future Rabbit mutation ends and reverts to normal. */
    public void windBack(int ticks) {
        // Leave the last tick to the ordinary completion, bond and sync path.
        if (rewinding() && ticks > 0) rewindTicks = Math.max(1, rewindTicks - ticks);
    }

    public boolean tickRewind() {
        if (rewindTicks <= 0) return false;
        rewindTicks--;
        if (rewindTicks == 0) {
            health = MAX_HEALTH;
            rewindSuppressedOnce = false;
            return true;
        }
        return false;
    }

    public void clearRewind() {
        this.rewindTicks = 0;
        this.rewindSuppressedOnce = false;
        this.rewindSurvivedClean = false;
    }

    /** Killing the messenger ends 00:00, unlike a broken watch or the death of 23:59. */
    public boolean whiteRabbitSlain() {
        return vessel == Vessel.SLAIN;
    }

    void markWhiteRabbitSlain() {
        vessel = Vessel.SLAIN;
        health = 0;
        clearRewind();
        sedationTicks = 0;
        strongSedation = false;
        phaseInvulnTicks = 0;
        syncBoostTicks = 0;
        oneHpInitialized = false;
        watchBaseHpPool = 0;
        progressMask = 0;
        bond = 0;
        teleportWatchUnlocked = false;
        morrowKeyGranted = false;
    }

    public boolean manifested() {
        return vessel == Vessel.MANIFESTED;
    }

    public void setManifested(boolean value) {
        if (whiteRabbitSlain() || rewinding() || embodiedAsRabbit()) return;
        vessel = value ? Vessel.MANIFESTED : Vessel.STORED;
    }

    public boolean embodiedAsRabbit() {
        return vessel == Vessel.EMBODIED;
    }

    public void setEmbodiedAsRabbit(boolean value) {
        if (whiteRabbitSlain() || rewinding() || (!value && !embodiedAsRabbit())) return;
        vessel = value ? Vessel.EMBODIED : Vessel.STORED;
    }

    public int progressMask() {
        return progressMask;
    }

    public boolean setProgressMask(int mask) {
        if (whiteRabbitSlain()) return false;
        int clamped = mask & 0x3F;
        if (this.progressMask == clamped) return false;
        this.progressMask = clamped;
        return true;
    }

    public boolean hasStage(int stageOrdinal) {
        return (progressMask & (1 << stageOrdinal)) != 0;
    }

    public int bond() {
        return bond;
    }

    public void setBond(int value) {
        if (whiteRabbitSlain()) return;
        this.bond = Mth.clamp(value, 0, MAX_BOND);
    }

    /** Adds calibration points and returns the newly reached tier if it increased, or -1 otherwise. */
    public int addBond(int delta) {
        int prevTier = covenantLevel();
        setBond(this.bond + delta);
        int nextTier = covenantLevel();
        return nextTier > prevTier ? nextTier : -1;
    }

    public int covenantLevel() {
        return covenantLevelForBond(bond);
    }

    public static int covenantLevelForBond(int bondValue) {
        if (bondValue >= CALIBRATION_LV3) return 3;
        if (bondValue >= CALIBRATION_LV2) return 2;
        if (bondValue >= CALIBRATION_LV1) return 1;
        return 0;
    }

    public int archiveMask() {
        return archiveMask;
    }

    public boolean hasFolio(WonderlandArchiveBooks.Folio folio) {
        return (archiveMask & folio.bit()) != 0;
    }

    /** Marks a Fairytale Archive folio as shown to the White Rabbit; returns true if newly recorded. */
    public boolean recordFolio(WonderlandArchiveBooks.Folio folio) {
        int next = (archiveMask | folio.bit()) & WonderlandArchiveBooks.ALL_FOLIOS_MASK;
        if (next == archiveMask) return false;
        archiveMask = next;
        return true;
    }

    public int archiveCount() {
        return WonderlandArchiveBooks.countCollected(archiveMask);
    }

    public boolean futureIncidentSeen() {
        return futureIncidentSeen;
    }

    public void setFutureIncidentSeen(boolean seen) {
        this.futureIncidentSeen = seen;
    }

    public boolean pastRabbitMet() {
        return pastRabbitMet;
    }

    public void setPastRabbitMet(boolean met) {
        this.pastRabbitMet = met;
    }

    public boolean pastRabbitSlain() {
        return pastRabbitSlain;
    }

    public void setPastRabbitSlain(boolean slain) {
        this.pastRabbitSlain = slain;
    }

    public boolean pastRabbitEmbodiedSeen() {
        return pastRabbitEmbodiedSeen;
    }

    public void setPastRabbitEmbodiedSeen(boolean seen) {
        this.pastRabbitEmbodiedSeen = seen;
    }

    public boolean pastWatchClaimed() {
        return pastWatchClaimed;
    }

    public void setPastWatchClaimed(boolean claimed) {
        this.pastWatchClaimed = claimed;
    }

    public boolean pastRabbitConfronted() {
        return pastRabbitConfronted;
    }

    public void setPastRabbitConfronted(boolean confronted) {
        this.pastRabbitConfronted = confronted;
    }

    public boolean pastRabbitStrangledInVessel() {
        return pastRabbitStrangledInVessel;
    }

    public void setPastRabbitStrangledInVessel(boolean strangled) {
        this.pastRabbitStrangledInVessel = strangled;
    }

    /** 0 = not yet confronted, 1 = opening salt-water accusation heard, 2 = full two-part confrontation done. */
    public int pastRabbitStrangleConfrontStep() {
        return pastRabbitStrangleConfrontStep;
    }

    public void setPastRabbitStrangleConfrontStep(int step) {
        this.pastRabbitStrangleConfrontStep = Mth.clamp(step, 0, 2);
    }

    public int pastWatchMuteTicks() {
        return pastWatchMuteTicks;
    }

    public boolean pastWatchSilencing() {
        return pastWatchMuteTicks > 0;
    }

    public void setPastWatchMuteTicks(int ticks) {
        this.pastWatchMuteTicks = Math.max(0, ticks);
    }

    public void resetPastRabbitState() {
        this.pastRabbitMet = false;
        this.pastRabbitSlain = false;
        this.pastRabbitEmbodiedSeen = false;
        this.pastWatchClaimed = false;
        this.pastRabbitConfronted = false;
        this.pastRabbitStrangledInVessel = false;
        this.pastRabbitStrangleConfrontStep = 0;
        this.pastWatchMuteTicks = 0;
    }

    public SimpleContainer satchel() {
        if (satchel == null) satchel = new SimpleContainer(SATCHEL_SLOTS);
        return satchel;
    }

    public SimpleContainer equipment() {
        if (equipment == null) equipment = new SimpleContainer(EQUIPMENT_SLOTS);
        return equipment;
    }

    public ListTag curiosInventory() {
        return curiosInventory;
    }

    public void setCuriosInventory(ListTag list) {
        this.curiosInventory = list == null ? new ListTag() : list.copy();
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
        tag.putString("TargetStrategy", targetStrategy.id());
        tag.putString("CombatStyle", combatStyle.id());
        tag.putBoolean("PickupEnabled", pickupEnabled);
        tag.putBoolean("TeleportWatchUnlocked", teleportWatchUnlocked);
        tag.putBoolean("CommandWatchGranted", commandWatchGranted);
        tag.putBoolean("MorrowKeyGranted", morrowKeyGranted);
        tag.putFloat("Health", health);
        tag.putInt("RewindTicks", rewindTicks);
        tag.putInt("SedationTicks", sedationTicks);
        tag.putBoolean("StrongSedation", strongSedation);
        tag.putInt("PhaseInvulnTicks", phaseInvulnTicks);
        tag.putBoolean("RewindSuppressed", rewindSuppressedOnce);
        tag.putBoolean("RewindClean", rewindSurvivedClean);
        tag.putInt("SyncBoostTicks", syncBoostTicks);
        tag.putBoolean("Manifested", manifested());
        tag.putBoolean("EmbodiedAsRabbit", embodiedAsRabbit());
        tag.putBoolean("WhiteRabbitSlain", whiteRabbitSlain());
        tag.putInt("ProgressMask", progressMask);
        tag.putInt("Bond", bond);
        tag.putInt("ArchiveMask", archiveMask);
        tag.putBoolean("FutureSeen", futureIncidentSeen);
        tag.putBoolean("CalHintShown", calibrationHintShown);
        tag.putBoolean("LichGrabFailed", lichGrabFailed);
        tag.putBoolean("LichGrabHintShown", lichGrabHintShown);
        tag.putBoolean("OneHpInit", oneHpInitialized);
        tag.putFloat("WatchBaseHp", watchBaseHpPool);
        tag.putBoolean("PastRabbitMet", pastRabbitMet);
        tag.putBoolean("PastRabbitSlain", pastRabbitSlain);
        tag.putBoolean("PastRabbitEmbodiedSeen", pastRabbitEmbodiedSeen);
        tag.putBoolean("PastWatchClaimed", pastWatchClaimed);
        tag.putBoolean("PastRabbitConfronted", pastRabbitConfronted);
        tag.putBoolean("PastRabbitStrangledInVessel", pastRabbitStrangledInVessel);
        tag.putInt("PastRabbitStrangleConfrontStep", pastRabbitStrangleConfrontStep);
        tag.putInt("PastWatchMuteTicks", pastWatchMuteTicks);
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
        ListTag equipItems = new ListTag();
        if (equipment != null) {
            for (int i = 0; i < equipment.getContainerSize(); i++) {
                ItemStack stack = equipment.getItem(i);
                if (!stack.isEmpty()) {
                    CompoundTag slotTag = new CompoundTag();
                    slotTag.putByte("Slot", (byte) i);
                    stack.save(slotTag);
                    equipItems.add(slotTag);
                }
            }
        }
        tag.put("Equipment", equipItems);
        if (curiosInventory != null && !curiosInventory.isEmpty()) {
            tag.put("Curios", curiosInventory.copy());
        }
        return tag;
    }

    public static CompanionRecord load(CompoundTag tag) {
        CompanionRecord record = new CompanionRecord();
        if (tag == null || tag.isEmpty()) return record;
        if (tag.contains("Task", Tag.TAG_STRING)) {
            ResourceLocation parsed = ResourceLocation.tryParse(tag.getString("Task"));
            if (parsed != null) record.taskId = parsed;
        }
        if (tag.contains("TargetStrategy", Tag.TAG_STRING)) {
            record.targetStrategy = CompanionTargetStrategy.byId(tag.getString("TargetStrategy"));
        }
        if (tag.contains("CombatStyle", Tag.TAG_STRING)) {
            record.combatStyle = CompanionCombatStyle.byId(tag.getString("CombatStyle"));
        }
        if (tag.contains("PickupEnabled", Tag.TAG_BYTE)) {
            record.pickupEnabled = tag.getBoolean("PickupEnabled");
        }
        // Old calibration gifts both delivered the item and permanently unlocked landing.
        boolean legacyGift = tag.getBoolean("TeleportWatchGranted");
        record.teleportWatchUnlocked = legacyGift || tag.getBoolean("TeleportWatchUnlocked");
        record.commandWatchGranted = legacyGift || tag.getBoolean("CommandWatchGranted");
        record.morrowKeyGranted = tag.getBoolean("MorrowKeyGranted");
        if (tag.contains("Health", Tag.TAG_ANY_NUMERIC)) {
            record.setHealth(tag.getFloat("Health"));
        }
        record.rewindTicks = Math.max(0, tag.getInt("RewindTicks"));
        record.sedationTicks = Math.max(0, tag.getInt("SedationTicks"));
        record.strongSedation = tag.getBoolean("StrongSedation");
        record.phaseInvulnTicks = Math.max(0, tag.getInt("PhaseInvulnTicks"));
        record.rewindSuppressedOnce = tag.getBoolean("RewindSuppressed");
        record.rewindSurvivedClean = tag.getBoolean("RewindClean");
        record.syncBoostTicks = Math.max(0, tag.getInt("SyncBoostTicks"));
        // Preserve the old NBT keys, resolving contradictory saves: rewind > body > summon.
        record.setEmbodiedAsRabbit(tag.getBoolean("EmbodiedAsRabbit"));
        record.setManifested(tag.getBoolean("Manifested"));
        record.progressMask = tag.getInt("ProgressMask") & 0x3F;
        record.setBond(tag.getInt("Bond"));
        record.archiveMask = tag.getInt("ArchiveMask") & WonderlandArchiveBooks.ALL_FOLIOS_MASK;
        record.futureIncidentSeen = tag.getBoolean("FutureSeen");
        record.calibrationHintShown = tag.getBoolean("CalHintShown");
        record.lichGrabFailed = tag.getBoolean("LichGrabFailed");
        record.lichGrabHintShown = tag.getBoolean("LichGrabHintShown");
        record.oneHpInitialized = tag.getBoolean("OneHpInit");
        // Both names represent actual HP already included in AbsorptionAmount, never a percentage.
        record.setWatchBaseHpPool(tag.contains("WatchBaseHp", Tag.TAG_ANY_NUMERIC)
                ? tag.getFloat("WatchBaseHp") : tag.getFloat("WatchTempHp"));
        record.pastRabbitMet = tag.getBoolean("PastRabbitMet");
        record.pastRabbitSlain = tag.getBoolean("PastRabbitSlain");
        record.pastRabbitEmbodiedSeen = tag.getBoolean("PastRabbitEmbodiedSeen");
        record.pastWatchClaimed = tag.getBoolean("PastWatchClaimed");
        record.pastRabbitConfronted = tag.getBoolean("PastRabbitConfronted");
        record.pastRabbitStrangledInVessel = tag.getBoolean("PastRabbitStrangledInVessel");
        record.pastRabbitStrangleConfrontStep = Mth.clamp(tag.getInt("PastRabbitStrangleConfrontStep"), 0, 2);
        record.pastWatchMuteTicks = Math.max(0, tag.getInt("PastWatchMuteTicks"));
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
        ListTag equipItems = tag.getList("Equipment", Tag.TAG_COMPOUND);
        if (!equipItems.isEmpty()) {
            SimpleContainer eq = record.equipment();
            for (int i = 0; i < equipItems.size(); i++) {
                CompoundTag slotTag = equipItems.getCompound(i);
                int slot = slotTag.getByte("Slot") & 255;
                if (slot < EQUIPMENT_SLOTS) {
                    eq.setItem(slot, ItemStack.of(slotTag));
                }
            }
        }
        if (tag.contains("Curios", Tag.TAG_LIST)) {
            record.curiosInventory = tag.getList("Curios", Tag.TAG_COMPOUND).copy();
        }
        // The terminal outcome takes precedence over stale summon, body and rewind flags.
        if (tag.getBoolean("WhiteRabbitSlain")) record.markWhiteRabbitSlain();
        return record;
    }
}
