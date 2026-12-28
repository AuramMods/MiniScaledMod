package qouteall.mini_scaled.client;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.Cache;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import qouteall.mini_scaled.BoxKey;
import qouteall.mini_scaled.BoxPreview;
import qouteall.mini_scaled.BoxSnapshot;
import qouteall.mini_scaled.BoxVariant;
import qouteall.mini_scaled.MiniScaledModInitializer;
import qouteall.mini_scaled.MiniScaledRegistries;
import qouteall.mini_scaled.block.ScaleBoxPlaceholderBlock;
import qouteall.mini_scaled.block.ScaleBoxPlaceholderBlockEntity;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

@Mod.EventBusSubscriber(modid = MiniScaledModInitializer.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MiniatureModel extends BakedModelWrapper<BakedModel> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Direction[] FACES = Direction.values();
    private static final int QUAD_LIMIT = 32768;
    private record Version(BoxKey key, java.util.UUID revision) {}
    private record Geometry(Mesh mesh, BakedModel item) {}
    private final Cache<Version, Geometry> meshes = CacheBuilder.newBuilder().concurrencyLevel(1)
        .maximumWeight(QUAD_LIMIT * 4).weigher((Version version, Geometry geometry) -> Math.max(128, geometry.mesh.count()))
        .recordStats().build();

    private MiniatureModel(BakedModel original) {
        super(original);
    }

    @SubscribeEvent
    public static void models(ModelEvent.ModifyBakingResult event) {
        var location = new ModelResourceLocation(MiniScaledRegistries.HOST.getId(), "");
        var models = event.getModels();
        var host = new MiniatureModel(models.get(location));
        models.put(location, host);
        models.computeIfPresent(new ModelResourceLocation(MiniScaledRegistries.LEGACY_ENTRANCE.getId(), "inventory"),
            (key, model) -> new MiniatureItem(model, host::item));
        for (var variant : BoxVariant.ALL) {
            var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(MiniScaledModInitializer.ID, variant.itemId());
            models.computeIfPresent(new ModelResourceLocation(id, "inventory"), (key, model) -> new MiniatureItem(model, host::item));
        }
    }

    @SubscribeEvent
    public static void reload(ModelEvent.BakingCompleted event) {
        Minecraft.getInstance().execute(SceneClient::reload);
    }

    @SubscribeEvent
    public static void blockColors(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tint) -> {
            if (level == null && pos == null && tint == 0) return SceneClient.takeHeldShellTint();
            return level != null && pos != null && level.getBlockEntity(pos) instanceof ScaleBoxPlaceholderBlockEntity host
                && host.key() != null ? host.key().color().getFireworkColor() : -1;
        }, MiniScaledRegistries.HOST.get());
    }

    @SubscribeEvent
    public static void itemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tint) -> ScaleBoxEntranceItem.variant(stack).color().getFireworkColor(), MiniScaledRegistries.LEGACY_ENTRANCE.get());
        for (BoxVariant variant : BoxVariant.ALL) {
            event.register((stack, tint) -> tint == 0 ? variant.color().getFireworkColor() : -1, MiniScaledRegistries.entrance(variant));
        }
    }

    record Mesh(Map<RenderType, List<BakedQuad>> layers, ChunkRenderTypeSet types, int count) {
        private static final Mesh EMPTY = new Mesh(Map.of(), ChunkRenderTypeSet.none(), 0);
    }

    private Geometry geometry(BoxPreview preview) {
        var version = new Version(preview.root(), preview.revision());
        try {
            return meshes.get(version, () -> {
                var raw = bake(preview, null);
                var layers = new HashMap<>(raw.layers());
                var translucent = new ArrayList<>(layers.getOrDefault(RenderType.translucent(), List.of()));
                var shell = originalModel.getQuads(MiniScaledRegistries.HOST.get().defaultBlockState(), null,
                    RandomSource.create(42), ModelData.EMPTY, RenderType.translucent());
                translucent.addAll(shell);
                layers.put(RenderType.translucent(), List.copyOf(translucent));
                var mesh = new Mesh(Map.copyOf(layers), ChunkRenderTypeSet.of(layers.keySet()), raw.count() + shell.size());
                return new Geometry(mesh, MiniatureItem.volume(originalModel, mesh));
            });
        } catch (java.util.concurrent.ExecutionException failure) {
            throw new IllegalStateException(failure.getCause());
        }
    }

    private BakedModel item(BoxPreview preview) {
        return geometry(preview).item;
    }

    private Mesh mesh(ModelData data) {
        var preview = data.get(ScaleBoxPlaceholderBlockEntity.PREVIEW);
        return preview == null ? Mesh.EMPTY : geometry(preview).mesh;
    }

    long rebuilds() {
        return meshes.stats().loadCount();
    }

    void clear() {
        meshes.invalidateAll();
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        Mesh mesh = mesh(data);
        return mesh.count() == 0 ? super.getRenderTypes(state, random, data) : mesh.types();
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random, ModelData data, RenderType layer) {
        Mesh mesh = mesh(data);
        if (mesh.count() == 0) return super.getQuads(state, face, random, data, layer);
        if (face != null) return List.of();
        if (layer == null) return mesh.layers().values().stream().flatMap(List::stream).toList();
        return mesh.layers().getOrDefault(layer, List.of());
    }

    static Mesh bake(BoxPreview preview, BlockPos entrance) {
        Minecraft game = Minecraft.getInstance();
        return bake(preview, game.getBlockRenderer()::getBlockModel, game.getBlockColors(), entrance);
    }

    static Mesh bake(BoxPreview preview, Function<BlockState, BakedModel> models, BlockColors colors) {
        return bake(preview, models, colors, null);
    }

    static Mesh bake(BoxPreview preview, Function<BlockState, BakedModel> models, BlockColors colors, BlockPos entrance) {
        MeshBuilder builder = new MeshBuilder(preview, models, colors);
        BoxSnapshot root = preview.snapshots().get(preview.root());
        var transform = new MiniatureTransform(root.size());
        if (!builder.render(root, transform, 1)) {
            if (entrance == null) return Mesh.EMPTY;
            builder.nearby(root, transform, entrance);
        }
        return builder.finish();
    }

    private static final class MeshBuilder {
        private final BoxPreview preview;
        private final Function<BlockState, BakedModel> models;
        private final BlockColors colors;
        private final Set<BlockState> unsupported = new HashSet<>();
        private final Map<RenderType, List<BakedQuad>> layers = new HashMap<>();
        private final RandomSource random = RandomSource.create(0);
        private int remainingCells = 262144;
        private int count;

        private MeshBuilder(BoxPreview preview, Function<BlockState, BakedModel> models, BlockColors colors) {
            this.preview = preview;
            this.models = models;
            this.colors = colors;
        }

        private boolean render(BoxSnapshot snapshot, MiniatureTransform transform, int level) {
            int size = snapshot.size();
            int volume = size * size * size;
            if (volume > remainingCells) return true;
            remainingCells -= volume;
            for (int row = 0; row < size; row++) {
                for (int depth = 0; depth < size; depth++) {
                    for (int column = 0; column < size; column++) {
                        BlockState state = snapshot.at(column, row, depth);
                        if (state.getBlock() instanceof ScaleBoxPlaceholderBlock) {
                            BoxKey key = snapshot.entrance(column, row, depth);
                            BoxSnapshot child = key == null ? null : preview.snapshots().get(key);
                            if (child != null && level < BoxPreview.LEVELS) {
                                int before = count;
                                if (!render(child, transform.nested(column, row, depth, child.size()), level + 1)) return false;
                                if (count != before) continue;
                            }
                            // Missing or recursive child: bake the shell model explicitly,
                            // even though the physical room barrier is invisible in-world.
                            state = MiniScaledRegistries.BARRIER.get().defaultBlockState();
                        } else if (state.getRenderShape() != RenderShape.MODEL) continue;
                        if (!renderBlock(snapshot, transform, state, column, row, depth)) return false;
                    }
                }
            }
            return true;
        }

        // An exterior has no enclosing shell to hide a missing mesh. On overflow,
        // spend the same budget nearest the entrance, without expanding sibling boxes.
        private void nearby(BoxSnapshot root, MiniatureTransform transform, BlockPos entrance) {
            layers.clear();
            count = 0;
            int radius = root.size() - 1;
            for (var pos : BlockPos.withinManhattan(entrance, radius, radius, radius)) {
                var state = root.at(pos.getX(), pos.getY(), pos.getZ());
                if (state == null || state.getRenderShape() != RenderShape.MODEL) continue;
                if (state.getBlock() instanceof ScaleBoxPlaceholderBlock) state = MiniScaledRegistries.BARRIER.get().defaultBlockState();
                if (!renderBlock(root, transform, state, pos.getX(), pos.getY(), pos.getZ())) break;
            }
        }

        private boolean renderBlock(BoxSnapshot snapshot, MiniatureTransform transform, BlockState state, int column, int row, int depth) {
            if (unsupported.contains(state)) return true;
            try {
                return add(snapshot, transform, state, column, row, depth);
            } catch (RuntimeException incompatible) {
                unsupported.add(state);
                LOGGER.warn("Skipping miniature model for {} without world data", state, incompatible);
                return true;
            }
        }

        private boolean add(BoxSnapshot snapshot, MiniatureTransform transform, BlockState state, int column, int row, int depth) {
            BakedModel model = models.apply(state);
            long seed = state.getSeed(new BlockPos(column, row, depth));
            random.setSeed(seed);
            for (RenderType layer : model.getRenderTypes(state, random, ModelData.EMPTY)) {
                for (int side = 0; side <= FACES.length; side++) {
                    Direction face = side == FACES.length ? null : FACES[side];
                    if (face != null) {
                        BlockState neighbor = snapshot.at(column + face.getStepX(), row + face.getStepY(), depth + face.getStepZ());
                        if (neighbor != null && (state.skipRendering(neighbor, face)
                            || neighbor.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO))) continue;
                    }
                    random.setSeed(seed);
                    for (BakedQuad quad : model.getQuads(state, face, random, ModelData.EMPTY, layer)) {
                        if (count == QUAD_LIMIT) return false;
                        int tint = quad.isTinted() ? colors.getColor(state, null, null, quad.getTintIndex()) : -1;
                        int[] vertices = transform.transform(quad.getVertices(), column, row, depth, tint);
                        layers.computeIfAbsent(layer, ignored -> new ArrayList<>()).add(
                            new BakedQuad(vertices, -1, quad.getDirection(), quad.getSprite(), quad.isShade(), false));
                        count++;
                    }
                }
            }
            return true;
        }

        private Mesh finish() {
            layers.replaceAll((layer, quads) -> List.copyOf(quads));
            return new Mesh(Map.copyOf(layers), ChunkRenderTypeSet.of(layers.keySet()), count);
        }
    }
}
