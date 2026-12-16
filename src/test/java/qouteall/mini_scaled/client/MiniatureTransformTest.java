package qouteall.mini_scaled.client;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class MiniatureTransformTest {
    @ParameterizedTest
    @ValueSource(ints = {4, 8, 16, 32})
    void allCellCentersAndOuterCornersFitExactly(int size) {
        var transform = new MiniatureTransform(size);
        int[] source = new int[32];
        for (int axis = 0; axis < 3; axis++) {
            source[8 + axis] = Float.floatToRawIntBits(0.5f);
            source[16 + axis] = Float.floatToRawIntBits(1);
        }
        source[3] = 0xffffffff;
        source[4] = 87654;
        int[] original = source.clone();
        for (int column = 0; column < size; column++) {
            for (int row = 0; row < size; row++) {
                for (int depth = 0; depth < size; depth++) {
                    int[] result = transform.transform(source, column, row, depth, -1);
                    for (int vertex = 0; vertex < 3; vertex++) {
                        float offset = vertex * 0.5f;
                        assertEquals((column + offset) / size, Float.intBitsToFloat(result[vertex * 8]));
                        assertEquals((row + offset) / size, Float.intBitsToFloat(result[vertex * 8 + 1]));
                        assertEquals((depth + offset) / size, Float.intBitsToFloat(result[vertex * 8 + 2]));
                    }
                    assertEquals(source[3], result[3]);
                    assertEquals(source[4], result[4]);
                }
            }
        }
        assertArrayEquals(original, source);
    }

    @Test
    void appliesRgbTintToAbgrWithoutChangingAlpha() {
        int[] source = new int[32];
        source[3] = 0x7fffffff;
        assertEquals(0x7f563412, new MiniatureTransform(8).transform(source, 0, 0, 0, 0x123456)[3]);
    }
}
