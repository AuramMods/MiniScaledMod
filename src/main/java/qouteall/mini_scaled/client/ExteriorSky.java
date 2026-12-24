package qouteall.mini_scaled.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import qouteall.mini_scaled.MiniScaledModInitializer;

import java.io.IOException;

@Mod.EventBusSubscriber(modid = MiniScaledModInitializer.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ExteriorSky {
    private static ShaderInstance sky;

    @SubscribeEvent
    public static void shaders(RegisterShadersEvent event) throws IOException {
        var id = ResourceLocation.fromNamespaceAndPath(MiniScaledModInitializer.ID, "exterior_sky");
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id, DefaultVertexFormat.POSITION), shader -> sky = shader);
    }

    static void draw(ExteriorView view, float time, float rain, float clock, int rgb, float day) {
        if (sky == null) return;
        // Reconstruct rays from a single clip-space triangle. No world-space sky or
        // rain geometry can cross the near plane, or write a false terrain depth.
        var inverse = view.projection().mul(view.world().last().pose(), new Matrix4f()).invert();
        RenderSystem.setShader(() -> sky);
        sky.safeGetUniform("InverseClip").set(inverse);
        sky.safeGetUniform("Weather").set(time, rain, clock);
        sky.safeGetUniform("SkyColor").set((rgb >> 16 & 255) / 255f * day, (rgb >> 8 & 255) / 255f * day, (rgb & 255) / 255f * day);
        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        try {
            var builder = Tesselator.getInstance().getBuilder();
            builder.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
            builder.vertex(-1, -1, 0).endVertex();
            builder.vertex(3, -1, 0).endVertex();
            builder.vertex(-1, 3, 0).endVertex();
            BufferUploader.drawWithShader(builder.end());
        } finally {
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
        }
    }
}
