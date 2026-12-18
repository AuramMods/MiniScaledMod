package qouteall.mini_scaled;

import art.arcane.portalforge.api.PortalMount;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.ArrayDeque;
import java.util.Deque;

record ReturnPoint(ResourceKey<Level> dimension, BlockPos pos, PortalMount mount) {
    static final int LIMIT = 32;
    private static final String VISITS = "mini_scaled:visit";

    ReturnPoint(ResourceKey<Level> dimension, BlockPos pos) {
        this(dimension, pos, null);
    }

    static Deque<ReturnPoint> read(CompoundTag playerData) {
        Deque<ReturnPoint> history = new ArrayDeque<>();
        if (playerData.get(VISITS) instanceof CompoundTag legacy) {
            readPoint(history, legacy);
        } else {
            for (Tag value : playerData.getList(VISITS, Tag.TAG_COMPOUND)) {
                readPoint(history, (CompoundTag) value);
                if (history.size() == LIMIT) break;
            }
        }
        return history;
    }

    private static void readPoint(Deque<ReturnPoint> history, CompoundTag tag) {
        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("dimension"));
        if (dimension != null && tag.contains("pos", Tag.TAG_LONG)) {
            history.addLast(new ReturnPoint(ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(tag.getLong("pos")), PortalMount.load(tag)));
        }
    }

    static void save(CompoundTag playerData, Iterable<ReturnPoint> history) {
        ListTag visits = new ListTag();
        for (ReturnPoint point : history) {
            CompoundTag tag = new CompoundTag();
            tag.putString("dimension", point.dimension.location().toString());
            tag.putLong("pos", point.pos.asLong());
            if (point.mount != null) point.mount.save(tag);
            visits.add(tag);
        }
        if (visits.isEmpty()) playerData.remove(VISITS);
        else playerData.put(VISITS, visits);
    }
}
