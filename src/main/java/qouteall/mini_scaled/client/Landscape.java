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
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import qouteall.mini_scaled.BoxKey;
import qouteall.mini_scaled.BoxPreview;

final class Landscape implements AutoCloseable {
    private final VertexBuffer terrain;
    private final VertexBuffer surface;
    private final VertexBuffer deck;

    Landscape(BoxKey room, CompoundTag landscape, Vec3 center) {
        var key = new BoxKey(room.instance(), 32, room.color());
        var preview = BoxPreview.decode(key, landscape.getCompound("terrain"));
        var start = BlockPos.of(landscape.getLong("start"));
        terrain = blocks(preview, BlockPos.containing(center).subtract(start));
        deck = blocks(BoxPreview.decode(key, landscape.getCompound("deck")), new BlockPos(16, 16, 16));
        surface = ground(landscape.getIntArray("surface"), preview);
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

    private static VertexBuffer blocks(BoxPreview preview, BlockPos entrance) {
        if (preview == null) return null;
        var mesh = MiniatureModel.bake(preview, entrance);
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

    private static VertexBuffer ground(int[] cells, BoxPreview preview) {
        var builder = new BufferBuilder(32768);
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        // A 2x2 water sample can cover a solid shoreline or the entrance itself.
        // Inside the snapshot use only actual liquid cells, below the block lip.
        if (preview != null) {
            var blocks = preview.snapshots().get(preview.root());
            for (int z = 0; z < 32; z++) {
                for (int x = 0; x < 32; x++) {
                    for (int y = 31; y >= 0; y--) {
                        var state = blocks.at(x, y, z);
                        if (!state.liquid()) continue;
                        var above = blocks.at(x, y + 1, z);
                        if (above != null && above.liquid()) continue;
                        int color = 0xff000000 | state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
                        top(builder, x, y + state.getFluidState().getOwnHeight(), z, 1, color);
                    }
                }
            }
        }
        if (cells.length != 1024) return upload(builder);
        for (int index = 0; index < cells.length; index++) {
            if (cells[index] == 0) continue;
            int column = index % 32 * 2 - 16;
            int depth = index / 32 * 2 - 16;
            int top = cells[index] >> 16;
            if (insideSnapshot(column, top, depth)) continue;
            int rgb = MapColor.byId((cells[index] & 255) - 1).col;
            int color = 0xff000000 | rgb;
            top(builder, column, top, depth, 2, color);
            int side = 0xff000000 | (rgb & 0xfefefe) >> 1;
            if (index % 32 != 31 && cells[index + 1] != 0) {
                int adjacent = cells[index + 1] >> 16;
                groundVertex(builder, column + 2, top, depth, side);
                groundVertex(builder, column + 2, adjacent, depth, side);
                groundVertex(builder, column + 2, adjacent, depth + 2, side);
                groundVertex(builder, column + 2, top, depth + 2, side);
            }
            if (index < 992 && cells[index + 32] != 0) {
                int adjacent = cells[index + 32] >> 16;
                groundVertex(builder, column, top, depth + 2, side);
                groundVertex(builder, column, adjacent, depth + 2, side);
                groundVertex(builder, column + 2, adjacent, depth + 2, side);
                groundVertex(builder, column + 2, top, depth + 2, side);
            }
        }
        return upload(builder);
    }

    static boolean insideSnapshot(int x, int top, int z) {
        return x >= 0 && x < 32 && z >= 0 && z < 32 && top >= 0 && top <= 32;
    }

    private static void top(BufferBuilder builder, int x, float y, int z, int width, int color) {
        groundVertex(builder, x, y, z, color);
        groundVertex(builder, x, y, z + width, color);
        groundVertex(builder, x + width, y, z + width, color);
        groundVertex(builder, x + width, y, z, color);
    }

    private static void groundVertex(BufferBuilder builder, int x, float y, int z, int color) {
        builder.vertex(x, y, z).color(color).uv(.5f, .5f).overlayCoords(OverlayTexture.NO_OVERLAY)
            .uv2(LightTexture.FULL_BRIGHT).normal(0, 1, 0).endVertex();
    }

    void drawSurface(Matrix4f terrainView) {
        if (surface != null) {
            RenderSystem.disableCull();
            try {
                draw(surface, terrainView, RenderSystem.getProjectionMatrix(), GameRenderer.getPositionColorShader());
            } finally {
                RenderSystem.enableCull();
            }
        }
    }

    void drawTerrain(Matrix4f terrainView) {
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        draw(terrain, terrainView, RenderSystem.getProjectionMatrix(), GameRenderer.getPositionColorTexShader());
    }

    void drawDeck(Matrix4f deckView) {
        if (deck == null) return;
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        draw(deck, deckView, RenderSystem.getProjectionMatrix(), GameRenderer.getPositionColorTexShader());
    }

    void drawNear(ExteriorView view, RenderType cutout) {
        int texture = RenderSystem.getShaderTexture(0);
        float fog = RenderSystem.getShaderFogStart();
        cutout.setupRenderState();
        try {
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            RenderSystem.setShaderFogStart(Float.MAX_VALUE);
            var shader = RenderSystem.getShader();
            // The cutout state binds white for the color-only heightfield.
            draw(surface, view.terrain(), view.projection(), shader);
            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
            draw(terrain, view.terrain(), view.projection(), shader);
            draw(deck, view.deck(), view.projection(), shader);
        } finally {
            RenderSystem.setShaderFogStart(fog);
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
