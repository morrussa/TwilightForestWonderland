package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/** One player's memories. Lives alongside companionVessel, never in a charm mirror or a UUID cache. */
public final class RabbitMemory {
    static final String ROOT = "rabbitMemory";
    static final String PREFIX = "dialogue.twilight_wonderland.rabbit.memory.";
    static final int ARMOR_HISTORY = 16;
    static final int DAY = 24_000;
    static final int ABSENCE = 3 * DAY;
    static final int RESTED = 5 * DAY;
    static final int STEP = 10;
    static final int QUIET = 80;
    private static final int SPACING = 20 * 30;
    private static final ResourceLocation MORROW = ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "morrow");
    private final CompoundTag data;

    RabbitMemory(CompoundTag data) {
        this.data = data;
    }

    static RabbitMemory of(CompoundTag persistent) {
        if (!persistent.contains(TwilightWonderland.MOD_ID, Tag.TAG_COMPOUND)) {
            persistent.put(TwilightWonderland.MOD_ID, new CompoundTag());
        }
        CompoundTag root = persistent.getCompound(TwilightWonderland.MOD_ID);
        if (!root.contains(ROOT, Tag.TAG_COMPOUND)) root.put(ROOT, new CompoundTag());
        return new RabbitMemory(root.getCompound(ROOT));
    }

    public static boolean silentDimension(ResourceLocation id) {
        return MORROW.equals(id);
    }

    public static boolean isCoverLine(String key) {
        return key.equals(PREFIX + "cover") || key.equals(PREFIX + "cover.gift");
    }

    // The outcome, not the current SEN or form, owns the relationship. Old saves stay unclassified.
    void meet(@Nullable CompoundTag weapon) {
        if (data.contains("Meeting")) return;
        data.putString("Meeting", weapon == null ? "gift" : "slain");
        if (weapon != null) data.put("Weapon", weapon.copy());
    }

    String meeting() {
        return data.getString("Meeting");
    }

    static Component name(CompoundTag item) {
        return item.contains("Name") ? Component.literal(item.getString("Name"))
                : Component.translatable(item.getString("Translation"));
    }

    /** Keep only item IDs and a digest of the wearer's last observed stack, never the stack or its NBT. */
    static CompoundTag fingerprint(String id, @Nullable CompoundTag tag) {
        CompoundTag signature = new CompoundTag();
        signature.putString("Id", id);
        signature.putInt("State", tag == null ? 0 : tag.hashCode());
        return signature;
    }

    void wore(CompoundTag signature) {
        if (data.getBoolean("OldArmorTold") || data.contains("OldArmor")) return;
        ListTag history = data.getList("Worn", Tag.TAG_COMPOUND);
        history.remove(signature);
        while (history.size() >= ARMOR_HISTORY) history.remove(0);
        history.add(signature.copy());
        data.put("Worn", history);
    }

    boolean recognizes(CompoundTag signature) {
        return data.getList("Worn", Tag.TAG_COMPOUND).contains(signature);
    }

    void handDown(CompoundTag signature, CompoundTag armor) {
        if (!recognizes(signature)) return;
        data.put("OldArmor", armor.copy());
        data.remove("Worn");
    }

    void refused(long now) {
        if (data.contains("RefusalAt") && now - data.getLong("RefusalAt") < 100) return;
        data.putLong("RefusalAt", now);
        data.putInt("Refusals", Math.min(3, data.getInt("Refusals") + 1));
    }

    boolean coverReady() {
        return data.getInt("Refusals") >= 3 && !data.getBoolean("CoverTold") && ready();
    }

    void observeCharcoal(boolean used) {
        if (used && !pointing() && !data.getBoolean("PointTold")) {
            data.remove("Quiet");
            data.putBoolean("PointPending", true);
        }
    }

    boolean pointing() {
        return data.getBoolean("PointPending");
    }

    /** Called at END after the vessel timers. A companion death has rewind but no phase revive. */
    void observeRewind(boolean rewind, boolean phased) {
        if (rewind == data.getBoolean("InRewind")) return;
        data.putBoolean("InRewind", rewind);
        if (rewind && phased) {
            data.putInt("Rescues", Math.min(3, data.getInt("Rescues") + 1));
            data.remove("Quiet");
        }
    }

    void dose(boolean interrupted) {
        data.putInt("Rest", 0);
        if (interrupted) data.putBoolean("Unfinished", true);
    }

    boolean canInterrupt() {
        return ready() && !data.getBoolean("Unfinished") && !data.getBoolean("Finished");
    }

    void beganSentence() {
        data.putInt("Wait", SPACING);
    }

    /** Count time together, not wall time, day skips, or time spent offline on a busy server. */
    void advance(boolean stored, boolean manifested, boolean sedated) {
        if (data.getInt("Wait") > 0) data.putInt("Wait", data.getInt("Wait") - STEP);
        if (stored) {
            count("Stored", ABSENCE);
        } else if (manifested) {
            returned();
        }
        if (sedated) data.remove("Rest");
        else count("Rest", RESTED);
        if (meeting().equals("slain")) count("Together", DAY);
    }

    void returned() {
        if (data.getInt("Stored") >= ABSENCE && !data.getBoolean("ReunionTold")) {
            data.putBoolean("Reunion", true);
        }
        data.remove("Stored");
    }

    private void count(String key, int limit) {
        int value = data.getInt(key);
        if (value < limit) data.putInt(key, value + STEP);
    }

    boolean ready() {
        return data.getInt("Wait") <= 0 && !pointing();
    }

    @Nullable
    String conversation(int tier) {
        if (!ready() || meeting().isEmpty()) return null;
        String stage = tier >= 3 ? "late" : tier >= 1 ? "middle" : "early";
        return data.getBoolean("Talk." + stage) ? null : meeting() + "." + stage;
    }

    void talked(String key) {
        data.putBoolean("Talk." + key.substring(key.indexOf('.') + 1), true);
        data.putInt("Wait", SPACING);
    }

    @Nullable
    String pending() {
        if (pointing()) return "point";
        if (!ready()) return null;
        if (data.getBoolean("Reunion") && !data.contains("Stored")) return "reunion";
        if (data.getBoolean("Unfinished")) return "finish";
        if (data.getInt("Rescues") >= 3 && !data.getBoolean("InRewind") && !data.getBoolean("RescueTold")) return "rescue";
        if (data.contains("OldArmor")) return "armor";
        if (data.getInt("Together") >= DAY && data.contains("Weapon") && !data.getBoolean("WeaponTold")) {
            return "weapon";
        }
        if (data.getInt("Rest") >= RESTED && !data.getBoolean("RestTold")) return "rest";
        return null;
    }

    /** Four continuous quiet seconds after combat. A muted interval never consumes a pending line. */
    @Nullable
    String listen(boolean quiet) {
        String line = pending();
        if (!quiet || line == null) {
            data.remove("Quiet");
            return null;
        }
        count("Quiet", QUIET);
        return data.getInt("Quiet") >= QUIET ? line : null;
    }

    Component line(String cue) {
        String key = PREFIX + cue;
        return switch (cue) {
            case "weapon" -> Component.translatable(key, name(data.getCompound("Weapon")));
            case "armor" -> Component.translatable(key, name(data.getCompound("OldArmor")));
            case "point" -> Component.translatable(key + (meeting().isEmpty() ? "" : "." + meeting()));
            case "cover", "reunion", "finish", "rescue" ->
                    Component.translatable(key + (meeting().equals("gift") ? ".gift" : ""));
            default -> Component.translatable(key);
        };
    }

    void delivered(String cue) {
        data.remove("Quiet");
        data.putInt("Wait", SPACING);
        switch (cue) {
            case "point" -> {
                data.remove("PointPending");
                data.putBoolean("PointTold", true);
            }
            case "cover" -> data.putBoolean("CoverTold", true);
            case "reunion" -> {
                data.remove("Reunion");
                data.putBoolean("ReunionTold", true);
            }
            case "finish" -> {
                data.remove("Unfinished");
                data.putBoolean("Finished", true);
            }
            case "rescue" -> data.putBoolean("RescueTold", true);
            case "armor" -> {
                data.remove("OldArmor");
                data.putBoolean("OldArmorTold", true);
            }
            case "weapon" -> data.putBoolean("WeaponTold", true);
            case "rest" -> data.putBoolean("RestTold", true);
        }
    }
}
