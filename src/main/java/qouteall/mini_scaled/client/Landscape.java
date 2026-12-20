package qouteall.mini_scaled.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.material.MapColor;
import org.joml.Matrix4f;
import qouteall.mini_scaled.BoxKey;
import qouteall.mini_scaled.BoxPreview;

final class Landscape implements AutoCloseable {
    private final VertexBuffer terrain;
    private final VertexBuffer surface;
    private final VertexBuffer deck;

    Landscape(BoxKey room, CompoundTag landscape) {
        var key = new BoxKey(room.instance(), 32, room.color());
        terrain = blocks(key, landscape.getCompound("terrain"));
        deck = blocks(key, landscape.getCompound("deck"));
        surface = ground(landscape.getIntArray("surface"));
    }

    private static VertexBuffer upload(BufferBuilder builder) {
        var data = builder.endOrDiscardIfEmpty();
        if (data == null) return null;
        var buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(data);
        VertexBuffer.unbind();
        return buffer;
    }

    private static VertexBuffer blocks(BoxKey key, CompoundTag tag) {
        var preview = BoxPreview.decode(key, tag);
        if (preview == null) return null;
        var mesh = MiniatureModel.bake(preview);
        var builder = new BufferBuilder(65536);
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        for (var layer : mesh.layers().values()) {
            for (var quad : layer) {
                float shade = switch (quad.getDirection()) {
                    case UP -> 1;
                    case DOWN -> .52f;
                    case NORTH, SOUTH -> .84f;
                    case EAST, WEST -> .69f;
                };
                int[] vertices = quad.getVertices();
                for (int index = 0; index < vertices.length; index += vertices.length / 4) {
                    int color = vertices[index + 3];
                    builder.vertex(Float.intBitsToFloat(vertices[index]) * 32, Float.intBitsToFloat(vertices[index + 1]) * 32,
                            Float.intBitsToFloat(vertices[index + 2]) * 32)
                        .color((int) ((color & 255) * shade), (int) ((color >> 8 & 255) * shade), (int) ((color >> 16 & 255) * shade), color >>> 24)
                        .uv(Float.intBitsToFloat(vertices[index + 4]), Float.intBitsToFloat(vertices[index + 5]))
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                        .normal(quad.getDirection().getStepX(), quad.getDirection().getStepY(), quad.getDirection().getStepZ()).endVertex();
                }
            }
        }
        return upload(builder);
    }

    private static VertexBuffer ground(int[] cells) {
        if (cells.length != 1024) return null;
        var builder = new BufferBuilder(32768);
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int index = 0; index < cells.length; index++) {
            if (cells[index] == 0) continue;
            int column = index % 32 * 2 - 16;
            int depth = index / 32 * 2 - 16;
            int top = cells[index] >> 16;
            boolean liquid = (cells[index] & 256) != 0;
            if (!liquid && column >= 0 && column < 32 && depth >= 0 && depth < 32 && top >= 0 && top <= 32) continue;
            int rgb = MapColor.byId((cells[index] & 255) - 1).col;
            int color = 0xff000000 | rgb;
            builder.vertex(column, top, depth).color(color).endVertex();
            builder.vertex(column, top, depth + 2).color(color).endVertex();
            builder.vertex(column + 2, top, depth + 2).color(color).endVertex();
            builder.vertex(column + 2, top, depth).color(color).endVertex();
            int side = 0xff000000 | (rgb & 0xfefefe) >> 1;
            if (index % 32 != 31 && cells[index + 1] != 0) {
                int adjacent = cells[index + 1] >> 16;
                builder.vertex(column + 2, top, depth).color(side).endVertex();
                builder.vertex(column + 2, adjacent, depth).color(side).endVertex();
                builder.vertex(column + 2, adjacent, depth + 2).color(side).endVertex();
                builder.vertex(column + 2, top, depth + 2).color(side).endVertex();
            }
            if (index < 992 && cells[index + 32] != 0) {
                int adjacent = cells[index + 32] >> 16;
                builder.vertex(column, top, depth + 2).color(side).endVertex();
                builder.vertex(column, adjacent, depth + 2).color(side).endVertex();
                builder.vertex(column + 2, adjacent, depth + 2).color(side).endVertex();
                builder.vertex(column + 2, top, depth + 2).color(side).endVertex();
            }
        }
        return upload(builder);
    }

    void drawTerrain(Matrix4f terrainView) {
        if (surface != null) {
            RenderSystem.disableCull();
            try {
                draw(surface, terrainView, RenderSystem.getProjectionMatrix(), GameRenderer.getPositionColorShader());
            } finally {
                RenderSystem.enableCull();
            }
        }
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        draw(terrain, terrainView, RenderSystem.getProjectionMatrix(), GameRenderer.getPositionColorTexShader());
    }

    void drawDeck(Matrix4f deckView) {
        if (deck == null) return;
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        draw(deck, deckView, RenderSystem.getProjectionMatrix(), GameRenderer.getPositionColorTexShader());
    }

    void drawDepth(ExteriorView view, RenderType cutout) {
        int texture = RenderSystem.getShaderTexture(0);
        cutout.setupRenderState();
        try {
            RenderSystem.colorMask(false, false, false, false);
            RenderSystem.depthMask(true);
            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
            var shader = RenderSystem.getShader();
            draw(terrain, view.terrain(), view.projection(), shader);
            draw(deck, view.deck(), view.projection(), shader);
        } finally {
            RenderSystem.colorMask(true, true, true, true);
            cutout.clearRenderState();
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.enableDepthTest();
        }
    }

    private static void draw(VertexBuffer buffer, Matrix4f transform, Matrix4f projection, ShaderInstance shader) {
        if (buffer == null) return;
        buffer.bind();
        try {
            buffer.drawWithShader(transform, projection, shader);
        } finally {
            VertexBuffer.unbind();
        }
    }

    @Override
    public void close() {
        if (terrain != null) terrain.close();
        if (surface != null) surface.close();
        if (deck != null) deck.close();
    }
}
