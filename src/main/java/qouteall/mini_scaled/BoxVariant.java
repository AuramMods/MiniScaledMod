package qouteall.mini_scaled;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.DyeColor;

import java.util.Arrays;
import java.util.List;

public record BoxVariant(int size, DyeColor color) {
    public static final List<BoxVariant> ALL = ScaleBoxGeneration.SCALES.stream()
        .flatMap(size -> Arrays.stream(DyeColor.values()).map(color -> new BoxVariant(size, color))).toList();
    public static final BoxVariant DEFAULT = new BoxVariant(8, DyeColor.WHITE);

    public String itemId() {
        return color.getName() + "_scale_box_" + size;
    }

    public static BoxVariant legacy(CompoundTag tag) {
        if (tag == null) return DEFAULT;
        int size = tag.contains("size") ? tag.getInt("size") : DEFAULT.size();
        return new BoxVariant(size, DyeColor.byName(tag.getString("color"), DEFAULT.color()));
    }
}
