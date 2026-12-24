package qouteall.mini_scaled.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.GlassBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import qouteall.mini_scaled.ScaleBoxTravel;

public final class BoxBarrierBlock extends GlassBlock {
    public BoxBarrierBlock() {
        super(Properties.of().strength(-1, 3600000).pushReaction(PushReaction.BLOCK).noOcclusion().noLootTable());
    }

    // The client draws the twelve edges. A translucent cube here would put a second
    // depth surface exactly on the projected floor and in front of every sight line.
    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
        return false;
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, boolean harvest, FluidState fluid) {
        return false;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.dimension() != ScaleBoxTravel.POCKETS || hand != InteractionHand.MAIN_HAND
            || !player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer serverPlayer) ScaleBoxTravel.exit(serverPlayer);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
