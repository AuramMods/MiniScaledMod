package qouteall.mini_scaled.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import qouteall.mini_scaled.BoxKey;
import qouteall.mini_scaled.BoxPreview;
import qouteall.mini_scaled.MiniScaledRegistries;
import qouteall.mini_scaled.ScaleBoxGeneration;
import qouteall.mini_scaled.ViewSettings;

import java.util.ArrayList;
import java.util.List;

final class ExteriorRenderer {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final float CLIP_OVERSCAN = 1.01f;
    private static final float BACKDROP_DISTANCE = 128;
    private final List<Layer> layers = new ArrayList<>();
    private final ExteriorLods lods = new ExteriorLods();
    private TextureTarget target;
    private long update;
    private long lastDraw;

    private static final class Layer {
        final BoxKey room;
        final BlockPos origin;
        final SceneActors actors = new SceneActors();
        CompoundTag frame;
        CompoundTag landscape;
        Landscape mesh;
        Vec3 before;
        Vec3 center;
        Quaternionf previous;
        Quaternionf rotation;
        ExteriorView projected;

        Layer(BoxKey room, CompoundTag tag) {
            this.room = room;
            origin = BlockPos.of(tag.getLong("origin"));
        }

        void receive(CompoundTag tag) {
            frame = tag;
            var next = SceneActors.position(tag);
            before = center == null || center.distanceToSqr(next) > 256 ? next : center;
            center = next;
            var orientation = new Quaternionf(tag.getFloat("qx"), tag.getFloat("qy"), tag.getFloat("qz"), tag.getFloat("qw"));
            previous = rotation == null ? orientation : rotation;
            rotation = orientation;
            actors.receive(tag, ViewSettings.rate());
            if (tag.contains("landscape")) {
                landscape = tag.getCompound("landscape");
                reload();
            }
        }

        void reload() {
            if (mesh != null) mesh.close();
            mesh = null;
            projected = null;
        }

        ExteriorView view(RenderLevelStageEvent event, ExteriorView inner, float progress) {
            var position = before.lerp(center, progress);
            var orientation = previous.slerp(rotation, progress, new Quaternionf());
            var start = Vec3.atLowerCornerOf(BlockPos.of(landscape.getLong("start")));
            if (inner != null) return inner.outward(origin, room.size(), position, orientation, start);
            return ExteriorView.create(event.getPoseStack().last(), event.getProjectionMatrix(), room.size(),
                eyeOffset(origin, room.size(), event.getCamera().getPosition()), position, orientation, start);
        }
    }

    void receive(BoxKey key, CompoundTag tag) {
        var game = Minecraft.getInstance();
        if (game.level == null) return;
        if (!layers.isEmpty() && !layers.get(0).room.equals(key)) close();
        update = game.level.getGameTime();
        var parents = tag.getList("parents", Tag.TAG_COMPOUND);
        int depth = 0;
        while (key != null && depth < BoxPreview.LEVELS) {
            var layer = depth < layers.size() ? layers.get(depth) : null;
            if (layer == null || !layer.room.equals(key)) {
                if (!tag.contains("landscape")) break;
                layer = new Layer(key, tag);
                if (depth == layers.size()) layers.add(layer);
                else layers.set(depth, layer).reload();
            }
            layer.receive(tag);
            depth++;
            if (depth > parents.size()) break;
            tag = parents.getCompound(depth - 1);
            key = BoxKey.read(tag);
        }
        truncate(depth);
    }

    private void truncate(int depth) {
        if (layers.size() <= depth) return;
        while (layers.size() > depth) layers.remove(layers.size() - 1).reload();
        lods.close();
        lastDraw = 0;
    }

    void reload() {
        lods.close();
        for (var layer : layers) layer.reload();
        if (target != null) target.destroyBuffers();
        target = null;
    }

    void close() {
        if (layers.isEmpty()) return;
        reload();
        layers.clear();
    }

    static Vec3 eyeOffset(BlockPos origin, int size, Vec3 eye) {
        return eye.subtract(Vec3.atLowerCornerOf(origin)).scale(1.0 / size).subtract(.5, .5, .5);
    }

    void render(RenderLevelStageEvent event) {
        var game = Minecraft.getInstance();
        var inner = layers.isEmpty() ? null : layers.get(0);
        boolean inside = inner != null && ScaleBoxGeneration.contains(inner.origin, inner.room.size(), game.player.blockPosition());
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            if (inside) project(game, event);
            backdrop(event, inside ? target : null);
            if (inside) {
                for (int i = layers.size() - 1; i >= 0; i--) {
                    var layer = layers.get(i);
                    var view = layer.projected;
                    layer.mesh.drawNear(view, RenderType.entityCutout(WHITE));
                    layer.actors.draw(view.world(), view.eye(), event.getPartialTick());
                }
            }
        } else if (inside && event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            edges(game, event, inner.room, inner.origin);
        }
    }

    private void project(Minecraft game, RenderLevelStageEvent event) {
        float progress = Mth.clamp((game.level.getGameTime() - update + event.getPartialTick()) / Math.max(1, ViewSettings.rate()), 0, 1);
        ExteriorView view = null;
        boolean unchanged = true;
        for (var layer : layers) {
            if (layer.mesh == null) layer.mesh = new Landscape(layer.room, layer.landscape, layer.center);
            view = layer.view(event, view, progress);
            unchanged &= view.sameCamera(layer.projected);
            layer.projected = view;
        }
        var main = game.getMainRenderTarget();
        var mode = ViewSettings.MODE.get();
        double divisor = mode == ViewSettings.Mode.CLEAR ? 1 : 1 + ViewSettings.BLUR.get();
        if (mode == ViewSettings.Mode.PERFORMANCE) divisor = Math.max(2, divisor);
        int width = Math.max(1, (int) (main.width / divisor));
        int height = Math.max(1, (int) (main.height / divisor));
        boolean resize = target == null || target.width != width || target.height != height;
        long now = System.nanoTime();
        if (!resize && mode == ViewSettings.Mode.PERFORMANCE && now - lastDraw < 50_000_000L && unchanged) return;
        var projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        try {
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            if (resize) {
                if (target != null) target.destroyBuffers();
                target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
                target.setFilterMode(GL11.GL_LINEAR);
            }
            draw(game, event.getPartialTick());
            lastDraw = now;
        } finally {
            RenderSystem.setProjectionMatrix(projection, sorting);
            main.bindWrite(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1, 1, 1, 1);
        }
    }

    private static void backdrop(RenderLevelStageEvent event, TextureTarget scene) {
        var solid = RenderType.entitySolid(WHITE);
        int texture = RenderSystem.getShaderTexture(0);
        float fogStart = RenderSystem.getShaderFogStart();
        var pose = event.getPoseStack().last();
        Lighting.setupLevel(pose.pose());
        solid.setupRenderState();
        try {
            if (scene != null) RenderSystem.setShaderTexture(0, scene.getColorTextureId());
            RenderSystem.setShaderFogStart(Float.MAX_VALUE);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            var projection = RenderSystem.getProjectionMatrix().mul(RenderSystem.getModelViewMatrix(), new Matrix4f());
            float[] color = scene == null ? RenderSystem.getShaderFogColor() : RenderSystem.getShaderColor();
            var builder = Tesselator.getInstance().getBuilder();
            builder.begin(solid.mode(), solid.format());
            backdropQuad(builder, projection, pose, color);
            BufferUploader.drawWithShader(builder.end());
        } finally {
            solid.clearRenderState();
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.enableDepthTest();
        }
    }

    static void backdropQuad(VertexConsumer vertices, Matrix4f projection, PoseStack.Pose pose, float[] color) {
        float depth = Math.min(.99995f, projection.transformProject(new Vector3f(0, 0, -BACKDROP_DISTANCE)).z);
        var inverse = projection.invert(new Matrix4f());
        for (int corner = 0; corner < 4; corner++) {
            float horizontal = corner == 1 || corner == 2 ? CLIP_OVERSCAN : -CLIP_OVERSCAN;
            float vertical = corner >= 2 ? CLIP_OVERSCAN : -CLIP_OVERSCAN;
            var position = inverse.transformProject(new Vector3f(horizontal, vertical, depth));
            vertices.vertex(position.x, position.y, position.z).color(color[0], color[1], color[2], 1)
                .uv(horizontal * .5f + .5f, vertical * .5f + .5f).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(pose.normal(), 0, 1, 0).endVertex();
        }
    }

    private void draw(Minecraft game, float partial) {
        var outer = layers.get(layers.size() - 1);
        var view = outer.projected;
        var frame = outer.frame;
        int sky = frame.getInt("sky");
        float time = frame.getFloat("time");
        float rain = frame.getFloat("rain");
        float day = Mth.clamp(Mth.cos(time * Mth.TWO_PI) * 2 + .5f, .04f, 1f) * (1 - rain * .45f);
        if (frame.getBoolean("ceiling")) target.setClearColor(.19f, .05f, .04f, 1);
        else target.setClearColor((sky >> 16 & 255) / 255f * day, (sky >> 8 & 255) / 255f * day, (sky & 255) / 255f * day, 1);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (!frame.getBoolean("ceiling")) ExteriorSky.draw(view, time, rain, game.level.getGameTime() % 10000 + partial, sky, day);
        float light = .42f + .58f * day;
        // Voxy owns scratch depth in host units. Start the scaled scene with fresh
        // depth even when the destination is still warming up.
        if (ViewSettings.MODE.get() == ViewSettings.Mode.STATIC) lods.close();
        else lods.draw(outer.room.instance(), outer.landscape, view, target, light);
        target.bindWrite(true);
        RenderSystem.depthMask(true);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        // All layers use the same camera depth. Draw the outer sky and LODs once,
        // then let nearer room geometry occlude the layers beyond it.
        RenderSystem.setProjectionMatrix(view.distantProjection(), RenderSystem.getVertexSorting());
        for (int i = layers.size() - 1; i >= 0; i--) {
            var layer = layers.get(i);
            var projected = layer.projected;
            RenderSystem.setShaderColor(light, light, light, 1);
            layer.mesh.drawSurface(projected.terrain());
            layer.mesh.drawTerrain(projected.terrain());
            RenderSystem.setShaderColor(1, 1, 1, 1);
            layer.mesh.drawDeck(projected.deck());
            layer.actors.draw(projected.world(), projected.eye(), partial);
        }
    }

    private void edges(Minecraft game, RenderLevelStageEvent event, BoxKey room, BlockPos origin) {
        var pose = event.getPoseStack();
        int size = room.size();
        Vec3 eye = event.getCamera().getPosition().subtract(Vec3.atLowerCornerOf(origin));
        pose.pushPose();
        pose.translate(-eye.x, -eye.y, -eye.z);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        var builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        float[] dye = room.color().getTextureDiffuseColors();
        double distance = size * (.5 - Math.max(Math.abs(eye.x / size - .5), Math.max(Math.abs(eye.y / size - .5), Math.abs(eye.z / size - .5))));
        boolean highlight = distance < 1.1 || game.player.isHolding(MiniScaledRegistries.WAND.get())
            || game.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit && game.level.getBlockState(hit.getBlockPos()).is(MiniScaledRegistries.BARRIER.get());
        float alpha = highlight ? .5f : .21f;
        float width = .004f * size;
        for (float first : new float[]{0, size - width}) {
            for (float second : new float[]{0, size - width}) {
                LevelRenderer.addChainedFilledBoxVertices(pose, builder, 0, first, second, size, first + width, second + width, dye[0], dye[1], dye[2], alpha);
                LevelRenderer.addChainedFilledBoxVertices(pose, builder, first, 0, second, first + width, size, second + width, dye[0], dye[1], dye[2], alpha);
                LevelRenderer.addChainedFilledBoxVertices(pose, builder, first, second, 0, first + width, second + width, size, dye[0], dye[1], dye[2], alpha);
            }
        }
        BufferUploader.drawWithShader(builder.end());
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        pose.popPose();
    }
}
