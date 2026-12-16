package qouteall.mini_scaled;

import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import qouteall.mini_scaled.block.BoxBarrierBlock;
import qouteall.mini_scaled.block.ScaleBoxPlaceholderBlock;
import qouteall.mini_scaled.block.ScaleBoxPlaceholderBlockEntity;
import qouteall.mini_scaled.item.ManipulationWandItem;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

public final class MiniScaledRegistries {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MiniScaledModInitializer.ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MiniScaledModInitializer.ID);
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, MiniScaledModInitializer.ID);

    public static final RegistryObject<ScaleBoxPlaceholderBlock> HOST = BLOCKS.register("scale_box_placeholder", ScaleBoxPlaceholderBlock::new);
    public static final RegistryObject<BoxBarrierBlock> BARRIER = BLOCKS.register("barrier", BoxBarrierBlock::new);
    public static final RegistryObject<ScaleBoxEntranceItem> ENTRANCE = ITEMS.register("scale_box_item", () -> new ScaleBoxEntranceItem(HOST.get()));
    public static final RegistryObject<ManipulationWandItem> WAND = ITEMS.register("manipulation_wand", ManipulationWandItem::new);
    public static final RegistryObject<BlockEntityType<ScaleBoxPlaceholderBlockEntity>> HOST_TYPE = TYPES.register(
        "placeholder_block_entity", () -> BlockEntityType.Builder.of(ScaleBoxPlaceholderBlockEntity::new, HOST.get()).build(null));

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TYPES.register(bus);
    }
}
