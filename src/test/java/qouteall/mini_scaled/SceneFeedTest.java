package qouteall.mini_scaled;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.network.NetworkRegistry;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import qouteall.mini_scaled.block.ScaleBoxPlaceholderBlockEntity;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SceneFeedTest {
    @BeforeAll
    static void register() { BoxSnapshotTest.registries(); }

    @Test
    void nestedFeedSendsOnlyChangedLandscapesAndRetriesMissingAncestors() {
        var server = mock(MinecraftServer.class, RETURNS_DEEP_STUBS);
        var world = level(server, Level.OVERWORLD);
        var pockets = level(server, ScaleBoxTravel.POCKETS);
        var record = new ScaleBoxRecord();
        var outer = place(record, world, null);
        var middle = place(record, pockets, outer);
        var inner = place(record, pockets, middle);
        var player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(UUID.randomUUID());
        when(player.level()).thenReturn(pockets);
        when(player.blockPosition()).thenReturn(inner.origin());
        when(server.getPlayerList().getPlayers()).thenReturn(List.of(player));
        var event = new TickEvent.ServerTickEvent(TickEvent.Phase.END, () -> true, server);
        var packets = new ArrayList<CompoundTag>();
        // A unit-test JVM has no Forge event transformer to initialize a real network channel.
        try (var records = mockStatic(ScaleBoxRecord.class);
             var channels = mockStatic(NetworkRegistry.class, RETURNS_MOCKS);
             var network = mockStatic(SceneNetwork.class)) {
            records.when(() -> ScaleBoxRecord.get(server)).thenReturn(record);
            network.when(() -> SceneNetwork.send(eq(player), any())).thenAnswer(call -> packets.add(call.getArgument(1)));
            when(world.hasChunkAt(BlockPos.ZERO)).thenReturn(false, true);
            SceneFeed.tick(event);
            var first = packets.get(0);
            assertEquals(inner.key(), BoxKey.read(first));
            assertTrue(first.contains("landscape"));
            var parents = first.getList("parents", Tag.TAG_COMPOUND);
            assertEquals(1, parents.size());
            assertEquals(middle.key(), BoxKey.read(parents.getCompound(0)));
            assertEquals(outer.origin(), BlockPos.of(parents.getCompound(0).getCompound("landscape").getLong("start")));

            when(server.getTickCount()).thenReturn(2);
            SceneFeed.tick(event);
            var next = packets.get(1);
            assertFalse(next.contains("landscape"));
            parents = next.getList("parents", Tag.TAG_COMPOUND);
            assertEquals(2, parents.size());
            assertFalse(parents.getCompound(0).contains("landscape"));
            assertEquals(outer.key(), BoxKey.read(parents.getCompound(1)));
            assertEquals("minecraft:overworld", parents.getCompound(1).getCompound("landscape").getString("dimension"));

            var room = inner;
            for (int i = 0; i < BoxPreview.LEVELS - 2; i++) room = place(record, pockets, room);
            when(player.blockPosition()).thenReturn(room.origin());
            when(server.getTickCount()).thenReturn(4);
            SceneFeed.tick(event);
            parents = packets.get(2).getList("parents", Tag.TAG_COMPOUND);
            assertEquals(BoxPreview.LEVELS - 1, parents.size());
            assertEquals(middle.key(), BoxKey.read(parents.getCompound(parents.size() - 1)));
            verify(world.getChunkSource()).removeRegionTicket(any(), any(), eq(2), any());

            record.scenes.watch(player, new SceneNetwork.Watch(null, 0));
            when(server.getTickCount()).thenReturn(5, 6);
            SceneFeed.tick(event);
            SceneFeed.tick(event);
            assertEquals(4, packets.size());
            assertTrue(packets.get(3).contains("landscape"));
            verify(pockets.getChunkSource(), times(BoxPreview.LEVELS)).removeRegionTicket(any(), any(), eq(2), any());
        }
    }

    private static ServerLevel level(MinecraftServer server, ResourceKey<Level> dimension) {
        var level = mock(ServerLevel.class, RETURNS_DEEP_STUBS);
        when(level.dimension()).thenReturn(dimension);
        when(level.hasChunkAt(any())).thenReturn(true);
        when(level.getChunkSource().getChunkNow(anyInt(), anyInt())).thenReturn(null);
        when(server.getLevel(dimension)).thenReturn(level);
        return level;
    }

    private static ScaleBoxRecord.Entry place(ScaleBoxRecord record, ServerLevel level, ScaleBoxRecord.Entry parent) {
        var pos = parent == null ? BlockPos.ZERO : parent.origin().offset(1, 2, 3);
        var host = new BoxAnchor(level.dimension(), pos, null, pos, parent == null ? null : parent.key().instance());
        var room = record.place(ScaleBoxEntranceItem.create(parent == null ? 32 : 8, DyeColor.CYAN), host);
        var entrance = mock(ScaleBoxPlaceholderBlockEntity.class);
        when(entrance.previewKey()).thenReturn(room.key());
        when(level.getBlockEntity(pos)).thenReturn(entrance);
        return room;
    }
}
