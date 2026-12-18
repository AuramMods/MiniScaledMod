package qouteall.mini_scaled.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class SceneActors {
    private record Actor(LivingEntity entity, Vec3 from, Vec3 to) {}
    private final Map<UUID, Actor> actors = new HashMap<>();
    private final Set<EntityType<?>> unsupported = new HashSet<>();
    private final MultiBufferSource.BufferSource buffer = MultiBufferSource.immediate(new BufferBuilder(65536));
    private long updated;
    private int interval;

    void clear() { actors.clear(); }

    static Vec3 position(CompoundTag tag) {
        return new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"));
    }

    void receive(CompoundTag tag, int rate) {
        var game = Minecraft.getInstance();
        if (game.level == null) return;
        interval = Math.max(1, rate);
        updated = game.level.getGameTime();
        Set<UUID> present = new HashSet<>();
        for (Tag value : tag.getList("actors", Tag.TAG_COMPOUND)) {
            CompoundTag sample = (CompoundTag) value;
            UUID id = sample.getUUID("id");
            var type = EntityType.byString(sample.getString("type")).orElse(null);
            if (type == null || unsupported.contains(type)) continue;
            Actor previous = actors.get(id);
            try {
                var entity = previous != null ? previous.entity : type == EntityType.PLAYER
                    ? new RemotePlayer(game.level, new GameProfile(id, sample.getString("name"))) : type.create(game.level);
                if (!(entity instanceof LivingEntity living)) continue;
                var point = position(sample);
                var before = previous == null ? point : previous.to;
                float yaw = sample.getFloat("yaw");
                living.setUUID(id);
                living.moveTo(point.x, point.y, point.z, yaw, sample.getFloat("pitch"));
                living.yBodyRot = living.yBodyRotO = living.yHeadRot = living.yHeadRotO = yaw;
                living.walkAnimation.update((float) Math.min(1, point.distanceTo(before) * 4 / interval), 0.8f);
                if (living instanceof net.minecraft.world.entity.AgeableMob mob) mob.setBaby(sample.getBoolean("baby"));
                actors.put(id, new Actor(living, before, point));
                present.add(id);
            } catch (RuntimeException incompatible) {
                unsupported.add(type);
                LogUtils.getLogger().warn("Cannot sample {} for scale box", type, incompatible);
            }
        }
        actors.keySet().retainAll(present);
    }

    void draw(PoseStack pose, Vec3 eye, float partial) {
        var game = Minecraft.getInstance();
        float progress = net.minecraft.util.Mth.clamp((game.level.getGameTime() - updated + partial) / interval, 0, 1);
        for (Actor actor : actors.values()) {
            if (unsupported.contains(actor.entity.getType())) continue;
            var point = actor.from.lerp(actor.to, progress).subtract(eye);
            PoseStack local = new PoseStack();
            local.last().pose().set(pose.last().pose());
            local.last().normal().set(pose.last().normal());
            local.translate(point.x, point.y, point.z);
            actor.entity.tickCount = (int) game.level.getGameTime();
            try {
                game.getEntityRenderDispatcher().getRenderer(actor.entity).render(actor.entity, actor.entity.getYRot(), partial, local, buffer, LightTexture.FULL_BRIGHT);
            } catch (RuntimeException incompatible) {
                unsupported.add(actor.entity.getType());
                LogUtils.getLogger().warn("Cannot render {} in scale box", actor.entity.getType(), incompatible);
            }
        }
        buffer.endBatch();
    }
}
