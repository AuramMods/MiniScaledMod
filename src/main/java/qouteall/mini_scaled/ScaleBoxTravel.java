package qouteall.mini_scaled;

import art.arcane.portalforge.api.PortalShips;
import art.arcane.portalforge.api.PortalTraverseEvent;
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
import net.minecraft.world.item.ItemStack;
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
        MinecraftServer server = player.serverLevel().getServer();
        var record = ScaleBoxRecord.get(server);
        if (!record.active(record.find(key)) || record.evacuation(player.getUUID()) != null) {
            player.displayClientMessage(Component.translatable("mini_scaled.invalid"), true);
            return;
        }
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
        BlockPos origin = record.open(pockets, key).origin();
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
            record.occupy(player.getUUID(), key);
            player.displayClientMessage(Component.translatable("mini_scaled.inside"), false);
        }
    }

    public static boolean exit(ServerPlayer player) {
        if (player.level().dimension() != POCKETS) return false;
        MinecraftServer server = player.serverLevel().getServer();
        var record = ScaleBoxRecord.get(server);
        var room = record.find(record.containing(player.blockPosition()));
        ReturnPoint forced = record.evacuation(player.getUUID());
        var history = ReturnPoint.read(player.getPersistentData());
        if (forced != null) {
            history.clear();
            history.push(forced);
        } else if (room != null && room.host() != null) {
            var current = room.host().resolve(server);
            if (current == null) current = room.lastSite();
            if (current != null) {
                if (!history.isEmpty() && history.peek().dimension() == current.dimension()) history.pop();
                history.push(current);
            }
        } else if (room != null && room.lastSite() != null) {
            history.clear();
            history.push(room.lastSite());
        }
        while (!history.isEmpty()) {
            ReturnPoint point = history.pop();
            ServerLevel home = server.getLevel(point.dimension());
            if (home == null) continue;
            if (point.dimension() == POCKETS) {
                BoxKey parent = record.containing(point.pos());
                if (parent == null || !record.active(record.find(parent))) continue;
                Vec3 target = pocketLanding(home, record.find(parent).origin(), parent.size(), point.pos());
                if (target == null) {
                    var outer = record.find(parent).host().resolve(server);
                    if (outer != null) history.push(outer);
                    continue;
                }
                refresh(player);
                if (!teleport(player, home, target)) return false;
                ReturnPoint.save(player.getPersistentData(), history);
                record.occupy(player.getUUID(), null);
                record.occupy(player.getUUID(), parent);
                return true;
            }
            Vec3 target = deckLanding(home, point);
            if (target == null) target = findLanding(home, BlockPos.withinManhattan(point.pos(), 4, 4, 4), pos -> true);
            if (target != null) return leave(player, home, target, record);
        }
        ServerLevel home = server.overworld();
        BlockPos spawn = home.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, home.getSharedSpawnPos());
        Vec3 target = findLanding(home, BlockPos.withinManhattan(spawn, 8, 8, 8), pos -> true);
        if (target == null) {
            player.displayClientMessage(Component.translatable("mini_scaled.no_return"), true);
            return false;
        }
        return leave(player, home, target, record);
    }

    private static boolean leave(ServerPlayer player, ServerLevel home, Vec3 target, ScaleBoxRecord record) {
        if (!teleport(player, home, target)) return false;
        record.occupy(player.getUUID(), null);
        ReturnPoint.save(player.getPersistentData(), List.of());
        return true;
    }

    static ItemStack remove(MinecraftServer server, ScaleBoxRecord record, ScaleBoxRecord.Entry entry, ReturnPoint site, boolean drop) {
        ServerLevel pockets = server.getLevel(POCKETS);
        if (site == null) site = new ReturnPoint(Level.OVERWORLD, server.overworld().getSharedSpawnPos());
        if (pockets != null) {
            if (pockets.hasChunksAt(entry.origin(), entry.origin().offset(entry.key().size() - 1, 0, entry.key().size() - 1))) record.refresh(pockets, entry.key());
            for (var player : pockets.players()) {
                var room = record.containing(player.blockPosition());
                if (room != null) record.occupy(player.getUUID(), room);
            }
        }
        ItemStack stack = record.pack(entry, site, drop);
        if (pockets != null) {
            for (var player : List.copyOf(pockets.players())) {
                if (record.evacuation(player.getUUID()) != null) exit(player);
            }
        }
        return stack;
    }

    @Nullable
    private static Vec3 pocketLanding(ServerLevel level, BlockPos origin, int size, BlockPos preferred) {
        return findLanding(level, BlockPos.withinManhattan(preferred, size - 1, size - 1, size - 1),
            pos -> ScaleBoxGeneration.contains(origin, size, pos));
    }

    @Nullable
    static Vec3 deckLanding(ServerLevel level, ReturnPoint point) {
        var mount = point.mount();
        if (mount == null) return null;
        var ship = PortalShips.get(level, mount.vessel());
        if (ship == null) return null;
        var frame = ship.current();
        if (!Vec3.atCenterOf(point.pos()).closerThan(frame.world(Vec3.atCenterOf(mount.support())), 2)) return null;
        var up = frame.worldVector(new Vec3(0, 1, 0));
        if (up.y < .7) return null;
        double clearance = EntityType.PLAYER.getWidth() * .5 * (Math.abs(up.x) + Math.abs(up.z)) / up.y + .01;
        for (var cell : BlockPos.withinManhattan(ship.storage(mount.support()), 4, 4, 4)) {
            if (!level.hasChunkAt(cell) || !dry(level, cell)) continue;
            var deck = DismountHelper.findSafeDismountLocation(EntityType.PLAYER, level, cell, true);
            if (deck == null) continue;
            var landing = frame.world(ship.local(deck)).add(0, clearance, 0);
            var bounds = EntityType.PLAYER.getDimensions().makeBoundingBox(landing);
            var feet = BlockPos.containing(landing);
            if (level.getWorldBorder().isWithinBounds(bounds) && dry(level, feet) && !EntityType.PLAYER.isBlockDangerous(level.getBlockState(feet))
                && level.noCollision(bounds) && level.players().stream().noneMatch(other -> !other.isSpectator() && other.getBoundingBox().intersects(bounds))) return landing;
        }
        return null;
    }

    private static boolean dry(ServerLevel level, BlockPos pos) {
        return level.getFluidState(pos).isEmpty() && level.getFluidState(pos.above()).isEmpty();
    }

    @Nullable
    private static Vec3 findLanding(ServerLevel level, Iterable<BlockPos> positions, Predicate<BlockPos> inside) {
        Vec3 shared = null;
        for (BlockPos candidate : positions) {
            if (!inside.test(candidate)) continue;
            if (!dry(level, candidate)) continue;
            Vec3 landing = DismountHelper.findSafeDismountLocation(EntityType.PLAYER, level, candidate, true);
            if (landing == null) continue;
            var bounds = EntityType.PLAYER.getDimensions().makeBoundingBox(landing);
            if (level.players().stream().noneMatch(other -> !other.isSpectator() && other.getBoundingBox().intersects(bounds))) return landing;
            if (shared == null) shared = landing;
        }
        return shared;
    }

    private static boolean teleport(ServerPlayer player, ServerLevel level, Vec3 target) {
        player.teleportTo(level, target.x, target.y, target.z, player.getYRot(), player.getXRot());
        if (player.level() != level || player.position().distanceToSqr(target) > 1) return false;
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        return true;
    }

    private static void refresh(ServerPlayer player) {
        ScaleBoxRecord record = ScaleBoxRecord.get(player.serverLevel().getServer());
        BoxKey key = record.containing(player.blockPosition());
        if (key != null) record.refresh(player.serverLevel(), key);
    }

    private static boolean packed(ScaleBoxRecord record, BoxKey key) {
        var entry = record.find(key);
        return entry != null && !entry.unclaimed() && !record.active(entry);
    }

    @SubscribeEvent
    public static void traversing(PortalTraverseEvent event) {
        if (event.destination() != POCKETS) return;
        var player = event.player();
        var record = ScaleBoxRecord.get(player.serverLevel().getServer());
        if (packed(record, record.containing(BlockPos.containing(event.arrival())))) {
            event.setCanceled(true);
            player.displayClientMessage(Component.translatable("mini_scaled.packed"), true);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
            || player.level().dimension() != POCKETS) return;
        var record = ScaleBoxRecord.get(player.serverLevel().getServer());
        var room = record.containing(player.blockPosition());
        if (record.evacuation(player.getUUID()) != null || player.getY() < 60 || packed(record, room)) {
            if (player.tickCount % 10 == 0 && !exit(player)) {
                player.fallDistance = 0;
                player.setDeltaMovement(Vec3.ZERO);
            }
            return;
        }
        if (room != null) record.occupy(player.getUUID(), room);
        if (player.tickCount % 20 == 0) refresh(player);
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
            ScaleBoxRecord.get(player.serverLevel().getServer()).occupy(player.getUUID(), null);
        }
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.level().dimension() == POCKETS) {
            var record = ScaleBoxRecord.get(player.serverLevel().getServer());
            var room = record.containing(player.blockPosition());
            if (room != null) record.occupy(player.getUUID(), room);
            refresh(player);
        }
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var record = ScaleBoxRecord.get(player.serverLevel().getServer());
        if (player.level().dimension() != POCKETS) record.occupy(player.getUUID(), null);
        else if (record.evacuation(player.getUUID()) != null) exit(player);
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("miniscaled").then(Commands.literal("exit")
            .executes(context -> exit(context.getSource().getPlayerOrException()) ? 1 : 0)));
    }
}
