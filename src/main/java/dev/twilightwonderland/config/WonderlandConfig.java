package dev.twilightwonderland.config;

import net.minecraft.world.entity.EntityType;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.registries.ForgeRegistries;

public final class WonderlandConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ALLOW_RETURN_FROM_WONDERLAND;
    public static final ForgeConfigSpec.BooleanValue DISABLE_PORTAL_CREATION;
    public static final ForgeConfigSpec.BooleanValue ADMIN_ONLY_PORTALS;
    public static final ForgeConfigSpec.BooleanValue CHECK_PORTAL_DESTINATION;
    public static final ForgeConfigSpec.ConfigValue<String> PORTAL_ADVANCEMENT;
    public static final ForgeConfigSpec.IntValue RABBIT_ENTRY_SEN;
    public static final ForgeConfigSpec.IntValue MEAT_ENTRY_SEN;
    public static final ForgeConfigSpec.IntValue DRINK_ME_SEN_CHANGE;
    public static final ForgeConfigSpec.IntValue EAT_ME_SEN_CHANGE;
    public static final ForgeConfigSpec.IntValue LOW_SEN_THRESHOLD;
    public static final ForgeConfigSpec.IntValue CHESHIRE_HINT_INTERVAL;
    public static final ForgeConfigSpec.IntValue CHESHIRE_SEARCH_RADIUS;
    public static final ForgeConfigSpec.BooleanValue NATURAL_SEN_DRAIN_ENABLED;
    public static final ForgeConfigSpec.BooleanValue RABBIT_MESSENGER_ENABLED;
    public static final ForgeConfigSpec.IntValue RABBIT_MESSENGER_LIFETIME;
    public static final ForgeConfigSpec.IntValue RABBIT_MESSENGER_RETRY;
    public static final ForgeConfigSpec.IntValue COMPANION_REWIND_COOLDOWN;
    public static final ForgeConfigSpec.BooleanValue COMPANION_PICKUP_ITEMS;
    public static final ForgeConfigSpec.BooleanValue COMPANION_ISOLATION_WARNINGS;
    public static final ForgeConfigSpec.BooleanValue FUTURE_LEAK_ENABLED;
    public static final ForgeConfigSpec.BooleanValue COMPANION_CALIBRATION_ENABLED;
    public static final ForgeConfigSpec.BooleanValue COMPANION_CURIOS_ENABLED;
    public static final ForgeConfigSpec.BooleanValue COMPANION_EQUIPMENT_ENABLED;
    public static final ForgeConfigSpec.BooleanValue COMPANION_BACKPACK_ENABLED;
    public static final ForgeConfigSpec.IntValue COMPANION_TELEPORT_WATCH_BOND;
    public static final ForgeConfigSpec.IntValue SEDATIVE_SYRINGE_DURATION_TICKS;
    public static final ForgeConfigSpec.IntValue SEDATIVE_TABLETS_DURATION_TICKS;
    public static final ForgeConfigSpec.IntValue WATCH_PHASE_INVULNERABILITY_TICKS;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATIONS_ENABLED;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_ENTITY_DESYNC;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_BLOOD_DECALS;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_SENSORY_DISTORTION;
    public static final ForgeConfigSpec.BooleanValue HALLUCINATION_FOOD_AVERSION;
    public static final ForgeConfigSpec.IntValue HALLUCINATION_HOSTILE_DESYNC_MIN_STAGE;
    public static final ForgeConfigSpec.DoubleValue HALLUCINATION_INTENSITY;
    public static final ForgeConfigSpec.BooleanValue OVERWORLD_BLEED_ENABLED;
    public static final ForgeConfigSpec.IntValue MUSHROOM_SCALE_DURATION;
    public static final ForgeConfigSpec.IntValue MUSHROOM_SCALE_COOLDOWN;
    public static final ForgeConfigSpec.BooleanValue TIME_STOP_ENABLED;
    public static final ForgeConfigSpec.DoubleValue TIME_STOP_RADIUS;
    public static final ForgeConfigSpec.IntValue TIME_STOP_DURATION_TICKS;
    public static final ForgeConfigSpec.IntValue TIME_STOP_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.BooleanValue TIME_STOP_FREEZE_BLOCK_ENTITIES;
    public static final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> TIME_STOP_EXEMPT_ENTITIES;
    public static final ForgeConfigSpec.BooleanValue NARRATIVE_BIOME_WHISPERS;
    public static final ForgeConfigSpec.BooleanValue NARRATIVE_ARCHIVE_LOOT;
    public static final ForgeConfigSpec.BooleanValue TWILIGHT_FOREST_ARMOR_BONUSES;
    public static final ForgeConfigSpec.BooleanValue WONDERLAND_NAGA_ENABLED;
    public static final ForgeConfigSpec.BooleanValue WONDERLAND_LICH_ENABLED;
    public static final ForgeConfigSpec.BooleanValue ISOLATION_ENABLED;
    public static final ForgeConfigSpec.IntValue ISOLATION_MAX_FORKS;
    public static final ForgeConfigSpec.IntValue ISOLATION_VIEW_DISTANCE;
    public static final ForgeConfigSpec.IntValue ISOLATION_SIMULATION_DISTANCE;
    public static final ForgeConfigSpec.IntValue ISOLATION_MAX_CHUNKS;
    public static final ForgeConfigSpec.IntValue ISOLATION_MAX_ENTITIES;
    public static final ForgeConfigSpec.IntValue ISOLATION_MAX_BLOCK_ENTITIES;
    public static final ForgeConfigSpec.DoubleValue ISOLATION_ADMISSION_MS;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("portal");
        ALLOW_RETURN_FROM_WONDERLAND = builder
                .comment(
                        "允许使用 Wonderland 传送门返回主世界，并在进入时尝试生成返程门。默认：false。",
                        "Allow Wonderland portals to return to the Overworld and create a return portal on suitable terrain on entry.",
                        "Does not affect Twilight Forest portals, guillotine travel, or respawning.")
                .define("allowReturnFromWonderland", false);
        DISABLE_PORTAL_CREATION = builder.comment("Disable the live-rabbit and raw-rabbit rituals, not existing portals.")
                .define("disablePortalCreation", false);
        ADMIN_ONLY_PORTALS = builder.comment("Only operators can activate Wonderland portal rituals.")
                .define("adminOnlyPortals", false);
        CHECK_PORTAL_DESTINATION = builder.comment("Check for a safe landing before opening a Wonderland portal.",
                        "Travel always requires a safe landing, even when this pre-check is disabled.")
                .define("checkPortalDestination", false);
        PORTAL_ADVANCEMENT = builder.comment("Optional advancement required to activate Wonderland rituals or enter Wonderland.",
                        "An empty, invalid, or unknown advancement ID leaves Wonderland portals unlocked.")
                .define("portalUnlockedByAdvancement", "twilightforest:progress_troll");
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
        LOW_SEN_THRESHOLD = builder.comment("SEN 不高于此值时，在仙境中可看见柴郡猫的藏宝提示。")
                .defineInRange("lowSenThreshold", 30, 0, 100);
        CHESHIRE_HINT_INTERVAL = builder.comment("猫笑提示的基础间隔（tick，20 tick = 1 秒），另有最多三分之一的随机延迟。")
                .defineInRange("cheshireHintInterval", 240, 80, 2400);
        CHESHIRE_SEARCH_RADIUS = builder.comment("猫笑寻找未开启战利品容器的半径（方块）；只查已加载区块。")
                .defineInRange("cheshireSearchRadius", 32, 8, 64);
        NATURAL_SEN_DRAIN_ENABLED = builder.comment(
                        "在仙境中随黑暗、阴森群系、杀生与重伤自然渗漏 SEN，使满理智入场者也会逐渐剥落童话表象。",
                        "Allow gradual environmental and combat-driven SEN erosion in Wonderland while unsedated.")
                .define("naturalSenDrainEnabled", true);
        builder.pop();
        builder.push("messenger");
        RABBIT_MESSENGER_ENABLED = builder.comment(
                        "首次进入仙境后遇见衔书白兔；完成一次交谈或取得它的遗书后不再自然出现。")
                .define("enabled", true);
        RABBIT_MESSENGER_LIFETIME = builder.comment("信使最长停留时间（tick）；超时化烟离开，不强制加载区块。")
                .defineInRange("lifetime", 1200, 400, 3600);
        RABBIT_MESSENGER_RETRY = builder.comment("错过信使、死亡或离开后，再次尝试投递的间隔（tick）。")
                .defineInRange("retryInterval", 2400, 600, 24000);
        builder.pop();
        builder.push("companion");
        COMPANION_REWIND_COOLDOWN = builder.comment("白兔同伴受致命伤变为「去往未来的白兔」后的失控恢复时间（tick，默认 12000 = 10 分钟）。")
                .defineInRange("rewindCooldownTicks", 12000, 40, 72000);
        COMPANION_PICKUP_ITEMS = builder.comment("白兔同伴在「孤立巡礼」职责下自动拾取身边散落物品放入怀表行囊。")
                .define("pickupItems", true);
        COMPANION_ISOLATION_WARNINGS = builder.comment("白兔同伴在「孤立巡礼」职责下检测分叉与区域遗忘（区块覆盖）并提醒主人。")
                .define("isolationWarnings", true);
        FUTURE_LEAK_ENABLED = builder.comment(
                        "「去往未来的白兔」失控期内的双层精神污染总开关（SEN 渗漏、吃我减半、低 SEN 幻听与错拍干扰；游戏内不可永久关闭，仅可服主配置）。")
                .define("futureLeakEnabled", true);
        COMPANION_CALIBRATION_ENABLED = builder.comment(
                        "启用白兔的校准度（0–100）互动能力（拧紧发条、听表剥离、看进表盘）。")
                .define("calibrationEnabled", true);
        COMPANION_CURIOS_ENABLED = builder.comment(
                        "允许白兔使用与玩家完全一致的 Curios 饰品槽与饰品效果（默认开启；设为 false 可禁用白兔饰品栏）。")
                .define("curiosEnabled", true);
        COMPANION_EQUIPMENT_ENABLED = builder.comment(
                        "允许白兔在交互界面穿戴护甲与装备主副手物品（默认开启；设为 false 可禁用白兔装备栏）。")
                .define("equipmentEnabled", true);
        COMPANION_BACKPACK_ENABLED = builder.comment(
                        "允许白兔在交互界面使用 27 格随身背包（默认开启；设为 false 可禁用白兔背包）。")
                .define("backpackEnabled", true);
        COMPANION_TELEPORT_WATCH_BOND = builder.comment(
                        "校准度达到此值时自动赠予「白兔怀表」并永久解锁其合成配方（默认 15，对应校准度 Lv.1）。")
                .defineInRange("teleportWatchCalibrationThreshold", 15, 0, 100);
        SEDATIVE_SYRINGE_DURATION_TICKS = builder.comment(
                        "镇静针（115号注射液）单次压制幻觉与深度污染的持续时间（tick，默认 36000 = 30 分钟）。")
                .defineInRange("sedativeSyringeDurationTicks", 36000, 200, 144000);
        SEDATIVE_TABLETS_DURATION_TICKS = builder.comment(
                        "镇静片（115号口服片）单次服药压制幻觉与深度污染的持续时间（tick，默认 12000 = 10 分钟）。")
                .defineInRange("sedativeTabletsDurationTicks", 12000, 200, 72000);
        WATCH_PHASE_INVULNERABILITY_TICKS = builder.comment(
                        "六阶反转「零点虚化」触发后的高优先级无敌虚化时长（tick，默认 200 = 10 秒）。")
                .defineInRange("watchPhaseInvulnerabilityTicks", 200, 20, 1200);
        MUSHROOM_SCALE_DURATION = builder.comment("双色蘑菇坠单次变大/变小的持续时间（tick，默认 600 = 30 秒）。")
                .defineInRange("mushroomScaleDurationTicks", 600, 100, 6000);
        MUSHROOM_SCALE_COOLDOWN = builder.comment("双色蘑菇坠变大/变小结束后的基础冷却时间（tick，默认 900 = 45 秒；二档延长 33%）。")
                .defineInRange("mushroomScaleCooldownTicks", 900, 40, 12000);
        builder.pop();
        builder.push("timeStop");
        TIME_STOP_ENABLED = builder.comment(
                        "允许玩家在白兔躯壳中使用「白兔怀表」展开球形时间暂停（优先保证原版与暮色森林稳定）。",
                        "Allow using the Rabbit Pocket Watch to stop time inside a sphere while inhabiting the White Rabbit's body.")
                .define("enabled", true);
        TIME_STOP_RADIUS = builder.comment("球形时间暂停的半径（方块，默认 14.0）。")
                .defineInRange("radius", 14.0D, 4.0D, 32.0D);
        TIME_STOP_DURATION_TICKS = builder.comment("球形时间暂停的持续时间（tick，默认 140 = 7 秒）。")
                .defineInRange("durationTicks", 140, 20, 600);
        TIME_STOP_COOLDOWN_TICKS = builder.comment("球形时间暂停结束后的冷却时间（tick，默认 360 = 18 秒）。")
                .defineInRange("cooldownTicks", 360, 40, 6000);
        TIME_STOP_FREEZE_BLOCK_ENTITIES = builder.comment(
                        "是否尝试冻结球域内的方块实体 tick（默认 false；在多模组环境下关闭可避免第三方机器/管道异常）。",
                        "Freeze block-entity ticks inside the sphere (default false for maximum multi-mod safety).")
                .define("freezeBlockEntities", false);
        TIME_STOP_EXEMPT_ENTITIES = builder.comment(
                        "不受时停和逆时影响的实体注册名列表（例如特殊第三方 Boss 或自定义演出实体）。",
                        "Entity type IDs exempt from both time stop and rewind (e.g. 'modid:entity_id').")
                .defineListAllowEmpty("exemptEntities", java.util.List.of(), o -> o instanceof String);
        builder.pop();
        builder.push("hallucinations");
        HALLUCINATIONS_ENABLED = builder.comment(
                        "怀表反转后的「幻觉」负面总开关；每反转 1 阶逐步加重，只能通过镇静针/镇静片压制。")
                .define("enabled", true);
        HALLUCINATION_ENTITY_DESYNC = builder.comment(
                        "模块 A：实体相位错位、被动动物反关节凝视与远处静立幻影（高阶会影响实战中的敌对生物）。")
                .define("entityDesyncEnabled", true);
        HALLUCINATION_BLOOD_DECALS = builder.comment(
                        "模块 B：回身地面渗血与反向湿血脚印（纯客户端贴地网格，仅本人可见，兼容光影）。")
                .define("bloodDecalsEnabled", true);
        HALLUCINATION_SENSORY_DISTORTION = builder.comment(
                        "模块 C：高兼容失焦闷堵感、血条/Tooltip 认知污化与贴耳延迟脚步幻听。")
                .define("sensoryDistortionEnabled", true);
        HALLUCINATION_FOOD_AVERSION = builder.comment(
                        "模块 D：重度幻觉下进食普通食物时的生理排斥（反胃音效、短反胃摇晃与饱食折损）。")
                .define("foodAversionEnabled", true);
        HALLUCINATION_HOSTILE_DESYNC_MIN_STAGE = builder.comment(
                        "敌对生物开始参与实战相位错位的最低反转阶数（1–6，默认 5；失控期无视此阈值直接触发）。")
                .defineInRange("hostileDesyncMinStage", 5, 1, 6);
        HALLUCINATION_INTENSITY = builder.comment(
                        "幻觉整体频率与视觉强度倍率（0.0–2.0，默认 1.0）。")
                .defineInRange("intensity", 1.0D, 0.0D, 2.0D);
        OVERWORLD_BLEED_ENABLED = builder.comment(
                        "佩戴停在 00:00 的白兔返回主世界后，在深夜静谧时极低概率渗出轻度心理异象（零刷怪、零破坏）。",
                        "Allow rare late-night psychological bleed anomalies in the Overworld while wearing the bound 00:00 watch (zero griefing).")
                .define("overworldBleedEnabled", true);
        builder.pop();
        builder.push("narrative");
        NARRATIVE_BIOME_WHISPERS = builder.comment(
                        "踏入仙境各关键生态群系时，按高/低 SEN 浮现不同的《爱丽丝梦游仙境》黑童话环境低语。")
                .define("biomeWhispers", true);
        NARRATIVE_ARCHIVE_LOOT = builder.comment(
                        "向仙境结构宝箱注入 7 卷散落的《仙境童话残卷》，可阅读或交予零时白兔归档。")
                .define("archiveLootEnabled", true);
        builder.pop();
        builder.push("armor");
        TWILIGHT_FOREST_ARMOR_BONUSES = builder.comment(
                        "Whether Wonderland adds its bonuses to Twilight Forest armor sets in all dimensions.",
                        "Does not affect the Alice set or charms. Restart the world after changing this.")
                .worldRestart()
                .define("twilightForestSetBonuses", true);
        builder.pop();
        builder.push("naga");
        WONDERLAND_NAGA_ENABLED = builder.comment(
                        "在 Wonderland 维度的娜迦庭院中生成重做版仙境娜迦（twilight_wonderland:wonderland_naga）。",
                        "原版暮色森林（twilightforest:twilight_forest）中的原版娜迦永远不受影响。",
                        "Spawn Wonderland's reworked Naga (twilight_wonderland:wonderland_naga) in Wonderland courtyards.",
                        "Original Twilight Forest Nagas in twilightforest:twilight_forest are never modified.")
                .define("wonderlandNagaEnabled", true);
        builder.pop();
        builder.push("lich");
        WONDERLAND_LICH_ENABLED = builder.comment(
                        "在 Wonderland 维度的巫妖塔中生成重做版仙境巫妖（twilight_wonderland:wonderland_lich）。",
                        "原版暮色森林（twilightforest:twilight_forest）中的原版巫妖永远不受影响。",
                        "Spawn Wonderland's reworked Lich (twilight_wonderland:wonderland_lich) in Wonderland Lich Towers.",
                        "Original Twilight Forest Liches in twilightforest:twilight_forest are never modified.")
                .define("wonderlandLichEnabled", true);
        builder.pop();
        builder.push("isolation");
        ISOLATION_ENABLED = builder.comment(
                        "自动局部分叉。实验功能，默认关闭；管理员命令可在测试存档显式创建分支。",
                        "同时占用同一区域并失去观察联系会分叉；多条历史的有效破坏导致无人使用后的区域重生。",
                        "重生会移除区域建筑、容器、实体和相关进度状态；草等豁免方块不计入触发。",
                        "使用相同仙境维度 ID 的独立 ServerLevel；第三方按维度 ID 缓存状态的模组需要专项验证。")
                .define("enabled", false);
        ISOLATION_MAX_FORKS = builder.comment("同时打开的额外分支场景上限；达到上限时推迟分离。")
                .defineInRange("maxActiveForks", 4, 1, 16);
        ISOLATION_VIEW_DISTANCE = builder.comment("额外分支的服务端区块发送半径上限，不大于服务器原设置。")
                .defineInRange("forkViewDistance", 6, 2, 16);
        ISOLATION_SIMULATION_DISTANCE = builder.comment("额外分支的模拟半径上限，不大于服务器原设置。")
                .defineInRange("forkSimulationDistance", 4, 2, 12);
        ISOLATION_MAX_CHUNKS = builder.comment("额外场景区块 holder 总数达到此值时延迟新分离；包括正在生成和卸载的区块。")
                .defineInRange("maxForkChunkHolders", 4096, 256, 65536);
        ISOLATION_MAX_ENTITIES = builder.comment("额外场景已加载实体总数的准入预算，不删除或冻结现有实体。")
                .defineInRange("maxForkEntities", 2048, 64, 65536);
        ISOLATION_MAX_BLOCK_ENTITIES = builder.comment("额外场景完整区块中方块实体的准入预算。")
                .defineInRange("maxForkBlockEntities", 1024, 64, 65536);
        ISOLATION_ADMISSION_MS = builder.comment("完整服务器 tick 的 P95 达到此毫秒值时延迟新分离；至少采集40帧。")
                .defineInRange("maxAdmissionTickMs", 45d, 5d, 1000d);
        builder.pop();
        SPEC = builder.build();
    }

    /** Forge syncs this SERVER config to clients. Use the same exclusions for simulation and rendering. */
    public static boolean watchExempt(EntityType<?> type) {
        if (!SPEC.isLoaded()) return false;
        var exemptions = TIME_STOP_EXEMPT_ENTITIES.get();
        if (exemptions.isEmpty()) return false;
        var id = ForgeRegistries.ENTITY_TYPES.getKey(type);
        return id != null && exemptions.contains(id.toString());
    }

    public static boolean twilightForestArmorBonuses() {
        return !SPEC.isLoaded() || TWILIGHT_FOREST_ARMOR_BONUSES.get();
    }

    public static boolean wonderlandNagaEnabled() {
        return !SPEC.isLoaded() || WONDERLAND_NAGA_ENABLED.get();
    }

    public static boolean wonderlandLichEnabled() {
        return !SPEC.isLoaded() || WONDERLAND_LICH_ENABLED.get();
    }

    private WonderlandConfig() {
    }
}
