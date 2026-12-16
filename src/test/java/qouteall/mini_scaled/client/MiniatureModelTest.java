package qouteall.mini_scaled.client;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import qouteall.mini_scaled.BoxSnapshot;
import qouteall.mini_scaled.BoxSnapshotTest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MiniatureModelTest {
    @BeforeAll
    static void registries() {
        BoxSnapshotTest.registries();
    }

    @Test
    void twoCubesCullSharedFacesAndKeepSeparateLayers() {
        BlockGetter world = mock(BlockGetter.class);
        when(world.getBlockState(any())).thenAnswer(call -> {
            BlockPos pos = call.getArgument(0);
            if (pos.equals(BlockPos.ZERO)) return Blocks.STONE.defaultBlockState();
            if (pos.equals(BlockPos.ZERO.east())) return Blocks.OAK_PLANKS.defaultBlockState();
            return Blocks.AIR.defaultBlockState();
        });
        var snapshot = BoxSnapshot.capture(world, BlockPos.ZERO, 8, null);
        var mesh = MiniatureModel.bake(snapshot, state -> CUBE, null);
        assertEquals(10, mesh.count());
        assertEquals(5, mesh.layers().get(RenderType.solid()).size());
        var second = mesh.layers().get(RenderType.cutout());
        assertEquals(5, second.size());
        assertTrue(second.stream().noneMatch(quad -> quad.getDirection() == Direction.WEST));
        assertEquals(0.125f, Float.intBitsToFloat(second.get(0).getVertices()[0]));
    }

    @Test
    void unsupportedModelDoesNotDiscardOtherBlocks() {
        BlockGetter world = mock(BlockGetter.class);
        when(world.getBlockState(any())).thenAnswer(call -> {
            BlockPos pos = call.getArgument(0);
            if (pos.equals(BlockPos.ZERO)) return Blocks.STONE.defaultBlockState();
            if (pos.equals(BlockPos.ZERO.east(2))) return Blocks.OAK_PLANKS.defaultBlockState();
            return Blocks.AIR.defaultBlockState();
        });
        var mesh = MiniatureModel.bake(BoxSnapshot.capture(world, BlockPos.ZERO, 4, null), state -> {
            if (state.is(Blocks.OAK_PLANKS)) throw new IllegalArgumentException("Missing model data");
            return CUBE;
        }, null);
        assertEquals(6, mesh.count());
    }

    @Test
    void cabinRoofEditKeepsTheSame402ExposedFaces() {
        String[] floors = {
            "######## ######## ######## ######## ######## ######## ######## ########",
            "........ .######. .######. .######. .######. .######. ........ #.....##",
            "........ .######. .######. .######. .######. .######. ........ ........",
            "........ .######. .######. .######. .######. .######. ........ ........",
            "R......R R######R R######R R######R R######R R######R R......R ........",
            ".R....R. .#####R. .R####R. .R####R. .R####R. .R####R. .R....R. ........",
            "..R..R.. .#R##R.. ..R##R.. ..R##R.. ..R##R.. ..R##R.. ..R..R.. ........",
            "...RR... .#.RR... ...RR... ...RR... ...RR... ...RR... ...RR... ........"
        };
        assertEquals(275, String.join("", floors).chars().filter(cell -> cell == '#' || cell == 'R').count());
        BlockGetter world = mock(BlockGetter.class);
        BlockPos origin = new BlockPos(32, 64, 0);
        BlockState[] roof = {Blocks.RED_CONCRETE.defaultBlockState()};
        when(world.getBlockState(any())).thenAnswer(call -> {
            BlockPos pos = call.<BlockPos>getArgument(0).subtract(origin);
            return switch (floors[pos.getY()].charAt(pos.getZ() * 9 + pos.getX())) {
                case 'R' -> roof[0];
                case '#' -> Blocks.STONE.defaultBlockState();
                default -> Blocks.AIR.defaultBlockState();
            };
        });
        var before = BoxSnapshot.capture(world, origin, 8, null);
        roof[0] = Blocks.BLUE_CONCRETE.defaultBlockState();
        var after = BoxSnapshot.capture(world, origin, 8, before);
        assertTrue(before.at(0, 4, 0).is(Blocks.RED_CONCRETE));
        assertTrue(after.at(0, 4, 0).is(Blocks.BLUE_CONCRETE));
        for (var snapshot : List.of(before, after)) {
            var decoded = BoxSnapshot.decode(8, snapshot.encode(true), true);
            var mesh = MiniatureModel.bake(decoded, state -> CUBE, null);
            assertEquals(402, mesh.count());
            for (var quad : mesh.layers().get(RenderType.cutout())) {
                assertEquals(snapshot.at(0, 4, 0).is(Blocks.RED_CONCRETE) ? 1 : 2, quad.getVertices()[4]);
            }
        }
    }

    private static final BakedModel CUBE = new BakedModelWrapper<BakedModel>(null) {
        @Override
        public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
            return ChunkRenderTypeSet.of(state.is(Blocks.STONE) ? RenderType.solid() : RenderType.cutout());
        }

        @Override
        public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random, ModelData data, RenderType layer) {
            if (face == null) return List.of();
            int[] vertices = new int[32];
            vertices[4] = state.is(Blocks.RED_CONCRETE) ? 1 : 2;
            return List.of(new BakedQuad(vertices, -1, face, null, true));
        }
    };
}
