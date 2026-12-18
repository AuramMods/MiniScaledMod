package qouteall.mini_scaled.item;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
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
import qouteall.mini_scaled.BoxAnchor;
import qouteall.mini_scaled.ScaleBoxRecord;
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
        if (context.getLevel() instanceof ServerLevel level && !ScaleBoxRecord.get(level.getServer())
            .canPlace(context.getItemInHand(), BoxAnchor.at(level, context.getClickedPos()))) {
            context.getPlayer().displayClientMessage(Component.translatable("mini_scaled.invalid"), true);
            return InteractionResult.FAIL;
        }
        return super.place(context);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity holder, int slot, boolean selected) {
        if (level instanceof ServerLevel server && holder.tickCount % 20 == 0 && stack.hasTag()) {
            ScaleBoxRecord.get(server.getServer()).observe(stack, holder.getName().getString() + (selected ? " (hand)" : " (inventory)"));
        }
    }

    @Override
    public Component getName(ItemStack stack) {
        BoxVariant box = variant(stack);
        return Component.translatable("item.mini_scaled.scale_box_item", Component.translatable("color.minecraft." + box.color().getName()), box.size());
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("mini_scaled.place"));
        var tag = stack.getTag();
        if (tag != null && tag.hasUUID("instance")) tooltip.add(Component.translatable("mini_scaled.instance", tag.getUUID("instance")));
        else tooltip.add(Component.translatable(tag != null && tag.hasUUID("ownerId") ? "mini_scaled.legacy" : "mini_scaled.blank"));
    }
}
