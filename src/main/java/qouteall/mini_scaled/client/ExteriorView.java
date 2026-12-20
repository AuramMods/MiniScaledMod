package qouteall.mini_scaled.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

record ExteriorView(Vec3 eye, PoseStack world, Matrix4f terrain, Matrix4f deck, Matrix4f projection) {
    static ExteriorView create(PoseStack.Pose camera, Matrix4f projection, int size, Vec3 local,
                               Vec3 center, Quaternionf orientation, Vec3 start) {
        var world = new PoseStack();
        world.last().pose().set(camera.pose());
        world.last().normal().set(camera.normal());
        world.scale(size, size, size);
        var deck = world.last().pose().translate((float) (-16.5 - local.x), (float) (-16.5 - local.y),
            (float) (-16.5 - local.z), new Matrix4f());
        var offset = orientation.transform(local.toVector3f());
        Vec3 eye = center.add(offset.x, offset.y, offset.z);
        world.mulPose(orientation.conjugate(new Quaternionf()));
        Vec3 relative = start.subtract(eye);
        var terrain = world.last().pose().translate((float) relative.x, (float) relative.y, (float) relative.z, new Matrix4f());
        return new ExteriorView(eye, world, terrain, deck, new Matrix4f(projection));
    }

    Matrix4f unlimitedProjection() {
        var depth = projection.getRow(3, new Vector4f());
        depth.w -= 2 * GameRenderer.PROJECTION_Z_NEAR;
        return new Matrix4f(projection).setRow(2, depth);
    }

    boolean sameCamera(ExteriorView other) {
        return other != null && deck.equals(other.deck) && projection.equals(other.projection);
    }
}
