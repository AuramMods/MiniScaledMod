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
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import qouteall.mini_scaled.BoxKey;
import qouteall.mini_scaled.MiniScaledRegistries;
import qouteall.mini_scaled.ScaleBoxGeneration;
import qouteall.mini_scaled.ViewSettings;

final class ExteriorRenderer {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final float CLIP_OVERSCAN = 1.01f;
    private final SceneActors actors = new SceneActors();
    private TextureTarget target;
    private BoxKey room;
    private BlockPos origin;
    private CompoundTag frame;
    private CompoundTag landscape;
    private Landscape mesh;
    private Vec3 before;
    private Vec3 center;
    private Quaternionf previous;
    private Quaternionf rotation;
    private long update;
    private long lastDraw;

    void receive(BoxKey key, CompoundTag tag) {
        var game = Minecraft.getInstance();
        if (game.level == null) return;
        if (!key.equals(room)) close();
        room = key;
        origin = BlockPos.of(tag.getLong("origin"));
        frame = tag;
        var next = SceneActors.position(tag);
        before = center == null || center.distanceToSqr(next) > 256 ? next : center;
        center = next;
        var orientation = new Quaternionf(tag.getFloat("qx"), tag.getFloat("qy"), tag.getFloat("qz"), tag.getFloat("qw"));
        previous = rotation == null ? orientation : rotation;
        rotation = orientation;
        update = game.level.getGameTime();
        actors.receive(tag, ViewSettings.rate());
        if (tag.contains("landscape")) {
            landscape = tag.getCompound("landscape");
            if (mesh != null) mesh.close();
            mesh = null;
        }
    }

    void reload() {
        if (mesh != null) mesh.close();
        if (target != null) target.destroyBuffers();
        mesh = null;
        target = null;
    }

    void close() {
        if (room == null) return;
        reload();
        room = null;
        center = null;
        frame = null;
        landscape = null;
        rotation = null;
        actors.clear();
    }

    static Vec3 eyeOffset(BlockPos origin, int size, Vec3 eye) {
        return eye.subtract(Vec3.atLowerCornerOf(origin)).scale(1.0 / size).subtract(.5, .5, .5);
    }

    void render(RenderLevelStageEvent event) {
        var game = Minecraft.getInstance();
        boolean inside = room != null && ScaleBoxGeneration.contains(origin, room.size(), game.player.blockPosition());
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            boolean ready = inside && landscape != null;
            if (ready) project(game, event);
            backdrop(event, ready ? target : null, inside ? room.size() : 32);
        } else if (inside && event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            edges(game, event);
        }
    }

    private void project(Minecraft game, RenderLevelStageEvent event) {
        if (mesh == null) mesh = new Landscape(room, landscape);
        var main = game.getMainRenderTarget();
        var mode = ViewSettings.MODE.get();
        double divisor = mode == ViewSettings.Mode.CLEAR ? 1 : 1 + ViewSettings.BLUR.get();
        if (mode == ViewSettings.Mode.PERFORMANCE) divisor = Math.max(2, divisor);
        int width = Math.max(1, (int) (main.width / divisor));
        int height = Math.max(1, (int) (main.height / divisor));
        boolean resize = target == null || target.width != width || target.height != height;
        long now = System.nanoTime();
        if (!resize && mode == ViewSettings.Mode.PERFORMANCE && now - lastDraw < 50_000_000L) return;
        try {
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            if (resize) {
                if (target != null) target.destroyBuffers();
                target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
                target.setFilterMode(GL11.GL_LINEAR);
            }
            draw(game, event);
            lastDraw = now;
        } finally {
            main.bindWrite(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1, 1, 1, 1);
        }
    }

    private static void backdrop(RenderLevelStageEvent event, TextureTarget scene, int size) {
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
            backdropQuad(builder, projection, pose, size, color);
            BufferUploader.drawWithShader(builder.end());
        } finally {
            solid.clearRenderState();
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.enableDepthTest();
        }
    }

    static void backdropQuad(VertexConsumer vertices, Matrix4f projection, PoseStack.Pose pose, int size, float[] color) {
        float behindRoom = size * 2 + 4;
        float depth = projection.transformProject(new Vector3f(0, 0, -behindRoom)).z;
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

    private void draw(Minecraft game, RenderLevelStageEvent event) {
        float partial = event.getPartialTick();
        float progress = Mth.clamp((game.level.getGameTime() - update + partial) / Math.max(1, ViewSettings.rate()), 0, 1);
        Vec3 interpolated = before.lerp(center, progress);
        var orientation = previous.slerp(rotation, progress, new Quaternionf());
        Vec3 local = eyeOffset(origin, room.size(), event.getCamera().getPosition());
        var vector = orientation.transform(local.toVector3f());
        Vec3 eye = interpolated.add(vector.x, vector.y, vector.z);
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
        var pose = event.getPoseStack();
        pose.pushPose();
        try {
            pose.mulPose(orientation.conjugate());
            if (!frame.getBoolean("ceiling")) sky(pose, time, rain, game.level.getGameTime() + partial);
            Vec3 relative = Vec3.atLowerCornerOf(BlockPos.of(landscape.getLong("start"))).subtract(eye);
            pose.pushPose();
            pose.translate(relative.x, relative.y, relative.z);
            float light = .42f + .58f * day;
            RenderSystem.setShaderColor(light, light, light, 1);
            mesh.draw(pose, event.getProjectionMatrix(), false);
            pose.popPose();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            actors.draw(pose, eye, partial);
        } finally {
            pose.popPose();
        }
        if (landscape.contains("deck")) {
            pose.pushPose();
            pose.translate(-16.5 - local.x, -16.5 - local.y, -16.5 - local.z);
            mesh.draw(pose, event.getProjectionMatrix(), true);
            pose.popPose();
        }
    }

    private void sky(PoseStack pose, float time, float rain, float clock) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        var builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-90));
        pose.mulPose(Axis.XP.rotation(time * Mth.TWO_PI));
        for (int side : new int[]{-1, 1}) {
            int color = side == 1 ? 0xffffedbd : 0xffdae6fc;
            var matrix = pose.last().pose();
            builder.vertex(matrix, -5, 48 * side, -5).color(color).endVertex();
            builder.vertex(matrix, -5, 48 * side, 5).color(color).endVertex();
            builder.vertex(matrix, 5, 48 * side, 5).color(color).endVertex();
            builder.vertex(matrix, 5, 48 * side, -5).color(color).endVertex();
        }
        pose.popPose();
        if (rain > 0) {
            var matrix = pose.last().pose();
            for (int index = 0; index < 192; index++) {
                float column = index * 37 % 113 / 7f - 8;
                float depth = index * 89 % 127 / 8f - 8;
                float row = 6 - (index * 7 + clock * .65f) % 12;
                int color = (int) (100 * rain) << 24 | 0xc2d9ff;
                builder.vertex(matrix, column, row, depth).color(color).endVertex();
                builder.vertex(matrix, column + .025f, row, depth + .025f).color(color).endVertex();
                builder.vertex(matrix, column + .025f, row - .5f, depth + .025f).color(color).endVertex();
                builder.vertex(matrix, column, row - .5f, depth).color(color).endVertex();
            }
        }
        BufferUploader.drawWithShader(builder.end());
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
    }

    private void edges(Minecraft game, RenderLevelStageEvent event) {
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
