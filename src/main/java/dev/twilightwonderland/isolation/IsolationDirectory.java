package dev.twilightwonderland.isolation;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;

import java.io.IOException;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.zip.CRC32;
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
    private final Map<UUID, Region> owners = new HashMap<>();
    private final Map<Long, Set<UUID>> indexedBranches = new HashMap<>();
    private final Set<Region> work = new LinkedHashSet<>();
    private final Path path;
    private final Path journal;
    private long sequence;

    static Path indexIn(Path dimensionRoot) {
        return dimensionRoot.resolve("isolation").resolve("index.dat").toAbsolutePath().normalize();
    }

    static boolean hasHistory(Path index) {
        return Files.exists(index) || Files.exists(journalPath(index));
    }

    private static Path journalPath(Path index) {
        return index.resolveSibling(index.getFileName() + ".journal");
    }

    public IsolationDirectory(Path path) throws IOException {
        this.path = path;
        journal = journalPath(path);
        if (Files.exists(path)) {
            CompoundTag snapshot = NbtIo.readCompressed(path.toFile());
            sequence = snapshot.getLong("Sequence");
            read(snapshot);
        }
        replay();
        regions.values().forEach(this::reindex);
    }
    public Region region(IsolationArea area) { return regions.computeIfAbsent(area.key(), key -> new Region(area)); }
    public Collection<Region> regions() { return Collections.unmodifiableCollection(regions.values()); }
    public Optional<Region> owning(UUID branch) { return Optional.ofNullable(owners.get(branch)); }
    public Collection<Region> workRegions() { return Collections.unmodifiableSet(work); }
    private void reindex(Region region) {
        for (UUID id : indexedBranches.getOrDefault(region.area.key(), Set.of())) owners.remove(id, region);
        Set<UUID> ids = new HashSet<>(region.branches.keySet());
        if (region.retainedBranch != null) ids.add(region.retainedBranch);
        ids.forEach(id -> owners.put(id, region));
        if (ids.isEmpty()) indexedBranches.remove(region.area.key());
        else indexedBranches.put(region.area.key(), ids);
        if (region.resetPending || !region.branches.isEmpty()) work.add(region); else work.remove(region);
    }
    public CompoundTag serialize() {
        CompoundTag root = new CompoundTag();
        root.putInt("Version", 1);
        root.putLong("Sequence", sequence);
        ListTag rows = new ListTag();
        for (Region region : regions.values()) rows.add(serializeRegion(region));
        root.put("Regions", rows);
        return root;
    }
    private static CompoundTag serializeRegion(Region region) {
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
            row.put("Branches", branches);
            return row;
    }
    private void read(CompoundTag root) throws IOException {
        if (root.getInt("Version") != 1) throw new IOException("Unsupported isolation directory version");
        for (var entry : root.getList("Regions", 10)) {
            CompoundTag row = (CompoundTag) entry;
            IsolationArea area = new IsolationArea(row.getInt("X"), row.getInt("Z"));
            Region region = region(area);
            region.retiredEncounters.clear();
            region.branches.clear();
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
        regions.values().forEach(this::reindex);
        Files.createDirectories(path.getParent());
        Path pending = path.resolveSibling(path.getFileName() + ".pending");
        NbtIo.writeCompressed(serialize(), pending.toFile());
        try (var file = java.nio.channels.FileChannel.open(pending, StandardOpenOption.WRITE)) { file.force(true); }
        try { Files.move(pending, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
        catch (AtomicMoveNotSupportedException e) { Files.move(pending, path, StandardCopyOption.REPLACE_EXISTING); }
        try (FileChannel file = FileChannel.open(journal, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            file.truncate(0); file.force(true);
        }
    }
    /** Persist one region with a checksummed, force-to-disk append before allowing dependent actions. */
    public void save(Region region) throws IOException {
        reindex(region);
        Files.createDirectories(path.getParent());
        CompoundTag update = new CompoundTag();
        update.putInt("Version", 1);
        update.putLong("Sequence", ++sequence);
        ListTag rows = new ListTag();
        rows.add(serializeRegion(region));
        update.put("Regions", rows);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.write(update, new DataOutputStream(bytes));
        byte[] payload = bytes.toByteArray();
        CRC32 crc = new CRC32(); crc.update(payload);
        ByteBuffer frame = ByteBuffer.allocate(8 + payload.length);
        frame.putInt(payload.length).putInt((int) crc.getValue()).put(payload).flip();
        try (FileChannel file = FileChannel.open(journal, StandardOpenOption.CREATE,
                StandardOpenOption.WRITE, StandardOpenOption.APPEND)) {
            while (frame.hasRemaining()) file.write(frame);
            file.force(true);
        }
    }
    private void replay() throws IOException {
        if (!Files.exists(journal)) return;
        try (RandomAccessFile file = new RandomAccessFile(journal.toFile(), "rw")) {
            long valid = 0;
            while (file.getFilePointer() < file.length()) {
                if (file.length() - file.getFilePointer() < 8) break;
                int length = file.readInt(), expected = file.readInt();
                if (length < 1 || length > 8 * 1024 * 1024) throw new IOException("Invalid isolation journal frame");
                if (file.length() - file.getFilePointer() < length) break;
                byte[] payload = new byte[length]; file.readFully(payload);
                CRC32 crc = new CRC32(); crc.update(payload);
                if ((int) crc.getValue() != expected) throw new IOException("Corrupt isolation journal checksum");
                CompoundTag update = NbtIo.read(new DataInputStream(new ByteArrayInputStream(payload)));
                if (update.getLong("Sequence") > sequence) {
                    read(update);
                    sequence = update.getLong("Sequence");
                }
                valid = file.getFilePointer();
            }
            // A torn final append was never acknowledged. Do not discard any complete invalid frame.
            if (valid != file.length()) { file.setLength(valid); file.getChannel().force(true); }
        }
    }
}
