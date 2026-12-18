package qouteall.mini_scaled;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(MiniScaledModInitializer.ID)
public final class MiniScaledModInitializer {
    public static final String ID = "mini_scaled";

    public MiniScaledModInitializer(FMLJavaModLoadingContext context) {
        MiniScaledRegistries.register(context.getModEventBus());
        SceneNetwork.register();
        context.registerConfig(net.minecraftforge.fml.config.ModConfig.Type.CLIENT, ViewSettings.SPEC);
    }
}
