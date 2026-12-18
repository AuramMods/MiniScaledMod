package qouteall.mini_scaled;

import art.arcane.portalforge.api.PortalShips;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public record BoxAnchor(ResourceKey<Level> dimension, BlockPos storage, UUID vessel, BlockPos local, UUID parent) {
    public static BoxAnchor at(ServerLevel level, BlockPos pos) {
        var ship = PortalShips.containing(level, pos);
        var room = level.dimension() == ScaleBoxTravel.POCKETS ? ScaleBoxRecord.get(level.getServer()).containing(pos) : null;
        return new BoxAnchor(level.dimension(), pos.immutable(), ship == null ? null : ship.id(),
            ship == null ? pos.immutable() : ship.local(pos), room == null ? null : room.instance());
    }

    public boolean matches(ServerLevel level, BlockPos pos) {
        if (dimension != level.dimension()) return false;
        if (vessel == null) return storage.equals(pos);
        var ship = PortalShips.get(level, vessel);
        return ship == null ? storage.equals(pos) : ship.storage(local).equals(pos);
    }

    ReturnPoint resolve(MinecraftServer server) {
        if (vessel == null) return new ReturnPoint(dimension, storage);
        ServerLevel level = server.getLevel(dimension);
        var ship = level == null ? null : PortalShips.get(level, vessel);
        return ship == null ? null : new ReturnPoint(dimension, BlockPos.containing(ship.current().world(Vec3.atCenterOf(local))), ship.mount(storage));
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", dimension.location().toString());
        tag.putLong("storage", storage.asLong());
        if (vessel != null) {
            tag.putUUID("vessel", vessel);
            tag.putLong("local", local.asLong());
        }
        if (parent != null) tag.putUUID("parent", parent);
        return tag;
    }

    static BoxAnchor read(CompoundTag tag) {
        var dimension = ResourceLocation.tryParse(tag.getString("dimension"));
        if (dimension == null || !tag.contains("storage", CompoundTag.TAG_LONG)) return null;
        BlockPos storage = BlockPos.of(tag.getLong("storage"));
        UUID vessel = tag.hasUUID("vessel") ? tag.getUUID("vessel") : null;
        return new BoxAnchor(ResourceKey.create(Registries.DIMENSION, dimension), storage, vessel,
            vessel == null ? storage : BlockPos.of(tag.getLong("local")), tag.hasUUID("parent") ? tag.getUUID("parent") : null);
    }
}
