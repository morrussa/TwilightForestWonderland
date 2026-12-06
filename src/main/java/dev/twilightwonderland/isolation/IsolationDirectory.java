package dev.twilightwonderland.isolation;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.ChunkPos;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Main-thread metadata; runtime player occupancy is rebuilt on login, never guessed from saved UUIDs. */
public final class IsolationDirectory {
    public static final class Region {
        public final IsolationArea area;
        public long epoch;
        public boolean retainedBroken;
        public boolean resetPending;
        public boolean resetting;
        public UUID retainedBranch;
        public final Set<UUID> retiredEncounters = new HashSet<>();
        public final Map<UUID, Boolean> branches = new LinkedHashMap<>();
        Region(IsolationArea area) { this.area = area; }
        public void broken(UUID branch) {
            if (Objects.equals(branch, retainedBranch)) retainedBroken = true;
            else if (branches.containsKey(branch)) branches.put(branch, true);
            long changed = branches.values().stream().filter(Boolean::booleanValue).count();
            if (changed + (retainedBroken ? 1 : 0) >= 2) resetPending = true;
        }
        public void resetComplete() {
            epoch++;
            retainedBroken = false;
            resetPending = false;
            resetting = false;
            retainedBranch = null;
            branches.clear();
            retiredEncounters.clear();
        }
        /** Preserve the sole edited history; concurrent edited histories can never overwrite each other. */
        public Set<UUID> settle() {
            if (resetPending) return Set.of();
            Set<UUID> retired = new HashSet<>(branches.keySet());
            if (!retainedBroken) {
                Optional<UUID> changed = branches.entrySet().stream().filter(Map.Entry::getValue).map(Map.Entry::getKey).findFirst();
                if (changed.isPresent()) {
                    retainedBranch = changed.get();
                    retainedBroken = true;
                }
            }
            if (retainedBranch != null) retired.remove(retainedBranch);
            branches.clear();
            return retired;
        }
    }
    private final Map<Long, Region> regions = new LinkedHashMap<>();
    private final Path path;

    public IsolationDirectory(Path path) throws IOException {
        this.path = path;
        if (Files.exists(path)) read(NbtIo.readCompressed(path.toFile()));
    }
    public Region region(IsolationArea area) { return regions.computeIfAbsent(area.key(), key -> new Region(area)); }
    public Collection<Region> regions() { return Collections.unmodifiableCollection(regions.values()); }
    public Optional<Region> owning(UUID branch) { return regions.values().stream()
            .filter(r -> r.branches.containsKey(branch) || branch.equals(r.retainedBranch)).findFirst(); }
    public CompoundTag serialize() {
        CompoundTag root = new CompoundTag();
        root.putInt("Version", 1);
        ListTag rows = new ListTag();
        for (Region region : regions.values()) {
            CompoundTag row = new CompoundTag();
            row.putInt("X", region.area.x()); row.putInt("Z", region.area.z());
            row.putLong("Epoch", region.epoch);
            row.putBoolean("RetainedBroken", region.retainedBroken);
            row.putBoolean("ResetPending", region.resetPending);
            row.putBoolean("Resetting", region.resetting);
            if (region.retainedBranch != null) row.putUUID("RetainedBranch", region.retainedBranch);
            ListTag encounters = new ListTag();
            region.retiredEncounters.forEach(id -> { CompoundTag t = new CompoundTag(); t.putUUID("Id", id); encounters.add(t); });
            row.put("RetiredEncounters", encounters);
            ListTag branches = new ListTag();
            region.branches.forEach((id, broken) -> {
                CompoundTag branch = new CompoundTag();
                branch.putUUID("Id", id); branch.putBoolean("Broken", broken); branches.add(branch);
            });
            row.put("Branches", branches); rows.add(row);
        }
        root.put("Regions", rows);
        return root;
    }
    private void read(CompoundTag root) throws IOException {
        if (root.getInt("Version") != 1) throw new IOException("Unsupported isolation directory version");
        for (var entry : root.getList("Regions", 10)) {
            CompoundTag row = (CompoundTag) entry;
            IsolationArea area = new IsolationArea(row.getInt("X"), row.getInt("Z"));
            Region region = region(area);
            region.epoch = Math.max(0, row.getLong("Epoch"));
            region.retainedBroken = row.getBoolean("RetainedBroken");
            region.resetPending = row.getBoolean("ResetPending");
            region.resetting = row.getBoolean("Resetting");
            region.retainedBranch = row.hasUUID("RetainedBranch") ? row.getUUID("RetainedBranch") : null;
            for (var encounter : row.getList("RetiredEncounters", 10)) {
                CompoundTag t = (CompoundTag) encounter;
                if (t.hasUUID("Id")) region.retiredEncounters.add(t.getUUID("Id"));
            }
            for (var branchEntry : row.getList("Branches", 10)) {
                CompoundTag branch = (CompoundTag) branchEntry;
                if (branch.hasUUID("Id")) region.branches.put(branch.getUUID("Id"), branch.getBoolean("Broken"));
            }
        }
    }
    public void save() throws IOException {
        Files.createDirectories(path.getParent());
        Path pending = path.resolveSibling(path.getFileName() + ".pending");
        NbtIo.writeCompressed(serialize(), pending.toFile());
        try (var file = java.nio.channels.FileChannel.open(pending, StandardOpenOption.WRITE)) { file.force(true); }
        try { Files.move(pending, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
        catch (AtomicMoveNotSupportedException e) { Files.move(pending, path, StandardCopyOption.REPLACE_EXISTING); }
    }
}
