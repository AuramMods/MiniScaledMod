package qouteall.mini_scaled;

import art.arcane.portalforge.api.PortalFrame;
import art.arcane.portalforge.api.PortalShips;
import art.arcane.portalforge.api.PortalTraverseEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import org.joml.Quaterniond;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static qouteall.mini_scaled.ScaleBoxTravel.POCKETS;

class ScaleBoxTravelTest {
    @BeforeAll
    static void register() {
        BoxSnapshotTest.registries();
    }

    @Test
    void legacyVisitsAndRepeatedRoomsSurviveReloggingInReverseOrder() {
        var data = new CompoundTag();
        var legacy = new BoxKey(UUID.randomUUID(), 4, DyeColor.WHITE).save();
        var home = new BlockPos(-583, 113, 423);
        legacy.putLong("pos", home.asLong());
        legacy.putString("dimension", "minecraft:overworld");
        data.put("mini_scaled:visit", legacy);
        var history = ReturnPoint.read(data);
        var first = new ReturnPoint(POCKETS, ScaleBoxGeneration.origin(1));
        var second = new ReturnPoint(POCKETS, ScaleBoxGeneration.origin(2));
        history.push(first);
        history.push(second);
        history.push(first);
        ReturnPoint.save(data, history);
        assertEquals(List.of(first, second, first, new ReturnPoint(Level.OVERWORLD, home)), List.copyOf(ReturnPoint.read(data.copy())));
    }

    @Test
    void shipLandingsUseTheRotatedDeckButNeverFollowADepartedVessel() {
        var level = mock(ServerLevel.class);
        var server = mock(MinecraftServer.class);
        when(server.getLevel(Level.OVERWORLD)).thenReturn(level);
        when(level.getFluidState(any())).thenReturn(Fluids.EMPTY.defaultFluidState());
        when(level.getBlockState(any())).thenReturn(Blocks.AIR.defaultBlockState());
        when(level.getWorldBorder()).thenReturn(new WorldBorder());
        when(level.noCollision(any(AABB.class))).thenReturn(true);
        var center = new Vec3(33.5, 110, 24.5);
        var frame = new PortalFrame(center, new Quaterniond().rotateY(Math.PI / 2), Vec3.ZERO, Vec3.ZERO, Vec3.ZERO);
        var ship = new PortalShips.Ship(UUID.randomUUID(), new BlockPos(20481032, 128, 20481032), frame, frame);
        var anchor = new BoxAnchor(Level.OVERWORLD, ship.origin(), ship.id(), BlockPos.ZERO, null);
        var safe = ship.origin().east();
        when(level.hasChunkAt(safe)).thenReturn(true);
        try (var ships = mockStatic(PortalShips.class); var landings = mockStatic(DismountHelper.class)) {
            ships.when(() -> PortalShips.get(level, ship.id())).thenReturn(ship);
            landings.when(() -> DismountHelper.findSafeDismountLocation(any(), eq(level), eq(safe), eq(true)))
                .thenReturn(Vec3.atBottomCenterOf(safe));
            var saved = new CompoundTag();
            ReturnPoint.save(saved, List.of(anchor.resolve(server)));
            var site = ReturnPoint.read(saved).peek();
            var landing = ScaleBoxTravel.deckLanding(level, site);
            assertNotNull(landing);
            assertEquals(0, landing.distanceTo(new Vec3(34, 110.01, 23)), 1e-6);
            assertEquals(landing, ScaleBoxTravel.deckLanding(level, new ReturnPoint(Level.OVERWORLD, site.pos().above(), site.mount())));
            assertNull(ScaleBoxTravel.deckLanding(level, new ReturnPoint(Level.OVERWORLD, site.pos().east(5), site.mount())));
            when(level.noCollision(any(AABB.class))).thenReturn(false);
            assertNull(ScaleBoxTravel.deckLanding(level, site));
        }
    }

    @Test
    void portalEntryThenNestedTravelReturnsToParentThenOverworld() {
        var owner = UUID.randomUUID();
        var parent = new BoxKey(owner, 4, DyeColor.WHITE);
        var child = new BoxKey(UUID.randomUUID(), 8, DyeColor.RED);
        var home = new BlockPos(-583, 113, 423);
        var parentPos = ScaleBoxGeneration.origin(1).offset(2, 0, 1);
        var entries = new ListTag();
        for (var key : List.of(parent, child)) {
            var entry = key.save();
            entry.putLong("origin", ScaleBoxGeneration.origin(entries.size() + 1).asLong());
            entry.putBoolean("generated", true);
            entry.putUUID("generation", UUID.randomUUID());
            entry.put("host", (key == parent ? new BoxAnchor(Level.OVERWORLD, home, null, home, null)
                : new BoxAnchor(POCKETS, parentPos, null, parentPos, parent.instance())).save());
            entries.add(entry);
        }
        var saved = new CompoundTag();
        saved.putInt("version", 2);
        saved.put("boxes", entries);
        var boxes = ScaleBoxRecord.load(saved);
        var server = mock(MinecraftServer.class);
        var outside = mock(ServerLevel.class);
        var pockets = mock(ServerLevel.class);
        when(server.getLevel(POCKETS)).thenReturn(pockets);
        when(server.getLevel(Level.OVERWORLD)).thenReturn(outside);
        when(outside.dimension()).thenReturn(Level.OVERWORLD);
        when(pockets.dimension()).thenReturn(POCKETS);
        when(pockets.getServer()).thenReturn(server);
        when(pockets.getBlockState(any())).thenReturn(Blocks.AIR.defaultBlockState());
        when(pockets.getFluidState(any())).thenReturn(Fluids.EMPTY.defaultFluidState());
        when(outside.getFluidState(any())).thenReturn(Fluids.EMPTY.defaultFluidState());
        var player = mock(ServerPlayer.class);
        var data = new CompoundTag();
        doAnswer(call -> {
            Vec3 target = new Vec3(call.getArgument(1), call.getArgument(2), call.getArgument(3));
            when(player.position()).thenReturn(target);
            return null;
        }).when(player).teleportTo(eq(pockets), anyDouble(), anyDouble(), anyDouble(), anyFloat(), anyFloat());
        when(player.getUUID()).thenReturn(owner);
        when(player.getPersistentData()).thenReturn(data);
        when(player.level()).thenReturn(outside);
        when(player.blockPosition()).thenReturn(home);
        ScaleBoxTravel.travelling(new EntityTravelToDimensionEvent(player, POCKETS));
        assertTrue(ReturnPoint.read(data).isEmpty());
        when(player.level()).thenReturn(pockets);
        when(player.serverLevel()).thenReturn(pockets);
        when(player.blockPosition()).thenReturn(parentPos);
        ScaleBoxTravel.changedDimension(new PlayerEvent.PlayerChangedDimensionEvent(player, Level.OVERWORLD, POCKETS));
        assertEquals(new ReturnPoint(Level.OVERWORLD, home), ReturnPoint.read(data).peek());
        try (var records = mockStatic(ScaleBoxRecord.class); var landings = mockStatic(DismountHelper.class)) {
            records.when(() -> ScaleBoxRecord.get(server)).thenReturn(boxes);
            landings.when(() -> DismountHelper.findSafeDismountLocation(any(), any(), any(), eq(true)))
                .thenAnswer(call -> Vec3.atBottomCenterOf(call.getArgument(2)));
            ScaleBoxTravel.enter(player, child);
            assertNotNull(boxes.find(parent).snapshot());
            assertEquals(new ReturnPoint(POCKETS, parentPos), ReturnPoint.read(data).peek());
            var childPos = boxes.find(child).origin().offset(4, 0, 4);
            verify(player).teleportTo(pockets, childPos.getX() + 0.5, 64, childPos.getZ() + 0.5, 0, 0);
            when(player.blockPosition()).thenReturn(childPos);
            assertTrue(ScaleBoxTravel.exit(player));
            verify(player).teleportTo(pockets, parentPos.getX() + 0.5, 64, parentPos.getZ() + 0.5, 0, 0);
            assertNotNull(boxes.find(child).snapshot());
            assertEquals(1, ReturnPoint.read(data).size());
            when(player.blockPosition()).thenReturn(parentPos);
            assertFalse(ScaleBoxTravel.exit(player));
            assertEquals(1, ReturnPoint.read(data).size());
            doAnswer(call -> {
                when(player.level()).thenReturn(outside);
                when(player.position()).thenReturn(Vec3.atBottomCenterOf(home));
                ScaleBoxTravel.changedDimension(new PlayerEvent.PlayerChangedDimensionEvent(player, POCKETS, Level.OVERWORLD));
                return null;
            }).when(player).teleportTo(outside, home.getX() + 0.5, 113, home.getZ() + 0.5, 0, 0);
            assertTrue(ScaleBoxTravel.exit(player));
            assertTrue(ReturnPoint.read(data).isEmpty());
            var portal = new PortalTraverseEvent(player, null, null, null, POCKETS, Vec3.atBottomCenterOf(childPos), 0, 0);
            ScaleBoxTravel.traversing(portal);
            assertFalse(portal.isCanceled());
            boxes.pack(boxes.find(parent), new ReturnPoint(Level.OVERWORLD, home), false);
            ScaleBoxTravel.traversing(portal);
            assertTrue(portal.isCanceled());
        }
    }
}
