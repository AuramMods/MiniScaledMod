package qouteall.mini_scaled.block;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import qouteall.mini_scaled.BoxKey;
import qouteall.mini_scaled.MiniScaledRegistries;
import qouteall.mini_scaled.ScaleBoxRecord;
import qouteall.mini_scaled.ScaleBoxTravel;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

import java.util.List;

public final class ScaleBoxPlaceholderBlock extends BaseEntityBlock {
    public ScaleBoxPlaceholderBlock() {
        super(Properties.of().strength(1.5f, 1200).noOcclusion().pushReaction(PushReaction.BLOCK));
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ScaleBoxPlaceholderBlockEntity(pos, state);
    }

    @Override
    public <Type extends BlockEntity> BlockEntityTicker<Type> getTicker(Level level, BlockState state, BlockEntityType<Type> type) {
        return level.isClientSide ? null : createTickerHelper(type, MiniScaledRegistries.HOST_TYPE.get(),
            (world, pos, blockState, host) -> {
                if ((world.getGameTime() + pos.asLong()) % 10 == 0) host.sync();
            });
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (placer instanceof ServerPlayer && stack.getItem() instanceof ScaleBoxEntranceItem
            && level.getBlockEntity(pos) instanceof ScaleBoxPlaceholderBlockEntity host) {
            host.stage(stack);
        }
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moving) {
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof ScaleBoxPlaceholderBlockEntity host) host.commitPlacement();
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof ScaleBoxPlaceholderBlockEntity host) {
            var record = ScaleBoxRecord.get(serverPlayer.getServer());
            boolean alias = host.isLegacy() && record.find(host.key()) != null && !record.find(host.key()).unclaimed();
            var entry = host.claim();
            BoxKey key = host.key();
            if (!record.active(entry)) {
                player.displayClientMessage(Component.translatable("mini_scaled.invalid"), true);
            } else if (alias) {
                player.displayClientMessage(Component.translatable("mini_scaled.alias"), true);
            } else if (player.getItemInHand(hand).is(MiniScaledRegistries.WAND.get())) {
                ServerLevel pockets = serverPlayer.serverLevel().getServer().getLevel(ScaleBoxTravel.POCKETS);
                if (pockets != null) {
                    ScaleBoxRecord.get(pockets.getServer()).refresh(pockets, key);
                    host.sync();
                    player.displayClientMessage(Component.translatable("mini_scaled.refreshed"), true);
                }
            } else {
                ScaleBoxTravel.enter(serverPlayer, key);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!next.is(this) && level instanceof ServerLevel server && !level.restoringBlockSnapshots
            && level.getBlockEntity(pos) instanceof ScaleBoxPlaceholderBlockEntity host) {
            ScaleBoxRecord.get(server.getServer()).lifecycle.removing(server, host);
        }
        super.onRemove(state, level, pos, next, moving);
    }

    @Override
    public void spawnAfterBreak(BlockState state, ServerLevel level, BlockPos pos, ItemStack tool, boolean experience) {
        ScaleBoxRecord.get(level.getServer()).lifecycle.harvest(level, pos);
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        return List.of();
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, BlockGetter level, BlockPos pos, Player player) {
        return level.getBlockEntity(pos) instanceof ScaleBoxPlaceholderBlockEntity host ? host.blank() : ItemStack.EMPTY;
    }
}
