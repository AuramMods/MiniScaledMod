package qouteall.mini_scaled;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

import java.util.UUID;
import java.nio.file.Path;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.*;

class InstanceTest {
    private static final BoxAnchor HOME = new BoxAnchor(Level.OVERWORLD, BlockPos.ZERO, null, BlockPos.ZERO, null);
    private static final ReturnPoint SITE = new ReturnPoint(Level.OVERWORLD, BlockPos.ZERO);

    @BeforeAll
    static void setup() { BoxSnapshotTest.registries(); }

    private ItemStack blank() { return ScaleBoxEntranceItem.create(16, DyeColor.CYAN); }

    @Test
    void unreadableRecordsCannotBeReplacedByAnEmptyRegistry(@TempDir Path directory) throws Exception {
        var registry = ScaleBoxRecord.missing(directory);
        var first = registry.place(blank(), HOME);
        var file = directory.resolve("mini_scaled_pockets.dat").toFile();
        registry.save(file);
        assertFalse(registry.isDirty());
        assertThrows(IllegalStateException.class, () -> ScaleBoxRecord.missing(directory));
        var data = NbtIo.readCompressed(file).getCompound("data");
        data.putInt("nextSlot", 0);
        var reloaded = ScaleBoxRecord.load(data);
        assertEquals(first.key(), reloaded.containing(first.origin()));
        var second = reloaded.place(blank(), HOME);
        assertEquals(2048, first.origin().distManhattan(second.origin()));
        reloaded.save(file);
        assertEquals(2, ScaleBoxRecord.load(NbtIo.readCompressed(file).getCompound("data")).entries().size());
        Files.move(file.toPath(), directory.resolve("mini_scaled_pockets.dat.tmp"));
        assertThrows(IllegalStateException.class, () -> ScaleBoxRecord.missing(directory));
        var damaged = data.copy();
        var room = damaged.getList("boxes", CompoundTag.TAG_COMPOUND).getCompound(0);
        room.remove("origin");
        room.putInt("id", 1);
        assertThrows(IllegalStateException.class, () -> ScaleBoxRecord.load(damaged));
        room.putLong("origin", new BlockPos(1, 64, 0).asLong());
        assertThrows(IllegalStateException.class, () -> ScaleBoxRecord.load(damaged));
        data.putInt("version", Integer.MAX_VALUE);
        assertThrows(IllegalStateException.class, () -> ScaleBoxRecord.load(data));
        assertThrows(IllegalStateException.class, () -> ScaleBoxRecord.load(new CompoundTag()));
    }

    private BoxAnchor inside(ScaleBoxRecord.Entry entry) {
        return new BoxAnchor(ScaleBoxTravel.POCKETS, entry.origin(), null, entry.origin(), entry.key().instance());
    }

    @Test
    void mixedGridMigrationAndFirstClaimAreStable() {
        CompoundTag data = new CompoundTag();
        CompoundTag legacy = new CompoundTag();
        legacy.putUUID("ownerId", UUID.randomUUID());
        legacy.putInt("size", 16);
        legacy.putString("color", "cyan");
        legacy.putInt("id", 300);
        var list = new ListTag();
        list.add(legacy);
        data.put("boxes", list);
        var original = BoxKey.read(legacy);
        var registry = ScaleBoxRecord.load(data);
        var item = blank();
        item.setTag(legacy.copy());
        assertTrue(registry.canPlace(item, HOME));
        assertTrue(registry.find(original).unclaimed());
        registry = ScaleBoxRecord.load(registry.save(new CompoundTag()));
        var claimed = registry.place(item, HOME);
        assertEquals(original, claimed.key());
        assertEquals(ScaleBoxGeneration.origin(300), claimed.origin());
        var ticket = registry.pack(claimed, SITE, true);
        var alias = registry.place(item, HOME);
        assertNotEquals(original, alias.key());
        registry = ScaleBoxRecord.load(registry.save(new CompoundTag()));
        var fresh = registry.place(blank(), HOME);
        assertEquals(2048, fresh.origin().distManhattan(alias.origin()));
        assertEquals(original, registry.containing(claimed.origin().offset(15, 15, 15)));
        assertNull(registry.containing(claimed.origin().east(16)));
        assertEquals(fresh.key(), registry.containing(fresh.origin()));
        assertEquals(original, registry.place(ticket, HOME).key());
        assertNotEquals(original, registry.place(item, HOME).key());
    }

    @Test
    void ticketsAreSingleUseAcrossRestartAndRecovery() {
        var registry = new ScaleBoxRecord();
        var room = registry.place(blank(), HOME);
        var ticket = registry.pack(room, SITE, true);
        var copy = ticket.copy();
        assertNull(registry.place(ticket, inside(room)));
        assertSame(room, registry.place(ticket, HOME));
        assertNull(registry.place(copy, HOME));
        assertTrue(registry.issue(room).isEmpty());
        var next = registry.pack(room, SITE, true);
        registry = ScaleBoxRecord.load(registry.save(new CompoundTag()));
        assertNull(registry.place(copy, HOME));
        var wrong = ScaleBoxEntranceItem.create(8, DyeColor.CYAN);
        wrong.setTag(next.getTag().copy());
        assertNull(registry.place(wrong, HOME));
        var recovered = registry.issue(registry.find(room.key()));
        assertNull(registry.place(next, HOME));
        assertEquals(room.key(), registry.place(recovered, HOME).key());
        assertNull(registry.place(recovered, HOME));
    }

    @Test
    void evacuationSurvivesRepackingAndIncludesOnlyDescendants() {
        var registry = new ScaleBoxRecord();
        var root = registry.place(blank(), HOME);
        var child = registry.place(blank(), inside(root));
        var other = registry.place(blank(), HOME);
        var visitor = UUID.randomUUID();
        var guest = UUID.randomUUID();
        var unrelated = UUID.randomUUID();
        registry.occupy(visitor, root.key());
        registry.occupy(guest, child.key());
        registry.occupy(unrelated, other.key());
        var ticket = registry.pack(root, SITE, true);
        assertFalse(registry.active(child));
        assertNull(registry.place(ticket, inside(child)));
        assertSame(root, registry.place(ticket, HOME));
        assertTrue(registry.active(child));
        registry = ScaleBoxRecord.load(registry.save(new CompoundTag()));
        assertEquals(SITE, registry.evacuation(visitor));
        assertEquals(SITE, registry.evacuation(guest));
        assertNull(registry.evacuation(unrelated));
    }
}
