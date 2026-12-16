package qouteall.mini_scaled;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

public final class ScaleBoxGeneration {
    public static final List<Integer> SCALES = List.of(4, 8, 16, 32);
    private static final int SPACING = 512;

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
