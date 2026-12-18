package qouteall.mini_scaled.gametest;

import art.arcane.portalforge.api.PortalShipMove;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.gametest.GameTestHolder;
import qouteall.mini_scaled.BoxVariant;
import qouteall.mini_scaled.MiniScaledModInitializer;
import qouteall.mini_scaled.MiniScaledRegistries;
import qouteall.mini_scaled.ScaleBoxEntranceCreation;
import qouteall.mini_scaled.ScaleBoxGeneration;
import qouteall.mini_scaled.ScaleBoxRecord;
import qouteall.mini_scaled.ScaleBoxTravel;
import qouteall.mini_scaled.block.ScaleBoxPlaceholderBlockEntity;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

import java.util.Set;
import java.util.UUID;

@GameTestHolder(MiniScaledModInitializer.ID)
public final class MiniScaledGameTests {
    @GameTest(template = "empty")
    public static void registrationAndVariants(GameTestHelper helper) {
        helper.assertTrue(helper.getLevel().getServer().getLevel(ScaleBoxTravel.POCKETS) != null, "Missing pocket dimension");
        for (int size : ScaleBoxGeneration.SCALES) {
            for (DyeColor color : DyeColor.values()) {
                ItemStack entrance = ScaleBoxEntranceItem.create(size, color);
                helper.assertTrue(!entrance.hasTag() && ScaleBoxEntranceItem.variant(entrance).equals(new BoxVariant(size, color)),
                    "Wrong entrance variant");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void pocketSurvivesEntranceReplacement(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var pockets = server.getLevel(ScaleBoxTravel.POCKETS);
        var record = ScaleBoxRecord.get(server);
        var level = helper.getLevel();
        var builder = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "builder"));
        var recipient = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "recipient"));
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var other = pos.east();
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(other.below(), Blocks.STONE.defaultBlockState());
        helper.assertTrue(place(builder, pos, ScaleBoxEntranceItem.create(4, DyeColor.CYAN)), "First placement failed");
        helper.assertTrue(place(builder, other, ScaleBoxEntranceItem.create(4, DyeColor.CYAN)), "Matching placement failed");
        var first = (ScaleBoxPlaceholderBlockEntity) level.getBlockEntity(pos);
        var key = first.key();
        helper.assertTrue(key != null && !key.equals(((ScaleBoxPlaceholderBlockEntity) level.getBlockEntity(other)).key()), "Matching crafts linked");
        var entry = record.open(pockets, key);
        helper.assertTrue(pockets.getBlockState(entry.origin().below()).is(MiniScaledRegistries.BARRIER.get()), "Missing floor");
        pockets.setBlockAndUpdate(entry.origin(), Blocks.RED_WOOL.defaultBlockState());
        record.refresh(pockets, key);
        var copyPos = pos.west();
        level.setBlockAndUpdate(copyPos, first.getBlockState());
        var copy = (ScaleBoxPlaceholderBlockEntity) level.getBlockEntity(copyPos);
        copy.load(first.saveWithoutMetadata());
        helper.assertTrue(copy.claim() == null && copy.previewKey() == null, "Copied host accepted");
        level.destroyBlock(copyPos, true);
        helper.assertTrue(!first.blank().hasTag() && !first.getUpdateTag().contains("generation"), "Public copy leaked identity proof");
        helper.assertTrue(level.destroyBlock(pos, true), "Failed to remove entrance");
        helper.runAfterDelay(2, () -> {
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.2), entity -> entity.getItem().getItem() instanceof ScaleBoxEntranceItem);
            helper.assertTrue(drops.size() == 1, "Expected one world item, found " + drops.size());
            level.setBlockAndUpdate(copyPos, Blocks.CHEST.defaultBlockState());
            var chest = (ChestBlockEntity) level.getBlockEntity(copyPos);
            chest.setItem(0, drops.get(0).getItem().copy());
            drops.get(0).discard();
            var received = chest.removeItemNoUpdate(0);
            var duplicate = received.copy();
            var protection = new Object() {
                @SubscribeEvent
                public void cancel(BlockEvent.EntityPlaceEvent event) {
                    if (pos.equals(event.getPos())) event.setCanceled(true);
                }
            };
            MinecraftForge.EVENT_BUS.register(protection);
            try {
                helper.assertTrue(!place(recipient, pos, received), "Claim protection ignored");
                helper.assertTrue(entry.accepts(received.getTag()) && level.isEmptyBlock(pos), "Cancellation consumed ticket");
            } finally {
                MinecraftForge.EVENT_BUS.unregister(protection);
            }
            helper.assertTrue(place(recipient, pos, received), "Chest handoff failed");
            helper.assertTrue(!place(builder, pos.south(), duplicate), "Duplicate ticket accepted");
            var second = (ScaleBoxPlaceholderBlockEntity) level.getBlockEntity(pos);
            helper.assertTrue(second.claim() == entry && second.getUpdateTag().contains("preview"), "Replaced entrance lost room");
            helper.assertTrue(pockets.getBlockState(entry.origin()).is(Blocks.RED_WOOL), "Lost pocket contents");
            helper.succeed();
        });
    }

    private static boolean place(FakePlayer player, BlockPos pos, ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false);
        return stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction();
    }

    @GameTest(template = "empty")
    public static void shipRelocationIsNotAHarvest(GameTestHelper helper) {
        var level = helper.getLevel();
        var start = helper.absolutePos(new BlockPos(1, 1, 1));
        var end = start.east();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "shipwright"));
        level.setBlockAndUpdate(start.below(), Blocks.STONE.defaultBlockState());
        helper.assertTrue(place(player, start, ScaleBoxEntranceItem.create(16, DyeColor.CYAN)), "Placement failed");
        var original = (ScaleBoxPlaceholderBlockEntity) level.getBlockEntity(start);
        var room = original.claim();
        var stamp = original.generation();
        var moved = moveHost(helper, start, end, Rotation.CLOCKWISE_90);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(moved.claim() == room && stamp.equals(room.generation()), "Assembly lost the placement");
            var returned = moveHost(helper, end, start, Rotation.COUNTERCLOCKWISE_90);
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(returned.claim() == room && stamp.equals(room.generation()), "Disassembly lost the placement");
                helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(start).inflate(2),
                    entity -> entity.getItem().getItem() instanceof ScaleBoxEntranceItem).isEmpty(), "Move issued a duplicate item");
                helper.succeed();
            });
        });
    }

    private static ScaleBoxPlaceholderBlockEntity moveHost(GameTestHelper helper, BlockPos from, BlockPos to, Rotation rotation) {
        var level = helper.getLevel();
        var host = (ScaleBoxPlaceholderBlockEntity) level.getBlockEntity(from);
        MinecraftForge.EVENT_BUS.post(new PortalShipMove(level, Set.of(from), ignored -> to, rotation));
        level.setBlockAndUpdate(to, host.getBlockState());
        var moved = (ScaleBoxPlaceholderBlockEntity) level.getBlockEntity(to);
        moved.load(host.saveWithoutMetadata());
        level.destroyBlock(from, true);
        return moved;
    }

    @GameTest(template = "empty")
    public static void survivalBreakAndSuppressedDrops(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "miner"));
        player.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        helper.assertTrue(place(player, pos, ScaleBoxEntranceItem.create(8, DyeColor.RED)), "Placement failed");
        var host = (ScaleBoxPlaceholderBlockEntity) level.getBlockEntity(pos);
        var room = host.claim();
        var protection = new Object() {
            @SubscribeEvent
            public void cancel(BlockEvent.BreakEvent event) {
                if (pos.equals(event.getPos())) event.setCanceled(true);
            }
        };
        MinecraftForge.EVENT_BUS.register(protection);
        try {
            helper.assertTrue(!player.gameMode.destroyBlock(pos) && host.claim() == room, "Break veto lost placement");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(protection);
        }
        helper.assertTrue(net.minecraft.world.level.block.Block.getDrops(host.getBlockState(), level, pos, host).isEmpty(), "Query returned a ticket");
        helper.runAfterDelay(1, () -> {
            helper.assertTrue(host.claim() == room && player.gameMode.destroyBlock(pos), "Survival break failed");
            helper.runAfterDelay(2, () -> {
                var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1), entity -> entity.getItem().getItem() instanceof ScaleBoxEntranceItem);
                helper.assertTrue(drops.size() == 1 && room.accepts(drops.get(0).getItem().getTag()), "Invalid survival drop");
                var stack = drops.get(0).getItem().copy();
                drops.get(0).discard();
                helper.assertTrue(place(player, pos, stack), "Failed to re-place");
                level.destroyBlock(pos, false);
                helper.runAfterDelay(2, () -> {
                    helper.assertTrue(room.host() == null && room.location().equals("stranded"), "Suppressed drops not recoverable");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "frame9")
    public static void frameCreationPreservesInteriorBlocks(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(2, 2, 2));
        var frame = new ScaleBoxEntranceCreation.Frame(4);
        for (BlockPos edge : frame.offsets()) level.setBlockAndUpdate(base.offset(edge), Blocks.PINK_STAINED_GLASS.defaultBlockState());
        BlockPos interior = base.offset(1, 1, 1);
        level.setBlockAndUpdate(interior, Blocks.OAK_LOG.defaultBlockState());
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "test_builder"));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_INGOT));
        var hit = new BlockHitResult(Vec3.atCenterOf(base), Direction.UP, base, false);
        var event = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, base, hit);
        ScaleBoxEntranceCreation.craft(event);
        helper.assertTrue(event.isCanceled(), "Frame was not recognized");
        helper.assertTrue(level.getBlockState(interior).is(Blocks.OAK_LOG), "Crafting changed the interior");
        helper.assertTrue(frame.offsets().stream().allMatch(edge -> level.isEmptyBlock(base.offset(edge))), "Incomplete frame removal");
        helper.assertTrue(player.getInventory().countItem(MiniScaledRegistries.entrance(new BoxVariant(4, DyeColor.PINK))) == 1, "Missing entrance");
        helper.assertTrue(player.getInventory().countItem(MiniScaledRegistries.WAND.get()) == 1, "Missing wand");
        helper.succeed();
    }
}
