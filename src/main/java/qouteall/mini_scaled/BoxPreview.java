package qouteall.mini_scaled;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.nio.ByteBuffer;

public record BoxPreview(BoxKey root, Map<BoxKey, BoxSnapshot> snapshots, UUID revision) {
    public static final int LEVELS = 4;
    private static final int MAX_BOXES = 64;
    private static final int MAX_CELLS = 4 * 32 * 32 * 32;

    public BoxPreview {
        snapshots = Map.copyOf(snapshots);
    }

    public BoxPreview(BoxKey root, Map<BoxKey, BoxSnapshot> snapshots) {
        this(root, snapshots, UUID.randomUUID());
    }

    @Nullable
    static BoxPreview collect(ScaleBoxRecord record, BoxKey root) {
        Map<BoxKey, BoxSnapshot> snapshots = new HashMap<>();
        Set<BoxKey> pending = Set.of(root);
        int remaining = MAX_CELLS;
        for (int level = 0; level < LEVELS && !pending.isEmpty(); level++) {
            Set<BoxKey> next = new LinkedHashSet<>();
            for (BoxKey key : pending) {
                if (snapshots.size() == MAX_BOXES) break;
                if (snapshots.containsKey(key)) continue;
                ScaleBoxRecord.Entry entry = record.find(key);
                if (entry == null || entry.snapshot() == null || key.volume() > remaining) continue;
                remaining -= key.volume();
                snapshots.put(key, entry.snapshot());
                if (level + 1 < LEVELS) entry.snapshot().children().forEach(next::add);
            }
            pending = next;
        }
        if (snapshots.isEmpty()) return null;
        var versions = ByteBuffer.allocate(snapshots.size() * 24);
        snapshots.keySet().stream().sorted(java.util.Comparator.comparing(BoxKey::instance)).forEach(key -> {
            versions.putLong(key.instance().getMostSignificantBits()).putLong(key.instance().getLeastSignificantBits());
            versions.putLong(record.find(key).revision());
        });
        return new BoxPreview(root, snapshots, UUID.nameUUIDFromBytes(versions.array()));
    }

    public CompoundTag encode() {
        CompoundTag tag = snapshots.get(root).encode(true, snapshots.keySet());
        tag.putUUID("revision", revision);
        if (snapshots.size() > 1) {
            ListTag nested = new ListTag();
            snapshots.forEach((key, snapshot) -> {
                if (key.equals(root)) return;
                CompoundTag child = key.save();
                child.put("preview", snapshot.encode(true, snapshots.keySet()));
                nested.add(child);
            });
            tag.put("nested", nested);
        }
        return tag;
    }

    @Nullable
    public static BoxPreview decode(BoxKey root, CompoundTag tag) {
        BoxSnapshot first = BoxSnapshot.decode(root.size(), tag, true);
        if (first == null) return null;
        Map<BoxKey, BoxSnapshot> snapshots = new HashMap<>();
        snapshots.put(root, first);
        int remaining = MAX_CELLS - root.volume();
        for (Tag value : tag.getList("nested", Tag.TAG_COMPOUND)) {
            if (snapshots.size() == MAX_BOXES) break;
            CompoundTag child = (CompoundTag) value;
            BoxKey key = BoxKey.read(child);
            if (key == null || snapshots.containsKey(key) || key.volume() > remaining) continue;
            BoxSnapshot snapshot = BoxSnapshot.decode(key.size(), child.getCompound("preview"), true);
            if (snapshot != null) {
                remaining -= key.volume();
                snapshots.put(key, snapshot);
            }
        }
        return new BoxPreview(root, snapshots, tag.hasUUID("revision") ? tag.getUUID("revision") : UUID.randomUUID());
    }
}
