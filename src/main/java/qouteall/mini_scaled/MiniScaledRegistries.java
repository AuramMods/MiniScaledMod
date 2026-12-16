package qouteall.mini_scaled;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DyeColor;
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

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class MiniScaledRegistries {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MiniScaledModInitializer.ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MiniScaledModInitializer.ID);
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, MiniScaledModInitializer.ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MiniScaledModInitializer.ID);

    public static final RegistryObject<ScaleBoxPlaceholderBlock> HOST = BLOCKS.register("scale_box_placeholder", ScaleBoxPlaceholderBlock::new);
    public static final RegistryObject<BoxBarrierBlock> BARRIER = BLOCKS.register("barrier", BoxBarrierBlock::new);
    public static final RegistryObject<ScaleBoxEntranceItem> LEGACY_ENTRANCE = ITEMS.register("scale_box_item", () -> new ScaleBoxEntranceItem(HOST.get(), null));
    private static final Map<BoxVariant, RegistryObject<ScaleBoxEntranceItem>> ENTRANCES = BoxVariant.ALL.stream()
        .collect(Collectors.toUnmodifiableMap(Function.identity(), variant -> ITEMS.register(variant.itemId(),
            () -> new ScaleBoxEntranceItem(HOST.get(), variant))));
    public static final RegistryObject<ManipulationWandItem> WAND = ITEMS.register("manipulation_wand", ManipulationWandItem::new);
    public static final RegistryObject<BlockEntityType<ScaleBoxPlaceholderBlockEntity>> HOST_TYPE = TYPES.register(
        "placeholder_block_entity", () -> BlockEntityType.Builder.of(ScaleBoxPlaceholderBlockEntity::new, HOST.get()).build(null));
    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("boxes", () -> CreativeModeTab.builder()
        .title(Component.translatable("itemGroup.mini_scaled"))
        .icon(() -> entrance(new BoxVariant(16, DyeColor.CYAN)).getDefaultInstance())
        .displayItems((parameters, output) -> {
            output.accept(WAND.get());
            for (BoxVariant variant : BoxVariant.ALL) output.accept(entrance(variant));
        }).build());

    public static ScaleBoxEntranceItem entrance(BoxVariant variant) {
        return ENTRANCES.get(variant).get();
    }

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TYPES.register(bus);
        TABS.register(bus);
    }
}
