package dev.twilightwonderland.bond;

import dev.twilightwonderland.companion.CompanionRecord;
import net.minecraft.nbt.CompoundTag;

/**
 * Serializable per-player affinity state for an individual NPC or settlement.
 * Uses the exact same four bond tiers as Time Rabbit calibration ({@link CompanionRecord}):
 * <ul>
 *   <li>Lv.0 (0–14): Stranger / Acquaintance</li>
 *   <li>Lv.1 (15–39): Familiar (passive perk / blessing unlocked)</li>
 *   <li>Lv.2 (40–74): Confidant (exclusive keepsake charm unlocked)</li>
 *   <li>Lv.3 (75–100): Devoted (14+ player-initiated intimate first-person scene unlocked)</li>
 * </ul>
 */
public final class NpcBondRecord {
    public static final int MAX_BOND = CompanionRecord.MAX_BOND;
    public static final int LV1 = CompanionRecord.CALIBRATION_LV1; // 15
    public static final int LV2 = CompanionRecord.CALIBRATION_LV2; // 40
    public static final int LV3 = CompanionRecord.CALIBRATION_LV3; // 75

    // Shared reward-bit conventions (each NPC may use relevant bits)
    public static final int BIT_INTRO_GIFT = 1 << 0;      // e.g. Mad Hatter's Grappling Hook
    public static final int BIT_LV1_CLAIMED = 1 << 1;     // Lv.1 welcome gift / tuning acknowledged
    public static final int BIT_LV2_KEEPSAKE = 1 << 2;    // Lv.2 exclusive Curio keepsake claimed
    public static final int BIT_LV3_SCENE_SEEN = 1 << 3;  // Lv.3 intimate first-person scene experienced
    public static final int BIT_TEACUP_RETURNED = 1 << 4; // Separate so existing players can finish a new tea scene.

    private int bond;
    private boolean met;
    private int rewardMask;
    private int giftsGiven;
    private int conversations;
    private long lastGiftTick = -100000L;
    private long lastComfortTick = -100000L;
    private long lastBlessingTick = -100000L;

    public int bond() {
        return bond;
    }

    public int setBond(int value) {
        this.bond = clamp(value, 0, MAX_BOND);
        return this.bond;
    }

    public int addBond(int delta) {
        return setBond(this.bond + delta);
    }

    public int level() {
        return levelForBond(this.bond);
    }

    public static int levelForBond(int value) {
        if (value >= LV3) return 3;
        if (value >= LV2) return 2;
        if (value >= LV1) return 1;
        return 0;
    }

    public static int nextThreshold(int level) {
        return switch (level) {
            case 0 -> LV1;
            case 1 -> LV2;
            case 2 -> LV3;
            default -> MAX_BOND;
        };
    }

    public boolean met() {
        return met;
    }

    public void markMet() {
        this.met = true;
    }

    public int rewardMask() {
        return rewardMask;
    }

    public boolean hasRewardBit(int bit) {
        return (rewardMask & bit) != 0;
    }

    public boolean claimRewardBit(int bit) {
        if ((rewardMask & bit) != 0) return false;
        rewardMask |= bit;
        return true;
    }

    public int giftsGiven() {
        return giftsGiven;
    }

    public int conversations() {
        return conversations;
    }

    public void recordConversation() {
        this.met = true;
        this.conversations++;
    }

    public boolean canGift(long gameTime, long cooldownTicks) {
        return gameTime - lastGiftTick >= cooldownTicks;
    }

    public long remainingGiftTicks(long gameTime, long cooldownTicks) {
        return Math.max(0L, cooldownTicks - (gameTime - lastGiftTick));
    }

    public void recordGift(long gameTime, int bondGain) {
        this.met = true;
        this.lastGiftTick = gameTime;
        this.giftsGiven++;
        addBond(bondGain);
    }

    public boolean canComfort(long gameTime, long cooldownTicks) {
        return gameTime - lastComfortTick >= cooldownTicks;
    }

    public long remainingComfortTicks(long gameTime, long cooldownTicks) {
        return Math.max(0L, cooldownTicks - (gameTime - lastComfortTick));
    }

    public void recordComfort(long gameTime, int bondGain) {
        this.met = true;
        this.lastComfortTick = gameTime;
        addBond(bondGain);
    }

    public boolean canBlessing(long gameTime, long cooldownTicks) {
        return gameTime - lastBlessingTick >= cooldownTicks;
    }

    public long remainingBlessingTicks(long gameTime, long cooldownTicks) {
        return Math.max(0L, cooldownTicks - (gameTime - lastBlessingTick));
    }

    public void recordBlessing(long gameTime) {
        this.lastBlessingTick = gameTime;
    }

    public void reset() {
        bond = 0;
        met = false;
        rewardMask = 0;
        giftsGiven = 0;
        conversations = 0;
        lastGiftTick = -100000L;
        lastComfortTick = -100000L;
        lastBlessingTick = -100000L;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Bond", bond);
        tag.putBoolean("Met", met);
        tag.putInt("RewardMask", rewardMask);
        tag.putInt("GiftsGiven", giftsGiven);
        tag.putInt("Conversations", conversations);
        tag.putLong("LastGiftTick", lastGiftTick);
        tag.putLong("LastComfortTick", lastComfortTick);
        tag.putLong("LastBlessingTick", lastBlessingTick);
        return tag;
    }

    public static NpcBondRecord load(CompoundTag tag) {
        NpcBondRecord rec = new NpcBondRecord();
        if (tag == null) return rec;
        rec.bond = clamp(tag.getInt("Bond"), 0, MAX_BOND);
        rec.met = tag.getBoolean("Met");
        rec.rewardMask = tag.getInt("RewardMask");
        rec.giftsGiven = Math.max(0, tag.getInt("GiftsGiven"));
        rec.conversations = Math.max(0, tag.getInt("Conversations"));
        if (tag.contains("LastGiftTick")) rec.lastGiftTick = tag.getLong("LastGiftTick");
        if (tag.contains("LastComfortTick")) rec.lastComfortTick = tag.getLong("LastComfortTick");
        if (tag.contains("LastBlessingTick")) rec.lastBlessingTick = tag.getLong("LastBlessingTick");
        return rec;
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
