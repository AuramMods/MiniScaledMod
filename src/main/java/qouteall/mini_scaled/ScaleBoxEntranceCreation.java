package qouteall.mini_scaled;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

@Mod.EventBusSubscriber(modid = MiniScaledModInitializer.ID)
public final class ScaleBoxEntranceCreation {
    private static final List<Frame> FRAMES = ScaleBoxGeneration.SCALES.stream().map(Frame::new).toList();

    public record Frame(int size, List<BlockPos> offsets) {
        public Frame(int size) {
            this(size, edges(size));
        }

        private static List<BlockPos> edges(int size) {
            int end = size - 1;
            List<BlockPos> result = new ArrayList<>();
            for (int first : new int[]{0, end}) {
                for (int second : new int[]{0, end}) {
                    for (int step = 0; step < size; step++) {
                        result.add(new BlockPos(step, first, second));
                        if (step != 0 && step != end) {
                            result.add(new BlockPos(first, step, second));
                            result.add(new BlockPos(first, second, step));
                        }
                    }
                }
            }
            return List.copyOf(result);
        }

        @Nullable
        public BlockPos findOrigin(BlockPos clicked, Predicate<BlockPos> matches) {
            for (BlockPos offset : offsets) {
                BlockPos origin = clicked.subtract(offset);
                if (!matches.test(origin) || !matches.test(origin.offset(size - 1, size - 1, size - 1))) continue;
                if (offsets.stream().allMatch(edge -> matches.test(origin.offset(edge)))) return origin;
            }
            return null;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void craft(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator() || !player.mayBuild()
            || event.getUseBlock() == Event.Result.DENY || event.getUseItem() == Event.Result.DENY
            || !event.getItemStack().is(Items.NETHERITE_INGOT)) return;
        ServerLevel level = player.serverLevel();
        BlockState state = level.getBlockState(event.getPos());
        if (!(state.getBlock() instanceof StainedGlassBlock glass)) return;
        for (Frame frame : FRAMES) {
            BlockPos origin = frame.findOrigin(event.getPos(), pos -> level.hasChunkAt(pos) && level.getBlockState(pos) == state);
            if (origin == null) continue;
            for (BlockPos offset : frame.offsets()) {
                BlockPos pos = origin.offset(offset);
                if (!level.mayInteract(player, pos) || MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, player))) return;
            }
            for (BlockPos offset : frame.offsets()) level.setBlockAndUpdate(origin.offset(offset), Blocks.AIR.defaultBlockState());
            if (!player.getAbilities().instabuild) event.getItemStack().shrink(1);
            give(player, ScaleBoxEntranceItem.create(frame.size(), glass.getColor()));
            give(player, new ItemStack(MiniScaledRegistries.WAND.get()));
            event.setCancellationResult(InteractionResult.CONSUME);
            event.setCanceled(true);
            return;
        }
        player.displayClientMessage(Component.translatable("mini_scaled.frame"), true);
    }

    private static void give(ServerPlayer player, ItemStack item) {
        if (!player.addItem(item)) player.drop(item, false);
    }
}
