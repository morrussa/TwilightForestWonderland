package dev.twilightwonderland.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class WonderlandConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ALLOW_RETURN_FROM_WONDERLAND;
    public static final ForgeConfigSpec.IntValue RABBIT_ENTRY_SEN;
    public static final ForgeConfigSpec.IntValue MEAT_ENTRY_SEN;
    public static final ForgeConfigSpec.IntValue DRINK_ME_SEN_CHANGE;
    public static final ForgeConfigSpec.IntValue EAT_ME_SEN_CHANGE;
    public static final ForgeConfigSpec.IntValue LOW_SEN_THRESHOLD;
    public static final ForgeConfigSpec.IntValue CHESHIRE_HINT_INTERVAL;
    public static final ForgeConfigSpec.IntValue CHESHIRE_SEARCH_RADIUS;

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
        DRINK_ME_SEN_CHANGE = builder.comment("喝完「喝我」后的 SEN 变化；负数降低，正数恢复。")
                .defineInRange("drinkMeSenChange", -20, -100, 100);
        EAT_ME_SEN_CHANGE = builder.comment("吃完「吃我」后的 SEN 变化；负数降低，正数恢复。")
                .defineInRange("eatMeSenChange", 20, -100, 100);
        LOW_SEN_THRESHOLD = builder.comment("SEN 不高于此值时，在暮色森林中可看见柴郡猫的藏宝提示。")
                .defineInRange("lowSenThreshold", 30, 0, 100);
        CHESHIRE_HINT_INTERVAL = builder.comment("猫笑提示的基础间隔（tick，20 tick = 1 秒），另有最多三分之一的随机延迟。")
                .defineInRange("cheshireHintInterval", 240, 80, 2400);
        CHESHIRE_SEARCH_RADIUS = builder.comment("猫笑寻找未开启战利品容器的半径（方块）；只查已加载区块。")
                .defineInRange("cheshireSearchRadius", 32, 8, 64);
        builder.pop();
        SPEC = builder.build();
    }

    private WonderlandConfig() {
    }
}
