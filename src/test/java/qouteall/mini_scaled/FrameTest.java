package qouteall.mini_scaled;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class FrameTest {
    @ParameterizedTest
    @ValueSource(ints = {4, 8, 16, 32})
    void matchesEveryEdgeButNotMissingGlassOrInterior(int size) {
        BlockPos origin = new BlockPos(-30, 70, 25);
        var frame = new ScaleBoxEntranceCreation.Frame(size);
        var glass = new HashSet<BlockPos>();
        for (BlockPos offset : frame.offsets()) glass.add(origin.offset(offset));
        assertEquals(12 * size - 16, glass.size());
        for (BlockPos clicked : glass) assertEquals(origin, frame.findOrigin(clicked, glass::contains));
        assertNull(frame.findOrigin(origin.offset(1, 1, 1), glass::contains));
        glass.remove(origin.above());
        assertNull(frame.findOrigin(origin, glass::contains));
    }
}
