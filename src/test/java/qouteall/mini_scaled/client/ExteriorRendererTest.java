package qouteall.mini_scaled.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class ExteriorRendererTest {
    @ParameterizedTest
    @ValueSource(ints = {4, 8, 16, 32})
    void opaqueBackdropCoversTheViewportBehindTheWholeRoom(int size) {
        var projection = new Matrix4f().perspective(1.3f, 1744f / 891, .05f, 128)
            .translate(.04f, -.08f, 0).rotateZ(.07f).rotateX(.03f);
        var original = new Matrix4f(projection);
        var format = DefaultVertexFormat.NEW_ENTITY;
        var builder = new BufferBuilder(256);
        builder.begin(VertexFormat.Mode.QUADS, format);
        ExteriorRenderer.backdropQuad(builder, projection, new PoseStack().last(), size, new float[]{1, 1, 1, 1});
        var quad = builder.end();
        try {
            assertEquals(original, projection);
            assertEquals(4, quad.drawState().vertexCount());
            var data = quad.vertexBuffer();
            for (int corner = 0; corner < 4; corner++) {
                int start = corner * format.getVertexSize();
                var position = new Vector3f(start, data);
                assertTrue(-position.z > Math.sqrt(3) * size + 4);
                var clip = projection.transformProject(position);
                assertTrue(clip.z < 1);
                assertTrue(corner == 0 || corner == 3 ? clip.x < -1 : clip.x > 1);
                assertTrue(corner < 2 ? clip.y < -1 : clip.y > 1);
                assertEquals(-1, data.getInt(start + format.getOffset(1)));
                int uv = start + format.getOffset(2);
                assertEquals((clip.x + 1) / 2, data.getFloat(uv), .0001f);
                assertEquals((clip.y + 1) / 2, data.getFloat(uv + 4), .0001f);
                assertEquals(OverlayTexture.NO_OVERLAY, data.getInt(start + format.getOffset(3)));
                assertEquals(LightTexture.FULL_BRIGHT, data.getInt(start + format.getOffset(4)));
            }
        } finally {
            quad.release();
        }
    }
}
