package qouteall.mini_scaled.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import qouteall.mini_scaled.BoxKey;
import qouteall.mini_scaled.MiniScaledRegistries;
import qouteall.mini_scaled.ScaleBoxGeneration;
import qouteall.mini_scaled.ScaleBoxTravel;

import java.util.List;

public final class ScaleBoxEntranceItem extends BlockItem {
    public ScaleBoxEntranceItem(Block block) {
        super(block, new Properties().stacksTo(1));
    }

    public static ItemStack create(int size, DyeColor color) {
        ItemStack stack = new ItemStack(MiniScaledRegistries.ENTRANCE.get());
        stack.getOrCreateTag().putInt("size", size);
        stack.getOrCreateTag().putString("color", color.getName());
        return stack;
    }

    public static DyeColor color(ItemStack stack) {
        return stack.hasTag() ? DyeColor.byName(stack.getTag().getString("color"), DyeColor.WHITE) : DyeColor.WHITE;
    }

    public static int size(ItemStack stack) {
        return stack.hasTag() && stack.getTag().contains("size") ? stack.getTag().getInt("size") : 8;
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        if (context.getPlayer() == null || context.getLevel().dimension() == ScaleBoxTravel.POCKETS
            || !ScaleBoxGeneration.isValidScale(size(context.getItemInHand()))) return InteractionResult.FAIL;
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
        return Component.translatable("item.mini_scaled.scale_box_item", Component.translatable("color.minecraft." + color(stack).getName()), size(stack));
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("mini_scaled.place"));
        if (stack.hasTag() && stack.getTag().contains("ownerNameCache")) {
            tooltip.add(Component.translatable("mini_scaled.owner", stack.getTag().getString("ownerNameCache")));
        }
    }
}
