package qouteall.mini_scaled.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

record ExteriorView(Vec3 eye, PoseStack world, Matrix4f terrain, Matrix4f deck, Matrix4f projection,
                    int size, Vector4f snapshot) {
    static ExteriorView create(PoseStack.Pose camera, Matrix4f projection, int size, Vec3 local,
                               Vec3 center, Quaternionf orientation, Vec3 start) {
        return create(camera, projection, 1, size, local, center, orientation, start);
    }

    ExteriorView outward(BlockPos origin, int parentSize, Vec3 center, Quaternionf orientation, Vec3 start) {
        // The projected eye and axes are already in the parent pocket's coordinates.
        var local = ExteriorRenderer.eyeOffset(origin, parentSize, eye);
        return create(world.last(), projection, size, parentSize, local, center, orientation, start);
    }

    private static ExteriorView create(PoseStack.Pose camera, Matrix4f projection, int priorScale, int size,
                                       Vec3 local, Vec3 center, Quaternionf orientation, Vec3 start) {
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
        var snapshot = new Vector4f((float) (relative.x + 16), (float) (relative.y + 16), (float) (relative.z + 16), 16);
        return new ExteriorView(eye, world, terrain, deck, new Matrix4f(projection), priorScale * size, snapshot);
    }

    // Keep the low-resolution pass out of cutout holes near the eye. Overlap the
    // full-resolution pass before its backdrop depth, including at short view distances.
    Matrix4f distantProjection() {
        var depth = projection.getRow(3, new Vector4f());
        depth.w -= 2 * 64;
        return new Matrix4f(projection).setRow(2, depth);
    }

    // Voxy traverses in host blocks. Divide the complete view-space result by the
    // box scale, including camera bob translation regardless of which stack owns it.
    Matrix4f lodView() {
        return new Matrix4f().scaling(1f / size).mul(world.last().pose());
    }

    Matrix4f lodProjection() {
        var result = new Matrix4f(projection);
        for (int row : new int[]{0, 1, 3}) {
            var v = result.getRow(row, new Vector4f());
            v.w /= size;
            result.setRow(row, v);
        }
        float near = .5f, far = 48000f;
        var depth = result.getRow(3, new Vector4f()).mul((far + near) / (far - near));
        depth.w -= 2 * far * near / (far - near);
        return result.setRow(2, depth);
    }

    boolean sameCamera(ExteriorView other) {
        return other != null && terrain.equals(other.terrain) && deck.equals(other.deck) && projection.equals(other.projection);
    }
}
