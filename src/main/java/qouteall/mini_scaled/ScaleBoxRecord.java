package qouteall.mini_scaled;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

public final class ScaleBoxRecord extends SavedData {
    private final Map<BoxKey, Entry> boxes = new HashMap<>();
    private int nextId = 1;

    public record Entry(int id, BoxSnapshot snapshot) {
        public BlockPos origin() {
            return ScaleBoxGeneration.origin(id);
        }
    }

    public static ScaleBoxRecord get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
            ScaleBoxRecord::load, ScaleBoxRecord::new, "mini_scaled_pockets");
    }

    @Nullable
    public Entry find(BoxKey key) {
        return boxes.get(key);
    }

    public Entry open(ServerLevel pockets, BoxKey key) {
        Entry existing = find(key);
        if (existing != null) return existing;
        int id = nextId++;
        BlockPos origin = ScaleBoxGeneration.origin(id);
        ScaleBoxGeneration.enclose(pockets, origin, key.size());
        Entry entry = new Entry(id, BoxSnapshot.capture(pockets, origin, key.size(), null));
        boxes.put(key, entry);
        setDirty();
        return entry;
    }

    public void refresh(ServerLevel pockets, BoxKey key) {
        Entry entry = find(key);
        if (entry == null) return;
        BoxSnapshot updated = BoxSnapshot.capture(pockets, entry.origin(), key.size(), entry.snapshot());
        if (updated != entry.snapshot()) {
            boxes.put(key, new Entry(entry.id(), updated));
            setDirty();
        }
    }

    public static ScaleBoxRecord load(CompoundTag tag) {
        ScaleBoxRecord record = new ScaleBoxRecord();
        for (Tag value : tag.getList("boxes", Tag.TAG_COMPOUND)) {
            CompoundTag data = (CompoundTag) value;
            int id = data.getInt("id");
            record.nextId = Math.max(record.nextId, id + 1);
            BoxKey key = BoxKey.read(data);
            if (key != null && id > 0) {
                BoxSnapshot snapshot = BoxSnapshot.decode(key.size(), data.getCompound("preview"), false);
                record.boxes.put(key, new Entry(id, snapshot));
            }
        }
        return record;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        boxes.forEach((key, entry) -> {
            CompoundTag data = key.save();
            data.putInt("id", entry.id());
            if (entry.snapshot() != null) data.put("preview", entry.snapshot().encode(false));
            list.add(data);
        });
        tag.put("boxes", list);
        return tag;
    }
}
