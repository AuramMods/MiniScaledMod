package qouteall.mini_scaled;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class ScaleBoxRecord extends SavedData {
    private static final int VERSION = 2;
    private static final String NAME = "mini_scaled_pockets";
    private final Map<UUID, Entry> boxes = new HashMap<>();
    private final Map<Long, BoxKey> regions = new HashMap<>();
    private final Map<BoxKey, BoxPreview> previews = new HashMap<>();
    private final Map<UUID, UUID> occupants = new HashMap<>();
    private final Map<UUID, ReturnPoint> evacuations = new HashMap<>();
    private int nextSlot;
    public final BoxLifecycle lifecycle = new BoxLifecycle(this);
    final SceneFeed scenes = new SceneFeed(this);

    public static final class Entry {
        private final BoxKey key;
        private final BlockPos origin;
        private BoxSnapshot snapshot;
        private long revision;
        private boolean generated;
        private boolean unclaimed;
        private BoxAnchor host;
        private UUID generation;
        private UUID ticket;
        private ReturnPoint lastSite;
        private String observation;

        private Entry(BoxKey key, BlockPos origin) {
            this.key = key;
            this.origin = origin;
        }

        public BoxKey key() { return key; }
        public BlockPos origin() { return origin; }
        public BoxSnapshot snapshot() { return snapshot; }
        public long revision() { return revision; }
        public BoxAnchor host() { return host; }
        public UUID generation() { return generation; }
        public boolean unclaimed() { return unclaimed; }
        public boolean generated() { return generated; }
        public ReturnPoint lastSite() { return lastSite; }

        public boolean matches(ServerLevel level, BlockPos pos, UUID stamp) {
            return host != null && generation.equals(stamp) && host.matches(level, pos);
        }

        public boolean accepts(CompoundTag tag) {
            return ticket != null && tag != null && tag.hasUUID("ticket") && ticket.equals(tag.getUUID("ticket"));
        }

        public String location() {
            if (host != null) return host.toString();
            if (unclaimed) return "unclaimed legacy room";
            return ticket == null ? "stranded" : "portable, last observed: " + (observation == null ? "unknown" : observation);
        }
    }

    public static ScaleBoxRecord get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
            ScaleBoxRecord::load, () -> missing(server.getWorldPath(LevelResource.ROOT).resolve("data")), NAME);
    }

    static ScaleBoxRecord missing(Path directory) {
        Path file = directory.resolve(NAME + ".dat");
        if (!Files.notExists(file) || !Files.notExists(directory.resolve(NAME + ".dat.tmp"))) {
            throw new IllegalStateException("Cannot load " + file + "; refusing to overwrite existing MiniScaled rooms. Restore a backup.");
        }
        return new ScaleBoxRecord();
    }

    @Override
    public void save(File file) {
        if (!isDirty()) return;
        CompoundTag root = new CompoundTag();
        root.put("data", save(new CompoundTag()));
        NbtUtils.addCurrentDataVersion(root);
        Path pending = file.toPath().resolveSibling(file.getName() + ".tmp");
        try {
            NbtIo.writeCompressed(root, pending.toFile());
            try {
                Files.move(pending, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                Files.move(pending, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            setDirty(false);
        } catch (IOException failure) {
            com.mojang.logging.LogUtils.getLogger().error("Cannot save MiniScaled rooms to {}. Retrying on next save.", file, failure);
        }
    }

    public Collection<Entry> entries() { return boxes.values(); }
    public Entry find(UUID id) { return boxes.get(id); }

    public Entry find(BoxKey key) {
        Entry entry = key == null ? null : find(key.instance());
        return entry != null && entry.key.equals(key) ? entry : null;
    }

    public BoxPreview preview(BoxKey key) {
        return previews.computeIfAbsent(key, root -> BoxPreview.collect(this, root));
    }

    public BoxKey containing(BlockPos pos) {
        BoxKey key = regions.get(ScaleBoxGeneration.cell(pos));
        return key != null && ScaleBoxGeneration.contains(find(key).origin, key.size(), pos) ? key : null;
    }

    private void index(Entry entry) {
        if (boxes.putIfAbsent(entry.key.instance(), entry) != null || regions.putIfAbsent(ScaleBoxGeneration.cell(entry.origin), entry.key) != null) {
            throw new IllegalStateException("Conflicting MiniScaled room at " + entry.origin + "; preserve the save and restore a backup");
        }
    }

    public boolean active(Entry room) {
        for (int depth = 0; room != null && depth < ReturnPoint.LIMIT; depth++) {
            if (room.host == null) return false;
            if (room.host.parent() == null) return true;
            room = find(room.host.parent());
        }
        return false;
    }

    boolean within(UUID current, UUID ancestor) {
        for (int depth = 0; current != null && depth < ReturnPoint.LIMIT; depth++) {
            if (current.equals(ancestor)) return true;
            Entry room = find(current);
            current = room == null || room.host == null ? null : room.host.parent();
        }
        return false;
    }

    private boolean fits(UUID id, BoxAnchor anchor) {
        if (anchor.dimension() != ScaleBoxTravel.POCKETS) return true;
        UUID parent = anchor.parent();
        if (parent == null || !active(find(parent)) || within(parent, id)) return false;
        int depth = 1;
        while (parent != null) {
            depth++;
            parent = find(parent).host.parent();
        }
        return depth <= ReturnPoint.LIMIT && (id == null || subtreeFits(id, ReturnPoint.LIMIT - depth));
    }

    private boolean subtreeFits(UUID id, int remaining) {
        for (Entry child : boxes.values()) {
            if (child.host != null && id.equals(child.host.parent()) && (remaining == 0 || !subtreeFits(child.key.instance(), remaining - 1))) return false;
        }
        return true;
    }

    public boolean canPlace(ItemStack stack, BoxAnchor anchor) {
        var variant = ScaleBoxEntranceItem.variant(stack);
        if (!ScaleBoxGeneration.isValidScale(variant.size())) return false;
        CompoundTag tag = stack.getTag();
        if (tag == null) return fits(null, anchor);
        if (tag.contains("BlockEntityTag") || tag.contains("generation")) return false;
        if (tag.contains("instance") || tag.contains("ticket")) {
            Entry entry = tag.hasUUID("instance") ? find(tag.getUUID("instance")) : null;
            return entry != null && entry.accepts(tag) && entry.key.size() == variant.size()
                && entry.key.color() == variant.color() && fits(entry.key.instance(), anchor);
        }
        if (!tag.contains("ownerId")) return fits(null, anchor);
        BoxKey legacy = BoxKey.read(tag);
        if (legacy == null || legacy.size() != variant.size() || legacy.color() != variant.color()) return false;
        Entry entry = find(legacy);
        return fits(entry != null && entry.unclaimed ? legacy.instance() : null, anchor);
    }

    public Entry place(ItemStack stack, BoxAnchor anchor) {
        if (!canPlace(stack, anchor)) return null;
        CompoundTag tag = stack.getTag();
        Entry entry = null;
        if (tag != null && tag.hasUUID("instance")) entry = find(tag.getUUID("instance"));
        else if (tag != null && tag.hasUUID("ownerId")) {
            Entry legacy = find(BoxKey.read(tag));
            if (legacy != null && legacy.unclaimed) entry = legacy;
        }
        if (entry == null) {
            var variant = ScaleBoxEntranceItem.variant(stack);
            BlockPos origin;
            do {
                origin = ScaleBoxGeneration.allocate(nextSlot++);
            } while (regions.containsKey(ScaleBoxGeneration.cell(origin)));
            entry = new Entry(new BoxKey(UUID.randomUUID(), variant.size(), variant.color()), origin);
            index(entry);
        }
        entry.unclaimed = false;
        entry.ticket = null;
        entry.observation = null;
        entry.generation = UUID.randomUUID();
        entry.lastSite = null;
        relocate(entry, anchor);
        return entry;
    }

    public void relocate(Entry entry, BoxAnchor anchor) {
        entry.host = anchor;
        setDirty();
    }

    void rememberSite(Entry entry, ReturnPoint point) {
        if (point != null && !point.equals(entry.lastSite)) {
            entry.lastSite = point;
            setDirty();
        }
    }

    public void observe(ItemStack stack, String where) {
        CompoundTag tag = stack.getTag();
        Entry entry = tag != null && tag.hasUUID("instance") ? find(tag.getUUID("instance")) : null;
        if (entry != null && entry.accepts(tag) && !where.equals(entry.observation)) {
            entry.observation = where;
            setDirty();
        }
    }

    ItemStack pack(Entry entry, ReturnPoint destination, boolean drop) {
        if (entry.host == null) return ItemStack.EMPTY;
        occupants.forEach((player, room) -> {
            if (within(room, entry.key.instance())) evacuations.putIfAbsent(player, destination);
        });
        evacuations.replaceAll((player, target) -> {
            BoxKey room = target.dimension() == ScaleBoxTravel.POCKETS ? containing(target.pos()) : null;
            return room != null && within(room.instance(), entry.key.instance()) ? destination : target;
        });
        entry.lastSite = destination;
        entry.host = null;
        entry.generation = null;
        entry.unclaimed = false;
        setDirty();
        return drop ? issue(entry) : ItemStack.EMPTY;
    }

    ItemStack issue(Entry entry) {
        if (entry.host != null) return ItemStack.EMPTY;
        entry.unclaimed = false;
        entry.ticket = UUID.randomUUID();
        entry.observation = null;
        ItemStack stack = ScaleBoxEntranceItem.create(entry.key.size(), entry.key.color());
        stack.getOrCreateTag().putUUID("instance", entry.key.instance());
        stack.getOrCreateTag().putUUID("ticket", entry.ticket);
        var model = preview(entry.key);
        if (model != null) stack.getOrCreateTag().putUUID("previewVersion", model.revision());
        else stack.getOrCreateTag().putBoolean("emptyPreview", true);
        setDirty();
        return stack;
    }

    void occupy(UUID player, BoxKey room) {
        if (room == null) {
            var previous = occupants.remove(player);
            if (evacuations.remove(player) != null || previous != null) setDirty();
        } else if (!room.instance().equals(occupants.put(player, room.instance()))) setDirty();
    }

    ReturnPoint evacuation(UUID player) { return evacuations.get(player); }

    public Entry open(ServerLevel pockets, BoxKey key) {
        Entry entry = find(key);
        if (entry == null || !active(entry)) return null;
        if (!entry.generated) {
            ScaleBoxGeneration.enclose(pockets, entry.origin, key.size());
            entry.generated = true;
            setDirty();
            refresh(pockets, key);
        }
        return entry;
    }

    public void refresh(BlockGetter pockets, BoxKey key) {
        Entry entry = find(key);
        if (entry == null || !entry.generated) return;
        BoxSnapshot updated = BoxSnapshot.capture(pockets, entry.origin, key.size(), entry.snapshot);
        if (updated != entry.snapshot) {
            entry.snapshot = updated;
            entry.revision++;
            previews.values().removeIf(preview -> preview.snapshots().containsKey(key) || preview.snapshots().values().stream().anyMatch(snapshot -> snapshot.references(key)));
            setDirty();
        }
    }

    public static ScaleBoxRecord load(CompoundTag tag) {
        ScaleBoxRecord record = new ScaleBoxRecord();
        boolean legacy = !tag.contains("version");
        if (!legacy && tag.getInt("version") != VERSION) throw new IllegalStateException("Unsupported MiniScaled save format");
        if (!(tag.get("boxes") instanceof ListTag rooms) || !rooms.isEmpty() && rooms.getElementType() != Tag.TAG_COMPOUND) {
            throw new IllegalStateException("Missing or malformed MiniScaled room list");
        }
        record.nextSlot = Math.max(0, tag.getInt("nextSlot"));
        for (Tag value : tag.getList("boxes", Tag.TAG_COMPOUND)) {
            CompoundTag data = (CompoundTag) value;
            BoxKey key = BoxKey.read(data);
            if (key == null || (legacy ? !data.hasUUID("ownerId") || data.getInt("id") <= 0
                : !data.hasUUID("instance") || !data.contains("origin", Tag.TAG_LONG))) {
                throw new IllegalStateException("Invalid MiniScaled room: restore a backup");
            }
            Entry entry = new Entry(key, legacy ? ScaleBoxGeneration.origin(data.getInt("id")) : BlockPos.of(data.getLong("origin")));
            if (!ScaleBoxGeneration.validOrigin(entry.origin)) throw new IllegalStateException("Invalid MiniScaled origin: " + entry.origin);
            entry.generated = legacy || data.getBoolean("generated");
            entry.unclaimed = legacy || data.getBoolean("unclaimed");
            entry.snapshot = BoxSnapshot.decode(key.size(), data.getCompound("preview"), false);
            entry.revision = data.getLong("revision");
            if (data.hasUUID("generation")) {
                entry.host = BoxAnchor.read(data.getCompound("host"));
                if (entry.host != null) entry.generation = data.getUUID("generation");
            } else if (data.hasUUID("ticket")) entry.ticket = data.getUUID("ticket");
            if (data.contains("observed")) entry.observation = data.getString("observed");
            entry.lastSite = ReturnPoint.read(data).peek();
            record.index(entry);
            if (legacy) record.setDirty();
        }
        for (Tag value : tag.getList("occupants", Tag.TAG_COMPOUND)) {
            CompoundTag data = (CompoundTag) value;
            UUID player = data.getUUID("player");
            record.occupants.put(player, data.getUUID("room"));
            ReturnPoint target = ReturnPoint.read(data).peek();
            if (target != null) record.evacuations.put(player, target);
        }
        return record;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("version", VERSION);
        tag.putInt("nextSlot", nextSlot);
        ListTag list = new ListTag();
        boxes.values().forEach(entry -> {
            CompoundTag data = entry.key.save();
            data.putLong("origin", entry.origin.asLong());
            data.putBoolean("generated", entry.generated);
            data.putBoolean("unclaimed", entry.unclaimed);
            data.putLong("revision", entry.revision);
            if (entry.snapshot != null) data.put("preview", entry.snapshot.encode(false));
            if (entry.host != null) {
                data.put("host", entry.host.save());
                data.putUUID("generation", entry.generation);
            }
            if (entry.ticket != null) data.putUUID("ticket", entry.ticket);
            if (entry.lastSite != null) ReturnPoint.save(data, java.util.List.of(entry.lastSite));
            if (entry.observation != null) data.putString("observed", entry.observation);
            list.add(data);
        });
        tag.put("boxes", list);
        ListTag players = new ListTag();
        occupants.forEach((player, room) -> {
            CompoundTag data = new CompoundTag();
            data.putUUID("player", player);
            data.putUUID("room", room);
            if (evacuations.containsKey(player)) ReturnPoint.save(data, java.util.List.of(evacuations.get(player)));
            players.add(data);
        });
        tag.put("occupants", players);
        return tag;
    }
}
