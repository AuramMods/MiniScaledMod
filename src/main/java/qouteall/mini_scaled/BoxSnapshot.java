package qouteall.mini_scaled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import qouteall.mini_scaled.block.ScaleBoxPlaceholderBlock;
import qouteall.mini_scaled.block.ScaleBoxPlaceholderBlockEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class BoxSnapshot {
    private final int size;
    private final BlockState[] cells;
    private final Map<Integer, BoxKey> entrances;

    private BoxSnapshot(int size, BlockState[] cells, Map<Integer, BoxKey> entrances) {
        this.size = size;
        this.cells = cells;
        this.entrances = Map.copyOf(entrances);
    }

    public int size() {
        return size;
    }

    public BlockState at(int column, int row, int depth) {
        if (column < 0 || row < 0 || depth < 0 || column >= size || row >= size || depth >= size) return null;
        return cells[(row * size + depth) * size + column];
    }

    public BoxKey entrance(int column, int row, int depth) {
        return entrances.isEmpty() ? null : entrances.get((row * size + depth) * size + column);
    }

    Iterable<BoxKey> children() {
        return entrances.values();
    }

    boolean references(BoxKey key) {
        return entrances.containsValue(key);
    }

    public static BoxSnapshot capture(BlockGetter level, BlockPos origin, int size, BoxSnapshot previous) {
        BlockState[] cells = previous == null ? new BlockState[size * size * size] : previous.cells;
        Map<Integer, BoxKey> entrances = new HashMap<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int index = 0;
        for (int row = 0; row < size; row++) {
            for (int depth = 0; depth < size; depth++) {
                for (int column = 0; column < size; column++) {
                    BlockState state = level.getBlockState(cursor.setWithOffset(origin, column, row, depth));
                    if (state.getBlock() instanceof ScaleBoxPlaceholderBlock && level.getBlockEntity(cursor) instanceof ScaleBoxPlaceholderBlockEntity host
                        && host.previewKey() != null) entrances.put(index, host.previewKey());
                    if (state != cells[index]) {
                        if (previous != null && cells == previous.cells) cells = cells.clone();
                        cells[index] = state;
                    }
                    index++;
                }
            }
        }
        return previous != null && cells == previous.cells && previous.entrances.equals(entrances)
            ? previous : new BoxSnapshot(size, cells, entrances);
    }

    public CompoundTag encode(boolean network) {
        return encode(network, null);
    }

    CompoundTag encode(boolean network, Set<BoxKey> visible) {
        Map<BlockState, Integer> indices = new IdentityHashMap<>();
        List<BlockState> palette = new ArrayList<>();
        for (BlockState state : cells) {
            if (!indices.containsKey(state)) {
                indices.put(state, palette.size());
                palette.add(state);
            }
        }
        CompoundTag tag = new CompoundTag();
        if (network) {
            tag.putIntArray("ids", palette.stream().mapToInt(Block::getId).toArray());
        } else {
            ListTag names = new ListTag();
            for (BlockState state : palette) names.add(NbtUtils.writeBlockState(state));
            tag.put("palette", names);
        }
        if (palette.size() > 1) {
            SimpleBitStorage storage = new SimpleBitStorage(Mth.ceillog2(palette.size()), cells.length);
            for (int index = 0; index < cells.length; index++) storage.set(index, indices.get(cells[index]));
            tag.putLongArray("cells", storage.getRaw());
        }
        if (!entrances.isEmpty()) {
            Map<BoxKey, List<Integer>> positions = new HashMap<>();
            entrances.forEach((index, key) -> {
                if (visible == null || visible.contains(key)) {
                    positions.computeIfAbsent(key, ignored -> new ArrayList<>()).add(index);
                }
            });
            ListTag links = new ListTag();
            positions.forEach((key, indicesInBox) -> {
                CompoundTag link = key.save();
                link.putIntArray("positions", indicesInBox);
                links.add(link);
            });
            tag.put("entrances", links);
        }
        return tag;
    }

    public static BoxSnapshot decode(int size, CompoundTag tag, boolean network) {
        List<BlockState> palette = new ArrayList<>();
        if (network) {
            for (int stateId : tag.getIntArray("ids")) palette.add(Block.stateById(stateId));
        } else {
            for (Tag state : tag.getList("palette", Tag.TAG_COMPOUND)) {
                palette.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), (CompoundTag) state));
            }
        }
        int volume = size * size * size;
        if (palette.isEmpty() || palette.size() > volume) return null;
        int bits = Math.max(1, Mth.ceillog2(palette.size()));
        SimpleBitStorage storage = new SimpleBitStorage(bits, volume);
        if (palette.size() > 1) {
            long[] packed = tag.getLongArray("cells");
            if (packed.length != storage.getRaw().length) return null;
            System.arraycopy(packed, 0, storage.getRaw(), 0, packed.length);
        }
        BlockState[] cells = new BlockState[volume];
        for (int index = 0; index < volume; index++) {
            int paletteIndex = storage.get(index);
            if (paletteIndex >= palette.size()) return null;
            cells[index] = palette.get(paletteIndex);
        }
        Map<Integer, BoxKey> entrances = new HashMap<>();
        for (Tag value : tag.getList("entrances", Tag.TAG_COMPOUND)) {
            CompoundTag link = (CompoundTag) value;
            BoxKey key = BoxKey.read(link);
            if (key == null) continue;
            for (int index : link.getIntArray("positions")) {
                if (index >= 0 && index < volume && cells[index].getBlock() instanceof ScaleBoxPlaceholderBlock) entrances.put(index, key);
            }
        }
        return new BoxSnapshot(size, cells, entrances);
    }
}
