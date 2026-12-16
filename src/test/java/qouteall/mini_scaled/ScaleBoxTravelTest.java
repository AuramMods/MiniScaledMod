package qouteall.mini_scaled;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import qouteall.mini_scaled.block.ScaleBoxPlaceholderBlockEntity;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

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
    void survivalPlacementInsideAPocketBindsTheSelectedVariantAndKeepsOwnershipOnDrop() {
        var pockets = mock(ServerLevel.class);
        var player = mock(ServerPlayer.class);
        var context = mock(BlockPlaceContext.class);
        var owner = UUID.randomUUID();
        var pos = ScaleBoxGeneration.origin(1).offset(1, 0, 1);
        var stack = ScaleBoxEntranceItem.create(16, DyeColor.WHITE);
        var state = MiniScaledRegistries.HOST.get().defaultBlockState();
        var host = new ScaleBoxPlaceholderBlockEntity(pos, state);
        when(player.getUUID()).thenReturn(owner);
        when(player.serverLevel()).thenReturn(pockets);
        when(player.level()).thenReturn(pockets);
        when(player.getGameProfile()).thenReturn(new GameProfile(owner, "builder"));
        when(player.getAbilities()).thenReturn(new Abilities());
        when(player.getMainHandItem()).thenReturn(ItemStack.EMPTY);
        when(context.getPlayer()).thenReturn(player);
        when(context.getLevel()).thenReturn(pockets);
        when(context.getItemInHand()).thenReturn(stack);
        when(context.getClickedPos()).thenReturn(pos);
        when(context.canPlace()).thenReturn(true);
        when(pockets.getServer()).thenReturn(mock(MinecraftServer.class));
        when(pockets.dimension()).thenReturn(POCKETS);
        when(pockets.enabledFeatures()).thenReturn(FeatureFlags.DEFAULT_FLAGS);
        when(pockets.isUnobstructed(eq(state), eq(pos), any())).thenReturn(true);
        when(pockets.setBlock(eq(pos), eq(state), anyInt())).thenReturn(true);
        when(pockets.getBlockState(pos)).thenReturn(state);
        when(pockets.getBlockEntity(pos)).thenReturn(host);
        assertTrue(((ScaleBoxEntranceItem) stack.getItem()).place(context).consumesAction());
        assertTrue(stack.isEmpty());
        assertEquals(new BoxKey(owner, 16, DyeColor.WHITE), host.key());
        var dropped = host.asItem();
        assertEquals(host.key(), BoxKey.read(dropped.getTag()));
        assertEquals(new BoxVariant(16, DyeColor.WHITE), ScaleBoxEntranceItem.variant(dropped));
        when(context.getItemInHand()).thenReturn(dropped);
        when(player.getUUID()).thenReturn(UUID.randomUUID());
        assertFalse(((ScaleBoxEntranceItem) dropped.getItem()).place(context).consumesAction());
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
    void portalEntryThenNestedTravelReturnsToParentThenOverworld() {
        var owner = UUID.randomUUID();
        var parent = new BoxKey(owner, 4, DyeColor.WHITE);
        var child = new BoxKey(owner, 8, DyeColor.RED);
        var entries = new ListTag();
        for (var key : List.of(parent, child)) {
            var entry = key.save();
            entry.putInt("id", entries.size() + 1);
            entries.add(entry);
        }
        var saved = new CompoundTag();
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
        var home = new BlockPos(-583, 113, 423);
        var parentPos = boxes.find(parent).origin().offset(2, 0, 1);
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
                ScaleBoxTravel.changedDimension(new PlayerEvent.PlayerChangedDimensionEvent(player, POCKETS, Level.OVERWORLD));
                return null;
            }).when(player).teleportTo(outside, home.getX() + 0.5, 113, home.getZ() + 0.5, 0, 0);
            assertTrue(ScaleBoxTravel.exit(player));
            assertTrue(ReturnPoint.read(data).isEmpty());
        }
    }
}
