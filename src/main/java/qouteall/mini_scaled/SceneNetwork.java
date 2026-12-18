package qouteall.mini_scaled;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import qouteall.mini_scaled.client.SceneClient;

import java.util.UUID;

public final class SceneNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
        ResourceLocation.fromNamespaceAndPath(MiniScaledModInitializer.ID, "scenes"), () -> "1", "1"::equals, "1"::equals);

    public record Watch(BlockPos focus, int rate) {}
    public record PreviewRequest(UUID id) {}

    static void register() {
        CHANNEL.messageBuilder(CompoundTag.class, 0, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((tag, buffer) -> buffer.writeNbt(tag)).decoder(buffer -> buffer.readNbt())
            .consumerMainThread((tag, context) -> SceneClient.receive(tag)).add();
        CHANNEL.messageBuilder(Watch.class, 1, NetworkDirection.PLAY_TO_SERVER)
            .encoder((watch, buffer) -> {
                buffer.writeNullable(watch.focus, (output, pos) -> output.writeBlockPos(pos));
                buffer.writeByte(watch.rate);
            }).decoder(buffer -> new Watch(buffer.readNullable(input -> input.readBlockPos()), buffer.readUnsignedByte()))
            .consumerMainThread((watch, context) -> {
                var player = context.get().getSender();
                ScaleBoxRecord.get(player.getServer()).scenes.watch(player, watch);
            }).add();
        CHANNEL.messageBuilder(PreviewRequest.class, 2, NetworkDirection.PLAY_TO_SERVER)
            .encoder((request, buffer) -> buffer.writeUUID(request.id)).decoder(buffer -> new PreviewRequest(buffer.readUUID()))
            .consumerMainThread((request, context) -> {
                var player = context.get().getSender();
                ScaleBoxRecord.get(player.getServer()).scenes.item(player, request.id);
            }).add();
    }

    public static void watch(BlockPos focus, int rate) { CHANNEL.sendToServer(new Watch(focus, rate)); }
    public static void request(UUID id) { CHANNEL.sendToServer(new PreviewRequest(id)); }

    static void send(ServerPlayer player, CompoundTag tag) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), tag);
    }
}
