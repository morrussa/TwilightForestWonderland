# 暮色森林 × 爱丽丝梦游仙境

面向 Minecraft 1.20.1 / Forge 的暮色森林附属模组，mod ID 为 `twilight_wonderland`。
当前 Wonderland 指暮色森林的 `twilightforest:twilight_forest` 维度。
已实现兔子／兔肉入口、4×4 花池、白／红门面、玩家 SEN、返回开关、「喝我」「吃我」和低 SEN 猫笑藏宝提示。

「误时白兔」双形态模型与 CC0 公用动作库适配已完成，并接入类《七咒之戒》的灵魂怀表与轻量化内置同伴系统：
高 SEN 时衔书白兔追咬，低 SEN 时呈现带怀表的兔娘，右键听完乱码对白后交付循环谜语书与「停在零时的白兔」饰品；
生存模式下该怀表自动锁死在 Curios `charm` 槽无法摘除，初始附带六重负面诅咒并随暮色森林 Boss 进度逐条反转为强力祝福；
按 `V` 键可随时唤出／收回兔娘同伴、开启抗孤立重写的 9 格怀表行囊，而当兔娘受致命伤碎裂时，怀表会异变为克苏鲁态「去往未来的白兔」持续 10 分钟（期间可选未来外泄副作用，恢复重逢后可向白兔提及并永久封缄）。详见 [误时白兔与零时同伴](docs/rabbit-messenger.md)。

围绕《爱丽丝梦游仙境》与《Black Souls》式黑童话克苏鲁叙事，暮色森林已接入全流程碎片化改造：
九大生态区域按高／低 SEN 浮现双层童话与克苏鲁低语，40 余种暮色头目奖杯与遗物附带低理智显影注脚，
狗头人进度书重写为「前任持表人」的寻爱丽丝手札，终焉城堡顶层移除原版 WIP 告示并安放终局讲台；
结构宝箱中散落 7 卷《仙境童话残卷》，可交予零时白兔归档并推进 4 阶「零时誓约」与哥特式私密耳语／抚慰／共眠演出（揭示她作为幕后黑手的真相）。详见 [仙境黑童话碎片化叙事与零时誓约](docs/wonderland-narrative.md)。

孤立效应已接入实验性的真实局部分叉后端：同维度 ID、同坐标下使用独立服务端场景，
分开模拟方块、容器和实体；有效破坏冲突后延迟再生。自动调度默认关闭，
命令、存储规则、暮色并行生成修复及当前边界见 [真实分叉后端](docs/isolation-runtime.md)。

娜迦已重新实现为接地的森林巨蛇：连续蛇身、浅色腹甲、玫瑰藤蔓和骨刺尾扇。
咬击、扫尾、冲刺、撒鳞和共鸣使用统一的动作时钟，支撑部位、命中位置与收招路径明确；
保留原版玩家操作、盾挡反击、头部打断、独立断尾和暮色进度。
旧钻地抓取和前后躯分离的动作播放器已移除。
行为与验证见 [娜迦重建说明](docs/naga-rebuild.md)，可编辑模型见 [模型交付](design/naga-rebuild/README.md)。
当前使用绞蛇龙 GLB 的整身动作与根位移：前进、侧移、伸颈咬、连续咬、转体尾击、
撒鳞共鸣和冲锋。保留可盾挡开场咆哮，加入锁定后可侧躲的咬击与击碎鳞片反噬，
见 [娜迦整身重做](docs/naga-fullbody.md)。
当前进一步加入摆尾后转身观察、可收拢尾扇、击碎后掉落暮色原有娜迦鳞片的独立实体，以及盾牌可反制的
钻地对空多目标抓取，见 [娜迦对空与尾扇](docs/naga-airhunt.md)。
大幅转身已接入绞蛇龙的盘身准备、左右转体与起身完整片段，
见 [原生转身接入与验证](docs/naga-turn-reference.md)。
当前加入高耐久体节、骨骼／肌肉断面和残躯战斗：断扇尾会失去撒鳞，主躯干切断后
成为无攻击能力的抽搐残躯，必须全部清理才完成 Boss，见 [娜迦断裂与残躯](docs/naga-dismemberment.md)。
血液表现已改为贴地程序生成血浆，抽搐改为随机间隔；地形策略与庭院／坡道验证见
[娜迦地形适应](docs/naga-terrain.md)。
连续爬行、移动靶预测、出土保护和灾变 Boss 对战的前一轮记录见
[娜迦追击与持续攻击](docs/naga-ai-pressure.md) 和 [高压伏击与战斗节奏](docs/naga-ambush.md)。
分高度的蛇身抓摔、高压后的异处出土与上一轮对战，见 [娜迦空中抓摔与灾变对照](docs/naga-pursuit.md)。
上一轮盾挡优先的抓取和失衡、冲锋择机与出土避险，见 [娜迦失衡与灾变复盘](docs/naga-retaliation.md)。
当前娜迦有 500 点本体生命、32 格咆哮冲击环、扫尾撞墙失衡、咬击吸血和怒态二次破土，
见 [娜迦庭院战斗](docs/naga-arena.md)。盘身展开修复、非玩家 Boss 对决的走位与灾变复测见
[娜迦强敌对战与盘身展开](docs/naga-rival-duels.md)。
这是为 Minecraft 设计的行为组合；原生怪猎状态机的研究另见
[MHGURecomp 与绞蛇龙 AI](docs/naga-mhgu-ai-reference.md)。

## 唯一终局区域

新世界的默认暮色森林维度只保留一个最终高原核心、一片对应荆棘地和一个自然生成的最终城堡。
它们位于 `(0, 0)` 的 5000 方块半径内，位置由原版生物群系层使用的种子决定。
这里的“一个”指一整片连续终局区域，不是一个生物群系方块。

保留原版巨魔高地的十字伴生关系：在原版伴生层完成后，只将其他最终高原核心变为普通高地；
后续缩放、荆棘边界、河流与地形高度仍走原版流程。巨魔洞穴与普通高地可以继续在其他地方出现。
城堡结构生成、`/locate structure twilightforest:final_castle` 和魔法地图采用同一个选址。

这项修改需要新世界验证。已经生成的旧区块不会被删除或重写，所以向旧存档加入模组不能保证全图唯一；
改变原版生物群系层的数据包、其他世界生成模组和手动 `/place structure` 不在该保证范围内。
算法和生成图见 [唯一终局区域说明](docs/unique-final-region.md)。

## 入口与 SEN

建造一格深的 **4×4 水源池**，池底完整；外围一圈泥土／草方块上种花，
包括四个角，总占地 6×6。附近需要有玩家，沿用暮色森林的检测距离与服务端限制。

- 活兔入池：白门，兔子不会被杀死，触碰新门后可以先进入。
- 生兔肉入池：消耗一个生兔肉，开红门；熟兔肉、钻石无效。
- 两种门通向同一个 Wonderland，传送与返回规则相同。
- 成功入场后，白门将玩家 SEN 设为 `sen.rabbitEntrySen`（默认 100），
  红门设为 `sen.meatEntrySen`（默认 0）。范围均为 0–100。
- SEN 按玩家保存在实体 NBT 中，死亡重生继承，登录／换维度后同步客户端。
  「喝我」默认降低 20 SEN，「吃我」恢复 20 SEN；满饥饿也可使用，数值可在服务端配置。
- 暮色森林内 SEN ≤30 时，附近未开启的藏宝容器会引出短暂的柴郡猫笑：
  局部淡紫雾中浮现、朝目标漂移最多 3 格、约 3 秒后消散，仅低 SEN 的本人可见。
  默认搜索 32 格内已加载区块，成功提示间隔约 12–16 秒；不改变怪物战斗数值。

物品配方、配置和验证方法见 [SEN 消耗品与猫笑提示](docs/sen-consumables.md)。

查询自己的 SEN：`/wonderland sen get`。
管理员可用 `/wonderland sen get <玩家>` 和 `/wonderland sen set <玩家或选择器> <0–100>`。
返回门生成尺寸同样为 4×4，沿用入口的白／红类型。

门的颜色由独立方块 ID 保存，卸载区块或重启后不会丢失。
纹理为自行生成的素材，可运行 `node tools/generate_portal_textures.mjs` 重建。
血池表现使用水平半透明面和循环动画，参见 [血池实现说明](docs/blood-pool.md)。

## 返回配置

首次加载世界后，Forge 会生成：

- 单人：`saves/<世界名>/serverconfig/twilight_wonderland-server.toml`
- 专用服务器：`<世界目录>/serverconfig/twilight_wonderland-server.toml`

```toml
[portal]
allowReturnFromWonderland = false
```

- `false`（默认）：进入时不生成返回门；在 Wonderland 内，已有的暮色传送门也无法用于返程。
- `true`：进入时生成或复用返回门，允许通过暮色传送门返程。仍遵循暮色森林自身的进度和门锁限制。

这是服务端按世界保存并同步的配置。改值后可重新加载世界／重启服务器；
开关不会删除旧门，也不会在已进入的玩家身边补建门，开启后下次进入时才会生成。
管理员传送命令、其他模组的传送和死亡重生不受此开关限制。
新世界默认值可通过 `defaultconfigs/` 预设，参见
[配置示例](config-examples/twilight_wonderland-server.toml)。

## 安装前置

本模组需要 **Minecraft 1.20.1** 与 **Forge 47.4.1** 及以上。
下列前置模组必须与本模组同时安装，且**客户端与服务端都要安装**；
发布包只包含附属模组自身的 JAR，不打包任何前置。

| 前置模组 | 必需版本 | 环境 | 用途 |
| --- | --- | --- | --- |
| [The Twilight Forest](https://www.curseforge.com/minecraft/mc-mods/the-twilight-forest) | `4.3.2508`（CurseForge 文件 `5468648`） | 客户端 + 服务端 | 目标维度与 Boss 进度；精确锁定版本，避免未验证的 Mixin 接口变化 |
| [GeckoLib](https://www.curseforge.com/minecraft/mc-mods/geckolib) | `4.8.6`（低于 `5`） | 客户端 + 服务端 | 实体模型与动画 |
| [Curios API](https://www.curseforge.com/minecraft/mc-mods/curios) | `5.14.1+1.20.1` 及以上 | 客户端 + 服务端 | 怀表 `charm` 槽与 9 格怀表行囊 |
| [Pehkui](https://www.curseforge.com/minecraft/mc-mods/pehkui) | `3.8.2+1.20.1-forge`（低于 `4`） | 客户端 + 服务端 | 实体缩放 |

缺失前置或版本不符时，Forge 会在加载阶段直接报错。
下载构建产物见 [Releases](https://github.com/morrussa/TwilightForestWonderland/releases)。

## 已下载内容

| 内容 | 版本 / 位置 |
| --- | --- |
| Minecraft Forge 官方 MDK | Minecraft 1.20.1，Forge 47.4.29；位于根目录 |
| Minecraft / 模组的 Java 目标版本 | Java 17 |
| Gradle Wrapper | 9.8.2，由官方 MDK 提供 |
| ForgeGradle / Renamer | 7.0.41 / 1.1.8，固定版本 |
| 暮色森林运行依赖 | 4.3.2508，由 Gradle 从 CurseMaven 获取 |
| GeckoLib 运行依赖 | 4.8.6，客户端／服务端必需；Gradle 从官方 Maven 获取 |
| Curios 运行依赖 | 5.14.1+1.20.1，客户端／服务端必需；Gradle 从官方 Maven 获取 |
| Pehkui 运行依赖 | 3.8.2+1.20.1-forge，客户端／服务端必需；Gradle 从 Modrinth Maven 获取 |
| 暮色森林官方源码 | `reference/twilightforest/`，官方 `1.20.1` 分支的浅克隆 |
| 原有参考资料 | `_bswiki/` |

下载日期：2026-12-03。

- [Forge MDK 下载地址](https://maven.minecraftforge.net/net/minecraftforge/forge/1.20.1-47.4.29/forge-1.20.1-47.4.29-mdk.zip)
- MDK SHA-1：`0a91a83a68da191fdee768c517437139897e4d6a`，已与官方校验文件核对。
- [暮色森林源码分支](https://github.com/TeamTwilight/twilightforest/tree/1.20.1)
- 暮色森林源码提交：`1bc3a4c21213bc443967e92125613cb9ef47891e`。

暮色森林参考仓库保留自己的 Git 历史与许可文件，不参与根目录工程的构建。
该上游分支的构建脚本使用早期 NeoForge 工具链，其模组元数据声明 Forge 47.1.0 及以上；
本项目根目录使用 Forge 官方 MDK。

## 本机构建

在项目根目录打开 PowerShell，使用已安装的 Java 17：

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-17.0.19.10-hotspot'
.\build.ps1 build
```

首次构建会下载 Minecraft、Forge 和构建依赖。
发布产物为 `build/libs/twilight_wonderland-0.1.0.jar`；
带 `-unobfuscated` 后缀的 JAR 只用于开发。

启动开发客户端：

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-17.0.19.10-hotspot'
.\build.ps1 runClient
```

开发客户端自动加载暮色森林和 GeckoLib 依赖。
IDE 应导入根目录的 Gradle 工程，并将 Gradle JVM 和项目 SDK 设为 Java 17。

ForgeGradle 7 的映射工具还使用辅助 JDK 8。
本机已将经过 SHA-256 校验的 Temurin 8u514-b01 解压到 `.gradle/jdks/`；
`build.ps1` 临时设置 `JAVA_HOME_8`，执行后恢复环境变量。
其他机器可安装 JDK 8 并设置 `JAVA_HOME_8`，或使用构建工具的自动下载功能。
模组和游戏的 Java 目标版本仍然是 17。

## 集成测试

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-17.0.19.10-hotspot'
.\build.ps1 runGameTestServer -PenableGameTests
```

测试使用独立的 `run-gametest/` 世界，在真实 Forge / Twilight Forest 环境中加载 Mixin，
检查默认值、双向传送调度、返回门方块生成以及关闭后再次阻止返程。
测试截获实体跨维度调用，不代替完整的玩家实机往返验证。
测试代码只在传入 `-PenableGameTests` 时编译；发布前执行 `.\build.ps1 clean build`。

2026-12-03 验证：Forge 47.4.29 / 暮色森林 4.3.2508 的专用 GameTest 服务器成功加载，
6 项集成测试覆盖两类入口、池子校验、玩家 SEN、返回策略、天然十字形伴生关系、
唯一城堡候选、实际结构生成和定位。
SEN 测试使用截获跨维度调度的测试玩家，尚未进行玩家客户端实机往返测试。
