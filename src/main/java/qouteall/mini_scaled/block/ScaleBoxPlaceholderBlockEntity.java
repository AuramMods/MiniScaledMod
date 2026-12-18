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
import qouteall.mini_scaled.BoxAnchor;
import qouteall.mini_scaled.BoxPreview;
import qouteall.mini_scaled.MiniScaledRegistries;
import qouteall.mini_scaled.ScaleBoxRecord;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

import java.util.Objects;
import java.util.UUID;

public final class ScaleBoxPlaceholderBlockEntity extends BlockEntity {
    public static final ModelProperty<BoxPreview> PREVIEW = new ModelProperty<>();
    private BoxKey key;
    private UUID generation;
    private CompoundTag legacy;
    private ItemStack staged;
    private BoxPreview preview;

    public ScaleBoxPlaceholderBlockEntity(BlockPos pos, BlockState state) {
        super(MiniScaledRegistries.HOST_TYPE.get(), pos, state);
    }

    void stage(ItemStack stack) {
        staged = stack.copy();
        if (!level.captureBlockSnapshots) commitPlacement();
    }

    void commitPlacement() {
        if (staged == null || !(level instanceof ServerLevel server) || level.restoringBlockSnapshots) return;
        var entry = ScaleBoxRecord.get(server.getServer()).place(staged, BoxAnchor.at(server, worldPosition));
        staged = null;
        if (entry == null) {
            server.removeBlock(worldPosition, false);
            return;
        }
        bind(entry);
    }

    private void bind(ScaleBoxRecord.Entry entry) {
        key = entry.key();
        generation = entry.generation();
        legacy = null;
        setChanged();
        updatePreview();
        notifyClients();
    }

    public BoxKey key() {
        return key;
    }

    public UUID generation() { return generation; }

    public boolean isLegacy() { return legacy != null; }

    public ScaleBoxRecord.Entry claim() {
        if (!(level instanceof ServerLevel server)) return null;
        var record = ScaleBoxRecord.get(server.getServer());
        if (legacy != null) {
            var entry = record.place(legacyItem(), BoxAnchor.at(server, worldPosition));
            if (entry != null) bind(entry);
            return entry;
        }
        var entry = record.find(key);
        return entry != null && entry.matches(server, worldPosition, generation) ? entry : null;
    }

    public ItemStack legacyItem() {
        ItemStack stack = blank();
        stack.setTag(legacy.copy());
        return stack;
    }

    public BoxKey previewKey() {
        if (!(level instanceof ServerLevel server)) return key;
        var entry = ScaleBoxRecord.get(server.getServer()).find(key);
        return entry != null && entry.matches(server, worldPosition, generation) ? key : null;
    }

    private CompoundTag identity() {
        return key == null ? new CompoundTag() : key.save();
    }

    public ItemStack blank() {
        if (key == null) return getBlockState().getBlock().asItem().getDefaultInstance();
        return ScaleBoxEntranceItem.create(key.size(), key.color());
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
        if (!(level instanceof ServerLevel serverLevel)) return;
        var record = ScaleBoxRecord.get(serverLevel.getServer());
        if (previewKey() == null) {
            preview = null;
            return;
        }
        record.lifecycle.trackShip(serverLevel, record.find(key));
        preview = record.preview(key);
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
        tag.merge(legacy == null ? identity() : legacy);
        if (generation != null) tag.putUUID("generation", generation);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        key = BoxKey.read(tag);
        generation = tag.hasUUID("generation") ? tag.getUUID("generation") : null;
        legacy = null;
        if (key != null && !tag.contains("instance") && tag.hasUUID("ownerId")) {
            legacy = key.save();
            legacy.remove("instance");
            legacy.putUUID("ownerId", tag.getUUID("ownerId"));
        }
        preview = key != null && (level == null || level.isClientSide) && tag.contains("preview") ? BoxPreview.decode(key, tag.getCompound("preview")) : null;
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
