package dev.twilightwonderland.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class WonderlandConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ALLOW_RETURN_FROM_WONDERLAND;
    public static final ForgeConfigSpec.IntValue RABBIT_ENTRY_SEN;
    public static final ForgeConfigSpec.IntValue MEAT_ENTRY_SEN;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("portal");
        ALLOW_RETURN_FROM_WONDERLAND = builder
                .comment(
                        "进入 Wonderland 后可以返回，并且在进入时生成返回传送门。默认：false。",
                        "Allow return travel through Twilight Forest portals and generate a return portal on entry.",
                        "When false, existing Twilight Forest portals also cannot be used to leave Wonderland.",
                        "Wonderland currently uses the twilightforest:twilight_forest dimension.",
                        "Commands, other mods' teleports and respawning are not affected.",
                        "Enabling this does not create portals retroactively; enter again to generate one.")
                .define("allowReturnFromWonderland", false);
        builder.pop();
        builder.push("sen");
        RABBIT_ENTRY_SEN = builder.comment("活兔白门进入 Wonderland 时的 SEN。")
                .defineInRange("rabbitEntrySen", 100, 0, 100);
        MEAT_ENTRY_SEN = builder.comment("生兔肉红门进入 Wonderland 时的 SEN。")
                .defineInRange("meatEntrySen", 0, 0, 100);
        builder.pop();
        SPEC = builder.build();
    }

    private WonderlandConfig() {
    }
}
