package qouteall.mini_scaled;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.material.FluidState;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.GameData;
import net.minecraftforge.registries.TestRegistration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

public class BoxSnapshotTest {
    @BeforeAll
    public static void registries() {
        if (initialized) return;
        SharedConstants.tryDetectVersion();
        try (var network = mockStatic(NetworkHooks.class)) {
            Bootstrap.bootStrap();
        }
        var bus = mock(IEventBus.class);
        var listeners = new ArrayList<DeferredRegister.EventDispatcher>();
        doAnswer(call -> listeners.add(call.getArgument(0))).when(bus).register(any());
        MiniScaledRegistries.register(bus);
        TestRegistration.post(listeners, Registries.BLOCK);
        TestRegistration.post(listeners, Registries.ITEM);
        TestRegistration.post(listeners, Registries.BLOCK_ENTITY_TYPE);
        TestRegistration.post(listeners, Registries.CREATIVE_MODE_TAB);
        for (var block : BuiltInRegistries.BLOCK) {
            for (var state : block.getStateDefinition().getPossibleStates()) {
                GameData.getBlockStateIDMap().add(state);
                state.initCache();
            }
        }
        initialized = true;
    }

    private static boolean initialized;

    @Test
    void pocketDefinitionDecodesAsAnEmptyFlatWorld() throws Exception {
        try (var definition = new InputStreamReader(getClass().getResourceAsStream("/data/mini_scaled/dimension/pockets.json"), StandardCharsets.UTF_8);
             var type = new InputStreamReader(getClass().getResourceAsStream("/data/mini_scaled/dimension_type/void_dim_type.json"), StandardCharsets.UTF_8)) {
            var dimension = JsonParser.parseReader(definition).getAsJsonObject();
            assertEquals("mini_scaled:void_dim_type", dimension.get("type").getAsString());
            dimension.add("type", JsonParser.parseReader(type));
            var ops = RegistryOps.create(JsonOps.INSTANCE, VanillaRegistries.createLookup());
            var decoded = LevelStem.CODEC.parse(ops, dimension).getOrThrow(false, message -> fail(message));
            var flat = assertInstanceOf(FlatLevelSource.class, decoded.generator());
            assertTrue(flat.settings().getLayers().stream().allMatch(BlockState::isAir));
        }
    }

    public static final class BlocksView implements BlockGetter {
        public final Map<BlockPos, BlockState> states = new HashMap<>();
        public final Map<BlockPos, BlockEntity> entities = new HashMap<>();
        public BlockState getBlockState(BlockPos pos) { return states.getOrDefault(pos, Blocks.AIR.defaultBlockState()); }
        public BlockEntity getBlockEntity(BlockPos pos) { return entities.get(pos); }
        public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        public int getHeight() { return 256; }
        public int getMinBuildHeight() { return 0; }
    }

    @Test
    void snapshotChangesAreIsolatedAndRoundTrip() {
        var level = new BlocksView();
        var origin = ScaleBoxGeneration.origin(257);
        for (int size : ScaleBoxGeneration.SCALES) {
            var empty = BoxSnapshot.capture(level, origin, size, null);
            assertSame(empty, BoxSnapshot.capture(level, origin, size, empty));
            assertSame(Blocks.AIR.defaultBlockState(), BoxSnapshot.decode(size, empty.encode(true), true).at(0, 0, 0));
            level.states.put(origin.offset(2, 1, 3), Blocks.RED_WOOL.defaultBlockState());
            level.states.put(origin.offset(size - 1, size - 1, size - 1), Blocks.OAK_STAIRS.defaultBlockState());
            var snapshot = BoxSnapshot.capture(level, origin, size, empty);
            level.states.put(origin.offset(2, 1, 3), Blocks.BLUE_WOOL.defaultBlockState());
            var edited = BoxSnapshot.capture(level, origin, size, snapshot);
            assertSame(Blocks.AIR.defaultBlockState(), empty.at(2, 1, 3));
            assertSame(Blocks.RED_WOOL.defaultBlockState(), snapshot.at(2, 1, 3));
            for (boolean network : new boolean[]{true, false}) {
                var encoded = edited.encode(network);
                assertEquals(network, encoded.contains("ids"));
                var decoded = BoxSnapshot.decode(size, encoded, network);
                assertSame(Blocks.BLUE_WOOL.defaultBlockState(), decoded.at(2, 1, 3));
                assertSame(Blocks.OAK_STAIRS.defaultBlockState(), decoded.at(size - 1, size - 1, size - 1));
                assertNull(decoded.at(size, 0, 0));
                assertNull(decoded.at(0, -1, 0));
                encoded.remove("cells");
                assertNull(BoxSnapshot.decode(size, encoded, network));
            }
            level.states.clear();
        }
    }

    @Test
    void savedDataKeepsIdentityAndPreviewAcrossReloads() {
        CompoundTag entry = new CompoundTag();
        entry.putUUID("ownerId", UUID.randomUUID());
        entry.putString("color", "cyan");
        entry.putInt("size", 4);
        var key = BoxKey.read(entry);
        entry.putInt("id", 300);
        var level = new BlocksView();
        level.states.put(BlockPos.ZERO, Blocks.DIAMOND_BLOCK.defaultBlockState());
        entry.put("preview", BoxSnapshot.capture(level, BlockPos.ZERO, key.size(), null).encode(false));
        ListTag entries = new ListTag();
        entries.add(entry);
        CompoundTag tag = new CompoundTag();
        tag.put("boxes", entries);
        var record = ScaleBoxRecord.load(ScaleBoxRecord.load(tag).save(new CompoundTag()));
        assertEquals(ScaleBoxGeneration.origin(300), record.find(key).origin());
        assertSame(Blocks.DIAMOND_BLOCK.defaultBlockState(), record.find(key).snapshot().at(0, 0, 0));
        assertNull(record.find(new BoxKey(UUID.randomUUID(), 4, DyeColor.CYAN)));
        assertNull(record.find(new BoxKey(key.instance(), 8, DyeColor.CYAN)));
        assertNull(record.find(new BoxKey(key.instance(), 4, DyeColor.BLUE)));
        entry.putInt("size", Integer.MAX_VALUE);
        assertNull(BoxKey.read(entry));
    }
}
