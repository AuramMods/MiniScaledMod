package qouteall.mini_scaled;

import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerSetSpawnEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;

@Mod.EventBusSubscriber(modid = MiniScaledModInitializer.ID)
public final class ScaleBoxTravel {
    public static final ResourceKey<Level> POCKETS = ResourceKey.create(Registries.DIMENSION,
        ResourceLocation.fromNamespaceAndPath(MiniScaledModInitializer.ID, "pockets"));
    private static final Map<ServerPlayer, ReturnPoint> INCOMING = new WeakHashMap<>();

    public static void enter(ServerPlayer player, BoxKey key) {
        if (!key.owner().equals(player.getUUID())) {
            player.displayClientMessage(Component.translatable("mini_scaled.access_denied"), true);
            return;
        }
        MinecraftServer server = player.serverLevel().getServer();
        ServerLevel pockets = server.getLevel(POCKETS);
        if (pockets == null) {
            player.displayClientMessage(Component.translatable("mini_scaled.unavailable"), true);
            return;
        }
        boolean nested = player.level() == pockets;
        var history = ReturnPoint.read(player.getPersistentData());
        if (nested && history.size() >= ReturnPoint.LIMIT) {
            player.displayClientMessage(Component.translatable("mini_scaled.too_deep", ReturnPoint.LIMIT), true);
            return;
        }
        BlockPos origin = ScaleBoxRecord.get(server).open(pockets, key).origin();
        BlockPos center = origin.offset(key.size() / 2, 0, key.size() / 2);
        Vec3 target = pocketLanding(pockets, origin, key.size(), center);
        if (target == null) {
            player.displayClientMessage(Component.translatable("mini_scaled.full"), true);
            return;
        }
        if (nested) {
            refresh(player);
            history.push(new ReturnPoint(POCKETS, player.blockPosition()));
        }
        if (teleport(player, pockets, target)) {
            if (nested) ReturnPoint.save(player.getPersistentData(), history);
            player.displayClientMessage(Component.translatable("mini_scaled.inside"), false);
        }
    }

    public static boolean exit(ServerPlayer player) {
        if (player.level().dimension() != POCKETS) return false;
        MinecraftServer server = player.serverLevel().getServer();
        var history = ReturnPoint.read(player.getPersistentData());
        while (!history.isEmpty()) {
            ReturnPoint point = history.pop();
            ServerLevel home = server.getLevel(point.dimension());
            if (home == null) continue;
            if (point.dimension() == POCKETS) {
                ScaleBoxRecord record = ScaleBoxRecord.get(server);
                BoxKey parent = record.containing(point.pos());
                if (parent == null) continue;
                Vec3 target = pocketLanding(home, record.find(parent).origin(), parent.size(), point.pos());
                if (target == null) continue;
                refresh(player);
                if (!teleport(player, home, target)) return false;
                ReturnPoint.save(player.getPersistentData(), history);
                return true;
            }
            Vec3 target = findLanding(home, BlockPos.withinManhattan(point.pos(), 4, 4, 4), pos -> true);
            if (target != null) return teleport(player, home, target);
        }
        ServerLevel home = server.overworld();
        BlockPos spawn = home.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, home.getSharedSpawnPos());
        Vec3 target = findLanding(home, BlockPos.withinManhattan(spawn, 8, 8, 8), pos -> true);
        if (target == null) {
            player.displayClientMessage(Component.translatable("mini_scaled.no_return"), true);
            return false;
        }
        return teleport(player, home, target);
    }

    @Nullable
    private static Vec3 pocketLanding(ServerLevel level, BlockPos origin, int size, BlockPos preferred) {
        return findLanding(level, BlockPos.withinManhattan(preferred, size - 1, size - 1, size - 1),
            pos -> ScaleBoxGeneration.contains(origin, size, pos));
    }

    @Nullable
    private static Vec3 findLanding(ServerLevel level, Iterable<BlockPos> positions, Predicate<BlockPos> inside) {
        for (BlockPos candidate : positions) {
            if (!inside.test(candidate)) continue;
            if (!level.getFluidState(candidate).isEmpty() || !level.getFluidState(candidate.above()).isEmpty()) continue;
            Vec3 landing = DismountHelper.findSafeDismountLocation(EntityType.PLAYER, level, candidate, true);
            if (landing != null) return landing;
        }
        return null;
    }

    private static boolean teleport(ServerPlayer player, ServerLevel level, Vec3 target) {
        player.teleportTo(level, target.x, target.y, target.z, player.getYRot(), player.getXRot());
        if (player.level() != level) return false;
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        return true;
    }

    private static void refresh(ServerPlayer player) {
        ScaleBoxRecord record = ScaleBoxRecord.get(player.serverLevel().getServer());
        BoxKey key = record.containing(player.blockPosition());
        if (key != null) record.refresh(player.serverLevel(), key);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
            || player.level().dimension() != POCKETS || player.tickCount % 20 != 0) return;
        if (player.getY() < 60) exit(player);
        else refresh(player);
    }

    @SubscribeEvent
    public static void settingSpawn(PlayerSetSpawnEvent event) {
        if (event.getSpawnLevel() == POCKETS && event.getNewSpawn() != null && !event.isForced()) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void travelling(EntityTravelToDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.level().dimension() == POCKETS) refresh(player);
        else if (event.getDimension() == POCKETS) {
            INCOMING.put(player, new ReturnPoint(player.level().dimension(), player.blockPosition()));
        }
    }

    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ReturnPoint source = INCOMING.remove(player);
        if (event.getTo() == POCKETS && source != null && source.dimension() == event.getFrom()) {
            ReturnPoint.save(player.getPersistentData(), List.of(source));
        } else if (event.getFrom() == POCKETS) {
            ReturnPoint.save(player.getPersistentData(), List.of());
        }
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.level().dimension() == POCKETS) refresh(player);
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("miniscaled").then(Commands.literal("exit")
            .executes(context -> exit(context.getSource().getPlayerOrException()) ? 1 : 0)));
    }
}
