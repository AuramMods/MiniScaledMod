package qouteall.mini_scaled.gametest;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.gametest.GameTestHolder;
import qouteall.mini_scaled.BoxKey;
import qouteall.mini_scaled.BoxVariant;
import qouteall.mini_scaled.MiniScaledModInitializer;
import qouteall.mini_scaled.MiniScaledRegistries;
import qouteall.mini_scaled.ScaleBoxEntranceCreation;
import qouteall.mini_scaled.ScaleBoxGeneration;
import qouteall.mini_scaled.ScaleBoxRecord;
import qouteall.mini_scaled.ScaleBoxTravel;
import qouteall.mini_scaled.block.ScaleBoxPlaceholderBlockEntity;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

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
        var key = new BoxKey(UUID.randomUUID(), 4, DyeColor.CYAN);
        var entry = record.open(pockets, key);
        helper.assertTrue(pockets.getBlockState(entry.origin().below()).is(MiniScaledRegistries.BARRIER.get()), "Missing floor");
        pockets.setBlockAndUpdate(entry.origin(), Blocks.RED_WOOL.defaultBlockState());
        record.refresh(pockets, key);
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, MiniScaledRegistries.HOST.get());
        var first = (ScaleBoxPlaceholderBlockEntity) helper.getBlockEntity(pos);
        first.bind(key, "builder");
        var drop = first.asItem();
        helper.setBlock(pos, Blocks.AIR);
        helper.setBlock(pos, MiniScaledRegistries.HOST.get());
        var second = (ScaleBoxPlaceholderBlockEntity) helper.getBlockEntity(pos);
        second.bind(BoxKey.read(drop.getTag()), "builder");
        helper.assertTrue(record.open(pockets, second.key()).id() == entry.id(), "Replaced entrance allocated a different box");
        helper.assertTrue(second.getUpdateTag().contains("preview"), "Missing chunk preview");
        helper.assertTrue(record.find(key).snapshot().at(0, 0, 0).is(Blocks.RED_WOOL), "Lost pocket contents");
        helper.succeed();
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
