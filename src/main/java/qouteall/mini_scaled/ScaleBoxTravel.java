package qouteall.mini_scaled;

import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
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
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerSetSpawnEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

@Mod.EventBusSubscriber(modid = MiniScaledModInitializer.ID)
public final class ScaleBoxTravel {
    public static final ResourceKey<Level> POCKETS = ResourceKey.create(Registries.DIMENSION,
        ResourceLocation.fromNamespaceAndPath(MiniScaledModInitializer.ID, "pockets"));
    private static final String VISIT = "mini_scaled:visit";

    public static void enter(ServerPlayer player, BoxKey key) {
        if (player.level().dimension() == POCKETS || !key.owner().equals(player.getUUID())) {
            player.displayClientMessage(Component.translatable("mini_scaled.access_denied"), true);
            return;
        }
        MinecraftServer server = player.serverLevel().getServer();
        ServerLevel pockets = server.getLevel(POCKETS);
        if (pockets == null) {
            player.displayClientMessage(Component.translatable("mini_scaled.unavailable"), true);
            return;
        }
        BlockPos origin = ScaleBoxRecord.get(server).open(pockets, key).origin();
        BlockPos center = origin.offset(key.size() / 2, 0, key.size() / 2);
        Vec3 target = findLanding(pockets, BlockPos.withinManhattan(center, key.size() / 2, key.size() - 1, key.size() / 2),
            pos -> ScaleBoxGeneration.contains(origin, key.size(), pos));
        if (target == null) {
            player.displayClientMessage(Component.translatable("mini_scaled.full"), true);
            return;
        }
        CompoundTag visit = key.save();
        visit.putString("dimension", player.level().dimension().location().toString());
        visit.putLong("pos", player.blockPosition().asLong());
        if (teleport(player, pockets, target)) {
            player.getPersistentData().put(VISIT, visit);
            player.displayClientMessage(Component.translatable("mini_scaled.inside"), false);
        }
    }

    public static boolean exit(ServerPlayer player) {
        if (player.level().dimension() != POCKETS) return false;
        CompoundTag visit = player.getPersistentData().getCompound(VISIT);
        MinecraftServer server = player.serverLevel().getServer();
        ResourceLocation dimension = ResourceLocation.tryParse(visit.getString("dimension"));
        ServerLevel home = dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        Vec3 target = home == null || home.dimension() == POCKETS ? null :
            findLanding(home, BlockPos.withinManhattan(BlockPos.of(visit.getLong("pos")), 4, 4, 4), pos -> true);
        if (target == null) {
            home = server.overworld();
            BlockPos spawn = home.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, home.getSharedSpawnPos());
            target = findLanding(home, BlockPos.withinManhattan(spawn, 8, 8, 8), pos -> true);
        }
        if (target == null) {
            player.displayClientMessage(Component.translatable("mini_scaled.no_return"), true);
            return false;
        }
        return teleport(player, home, target);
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
        BoxKey key = BoxKey.read(player.getPersistentData().getCompound(VISIT));
        MinecraftServer server = player.serverLevel().getServer();
        ServerLevel pockets = server.getLevel(POCKETS);
        if (key != null && pockets != null) ScaleBoxRecord.get(server).refresh(pockets, key);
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

    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getFrom() == POCKETS && event.getEntity() instanceof ServerPlayer player) {
            refresh(player);
            player.getPersistentData().remove(VISIT);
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
