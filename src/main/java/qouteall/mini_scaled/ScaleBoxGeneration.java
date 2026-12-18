package qouteall.mini_scaled;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

public final class ScaleBoxGeneration {
    public static final List<Integer> SCALES = List.of(4, 8, 16, 32);
    private static final int SPACING = 512;
    private static final int PITCH = 2048;
    private static final int WIDTH = 14000;

    static BlockPos allocate(int slot) {
        if (slot < 0 || slot >= WIDTH * WIDTH) throw new IllegalStateException("Scale box grid exhausted");
        return new BlockPos(-(slot % WIDTH + 1) * PITCH, 64, slot / WIDTH * PITCH);
    }

    static long cell(BlockPos pos) {
        return BlockPos.asLong(Math.floorDiv(pos.getX(), SPACING), 0, Math.floorDiv(pos.getZ(), SPACING));
    }

    static boolean validOrigin(BlockPos origin) {
        return origin.getY() == 64 && origin.getX() % SPACING == 0 && origin.getZ() % SPACING == 0
            && Math.abs(origin.getX()) <= 29_999_950 && Math.abs(origin.getZ()) <= 29_999_950;
    }

    public static boolean isValidScale(int size) {
        return SCALES.contains(size);
    }

    public static BlockPos origin(int id) {
        return new BlockPos(id % 256 * SPACING, 64, id / 256 * SPACING);
    }

    public static BlockPos getNearestPosInScaleBoxToTeleportTo(BlockPos pos) {
        return BlockPos.containing(Math.round(pos.getX() / (double) SPACING) * SPACING + 2, 66,
            Math.round(pos.getZ() / (double) SPACING) * SPACING + 2);
    }

    static void enclose(ServerLevel level, BlockPos origin, int size) {
        BlockState barrier = MiniScaledRegistries.BARRIER.get().defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-1, -1, -1), origin.offset(size, size, size))) {
            if (!contains(origin, size, pos)) {
                level.setBlock(pos, barrier, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    public static boolean contains(BlockPos origin, int size, BlockPos pos) {
        return pos.getX() >= origin.getX() && pos.getX() < origin.getX() + size
            && pos.getY() >= origin.getY() && pos.getY() < origin.getY() + size
            && pos.getZ() >= origin.getZ() && pos.getZ() < origin.getZ() + size;
    }
}
