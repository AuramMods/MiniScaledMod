package qouteall.mini_scaled;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.DyeColor;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public record BoxKey(UUID owner, int size, DyeColor color) {
    public BoxKey {
        if (!ScaleBoxGeneration.isValidScale(size)) throw new IllegalArgumentException("Invalid scale: " + size);
    }

    int volume() {
        return size * size * size;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("ownerId", owner);
        tag.putInt("size", size);
        tag.putString("color", color.getName());
        return tag;
    }

    @Nullable
    public static BoxKey read(CompoundTag tag) {
        int size = tag.getInt("size");
        DyeColor color = DyeColor.byName(tag.getString("color"), null);
        if (!tag.hasUUID("ownerId") || !ScaleBoxGeneration.isValidScale(size) || color == null) return null;
        return new BoxKey(tag.getUUID("ownerId"), size, color);
    }
}
