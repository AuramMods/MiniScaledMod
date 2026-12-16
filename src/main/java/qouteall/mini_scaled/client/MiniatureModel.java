package qouteall.mini_scaled.client;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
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
import qouteall.mini_scaled.BoxSnapshot;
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
    private final LoadingCache<BoxSnapshot, Mesh> meshes = CacheBuilder.newBuilder().weakKeys().concurrencyLevel(1)
        .maximumWeight(QUAD_LIMIT * 2).weigher((BoxSnapshot snapshot, Mesh mesh) -> Math.max(1, mesh.count()))
        .build(CacheLoader.from(MiniatureModel::bake));

    private MiniatureModel(BakedModel original) {
        super(original);
    }

    @SubscribeEvent
    public static void models(ModelEvent.ModifyBakingResult event) {
        var location = new ModelResourceLocation(MiniScaledRegistries.HOST.getId(), "");
        event.getModels().computeIfPresent(location, (key, model) -> new MiniatureModel(model));
    }

    @SubscribeEvent
    public static void itemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tint) -> ScaleBoxEntranceItem.color(stack).getFireworkColor(), MiniScaledRegistries.ENTRANCE.get());
    }

    record Mesh(Map<RenderType, List<BakedQuad>> layers, ChunkRenderTypeSet types, int count) {
        private static final Mesh EMPTY = new Mesh(Map.of(), ChunkRenderTypeSet.none(), 0);
    }

    private Mesh mesh(ModelData data) {
        BoxSnapshot snapshot = data.get(ScaleBoxPlaceholderBlockEntity.PREVIEW);
        return snapshot == null ? Mesh.EMPTY : meshes.getUnchecked(snapshot);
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

    private static Mesh bake(BoxSnapshot snapshot) {
        Minecraft game = Minecraft.getInstance();
        return bake(snapshot, game.getBlockRenderer()::getBlockModel, game.getBlockColors());
    }

    static Mesh bake(BoxSnapshot snapshot, Function<BlockState, BakedModel> models, BlockColors colors) {
        MeshBuilder builder = new MeshBuilder(snapshot, colors);
        Set<BlockState> unsupported = new HashSet<>();
        for (int row = 0; row < snapshot.size(); row++) {
            for (int depth = 0; depth < snapshot.size(); depth++) {
                for (int column = 0; column < snapshot.size(); column++) {
                    BlockState state = snapshot.at(column, row, depth);
                    if (state.getRenderShape() != RenderShape.MODEL || state.getBlock() instanceof ScaleBoxPlaceholderBlock) continue;
                    if (unsupported.contains(state)) continue;
                    try {
                        if (!builder.add(models.apply(state), state, column, row, depth)) return Mesh.EMPTY;
                    } catch (RuntimeException incompatible) {
                        unsupported.add(state);
                        LOGGER.warn("Skipping miniature model for {} without world data", state, incompatible);
                    }
                }
            }
        }
        return builder.finish();
    }

    private static final class MeshBuilder {
        private final BoxSnapshot snapshot;
        private final BlockColors colors;
        private final MiniatureTransform transform;
        private final Map<RenderType, List<BakedQuad>> layers = new HashMap<>();
        private final RandomSource random = RandomSource.create(0);
        private int count;

        private MeshBuilder(BoxSnapshot snapshot, BlockColors colors) {
            this.snapshot = snapshot;
            this.colors = colors;
            this.transform = new MiniatureTransform(snapshot.size());
        }

        private boolean add(BakedModel model, BlockState state, int column, int row, int depth) {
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
