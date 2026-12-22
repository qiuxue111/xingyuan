# 星愿 · Minecraft 1.20.1 Forge 移植工程

## 用途

把「星愿」NeoForge 1.21.1 六合一武器合集源码（`git_release/mods/neoforge-1.21.1/`，v1.4.67 基线）移植到
**Minecraft 1.20.1 + Forge 47.4.x + Java 17**，供「落幕曲」等 1.20.1 Forge 整合包使用。

- 目标基线：Minecraft 1.20.1 / Forge 47.4.0（声明 `[47,)`）/ 官方 Mojang mappings。
- 是否属于「星愿」主合集：是，属于「星愿」的 **Forge 1.20.1 分支**；原 NeoForge 1.21.1 源码、旧交付目录保持不动。
- 上游参考：只读取 `git_release/mods/neoforge-1.21.1/` 的公开源码与资源；本工程不新增 AI 参考图、原始模型、原游戏解包素材或本机绝对路径。
- 交付版本：**v1.5.0**（Forge 1.20.1 移植首版，代码基线为上游 v1.4.67）。

## 子工程与版本

| 子工程 | Mod ID | Forge 版号 | 上游基线 | 当前状态 |
| :--- | :--- | :--- | :--- | :--- |
| [modao_qianren](modao_qianren/) | `modao_qianren` | `1.5.0` | `1.4.67` | 星愿主包 / 魔刀千刃；构建、客户端 Mixin 冒烟、安装版服务端启动通过 |
| [firefly_sword](firefly_sword/) | `firefly_sword` | `3.1.9` | `3.1.9` | 流萤光剑；构建、客户端 Mixin 冒烟、安装版服务端启动通过（SlashBlade 联动降级） |
| [castorice_scythe](castorice_scythe/) | `castorice_scythe` | `2.11.7` | `2.11.7` | 遐蝶镰刀 + 死龙；构建、客户端冒烟、安装版服务端启动通过 |
| [cyrene_bow](cyrene_bow/) | `cyrene_bow` | `1.4.18` | `1.4.18` | 昔涟之弓；构建、客户端 Mixin 冒烟、安装版服务端启动通过 |
| [aris_gear](aris_gear/) | `aris_gear` | `1.5.22` | `1.5.22` | 临战爱丽丝武装；构建、客户端 Mixin 冒烟、安装版服务端启动通过（YSM 状态联动降级） |
| [miku_twinblades](miku_twinblades/) | `miku_twinblades` | `1.0.3` | `1.0.3` | 初音未来双刃；构建、客户端 Mixin 冒烟、安装版服务端启动通过 |

每个子工程目录下的 `FORGE_PORT_NOTES.md` 记录逐项改动、API 对照、降级项、验证记录与未实机验证风险。

## 构建方式

环境：Gradle Wrapper 8.9、ForgeGradle 6.0.x、MixinGradle 0.7.38、JDK 17、Forge 47.4.0。

```powershell
$env:JAVA_HOME = '<JDK 17 安装目录>'
cd projects/xingyuan_forge_1201/<子工程>
.\gradlew.bat build --no-daemon --console=plain
```

产物位于各子工程 `build/libs/`。`modao_qianren` 单独构建得到未内嵌子模组的 1.5.0 主包；正式交付时再与五个子模组 JAR 一起打成 Forge Jar-in-Jar 单文件合集 `[星愿]Forge1.20.1_1.5.0.jar`（交付目录见 `交付/星愿-Forge1.20.1-1.5.0/`）。

## 验证摘要

- 六个工程最终源码均由根代理重新执行 `gradlew.bat build` 通过，含 `reobfJar`/Mixin refmap 处理。
- 六个工程开发端 `runClient` 均完成启动阶段验证：部署的 Mixin 成功进入目标类（含 Aris 的公共 `ArisPlayerFlightMixin`），资源重载无模型缺失警告，到达标题界面阶段；**未进入世界试玩**。
- 使用 Forge 官方 installer 安装的真实 Forge 1.20.1-47.4.0 专用服务端，仅放最终合集 JAR 启动：Jar-in-Jar 识别 5 个子模组 + 主包共 6 个 Mod 全部初始化，`Done (2.422s)!`，无 Mixin/依赖加载错误。
- 仍待验证：世界内技能与渲染实机效果、多人网络往返、与「落幕曲」全部模组的联动（拔刀剑、YSM、Curios/Accessories、Oculus/Iris、Sodium/Embeddium 等）。

## 移植要点（给后续维护者）

- Forge 1.20.1 的 `@Mod` 类必须经无参构造创建，事件总线用 `FMLJavaModLoadingContext.get().getModEventBus()` 获取；MOD bus 注册事件与 FORGE bus 游戏事件要分订阅者。
- 网络用 Forge `SimpleChannel`（不支持 `CustomPacketPayload`/`StreamCodec`）；粒子用 `ParticleOptions` + `Codec`/`Deserializer`；1.21 `DataComponents`/`Item.Properties.attributes` 等要改用 1.20.1 等价方式。
- 顶点写入是 1.20.1 `vertex(...).color(...).uv(...).uv2(...).overlayCoords(...).normal(...).endVertex()`，没有 1.21 的 `addVertex(...).setXxx(...)`。
- 每个 Mixin 配置必须显式写 `"refmap": "<modid>.refmap.json"` 并设置 `"compatibilityLevel": "JAVA_17"`；开发端用 official names 不报错不代表安装版 SRG 运行时不报 `No refMap loaded`。
- Forge 1.20.1/Mixin 0.8.5 下避免 `@ModifyArgs`（运行期找不到生成的 `Args$1`），用标准 `@Redirect` 等价替代；无 MixinExtras 运行时依赖。
- 额外独立模型注册给 `ModelEvent.RegisterAdditional` 用普通 `ResourceLocation`（模型路径），不要伪造 `"standalone"` variant 的 `ModelResourceLocation`，否则会去找不存在的 blockstate。
- 数据包目录 1.20.1 用复数 `recipes/`、`tags/items/`；配方 result 用 `item`，条件键用 `conditions`，模型加载器用 `forge:*`。

## 与上游的已知功能差异

- 流萤光剑：SlashBlade 深度联动禁用，独立本体保留。
- 临战爱丽丝武装：YSM 状态联动/自动幻化禁用并回落原版角色 + 浮游四件套；官方皮肤只替换贴图不切换 slim/wide；GLSL 后处理保留但未实机验证（失败自动回退）。
- 昔涟之弓：上游未列入 mixin 配置的两个动作 Mixin 沿用不加载。
- 初音双刃：Curios/Accessories 反射软兼容在 1.20.1 未验证，失败自动回退原版头盔槽。
- 其余实现层等价替换与风险见各 `FORGE_PORT_NOTES.md`；原始 `git_release` 未被本工程修改。
