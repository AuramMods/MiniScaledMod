package qouteall.mini_scaled.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4fc;
import org.joml.Vector4fc;

import java.lang.reflect.Method;
import java.util.UUID;

/** Optional Neo-Voxy integration. Older versions retain the ordinary landscape. */
final class ExteriorLods implements AutoCloseable {
    private AutoCloseable renderer;
    private Method render;
    private ResourceLocation world;
    private int frame;
    private boolean unavailable;

    boolean draw(UUID path, CompoundTag landscape, ExteriorView view, TextureTarget target, float light) {
        if (!landscape.contains("dimension")) {
            close();
            return false;
        }
        if (unavailable) return false;
        var dimension = ResourceLocation.tryParse(landscape.getString("dimension"));
        if (dimension == null) return false;
        try {
            if (!dimension.equals(world)) {
                close();
                var type = Class.forName("me.cortex.voxy.client.core.PortalLodRenderer");
                render = type.getMethod("renderBackground", UUID.class, ResourceLocation.class, int.class, int.class,
                    int.class, Matrix4fc.class, Matrix4fc.class, double.class, double.class, double.class,
                    Vector4fc.class, float.class, int.class, int.class, int.class);
                renderer = (AutoCloseable) type.getConstructor().newInstance();
                world = dimension;
            }
            var eye = view.eye();
            return (boolean) render.invoke(renderer, path, dimension, landscape.getInt("minY"), landscape.getInt("maxY"),
                ++frame, view.lodProjection(), view.lodView(), eye.x, eye.y, eye.z, view.snapshot(), light,
                target.frameBufferId, target.width, target.height);
        } catch (ClassNotFoundException | NoSuchMethodException absent) {
            unavailable = true;
        } catch (ReflectiveOperationException | LinkageError failure) {
            unavailable = true;
            LogUtils.getLogger().warn("Falling back to the scale box landscape", failure);
            close();
        }
        return false;
    }

    @Override
    public void close() {
        if (renderer == null) return;
        try {
            renderer.close();
        } catch (Exception | LinkageError failure) {
            LogUtils.getLogger().warn("Could not close Voxy scale box view", failure);
        } finally {
            renderer = null;
            world = null;
        }
    }
}
