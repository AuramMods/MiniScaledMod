package qouteall.mini_scaled.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import qouteall.mini_scaled.BoxKey;
import qouteall.mini_scaled.BoxVariant;
import qouteall.mini_scaled.MiniScaledRegistries;
import qouteall.mini_scaled.ScaleBoxGeneration;

import java.util.List;
import java.util.Map;

public final class ScaleBoxEntranceItem extends BlockItem {
    @Nullable
    private final BoxVariant variant;

    public ScaleBoxEntranceItem(Block block, @Nullable BoxVariant variant) {
        super(block, new Properties().stacksTo(1));
        this.variant = variant;
    }

    public static ItemStack create(int size, DyeColor color) {
        return new ItemStack(MiniScaledRegistries.entrance(new BoxVariant(size, color)));
    }

    public static BoxVariant variant(ItemStack stack) {
        var item = (ScaleBoxEntranceItem) stack.getItem();
        return item.variant == null ? BoxVariant.legacy(stack.getTag()) : item.variant;
    }

    @Override
    public void registerBlocks(Map<Block, Item> mapping, Item item) {
        if (BoxVariant.DEFAULT.equals(variant)) super.registerBlocks(mapping, item);
    }

    @Override
    public void removeFromBlockToItemMap(Map<Block, Item> mapping, Item item) {
        if (BoxVariant.DEFAULT.equals(variant)) super.removeFromBlockToItemMap(mapping, item);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        if (context.getPlayer() == null || !ScaleBoxGeneration.isValidScale(variant(context.getItemInHand()).size())) {
            return InteractionResult.FAIL;
        }
        CompoundTag tag = context.getItemInHand().getTag();
        if (tag != null && tag.contains("ownerId")) {
            BoxKey key = BoxKey.read(tag);
            if (key == null || !key.owner().equals(context.getPlayer().getUUID())) {
                context.getPlayer().displayClientMessage(Component.translatable("mini_scaled.access_denied"), true);
                return InteractionResult.FAIL;
            }
        }
        return super.place(context);
    }

    @Override
    public Component getName(ItemStack stack) {
        BoxVariant box = variant(stack);
        return Component.translatable("item.mini_scaled.scale_box_item", Component.translatable("color.minecraft." + box.color().getName()), box.size());
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("mini_scaled.place"));
        tooltip.add(Component.translatable("mini_scaled.shared"));
        if (stack.hasTag() && stack.getTag().contains("ownerNameCache")) {
            tooltip.add(Component.translatable("mini_scaled.owner", stack.getTag().getString("ownerNameCache")));
        }
    }
}
