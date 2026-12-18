package qouteall.mini_scaled;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.DyeColor;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

public record BoxKey(UUID instance, int size, DyeColor color) {
    public BoxKey {
        if (!ScaleBoxGeneration.isValidScale(size)) throw new IllegalArgumentException("Invalid scale: " + size);
    }

    int volume() {
        return size * size * size;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("instance", instance);
        tag.putInt("size", size);
        tag.putString("color", color.getName());
        return tag;
    }

    @Nullable
    public static BoxKey read(CompoundTag tag) {
        int size = tag.getInt("size");
        DyeColor color = DyeColor.byName(tag.getString("color"), null);
        if (!ScaleBoxGeneration.isValidScale(size) || color == null) return null;
        if (tag.contains("instance")) return tag.hasUUID("instance") ? new BoxKey(tag.getUUID("instance"), size, color) : null;
        if (!tag.hasUUID("ownerId") || tag.contains("ticket") || tag.contains("generation")) return null;
        String legacy = "mini_scaled:" + tag.getUUID("ownerId") + ":" + size + ":" + color.getName();
        return new BoxKey(UUID.nameUUIDFromBytes(legacy.getBytes(StandardCharsets.UTF_8)), size, color);
    }
}
