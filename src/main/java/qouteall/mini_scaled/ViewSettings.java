package qouteall.mini_scaled;

import net.minecraftforge.common.ForgeConfigSpec;

public final class ViewSettings {
    public enum Mode { CLEAR, CINEMATIC, PERFORMANCE, STATIC }

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec.EnumValue<Mode> MODE = BUILDER.defineEnum("exterior", Mode.CINEMATIC);
    public static final ForgeConfigSpec.DoubleValue BLUR = BUILDER.defineInRange("blur", 0.7, 0, 3);
    public static final ForgeConfigSpec.BooleanValue CLOSE_UP = BUILDER.define("closeUp", true);
    static final ForgeConfigSpec SPEC = BUILDER.build();

    public static int rate() {
        return switch (MODE.get()) {
            case CLEAR, CINEMATIC -> 2;
            case PERFORMANCE -> 5;
            case STATIC -> 0;
        };
    }
}
