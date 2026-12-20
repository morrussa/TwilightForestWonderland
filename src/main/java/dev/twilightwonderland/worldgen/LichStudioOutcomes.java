package dev.twilightwonderland.worldgen;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Terminal events whose studio was unloaded. A new boss at the same position cannot consume them. */
final class LichStudioOutcomes extends SavedData {
    private final Map<UUID, Boolean> conquered = new HashMap<>();

    static LichStudioOutcomes get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(LichStudioOutcomes::load, LichStudioOutcomes::new,
                "wonderland_lich_studio_outcomes");
    }

    void record(UUID boss, boolean defeated) {
        conquered.put(boss, defeated);
        setDirty();
    }

    Boolean take(UUID boss) {
        Boolean result = conquered.remove(boss);
        if (result != null) setDirty();
        return result;
    }

    static LichStudioOutcomes load(CompoundTag tag) {
        var data = new LichStudioOutcomes();
        for (Tag entry : tag.getList("Outcomes", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) entry;
            if (row.hasUUID("Boss")) data.conquered.put(row.getUUID("Boss"), row.getBoolean("Conquered"));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        var list = new ListTag();
        conquered.forEach((boss, defeated) -> {
            var row = new CompoundTag();
            row.putUUID("Boss", boss);
            row.putBoolean("Conquered", defeated);
            list.add(row);
        });
        tag.put("Outcomes", list);
        return tag;
    }
}
