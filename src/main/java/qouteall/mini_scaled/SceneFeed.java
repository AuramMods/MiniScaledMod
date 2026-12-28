package qouteall.mini_scaled;

import art.arcane.portalforge.api.PortalShips;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaterniond;
import qouteall.mini_scaled.block.ScaleBoxPlaceholderBlockEntity;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = MiniScaledModInitializer.ID)
public final class SceneFeed {
    private static final TicketType<UUID> VIEW = TicketType.create("mini_scaled_view", UUID::compareTo, 40);
    private final ScaleBoxRecord record;
    private final Map<UUID, Viewer> viewers = new HashMap<>();
    private final Map<UUID, Exterior> scenes = new HashMap<>();
    private long nextRevision;

    private static final class Viewer {
        int rate = 2;
        int requestTick = -1;
        int watchTick = -1;
        BlockPos focus;
        BoxKey outside;
        BoxKey inside;
        final long[] revisions = new long[BoxPreview.LEVELS];
        boolean frozen;
        final BackgroundFeed background = new BackgroundFeed();
        final Lease inward = new Lease();

        void resetExterior() {
            Arrays.fill(revisions, 0);
            frozen = false;
        }
    }

    private static final class Lease {
        ServerLevel level;
        ChunkPos center;
        final UUID ticket = UUID.randomUUID();

        void renew(ServerLevel world, BlockPos pos) {
            ChunkPos next = new ChunkPos(pos);
            if (level != world || !next.equals(center)) release();
            level = world;
            center = next;
            level.getChunkSource().addRegionTicket(VIEW, center, 2, ticket);
        }

        void release() {
            if (level != null) level.getChunkSource().removeRegionTicket(VIEW, center, 2, ticket);
            level = null;
        }
    }

    SceneFeed(ScaleBoxRecord record) { this.record = record; }

    private Viewer viewer(ServerPlayer player) { return viewers.computeIfAbsent(player.getUUID(), ignored -> new Viewer()); }

    void watch(ServerPlayer player, SceneNetwork.Watch watch) {
        Viewer viewer = viewer(player);
        viewer.watchTick = player.tickCount;
        viewer.focus = watch.focus();
        int rate = watch.rate() == 0 ? 0 : watch.rate() == 5 ? 5 : 2;
        if (rate != viewer.rate) viewer.resetExterior();
        viewer.rate = rate;
    }

    void item(ServerPlayer player, UUID id) {
        Viewer viewer = viewer(player);
        if (viewer.requestTick == player.tickCount) return;
        viewer.requestTick = player.tickCount;
        var entry = record.find(id);
        if (entry == null || entry.host() != null || entry.snapshot() == null) return;
        boolean visible = player.getInventory().items.stream().anyMatch(stack -> matches(entry, stack))
            || matches(entry, player.getOffhandItem())
            || player.containerMenu.slots.stream().anyMatch(slot -> matches(entry, slot.getItem()))
            || matches(entry, player.containerMenu.getCarried());
        if (!visible) {
            visible = !player.level().getEntities(player, player.getBoundingBox().inflate(64), entity ->
                entity instanceof ItemEntity drop && matches(entry, drop.getItem()) || entity instanceof LivingEntity living &&
                    (matches(entry, living.getMainHandItem()) || matches(entry, living.getOffhandItem()))).isEmpty();
        }
        if (!visible) return;
        CompoundTag packet = entry.key().save();
        packet.putString("kind", "item");
        packet.put("preview", record.preview(entry.key()).encode());
        SceneNetwork.send(player, packet);
    }

    private static boolean matches(ScaleBoxRecord.Entry entry, ItemStack stack) {
        return stack.getItem() instanceof ScaleBoxEntranceItem && entry.accepts(stack.getTag());
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var viewer = ScaleBoxRecord.get(player.getServer()).scenes.viewers.remove(player.getUUID());
            if (viewer != null) {
                viewer.inward.release();
                viewer.background.clear(player);
            }
        }
    }

    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var viewer = ScaleBoxRecord.get(player.getServer()).scenes.viewer(player);
            viewer.focus = null;
            viewer.background.clear(player);
            viewer.inward.release();
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) ScaleBoxRecord.get(event.getServer()).scenes.update(event.getServer());
    }

    private void update(MinecraftServer server) {
        int tick = server.getTickCount();
        for (var player : server.getPlayerList().getPlayers()) {
            var viewer = viewer(player);
            var room = player.level().dimension() == ScaleBoxTravel.POCKETS ? record.find(record.containing(player.blockPosition())) : null;
            if (record.active(room) && record.evacuation(player.getUUID()) == null) {
                if (!room.key().equals(viewer.outside)) {
                    viewer.background.clear(player);
                    viewer.outside = room.key();
                    viewer.resetExterior();
                }
                if (!viewer.frozen) exterior(server, player, room, viewer, tick);
            } else if (viewer.outside != null) {
                viewer.background.clear(player);
                viewer.outside = null;
                SceneNetwork.send(player, new CompoundTag());
            }
            if (viewer.focus != null && player.tickCount - viewer.watchTick > 14) viewer.focus = null;
            if (viewer.focus == null || tick % 2 == 0) focus(player, viewer, server);
        }
        scenes.values().removeIf(scene -> {
            if (scene.used == tick) return false;
            scene.lease.release();
            return true;
        });
    }

    private void exterior(MinecraftServer server, ServerPlayer player, ScaleBoxRecord.Entry room, Viewer viewer, int tick) {
        boolean sample = viewer.revisions[0] == 0 || tick % (viewer.rate == 0 ? 10 : viewer.rate) == 0;
        CompoundTag packet = null;
        ListTag parents = new ListTag();
        int depth = 0;
        boolean background = false;
        // active() has already checked that this chain terminates at a placed host.
        while (room != null && depth < BoxPreview.LEVELS) {
            var parent = room.host().parent() == null ? null : record.find(room.host().parent());
            var scene = scenes.computeIfAbsent(room.key().instance(), ignored -> new Exterior());
            scene.used = tick;
            if (sample) {
                var frame = scene.sample(server, player, room, parent, tick);
                if (frame == null) break;
                if (viewer.revisions[depth] != scene.revision) {
                    frame.put("landscape", scene.landscape);
                    viewer.revisions[depth] = scene.revision;
                }
                if (depth == 0) packet = frame;
                else parents.add(frame);
                if (viewer.rate != 0 && parent == null && room.host().dimension() != ScaleBoxTravel.POCKETS) {
                    viewer.background.update(player, room.host().dimension().location(), scene.lease.center);
                    background = true;
                }
            }
            depth++;
            room = parent;
        }
        if (!sample) return;
        if (!background) viewer.background.clear(player);
        Arrays.fill(viewer.revisions, depth, viewer.revisions.length, 0);
        if (packet == null) return;
        if (!parents.isEmpty()) packet.put("parents", parents);
        SceneNetwork.send(player, packet);
        viewer.frozen = viewer.rate == 0 && (room == null || depth == BoxPreview.LEVELS);
    }

    private void focus(ServerPlayer player, Viewer viewer, MinecraftServer server) {
        var level = player.serverLevel();
        BlockPos pos = viewer.focus;
        var host = pos != null && level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof ScaleBoxPlaceholderBlockEntity box ? box : null;
        var entry = host == null ? null : record.find(host.previewKey());
        if (record.active(entry) && entry.generated() && viewer.rate != 0 && aimed(player, entry.host())) {
            ServerLevel pockets = server.getLevel(ScaleBoxTravel.POCKETS);
            if (pockets == null) return;
            viewer.inside = entry.key();
            int size = entry.key().size();
            viewer.inward.renew(pockets, entry.origin().offset(size / 2, 0, size / 2));
            if (server.getTickCount() % 10 == 0 && pockets.hasChunksAt(entry.origin(), entry.origin().offset(size - 1, 0, size - 1))) {
                record.refresh(pockets, entry.key());
                host.sync();
            }
            CompoundTag packet = entry.key().save();
            packet.putString("kind", "inside");
            packet.putLong("origin", entry.origin().asLong());
            packet.putLong("host", pos.asLong());
            packet.put("actors", actors(pockets, new AABB(entry.origin(), entry.origin().offset(size, size, size)), player));
            SceneNetwork.send(player, packet);
        } else if (viewer.inside != null) {
            viewer.inward.release();
            viewer.inside = null;
            var clear = new CompoundTag();
            clear.putString("kind", "inside");
            SceneNetwork.send(player, clear);
        }
    }

    private static boolean aimed(ServerPlayer player, BoxAnchor anchor) {
        Vec3 eye = player.getEyePosition();
        Vec3 center = Vec3.atCenterOf(anchor.storage());
        if (anchor.vessel() != null) {
            var ship = PortalShips.get(player.level(), anchor.vessel());
            if (ship == null) return false;
            center = ship.current().world(Vec3.atCenterOf(anchor.local()));
        }
        if (eye.distanceToSqr(center) > 65 * 65) return false;
        Vec3 end = eye.add(player.getLookAngle().scale(eye.distanceTo(center) + 1));
        if (AABB.ofSize(center, 2.5, 2.5, 2.5).clip(eye, end).isEmpty() && eye.distanceToSqr(center) > 3) return false;
        var hit = player.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getBlockPos().equals(anchor.storage()) || anchor.vessel() != null && hit.getLocation().distanceToSqr(eye) >= eye.distanceToSqr(center) - 2;
    }

    private static ListTag actors(ServerLevel level, AABB bounds, ServerPlayer viewer) {
        ListTag list = new ListTag();
        var visible = new ArrayList<LivingEntity>();
        level.getEntities(EntityTypeTest.forClass(LivingEntity.class), bounds,
            entity -> entity != viewer && !entity.isInvisibleTo(viewer) && !entity.isSpectator(), visible, 32);
        for (LivingEntity entity : visible) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("id", entity.getUUID());
            tag.putString("type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
            if (entity instanceof Player player) tag.putString("name", player.getGameProfile().getName());
            writePosition(tag, entity.position());
            tag.putFloat("yaw", entity.getYRot());
            tag.putFloat("pitch", entity.getXRot());
            tag.putBoolean("baby", entity.isBaby());
            list.add(tag);
        }
        return list;
    }

    static void writePosition(CompoundTag tag, Vec3 point) {
        tag.putDouble("x", point.x);
        tag.putDouble("y", point.y);
        tag.putDouble("z", point.z);
    }

    private final class Exterior {
        final Lease lease = new Lease();
        int used;
        int sampled = -100;
        long revision;
        BoxPreview ground;
        BoxPreview deck;
        int[] surface;
        BlockPos start;
        BoxAnchor anchor;
        CompoundTag landscape;

        CompoundTag sample(MinecraftServer server, ServerPlayer player, ScaleBoxRecord.Entry entry,
                           ScaleBoxRecord.Entry parent, int tick) {
            var host = entry.host();
            var level = server.getLevel(host.dimension());
            if (level == null) return null;
            var ship = host.vessel() == null ? null : PortalShips.get(level, host.vessel());
            if (host.vessel() != null && ship == null) {
                if (entry.lastSite() != null) lease.renew(level, entry.lastSite().pos());
                return null;
            }
            Vec3 center = ship == null ? Vec3.atCenterOf(host.storage()) : ship.current().world(Vec3.atCenterOf(host.local()));
            BlockPos block = BlockPos.containing(center);
            lease.renew(level, block);
            if (!level.hasChunkAt(block) || !level.hasChunkAt(host.storage()) || !(level.getBlockEntity(host.storage()) instanceof ScaleBoxPlaceholderBlockEntity actual)
                || !entry.key().equals(actual.previewKey())) return null;
            boolean distant = host.parent() == null && level.dimension() != ScaleBoxTravel.POCKETS;
            boolean moved = !host.equals(anchor) || start == null || parent == null && !start.offset(16, 16, 16).closerThan(block, 5);
            if (moved || tick - sampled >= 10) {
                sampled = tick;
                anchor = host;
                // Even the largest parent fits in one sample. Keep its far wall in
                // the depth pass when the child sits against the opposite wall.
                if (moved) start = parent == null ? block.offset(-16, -16, -16) : parent.origin();
                var key = new BoxKey(entry.key().instance(), 32, entry.key().color());
                var terrain = capture(level, key, start, moved ? null : ground);
                var hull = ship == null ? null : capture(level, key, host.storage().offset(-16, -16, -16), deck);
                int[] heights = host.parent() == null ? surface(level, start) : null;
                if (moved || terrain != ground || deck != hull || !Arrays.equals(surface, heights)) {
                    ground = terrain;
                    deck = hull;
                    surface = heights;
                    landscape = new CompoundTag();
                    if (distant) {
                        landscape.putString("dimension", level.dimension().location().toString());
                        landscape.putInt("minY", level.getMinBuildHeight());
                        landscape.putInt("maxY", level.getMaxBuildHeight());
                    }
                    landscape.putLong("start", start.asLong());
                    landscape.put("terrain", ground.encode());
                    if (deck != null) landscape.put("deck", deck.encode());
                    if (surface != null) landscape.putIntArray("surface", surface);
                    // Recreated scenes and different ancestors must never share a viewer's cached revision.
                    revision = ++nextRevision;
                }
            }
            CompoundTag packet = entry.key().save();
            packet.putString("kind", "outside");
            packet.putLong("origin", entry.origin().asLong());
            writePosition(packet, center);
            Quaterniond rotation = ship == null ? new Quaterniond() : ship.current().rotation();
            packet.putFloat("qx", (float) rotation.x);
            packet.putFloat("qy", (float) rotation.y);
            packet.putFloat("qz", (float) rotation.z);
            packet.putFloat("qw", (float) rotation.w);
            packet.putInt("sky", level.getBiome(block).value().getSkyColor());
            packet.putFloat("time", level.getTimeOfDay(1));
            packet.putFloat("rain", level.getRainLevel(1));
            packet.putBoolean("ceiling", level.dimensionType().hasCeiling());
            int size = parent == null ? 0 : parent.key().size();
            var bounds = parent == null ? AABB.ofSize(center, 48, 48, 48)
                : new AABB(parent.origin(), parent.origin().offset(size, size, size));
            packet.put("actors", actors(level, bounds, player));
            return packet;
        }

        private BoxPreview capture(ServerLevel level, BoxKey key, BlockPos corner, BoxPreview previous) {
            var view = new Sample(level, corner, anchor.storage());
            var blocks = BoxSnapshot.capture(view, corner, 32, previous == null ? null : previous.snapshots().get(key));
            var snapshots = new HashMap<BoxKey, BoxSnapshot>();
            snapshots.put(key, blocks);
            int remaining = 32 * 32 * 32;
            for (var child : blocks.children()) {
                if (snapshots.size() == 64 || remaining == 0) break;
                if (child.instance().equals(key.instance()) || child.volume() > remaining || snapshots.containsKey(child)) continue;
                var entry = record.find(child);
                if (entry == null || entry.snapshot() == null) continue;
                snapshots.put(child, entry.snapshot());
                remaining -= child.volume();
            }
            return previous != null && previous.snapshots().equals(snapshots) ? previous : new BoxPreview(key, snapshots);
        }

        private static int[] surface(ServerLevel level, BlockPos start) {
            int[] samples = new int[32 * 32];
            var cursor = new BlockPos.MutableBlockPos();
            for (int index = 0; index < samples.length; index++) {
                int column = start.getX() - 16 + index % 32 * 2;
                int depth = start.getZ() - 16 + index / 32 * 2;
                var chunk = level.getChunkSource().getChunkNow(column >> 4, depth >> 4);
                if (chunk == null) continue;
                int row = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, column & 15, depth & 15);
                if (row < level.getMinBuildHeight()) continue;
                var state = chunk.getBlockState(cursor.set(column, row, depth));
                samples[index] = (row + 1 - start.getY()) << 16 | (state.liquid() ? 256 : 0) | state.getMapColor(level, cursor).id + 1;
            }
            return samples;
        }
    }

    private static final class Sample implements BlockGetter {
        private final ServerLevel level;
        private final BlockPos excluded;
        private final ChunkPos base;
        private final LevelChunk[] chunks = new LevelChunk[9];

        Sample(ServerLevel level, BlockPos corner, BlockPos excluded) {
            this.level = level;
            this.excluded = excluded;
            base = new ChunkPos(corner);
            for (int index = 0; index < chunks.length; index++) {
                chunks[index] = level.getChunkSource().getChunkNow(base.x + index % 3, base.z + index / 3);
            }
        }

        private LevelChunk chunk(BlockPos pos) {
            return chunks[(pos.getX() >> 4) - base.x + 3 * ((pos.getZ() >> 4) - base.z)];
        }

        public BlockState getBlockState(BlockPos pos) {
            if (excluded.equals(pos)) return Blocks.AIR.defaultBlockState();
            var chunk = chunk(pos);
            if (chunk == null) return Blocks.AIR.defaultBlockState();
            var state = chunk.getBlockState(pos);
            return state.is(MiniScaledRegistries.BARRIER.get()) ? Blocks.AIR.defaultBlockState() : state;
        }

        public BlockEntity getBlockEntity(BlockPos pos) {
            var chunk = chunk(pos);
            return chunk == null ? null : chunk.getBlockEntity(pos);
        }
        public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        public int getHeight() { return level.getHeight(); }
        public int getMinBuildHeight() { return level.getMinBuildHeight(); }
    }
}
