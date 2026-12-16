package qouteall.mini_scaled;

import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.DyeColor;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

@Mod(MiniScaledModInitializer.ID)
public final class MiniScaledModInitializer {
    public static final String ID = "mini_scaled";

    public MiniScaledModInitializer(FMLJavaModLoadingContext context) {
        var bus = context.getModEventBus();
        MiniScaledRegistries.register(bus);
        bus.addListener(this::creativeItems);
    }

    private void creativeItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() != CreativeModeTabs.TOOLS_AND_UTILITIES) return;
        event.accept(MiniScaledRegistries.WAND.get());
        for (int size : ScaleBoxGeneration.SCALES) {
            for (DyeColor color : DyeColor.values()) event.accept(ScaleBoxEntranceItem.create(size, color));
        }
    }
}
