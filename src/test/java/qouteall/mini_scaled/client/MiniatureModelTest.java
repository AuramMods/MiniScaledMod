package qouteall.mini_scaled.client;

import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.item.ItemColors;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.event.TickEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import qouteall.mini_scaled.BoxKey;
import qouteall.mini_scaled.BoxPreview;
import qouteall.mini_scaled.BoxSnapshot;
import qouteall.mini_scaled.BoxSnapshotTest;
import qouteall.mini_scaled.MiniScaledRegistries;
import qouteall.mini_scaled.ScaleBoxRecord;
import qouteall.mini_scaled.block.ScaleBoxPlaceholderBlockEntity;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MiniatureModelTest {
    @BeforeAll
    static void registries() {
        BoxSnapshotTest.registries();
    }

    private static BoxPreview single(BoxSnapshot snapshot) {
        var key = new BoxKey(UUID.randomUUID(), snapshot.size(), DyeColor.WHITE);
        return new BoxPreview(key, Map.of(key, snapshot));
    }

    private static void renderHand(InteractionHand hand, ItemStack stack) {
        SceneClient.renderHand(new RenderHandEvent(hand, null, null, 0, 0, 0, 0, 0, stack));
    }

    @Test
    void heldBlockShellMatchesTheRenderedStackWithoutRecoloringPlacedBoxes() {
        var blocks = new BlockColors();
        var items = new ItemColors();
        MiniatureModel.blockColors(new RegisterColorHandlersEvent.Block(blocks));
        MiniatureModel.itemColors(new RegisterColorHandlersEvent.Item(items, blocks));
        var state = MiniScaledRegistries.HOST.get().defaultBlockState();
        var level = mock(BlockAndTintGetter.class);
        var host = new ScaleBoxPlaceholderBlockEntity(BlockPos.ZERO, state);
        host.load(legacyRoom(1, 8, DyeColor.GREEN));
        when(level.getBlockEntity(BlockPos.ZERO)).thenReturn(host);

        var red = ScaleBoxEntranceItem.create(8, DyeColor.RED);
        renderHand(InteractionHand.MAIN_HAND, red);
        assertEquals(DyeColor.GREEN.getFireworkColor(), blocks.getColor(state, level, BlockPos.ZERO, 0));
        assertEquals(items.getColor(red, 0), blocks.getColor(state, null, null, 0));
        assertEquals(-1, blocks.getColor(state, null, null, 0));

        var legacy = new ItemStack(MiniScaledRegistries.LEGACY_ENTRANCE.get());
        legacy.setTag(legacyRoom(2, 16, DyeColor.BLUE));
        renderHand(InteractionHand.OFF_HAND, legacy);
        assertEquals(items.getColor(legacy, 0), blocks.getColor(state, null, null, 0));

        renderHand(InteractionHand.MAIN_HAND, red);
        renderHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        assertEquals(-1, blocks.getColor(state, null, null, 0));
        renderHand(InteractionHand.MAIN_HAND, red);
        SceneClient.endFrame(new TickEvent.RenderTickEvent(TickEvent.Phase.END, 0));
        assertEquals(-1, blocks.getColor(state, null, null, 0));
    }

    @Test
    void parallaxAndCloseUpRespectScaleAndZoom() {
        var origin = new BlockPos(-28_672_000, 64, 20_480);
        for (int size : List.of(4, 8, 16, 32)) {
            var center = Vec3.atLowerCornerOf(origin).add(size / 2., size / 2., size / 2.);
            assertEquals(Vec3.ZERO, ExteriorRenderer.eyeOffset(origin, size, center));
            var offset = ExteriorRenderer.eyeOffset(origin, size, center.add(size / 2., 0, 0));
            assertEquals(new Vec3(.5, 0, 0), offset);
        }
        assertTrue(SceneClient.eligible(2, false, false));
        assertFalse(SceneClient.eligible(2.2, false, false));
        assertTrue(SceneClient.eligible(2.2, false, true));
        assertTrue(SceneClient.eligible(48, true, false));
        assertFalse(SceneClient.eligible(48, false, true));
        assertFalse(SceneClient.eligible(65, true, true));
    }

    private static CompoundTag legacyRoom(int id, int size, DyeColor color) {
        var entry = new CompoundTag();
        entry.putInt("id", id);
        entry.putUUID("ownerId", UUID.randomUUID());
        entry.putInt("size", size);
        entry.putString("color", color.getName());
        return entry;
    }

    @Test
    void nestedBuildSurvivesReloadAndUpdatesWithoutRecapturingParent() {
        var parent = legacyRoom(1, 4, DyeColor.WHITE);
        var child = legacyRoom(2, 16, DyeColor.CYAN);
        var outer = BoxKey.read(parent);
        var inner = BoxKey.read(child);
        var boxes = new ListTag();
        boxes.add(parent);
        boxes.add(child);
        var data = new CompoundTag();
        data.put("boxes", boxes);
        var record = ScaleBoxRecord.load(data);
        var world = new BoxSnapshotTest.BlocksView();
        var hostPos = record.find(outer).origin().offset(1, 2, 3);
        var blockPos = record.find(inner).origin().offset(5, 6, 7);
        var state = MiniScaledRegistries.HOST.get().defaultBlockState();
        var host = new ScaleBoxPlaceholderBlockEntity(hostPos, state);
        host.load(child);
        assertTrue(host.isLegacy());
        world.states.put(hostPos, state);
        world.entities.put(hostPos, host);
        world.states.put(blockPos, Blocks.STONE.defaultBlockState());
        record.refresh(world, outer);
        record.refresh(world, inner);
        var revision = record.preview(outer).revision();
        record = ScaleBoxRecord.load(record.save(new CompoundTag()));
        var original = record.preview(outer);
        assertSame(original, record.preview(outer));
        var wire = BoxPreview.decode(outer, original.encode());
        assertEquals(revision, wire.revision());
        assertEquals(2, wire.snapshots().size());
        var mesh = MiniatureModel.bake(wire, block -> CUBE, null);
        assertEquals(6, mesh.count());
        int[] vertices = mesh.layers().get(RenderType.solid()).get(0).getVertices();
        assertEquals((1 + 5 / 16f) / 4, Float.intBitsToFloat(vertices[0]));
        assertEquals((2 + 6 / 16f) / 4, Float.intBitsToFloat(vertices[1]));
        assertEquals((3 + 7 / 16f) / 4, Float.intBitsToFloat(vertices[2]));
        world.states.put(blockPos, Blocks.OAK_PLANKS.defaultBlockState());
        record.refresh(world, inner);
        var edited = record.preview(outer);
        assertNotEquals(revision, edited.revision());
        assertNotEquals(original, edited);
        assertSame(original.snapshots().get(outer), edited.snapshots().get(outer));
        assertEquals(6, MiniatureModel.bake(BoxPreview.decode(outer, edited.encode()), block -> CUBE, null)
            .layers().get(RenderType.cutout()).size());

        host.load(outer.save());
        record.refresh(world, outer);
        assertEquals(outer, record.find(outer).snapshot().entrance(1, 2, 3));
        assertEquals(inner, original.snapshots().get(outer).entrance(1, 2, 3));
        world.states.put(record.find(outer).origin(), Blocks.STONE.defaultBlockState());
        record.refresh(world, outer);
        var recursive = BoxPreview.decode(outer, record.preview(outer).encode());
        assertEquals(1, recursive.snapshots().size());
        var repeated = MiniatureModel.bake(recursive, block -> {
            assertFalse(block.is(MiniScaledRegistries.HOST.get()));
            return CUBE;
        }, null);
        assertEquals(6 * BoxPreview.LEVELS, repeated.layers().get(RenderType.solid()).size());
        assertEquals(6, repeated.layers().get(RenderType.cutout()).size());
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
        var mesh = MiniatureModel.bake(single(snapshot), state -> CUBE, null);
        assertEquals(10, mesh.count());
        assertEquals(5, mesh.layers().get(RenderType.solid()).size());
        var second = mesh.layers().get(RenderType.cutout());
        assertEquals(5, second.size());
        assertTrue(second.stream().noneMatch(quad -> quad.getDirection() == Direction.WEST));
        assertEquals(0.125f, Float.intBitsToFloat(second.get(0).getVertices()[0]));
    }

    @Test
    void denseExteriorKeepsTheWallBesideEitherEntranceWhileInwardPreviewsUseTheirShell() {
        var world = new BoxSnapshotTest.BlocksView();
        var low = new BlockPos(1, 1, 1);
        var high = new BlockPos(30, 30, 30);
        world.states.put(low.east(), Blocks.STONE.defaultBlockState());
        world.states.put(high.west(), Blocks.STONE.defaultBlockState());
        // Six floors of nine irrigated plots. Four double-sided crop planes
        // per plant produce 34,560 uncullable quads between the two walls.
        for (int y = 4; y <= 24; y += 4) {
            for (int x = 0; x < 27; x++) {
                for (int z = 0; z < 27; z++) {
                    if (x % 9 == 4 && z % 9 == 4) continue;
                    world.states.put(new BlockPos(x, y, z), Blocks.WHEAT.defaultBlockState());
                }
            }
        }
        var preview = single(BoxSnapshot.capture(world, BlockPos.ZERO, 32, null));
        var crop = new BakedModelWrapper<BakedModel>(CUBE) {
            @Override
            public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random, ModelData data, RenderType layer) {
                if (face != null) return List.of();
                return Collections.nCopies(8, new BakedQuad(new int[32], -1, Direction.NORTH, null, true));
            }
        };
        Function<BlockState, BakedModel> models = state -> state.is(Blocks.WHEAT) ? crop : CUBE;
        assertEquals(0, MiniatureModel.bake(preview, models, null).count());
        for (var entrance : List.of(low, high)) {
            var mesh = MiniatureModel.bake(preview, models, null, entrance);
            assertEquals(32768, mesh.count());
            var wall = mesh.layers().get(RenderType.solid());
            assertEquals(6, wall.size());
            assertEquals(entrance.getY() / 32f, Float.intBitsToFloat(wall.get(0).getVertices()[1]));
        }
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
        var mesh = MiniatureModel.bake(single(BoxSnapshot.capture(world, BlockPos.ZERO, 4, null)), state -> {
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
            var mesh = MiniatureModel.bake(single(decoded), state -> CUBE, null);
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
