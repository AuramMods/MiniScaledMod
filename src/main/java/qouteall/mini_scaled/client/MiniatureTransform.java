package qouteall.mini_scaled.client;

import art.arcane.portalforge.internal.optics.frame.OpticTransform;
import art.arcane.portalforge.internal.optics.frame.Similarity;

final class MiniatureTransform {
    private final int size;
    private final int baseColumn;
    private final int baseRow;
    private final int baseDepth;
    private final Similarity scale;
    private final double[] point = new double[3];

    MiniatureTransform(int size) {
        this(size, 0, 0, 0);
    }

    private MiniatureTransform(int size, int baseColumn, int baseRow, int baseDepth) {
        this.size = size;
        this.baseColumn = baseColumn;
        this.baseRow = baseRow;
        this.baseDepth = baseDepth;
        scale = Similarity.of(OpticTransform.IDENTITY, 1.0 / size);
    }

    MiniatureTransform nested(int column, int row, int depth, int childSize) {
        return new MiniatureTransform(size * childSize, (baseColumn + column) * childSize,
            (baseRow + row) * childSize, (baseDepth + depth) * childSize);
    }

    int[] transform(int[] source, int column, int row, int depth, int tint) {
        int[] vertices = source.clone();
        int stride = vertices.length / 4;
        for (int index = 0; index < vertices.length; index += stride) {
            scale.pointInto(baseColumn + column + Float.intBitsToFloat(source[index]),
                baseRow + row + Float.intBitsToFloat(source[index + 1]), baseDepth + depth + Float.intBitsToFloat(source[index + 2]), point);
            for (int axis = 0; axis < 3; axis++) {
                vertices[index + axis] = Float.floatToRawIntBits((float) point[axis]);
            }
            if (tint != -1) {
                int color = source[index + 3];
                int red = (color & 255) * (tint >> 16 & 255) / 255;
                int green = (color >> 8 & 255) * (tint >> 8 & 255) / 255;
                int blue = (color >> 16 & 255) * (tint & 255) / 255;
                vertices[index + 3] = (color & 0xff000000) | blue << 16 | green << 8 | red;
            }
        }
        return vertices;
    }
}
