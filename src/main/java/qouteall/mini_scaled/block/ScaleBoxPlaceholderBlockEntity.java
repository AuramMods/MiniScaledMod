package qouteall.mini_scaled.block;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import qouteall.mini_scaled.BoxKey;
import qouteall.mini_scaled.BoxPreview;
import qouteall.mini_scaled.MiniScaledRegistries;
import qouteall.mini_scaled.ScaleBoxRecord;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

import java.util.Objects;

public final class ScaleBoxPlaceholderBlockEntity extends BlockEntity {
    public static final ModelProperty<BoxPreview> PREVIEW = new ModelProperty<>();
    private BoxKey key;
    private String ownerName = "";
    private BoxPreview preview;

    public ScaleBoxPlaceholderBlockEntity(BlockPos pos, BlockState state) {
        super(MiniScaledRegistries.HOST_TYPE.get(), pos, state);
    }

    public void bind(BoxKey key, String ownerName) {
        this.key = key;
        this.ownerName = ownerName;
        setChanged();
        updatePreview();
        notifyClients();
    }

    public BoxKey key() {
        return key;
    }

    private CompoundTag identity() {
        if (key == null) return new CompoundTag();
        CompoundTag tag = key.save();
        tag.putString("ownerNameCache", ownerName);
        return tag;
    }

    public ItemStack asItem() {
        if (key == null) return getBlockState().getBlock().asItem().getDefaultInstance();
        ItemStack stack = ScaleBoxEntranceItem.create(key.size(), key.color());
        stack.setTag(identity());
        return stack;
    }

    @Override
    public boolean onlyOpCanSetNbt() {
        return true;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        sync();
    }

    private void updatePreview() {
        if (key == null || !(level instanceof ServerLevel serverLevel)) return;
        preview = ScaleBoxRecord.get(serverLevel.getServer()).preview(key);
    }

    public void sync() {
        BoxPreview old = preview;
        updatePreview();
        if (!Objects.equals(preview, old)) notifyClients();
    }

    private void notifyClients() {
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.merge(identity());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        key = BoxKey.read(tag);
        ownerName = tag.getString("ownerNameCache");
        preview = key != null && tag.contains("preview") ? BoxPreview.decode(key, tag.getCompound("preview")) : null;
        if (level != null && level.isClientSide) {
            requestModelDataUpdate();
            notifyClients();
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = identity();
        if (preview != null) tag.put("preview", preview.encode());
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public ModelData getModelData() {
        return preview == null ? ModelData.EMPTY : ModelData.builder().with(PREVIEW, preview).build();
    }
}
