package qouteall.mini_scaled;

import art.arcane.portalforge.api.PortalShipMove;
import art.arcane.portalforge.api.PortalShipRemoved;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import qouteall.mini_scaled.block.ScaleBoxPlaceholderBlockEntity;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = MiniScaledModInitializer.ID)
public final class BoxLifecycle {
    private final ScaleBoxRecord record;
    private final List<Removal> removals = new ArrayList<>();
    private final Map<GlobalPos, ScaleBoxPlaceholderBlockEntity> removed = new HashMap<>();
    private final Set<ScaleBoxPlaceholderBlockEntity> harvested = new HashSet<>();
    private final Map<UUID, BlockPos> moves = new HashMap<>();
    private final Set<UUID> gone = new HashSet<>();

    private record Removal(ServerLevel level, ScaleBoxPlaceholderBlockEntity host, BoxAnchor anchor, ReturnPoint site, boolean captured) {}

    BoxLifecycle(ScaleBoxRecord record) { this.record = record; }

    public void trackShip(ServerLevel level, ScaleBoxRecord.Entry entry) {
        if (entry.host() != null && entry.host().vessel() != null) record.rememberSite(entry, entry.host().resolve(level.getServer()));
    }

    public void harvest(ServerLevel level, BlockPos pos) {
        if (level.restoringBlockSnapshots) return;
        var host = level.getBlockEntity(pos) instanceof ScaleBoxPlaceholderBlockEntity live ? live : removed.get(GlobalPos.of(level.dimension(), pos));
        if (host != null) harvested.add(host);
    }

    public void removing(ServerLevel level, ScaleBoxPlaceholderBlockEntity host) {
        var entry = record.find(host.key());
        if (!host.isLegacy() && (entry == null || !entry.matches(level, host.getBlockPos(), host.generation()))) return;
        BoxAnchor anchor = host.isLegacy() ? BoxAnchor.at(level, host.getBlockPos()) : entry.host();
        ReturnPoint site = anchor.resolve(level.getServer());
        removals.add(new Removal(level, host, anchor, site, level.captureBlockSnapshots));
        removed.put(GlobalPos.of(level.dimension(), host.getBlockPos()), host);
    }

    @SubscribeEvent
    public static void moved(PortalShipMove event) {
        var record = ScaleBoxRecord.get(event.level().getServer());
        for (var entry : record.entries()) {
            var anchor = entry.host();
            if (anchor != null && anchor.dimension() == event.level().dimension() && event.moved(anchor.storage())) {
                record.lifecycle.moves.put(entry.key().instance(), event.destination(anchor.storage()).immutable());
            }
        }
    }

    @SubscribeEvent
    public static void removed(PortalShipRemoved event) {
        ScaleBoxRecord.get(event.level().getServer()).lifecycle.gone.add(event.vessel());
    }

    @SubscribeEvent
    public static void end(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) ScaleBoxRecord.get(event.getServer()).lifecycle.flush(event.getServer());
    }

    private void flush(MinecraftServer server) {
        moves.forEach((id, destination) -> {
            var entry = record.find(id);
            if (entry.host() == null) return;
            ServerLevel level = server.getLevel(entry.host().dimension());
            if (level != null && level.getBlockEntity(destination) instanceof ScaleBoxPlaceholderBlockEntity host
                && entry.key().equals(host.key()) && entry.generation().equals(host.generation())) {
                record.relocate(entry, BoxAnchor.at(level, destination));
                host.sync();
            }
        });
        moves.clear();
        if (!removals.isEmpty()) {
            var batch = List.copyOf(removals);
            removals.clear();
            for (Removal removal : batch) finish(removal);
        }
        removed.clear();
        harvested.clear();
        if (!gone.isEmpty()) {
            for (var entry : record.entries()) {
                if (entry.host() != null && gone.contains(entry.host().vessel())) {
                    ScaleBoxTravel.remove(server, record, entry, entry.lastSite(), false);
                }
            }
            gone.clear();
        }
    }

    private void finish(Removal removal) {
        var host = removal.host;
        var level = removal.level;
        BlockPos pos = host.getBlockPos();
        if (removal.captured && level.getBlockEntity(pos) instanceof ScaleBoxPlaceholderBlockEntity restored
            && host.key().equals(restored.key()) && java.util.Objects.equals(host.generation(), restored.generation())) return;
        boolean drop = harvested.contains(host) && level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS);
        var entry = record.find(host.key());
        if (host.isLegacy()) {
            if (!drop) return;
            if (entry == null || !entry.unclaimed()) {
                Block.popResource(level, pos, host.blank());
                return;
            }
            entry = record.place(host.legacyItem(), removal.anchor);
            if (entry == null) return;
        } else if (entry == null || !removal.anchor.equals(entry.host()) || !host.generation().equals(entry.generation())) return;
        ReturnPoint site = removal.site != null ? removal.site : entry.lastSite();
        ItemStack stack = ScaleBoxTravel.remove(level.getServer(), record, entry, site, drop);
        if (!stack.isEmpty()) Block.popResource(level, site == null ? pos : site.pos(), stack);
    }

    @SubscribeEvent
    public static void dropped(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof ItemEntity entity
            && entity.getItem().getItem() instanceof ScaleBoxEntranceItem) {
            ScaleBoxRecord.get(level.getServer()).observe(entity.getItem(), "drop at " + level.dimension().location() + " " + entity.blockPosition().toShortString());
        }
    }

    @SubscribeEvent
    public static void container(PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        for (var slot : event.getContainer().slots) {
            if (slot.container != player.getInventory() && slot.getItem().getItem() instanceof ScaleBoxEntranceItem) {
                String where = slot.container instanceof net.minecraft.world.level.block.entity.BlockEntity block
                    ? "container at " + player.level().dimension().location() + " " + block.getBlockPos().toShortString()
                    : "container used by " + player.getScoreboardName();
                ScaleBoxRecord.get(player.getServer()).observe(slot.getItem(), where);
            }
        }
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        var root = Commands.literal("miniscaled");
        root.then(Commands.literal("list").requires(source -> source.hasPermission(2)).executes(context -> {
            var entries = ScaleBoxRecord.get(context.getSource().getServer()).entries();
            for (var entry : entries) context.getSource().sendSuccess(() -> Component.literal(describe(entry)), false);
            return entries.size();
        }));
        for (String command : List.of("locate", "recover")) {
            root.then(Commands.literal(command).requires(source -> source.hasPermission(2)).then(Commands.argument("id", UuidArgument.uuid()).executes(context -> {
                var source = context.getSource();
                var server = source.getServer();
                var record = ScaleBoxRecord.get(server);
                var entry = record.find(UuidArgument.getUuid(context, "id"));
                if (entry == null) {
                    source.sendFailure(Component.translatable("mini_scaled.unknown"));
                    return 0;
                }
                if (command.equals("recover")) {
                    ServerPlayer player = source.getPlayerOrException();
                    if (entry.host() != null) {
                        var anchor = entry.host();
                        ServerLevel level = server.getLevel(anchor.dimension());
                        if (level == null || !level.hasChunkAt(anchor.storage()) || level.getBlockEntity(anchor.storage()) instanceof ScaleBoxPlaceholderBlockEntity host
                            && entry.key().equals(host.key()) && entry.generation().equals(host.generation())) {
                            source.sendFailure(Component.translatable("mini_scaled.placed"));
                            return 0;
                        }
                        ScaleBoxTravel.remove(server, record, entry, anchor.resolve(server), false);
                    }
                    ItemStack stack = record.issue(entry);
                    if (!player.addItem(stack)) player.drop(stack, false);
                }
                source.sendSuccess(() -> Component.literal(describe(entry)), command.equals("recover"));
                return 1;
            })));
        }
        event.getDispatcher().register(root);
    }

    private static String describe(ScaleBoxRecord.Entry entry) {
        return entry.key().instance() + " " + entry.key().color().getName() + " 1:" + entry.key().size() + " at " + entry.origin().toShortString() + ": " + entry.location();
    }
}
