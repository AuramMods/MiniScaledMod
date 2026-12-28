package qouteall.mini_scaled.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class ExteriorRendererTest {
    private static final Vec3 START = new Vec3(19000000, 60, -20000000);
    private static final Vec3 CENTER = START.add(16.5, 16.5, 16.5);

    @ParameterizedTest
    @ValueSource(ints = {4, 8, 16, 32})
    void exteriorAndDeckMeetRoomAtSamePixelAndDepthDuringBobbing(int size) {
        var origin = new BlockPos(512, 64, 2048);
        var eye = Vec3.atLowerCornerOf(origin).add(size / 2.0 + .25, 1.62, size / 2.0);
        var local = ExteriorRenderer.eyeOffset(origin, size, eye);
        var orientation = new Quaternionf().rotationXYZ(.18f, -.46f, .1f);
        var wall = new Vector3f(.125f, 0, -.5f);
        var terrainPoint = orientation.transform(new Vector3f(wall)).add(16.5f, 16.5f, 16.5f);
        var deckPoint = new Vector3f(wall).add(16.5f, 16.5f, 16.5f);
        var roomPoint = wall.mul(size).sub(.25f, 1.62f - size * .5f, 0);
        var bob = new Matrix4f().translate(.04f, -.08f, 0).rotateZ(.07f).rotateX(.03f);
        for (boolean bobInPose : new boolean[]{false, true}) {
            var camera = new PoseStack();
            var projection = new Matrix4f().perspective(1.3f, 1.6f, .05f, 128);
            if (bobInPose) camera.mulPoseMatrix(bob);
            else projection.mul(bob);
            camera.mulPose(new Quaternionf().rotationXYZ(-.3f, .13f, 0));
            var originalPose = new Matrix4f(camera.last().pose());
            var originalProjection = new Matrix4f(projection);
            var view = ExteriorView.create(camera.last(), projection, size, local, CENTER, orientation, START);
            var expected = originalProjection.mul(originalPose, new Matrix4f()).transformProject(new Vector3f(roomPoint));
            assertProjection(expected, view, view.terrain(), terrainPoint);
            assertProjection(expected, view, view.deck(), deckPoint);
            assertEquals(originalPose, camera.last().pose());
            assertEquals(originalProjection, projection);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {4, 8, 16, 32})
    void lodHandoffPreservesPixelPositionAndExcludesTheSnapshot(int size) {
        var camera = new PoseStack();
        camera.translate(.035, -.03, 0);
        var projection = new Matrix4f().perspective(1.2f, 1.7f, .05f, 128)
            .translate(.04f, -.08f, 0).rotateZ(.07f).rotateX(.03f);
        var local = new Vec3(.25, -.25, .125);
        var rotation = new Quaternionf().rotationY(.1f);
        var view = ExteriorView.create(camera.last(), projection, size, local, CENTER, rotation, START);
        var cube = view.snapshot();
        assertEquals(16, cube.w);
        assertEquals(START.x + 16 - view.eye().x, cube.x, 1e-6);
        assertEquals(START.z + 16 - view.eye().z, cube.z, 1e-6);
        for (float distance : new float[]{16, 256, 4096}) {
            var host = new Vector3f(.25f, -.25f, -distance);
            var expected = projection.mul(view.world().last().pose(), new Matrix4f()).transformProject(new Vector3f(host));
            var actual = view.lodProjection().mul(view.lodView()).transformProject(new Vector3f(host));
            assertEquals(expected.x, actual.x, 1e-5);
            assertEquals(expected.y, actual.y, 1e-5);
            assertTrue(actual.z > -1 && actual.z < 1);
        }
        assertTrue(view.distantProjection().transformProject(new Vector3f(0, 0, -1)).z < -1);
        var overlap = new Vector3f(0, 0, -96);
        assertTrue(view.distantProjection().transformProject(new Vector3f(overlap)).z > -1);
        assertTrue(projection.transformProject(overlap).z < 1);
    }

    @Test
    void outwardViewsComposeOffCenterEyesRotationsAndScaleWithoutMovingTheParentRoom() {
        var camera = new PoseStack();
        camera.translate(.03, -.07, 0);
        var projection = new Matrix4f().perspective(1.2f, 1.7f, .05f, 192).translate(.04f, -.08f, 0);
        var origin = new BlockPos(-22000000, 64, 2048);
        var host = Vec3.atLowerCornerOf(origin).add(6.5, 3.5, 1.5);
        var turn = new Quaternionf().rotationY((float) Math.PI / 2);
        var first = ExteriorView.create(camera.last(), projection, 4, new Vec3(.25, 0, 0), host, turn, host.add(-16.5, -16.5, -16.5));
        var original = new Matrix4f(first.world().last().pose());
        var outer = first.outward(origin, 8, CENTER, new Quaternionf().rotationX((float) Math.PI / 2), START);
        assertEquals(32, outer.size());
        assertEquals(0, CENTER.add(2.5 / 8, 2.75 / 8, -.5 / 8).distanceTo(outer.eye()), 1e-6);
        assertEquals(original, first.world().last().pose());

        // The parent's floor is the bottom face of its one-block entrance on the deck.
        var floor = first.terrain().transformPosition(new Vector3f(16.5f, 13, 16.5f));
        var deck = outer.deck().transformPosition(new Vector3f(16.8125f, 16, 16.1875f));
        assertEquals(0, floor.distance(deck), .0001f);
        var terrain = outer.terrain().transformPosition(new Vector3f(16.8125f, 16.8125f, 16));
        assertEquals(0, floor.distance(terrain), .0001f);
        var hostPoint = new Vector3f(1, -12, -20);
        var expected = projection.mul(outer.world().last().pose(), new Matrix4f()).transformProject(new Vector3f(hostPoint));
        var actual = outer.lodProjection().mul(outer.lodView()).transformProject(hostPoint);
        assertEquals(expected.x, actual.x, .00001f);
        assertEquals(expected.y, actual.y, .00001f);
    }

    @Test
    void coarseSurfaceNeverCoversTheDetailedFloorOrShoreline() {
        for (int y : new int[]{0, 16, 32}) {
            assertTrue(Landscape.insideSnapshot(0, y, 0));
            assertTrue(Landscape.insideSnapshot(16, y, 16));
            assertTrue(Landscape.insideSnapshot(30, y, 30));
            assertFalse(Landscape.insideSnapshot(-2, y, 0));
            assertFalse(Landscape.insideSnapshot(0, y, 32));
        }
        assertFalse(Landscape.insideSnapshot(16, -1, 16));
        assertFalse(Landscape.insideSnapshot(16, 33, 16));
    }

    private static void assertProjection(Vector3f expected, ExteriorView view, Matrix4f transform, Vector3f point) {
        var position = transform.transformPosition(new Vector3f(point));
        var depth = view.projection().transformProject(new Vector3f(position));
        var color = view.distantProjection().transformProject(position);
        assertEquals(expected.x, color.x, .00002f);
        assertEquals(expected.y, color.y, .00002f);
        assertEquals(expected.x, depth.x, .00002f);
        assertEquals(expected.y, depth.y, .00002f);
        assertEquals(expected.z, depth.z, .00002f);
    }

    @ParameterizedTest
    @ValueSource(ints = {4, 8, 16, 32})
    void depthReprojectsNearAndFarTerrainAcrossAStrafe(int size) {
        var camera = new PoseStack();
        var projection = new Matrix4f().perspective(1.3f, 1.6f, .05f, 192);
        var first = ExteriorView.create(camera.last(), projection, size, Vec3.ZERO, CENTER, new Quaternionf(), START);
        var strafe = new Vec3(.25 / size, 0, 0);
        var next = ExteriorView.create(camera.last(), projection, size, strafe, CENTER, new Quaternionf(), START);
        assertFalse(next.sameCamera(first));
        for (float distance : new float[]{.5f, 3f}) {
            var point = new Vector3f(16.5f, 16.5f, 16.5f - distance);
            var screen = projection.transformProject(first.terrain().transformPosition(new Vector3f(point)));
            var reconstructed = projection.invert(new Matrix4f()).transformProject(screen);
            var predicted = projection.transformProject(reconstructed.sub(.25f, 0, 0));
            var actual = next.projection().transformProject(next.terrain().transformPosition(point));
            assertEquals(-.25f * projection.m00() / (size * distance), actual.x, .00001f);
            assertEquals(predicted.x, actual.x, .00001f);
        }
    }

    @Test
    void distantColorSurvivesShortRenderDistanceAndCacheTracksBothBobPaths() {
        var camera = new PoseStack();
        var projection = new Matrix4f().perspective(1.3f, 1.6f, .05f, 128);
        var first = ExteriorView.create(camera.last(), projection, 32, Vec3.ZERO, CENTER, new Quaternionf(), START);
        var point = first.terrain().transformPosition(new Vector3f(16.5f, 16.5f, .5f));
        assertTrue(first.projection().transformProject(new Vector3f(point)).z > 1);
        assertTrue(first.distantProjection().transformProject(point).z < 1);
        assertTrue(first.sameCamera(ExteriorView.create(camera.last(), projection, 32, Vec3.ZERO, CENTER, new Quaternionf(), START)));
        camera.translate(0, -.07, 0);
        assertFalse(first.sameCamera(ExteriorView.create(camera.last(), projection, 32, Vec3.ZERO, CENTER, new Quaternionf(), START)));
        projection.translate(.05f, 0, 0);
        assertFalse(first.sameCamera(ExteriorView.create(new PoseStack().last(), projection, 32, Vec3.ZERO, CENTER, new Quaternionf(), START)));
    }

    @ParameterizedTest
    @ValueSource(ints = {128, 192, 512, 2048})
    void opaqueBackdropCoversTheViewportBehindTheWholeRoom(int farPlane) {
        var projection = new Matrix4f().perspective(1.3f, 1744f / 891, .05f, farPlane)
            .translate(.04f, -.08f, 0).rotateZ(.07f).rotateX(.03f);
        var original = new Matrix4f(projection);
        var format = DefaultVertexFormat.NEW_ENTITY;
        var builder = new BufferBuilder(256);
        builder.begin(VertexFormat.Mode.QUADS, format);
        ExteriorRenderer.backdropQuad(builder, projection, new PoseStack().last(), new float[]{1, 1, 1, 1});
        var quad = builder.end();
        try {
            assertEquals(original, projection);
            assertEquals(4, quad.drawState().vertexCount());
            var data = quad.vertexBuffer();
            for (int corner = 0; corner < 4; corner++) {
                int start = corner * format.getVertexSize();
                var position = new Vector3f(start, data);
                assertTrue(-position.z > Math.sqrt(3) * 32 + 4);
                assertTrue(position.length() < 512 - 32);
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
