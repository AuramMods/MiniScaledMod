package qouteall.mini_scaled;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.lang.reflect.Method;

/** Only the server resolves the host. A client cannot nominate a dimension or chunk to stream. */
final class BackgroundFeed {
    private static final Method SET_VIEW = find();
    private ResourceLocation dimension;
    private ChunkPos center;

    private static Method find() {
        try {
            return Class.forName("me.cortex.voxy.server.ServerLodService", false, BackgroundFeed.class.getClassLoader())
                .getMethod("setBackgroundView", ServerPlayer.class, ResourceLocation.class, ChunkPos.class);
        } catch (ClassNotFoundException | NoSuchMethodException | LinkageError unavailable) {
            return null;
        }
    }

    void update(ServerPlayer player, ResourceLocation world, ChunkPos chunk) {
        if (SET_VIEW == null || java.util.Objects.equals(world, dimension) && java.util.Objects.equals(chunk, center)) return;
        dimension = world;
        center = chunk;
        try {
            SET_VIEW.invoke(null, player, world, chunk);
        } catch (ReflectiveOperationException | LinkageError failure) {
            LogUtils.getLogger().warn("Could not update Voxy scale box view", failure);
        }
    }

    void clear(ServerPlayer player) {
        update(player, null, null);
    }
}
