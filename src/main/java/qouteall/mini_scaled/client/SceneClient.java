package qouteall.mini_scaled.client;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderHighlightEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import qouteall.mini_scaled.BoxKey;
import qouteall.mini_scaled.BoxPreview;
import qouteall.mini_scaled.MiniScaledModInitializer;
import qouteall.mini_scaled.MiniScaledRegistries;
import qouteall.mini_scaled.ScaleBoxTravel;
import qouteall.mini_scaled.SceneNetwork;
import qouteall.mini_scaled.ViewSettings;
import qouteall.mini_scaled.block.ScaleBoxPlaceholderBlockEntity;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Mod.EventBusSubscriber(modid = MiniScaledModInitializer.ID, value = Dist.CLIENT)
public final class SceneClient {
    private static final Cache<UUID, BoxPreview> ITEMS = CacheBuilder.newBuilder().maximumWeight(524288)
        .weigher((UUID id, BoxPreview preview) -> preview.snapshots().keySet().stream().mapToInt(key -> key.size() * key.size() * key.size()).sum() + 512).build();
    private static final Cache<UUID, Boolean> REQUESTED = CacheBuilder.newBuilder().maximumSize(256).expireAfterWrite(4, TimeUnit.SECONDS).build();
    private static final Set<UUID> queue = new LinkedHashSet<>();
    private static final ThreadLocal<DyeColor> HELD_SHELL = new ThreadLocal<>();
    private static final Method ZOOM = zoomMethod();
    private static final ExteriorRenderer exterior = new ExteriorRenderer();
    private static final SceneActors interior = new SceneActors();
    private static BlockPos focus;
    private static BlockPos insideOrigin;
    private static BoxKey inside;
    private static int rate = -1;
    private static int ticks;

    private static Method zoomMethod() {
        try {
            return Class.forName("dev.nolij.zume.api.platform.v1.ZumeAPI", false, SceneClient.class.getClassLoader()).getMethod("isActive");
        } catch (ReflectiveOperationException | LinkageError missing) {
            return null;
        }
    }

    private static boolean zoomed() {
        if (ZOOM == null) return false;
        try {
            return Boolean.TRUE.equals(ZOOM.invoke(null));
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return false;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void renderHand(RenderHandEvent event) {
        ItemStack stack = event.getItemStack();
        if (!event.isCanceled() && stack.getItem() instanceof ScaleBoxEntranceItem) {
            HELD_SHELL.set(ScaleBoxEntranceItem.variant(stack).color());
        } else {
            HELD_SHELL.remove();
        }
    }

    static int takeHeldShellTint() {
        DyeColor color = HELD_SHELL.get();
        HELD_SHELL.remove();
        return color == null ? -1 : color.getFireworkColor();
    }

    @SubscribeEvent
    public static void endFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.END) HELD_SHELL.remove();
    }

    static BoxPreview item(ItemStack stack) {
        if (!stack.hasTag() || !stack.getTag().hasUUID("instance") || stack.getTag().getBoolean("emptyPreview")) return null;
        UUID id = stack.getTag().getUUID("instance");
        BoxPreview preview = ITEMS.getIfPresent(id);
        if (preview != null && stack.getTag().hasUUID("previewVersion") && !preview.revision().equals(stack.getTag().getUUID("previewVersion"))) preview = null;
        if (preview == null && REQUESTED.getIfPresent(id) == null && queue.size() < 64) queue.add(id);
        return preview;
    }

    public static void receive(CompoundTag tag) {
        var key = BoxKey.read(tag);
        switch (tag.getString("kind")) {
            case "item" -> {
                if (key == null) return;
                var preview = BoxPreview.decode(key, tag.getCompound("preview"));
                if (preview != null) ITEMS.put(key.instance(), preview);
            }
            case "outside" -> {
                if (key != null) exterior.receive(key, tag);
            }
            case "inside" -> {
                if (key == null || !BlockPos.of(tag.getLong("host")).equals(focus)) {
                    inside = null;
                    interior.clear();
                    return;
                }
                inside = key;
                insideOrigin = BlockPos.of(tag.getLong("origin"));
                interior.receive(tag, 2);
            }
            default -> exterior.close();
        }
    }

    private static BlockPos target(Minecraft game) {
        if (game.screen != null || !ViewSettings.CLOSE_UP.get() || ViewSettings.rate() == 0) return null;
        boolean zoom = zoomed();
        Vec3 eye = game.player.getEyePosition();
        HitResult hit = game.hitResult;
        if (zoom && (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK
            || !(game.level.getBlockEntity(block.getBlockPos()) instanceof ScaleBoxPlaceholderBlockEntity))) {
            hit = game.level.clip(new ClipContext(eye, eye.add(game.player.getLookAngle().scale(64)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, game.player));
        }
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) return null;
        BlockPos pos = block.getBlockPos();
        if (!(game.level.getBlockEntity(pos) instanceof ScaleBoxPlaceholderBlockEntity)) return null;
        Vec3 point = art.arcane.portalforge.api.PortalShips.hitPoint(game.level, block, game.getFrameTime());
        return eligible(eye.distanceTo(point), zoom, pos.equals(focus)) ? pos.immutable() : null;
    }

    static boolean eligible(double distance, boolean zooming, boolean current) {
        return distance <= (zooming ? 64 : current ? 2.35 : 2.0);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        var game = Minecraft.getInstance();
        if (event.phase != TickEvent.Phase.END || game.player == null || game.level == null) return;
        if (game.level.dimension() != ScaleBoxTravel.POCKETS) exterior.close();
        ticks++;
        var next = target(game);
        if (!Objects.equals(next, focus) || rate != ViewSettings.rate() || next != null && ticks % 7 == 0) {
            if (!Objects.equals(next, focus)) {
                interior.clear();
                inside = null;
            }
            rate = ViewSettings.rate();
            focus = next;
            SceneNetwork.watch(focus, rate);
        }
        if (!queue.isEmpty()) {
            var iterator = queue.iterator();
            UUID id = iterator.next();
            iterator.remove();
            REQUESTED.put(id, true);
            SceneNetwork.request(id);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        var game = Minecraft.getInstance();
        if (game.level == null || game.player == null) return;
        if (game.level.dimension() == ScaleBoxTravel.POCKETS) exterior.render(event);
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || inside == null || focus == null) return;
        if (!(game.level.getBlockEntity(focus) instanceof ScaleBoxPlaceholderBlockEntity host) || !inside.equals(host.key())) return;
        var pose = event.getPoseStack();
        Vec3 corner = Vec3.atLowerCornerOf(focus);
        var ship = art.arcane.portalforge.api.PortalShips.containing(game.level, focus);
        var frame = ship == null ? null : art.arcane.portalforge.api.PortalShips.render(game.level, ship.id(), event.getPartialTick());
        if (frame != null) corner = frame.world(ship.local(corner));
        var relative = corner.subtract(event.getCamera().getPosition());
        pose.pushPose();
        pose.translate(relative.x, relative.y, relative.z);
        if (frame != null) pose.mulPose(new org.joml.Quaternionf(frame.rotation()));
        float scale = 1f / inside.size();
        pose.scale(scale, scale, scale);
        interior.draw(pose, Vec3.atLowerCornerOf(insideOrigin), event.getPartialTick());
        pose.popPose();
    }

    @SubscribeEvent
    public static void highlight(RenderHighlightEvent.Block event) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.dimension() == ScaleBoxTravel.POCKETS && level.getBlockState(event.getTarget().getBlockPos()).is(MiniScaledRegistries.BARRIER.get())) {
            event.setCanceled(true);
        }
    }

    static void reload() {
        exterior.reload();
        ITEMS.invalidateAll();
        REQUESTED.invalidateAll();
        queue.clear();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(MiniScaledRegistries.HOST.get().defaultBlockState());
        if (model instanceof MiniatureModel miniature) miniature.clear();
        reload();
        exterior.close();
        interior.clear();
        focus = null;
        inside = null;
        rate = -1;
    }
}
