# 魔刀千刃 / 「星愿」Forge 1.20.1 移植说明（FORGE_PORT_NOTES）

> 版本：**1.5.0**（「星愿」Forge 1.20.1 合集首发版号；代码基线为上游 NeoForge 1.21.1 v1.4.67。子代理编译期的 1.4.67 构建记录见下，最终总集成时主代理仅把主包版本提升为 1.5.0 并把启动日志改为 v1.5.0，未改任何玩法逻辑）
> 目录：`projects/xingyuan_forge_1201/modao_qianren/`（仅此副本被修改）
> 目标：Minecraft **1.20.1** + **Forge 47.4.0** + **Java 17** + 官方 Mojang mappings
> 参考实现：`projects/xingyuan_forge_1201/firefly_sword/`（流萤光剑，Forge 1.20.1 已构建/运行通过）

---

## 1. 构建命令与结果

环境：`JAVA_HOME=<本地工具目录>/jdk-17`（JDK 17），Gradle Wrapper 8.9，ForgeGradle 6。

```powershell
$env:JAVA_HOME='<本地工具目录>/jdk-17'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
Set-Location -LiteralPath 'modao_qianren'
cmd /c "gradlew.bat build --no-daemon --console=plain > build\build_agent.log 2>&1"
```

（开发过程中也多次单独执行过 `compileJava` 进行增量迭代，日志在 `build/compile_agent.log`；最终 1.4.67 的构建使用上面这条 `build` 命令，未额外执行 `clean`。）

结果：**BUILD SUCCESSFUL**（`compileJava` / `processResources` / `jar` / `reobfJar` / `build` 全部通过；`jarJar` 无内嵌依赖，按预期 SKIPPED）。
仅有 4 条 deprecation 警告（`FMLJavaModLoadingContext.get()` 与 `new ResourceLocation(...)` 的 Forge 标记为 removal 的旧式构造，均可在 Forge 47.4.0 正常工作），无编译错误。

### 交付产物

| 项 | 值 |
| --- | --- |
| 路径 | `projects/xingyuan_forge_1201/modao_qianren/build/libs/modao_qianren-forge-1.20.1-1.4.67.jar` |
| 大小 | **1,114,896 字节**（约 1.06 MiB） |
| 条目 | 136 个文件：69 个 class、58 个 assets 资源 + 数据包资源、META-INF 等 |
| 版本 | `META-INF/mods.toml` → `version="1.4.67"`；MANIFEST `Implementation-Version: 1.4.67` |

产物自检（解包核对，均为 True）：

- `META-INF/mods.toml`（`modId="modao_qianren"`, `version="1.4.67"`, `displayName="星愿"`）
- `modao_qianren.refmap.json`
- `modao_qianren.mixins.json`（`compatibilityLevel: "JAVA_17"`，7 个 client mixin，`defaultRequire: 1`）
- `META-INF/MANIFEST.MF` → `MixinConfigs: modao_qianren.mixins.json`
- `pack.mcmeta`（`pack_format: 15`）
- `assets/modao_qianren/`：lang（zh_cn/en_us）、9 个 OBJ+MTL（blade/body/8 个 shard）、全套 item/particle 模型 JSON、贴图、粒子 JSON
- `data/modao_qianren/recipes/`（3 个 1.20.1 配方）与 `data/minecraft/tags/items/swords.json`
- **不含** `META-INF/jarjar/*`（残留元数据已删除，见下文“关键修复”）

---

## 2. 实际改动概要

第一轮机械改写（Forge 包名、`RegistryObject`、`DeferredRegister`、`ResourceLocation`、1.20.1 `VertexConsumer` 链式调用、`pack.mcmeta`/数据包路径等）由主代理脚本完成。本子代理在其基础上完成下列**手工适配**：

### 2.1 入口与注册

| 文件 | 改动 |
| --- | --- |
| `ModaoQianrenMod.java` | `@Mod` 类改为**无参构造**，在构造内 `FMLJavaModLoadingContext.get().getModEventBus()` 取 mod bus（Forge 47.4.0 不支持 NeoForge 的 `IEventBus` 构造注入，否则 `NoSuchMethodException`）。移除 `RegisterPayloadHandlersEvent` 监听，改为 `ModNetworking.register()`。日志改为 1.20.1 Forge。创造标签注入 `BuildCreativeModeTabContentsEvent` 保留。 |
| `network/ModNetworking.java` | NeoForge `RegisterPayloadHandlersEvent`/`PayloadRegistrar` → Forge **`SimpleChannel`**：通道 `modao_qianren:main`，协议版本 `"1"`，两侧 `PROTOCOL_VERSION::equals`。按序注册 `LeftClickPrimePayload`(id 0)、`Stage2BurstPayload`(id 1)、`BladeStateSyncPayload`(id 2)。提供 `sendToServer` / `sendToPlayer`（`PacketDistributor.PLAYER`）/ `sendToTrackingEntityAndSelf`（`PacketDistributor.TRACKING_ENTITY_AND_SELF`）。 |
| `network/LeftClickPrimePayload.java`、`Stage2BurstPayload.java`、`BladeStateSyncPayload.java` | 去掉 `CustomPacketPayload`/`Type`/`StreamCodec`/`ByteBufCodecs`，改为 record + `encode(FriendlyByteBuf)` / `decode(FriendlyByteBuf)` / `handle(payload, Supplier<NetworkEvent.Context>)`；`handle` 中 `ctx.enqueueWork(...)` + `ctx.setPacketHandled(true)`。`BladeStateSyncPayload` 的 S2C 逻辑（更新 `ModaoClientState`、触发 `ModaoSwingState` 大招动作、`ModaoBladeReconstructor.TOTAL_DURATION_SEC` 重建动画）原样保留；VarInt 顺序与原来一致。 |
| `core/ModaoCombatEngine.java` | `PacketDistributor.sendToPlayer(...)` → `ModNetworking.sendToPlayer(...)`；`sendToPlayersTrackingEntityAndSelf(...)` → `ModNetworking.sendToTrackingEntityAndSelf(...)`。其余战斗/索敌/冷却逻辑未改。 |

### 2.2 物品与属性

| 文件 | 改动 |
| --- | --- |
| `item/ModaoTier.java`（新增） | Forge 1.20.1 没有 NeoForge `SimpleTier`，新增 `ModaoTier implements Tier`，保留原数值：<br>一阶：耐久 3000 / 挖掘速度 10.0 / 攻击伤害加成 9.0 / 附魔值 22 / 修复材料 紫水晶碎片；<br>二阶：5000 / 12.0 / 15.0 / 26 / 紫水晶块；<br>三阶：9999 / 14.0 / 23.0 / 30 / 下界之星。 |
| `registry/ModItems.java` | 去掉 `SimpleTier`、`BlockTags.INCORRECT_FOR_NETHERITE_TOOL`、`DataComponents.UNBREAKABLE`、`Unbreakable`、`.component(...)`、`.attributes(...)`。三阶仍为 `stacksTo(1)` + `fireResistant()` + `Rarity.RARE/EPIC/EPIC`。<br>攻击属性改由 1.20.1 `SwordItem(Tier, int, float, Properties)` 构造：基础攻击加成 `4` + tier 加成 → **13 / 19 / 27**（加上玩家基础 1 后即 14 / 20 / 28），攻速 **-2.2 / -2.1 / -2.0**，与上游 `SwordItem.createAttributes(tier, 4, -2.2/-2.1/-2.0)` 的结果一致。 |
| `item/ModaoQianrenItem.java` | 构造改为 `(int weaponTier, Tier tier, float attackSpeed, Properties)`，调用 `super(tier, 4, attackSpeed, properties)`；覆写 `canBeDepleted()` 返回 `false` 实现三阶**不可破坏**（等价于 1.21 的 Unbreakable 组件：不显示耐久条、`hurtAndBreak` 不扣耐久）。其余 `use` / `onUseTick` / `releaseUsing` / `getUseDuration` / tooltip 逻辑原样保留。 |

> 说明：1.20.1 的 `Tier` 没有“错误掉落方块标签”，该参数被丢弃；`getLevel()` 固定返回 4（下界合金等价），剑类不会用等级判定掉落，因此不影响玩法与伤害/附魔/修复。

### 2.3 粒子

| 文件 | 改动 |
| --- | --- |
| `particle/ModaoSlashParticleOptions.java` | 按 Firefly 的 1.20.1 模式重写：保留 6 个字段与 `Codec`（`RecordCodecBuilder.create`），移除 `MapCodec`/`StreamCodec`/`ByteBufCodecs`/`RegistryFriendlyByteBuf`；新增 `writeToNetwork(FriendlyByteBuf)`、`fromNetwork(FriendlyByteBuf)`、`ParticleOptions.Deserializer`（命令字符串 + 网络读取）、`writeToString()`。字段顺序/含义不变（scale, yaw, pitch, roll, durationTicks, mirror）。 |
| `registry/ModParticles.java` | `new ParticleType<>(true, ModaoSlashParticleOptions.DESERIALIZER)` + `codec()` 返回 `Codec`；`modao_slash` 注册名与粒子 JSON 不变。 |

`client/ModaoSlashParticle.java` 未改（`ParticleProvider<T>` / `createParticle(T, ClientLevel, x,y,z, vx,vy,vz)` 签名 1.20.1 兼容，已编译通过）。

### 2.4 客户端事件 / 注册拆分

| 文件 | 改动 |
| --- | --- |
| `client/ModaoQianrenClient.java` | 改为 **FORGE 总线**订阅者（`bus = Bus.FORGE`），只保留游戏内事件：`RenderTooltipEvent.GatherComponents/Color`、`RegisterClientCommandsEvent`（`/vfx`、`/arsenalvfx`）、`InputEvent.*`、`ClientPlayerNetworkEvent.LoggingOut`、tick/render tick。`ClientTickEvent.Post` → `TickEvent.ClientTickEvent` 的 `END` 阶段；`RenderFrameEvent.Pre` → `TickEvent.RenderTickEvent` 的 `START` 阶段。`PacketDistributor.sendToServer` → `ModNetworking.sendToServer`。`ItemStack.isSameItemSameComponents` → `isSameItemSameTags`。 |
| `client/ModaoQianrenClientRegistrations.java`（新增） | **MOD 总线**订阅者（`bus = Bus.MOD`, `Dist.CLIENT`）：`RegisterNamedRenderTypesEvent`、`RegisterKeyMappingsEvent`、`RegisterItemDecorationsEvent`、`EntityRenderersEvent.RegisterRenderers`、`RegisterParticleProvidersEvent`、`ModelEvent.RegisterAdditional`、`FMLClientSetupEvent`。均与 Firefly 的 1.20.1 写法一致。 |
| `client/ArsenalVfxScreen.java` | 1.20.1 `Screen` API：`renderBackground(GuiGraphics)` 单参重写（替代 1.21 的 4 参版本）；`mouseScrolled(double,double,double)`（去掉水平滚动参数）；`render(...)` 首部先 `super.render(...)` 再画自定义面板（1.20.1 `Screen.render` 会调用 `renderBackground(gui)`，若仍像 1.21 那样最后调 `super.render` 会把原版暗色背景糊在 UI 上）。所有控件布局/交互/配色/预设逻辑保持不变。 |

**配置界面（未禁用）**：NeoForge `IConfigScreenFactory` 不存在，改用 Forge 1.20.1 等价扩展点 `ConfigScreenHandler.ConfigScreenFactory`（在 `FMLClientSetupEvent` 中通过 `container.registerExtensionPoint(...)` 注册）。效果：暂停/主菜单 → Mods → 星愿 → Config 打开 `ArsenalVfxScreen`；另有 `[U]` 快捷键与 `/vfx`、`/arsenalvfx` 命令入口。配置文件仍为 `config/arsenal_vfx_settings.properties`（`ArsenalVfxConfig` 使用 `FMLPaths.CONFIGDIR`，未改）。

**Named RenderType**：`RegisterNamedRenderTypesEvent.register(...)` 在 Forge 1.20.1 会自动加当前 mod 命名空间，所以传 `"amethyst"`（而不是 `modao_qianren:amethyst`），与模型 JSON 的 `"render_type": "modao_qianren:amethyst"` 对应。

**OBJ 追加模型**：1.20.1 没有 `ModelResourceLocation.standalone(...)`，改为 `new ModelResourceLocation(id, "standalone")` 用于 8 个 `modao_shard_0N` 与 `modao_blade_only`，并通过 `ModelEvent.RegisterAdditional` 注册；`getModel(...)` 用同一 MRL 取回（`ModelBakery` 的 additional models 以注册时的 ResourceLocation 为键，`ModelManager.getModel(ModelResourceLocation)` 直接命中）。`ModaoBladeFlowRenderer` / `ModaoBladeReconstructor` / `ThousandBladesRenderer` 的取模型调用点未变。

### 2.5 Mixin / 渲染底层

| 文件 | 改动 |
| --- | --- |
| `client/mixin/ModaoLocalPlayerMixin.java` | **移除 MixinExtras**（Forge 47.4.0 默认不带 `com.llamalad7.mixinextras`，不引入额外运行时依赖）。原两个 `@ModifyExpressionValue` 改为标准 Sponge Mixin `@Redirect`：分别重定向 `LocalPlayer#aiStep` 中两处 `LocalPlayer#isUsingItem()Z` 调用与 `LocalPlayer#canStartSprinting` 中一处调用；当使用中的物品是 `ModaoQianrenItem` 时返回 `false`（等效于“蓄力/引导时不减速、可起跑”）。保留 priority 900。 |
| 其余 6 个 client mixin | 目标方法/描述符与 1.20.1 核对通过（`ItemRenderer.renderStatic(…10 参)`、`ItemRenderer.render(…8 参)`、`renderModelLists`、`ItemInHandRenderer.applyItemArmTransform/applyItemArmAttackTransform/renderArmWithItem`、`HumanoidModel.setupAnim/setupAttackAnimation`、`LivingEntity.swing`、`ItemEntityRenderer.render`、`PoseStack.popPose`）。`ModaoItemRendererMixin` 中 `isSameItemSameComponents` → `isSameItemSameTags`。`@Shadow` 字段由 reobf 正确映射（与 Firefly 已验证的 mixin 相同）。 |
| `client/renderer/AlphaModVertexConsumer.java` | 1.21 的 `addVertex/setColor/setUv/setUv1/setUv2/setNormal` 风格 → 1.20.1 pull 风格 `vertex/color/uv/overlayCoords/uv2/normal/endVertex/defaultColor/unsetDefaultColor`。Forge 的默认 `putBulkData` 会回调到本包装器的 `color(...)`，因此烘焙四边形的 alpha 缩放仍然生效。 |
| `client/renderer/ThousandBladesRenderer.java` | `putBulkData(pose, quad, r,g,b, alpha, light, overlay)`（1.21 8 参）→ Forge 1.20.1 的 alpha 感知重载 `putBulkData(pose, quad, r,g,b, alpha, light, overlay, false)`（9 参，末位 `readExistingColor=false`，与 1.21 语义一致）。 |
| `client/renderer/ModaoBladeFlowRenderer.java`、`ModaoBladeReconstructor.java` | `Pose.transformNormal(x,y,z,out)`（1.21）→ `VertexMatrices.normal(pose).transform(x,y,z,out)`（1.20.1 `Matrix3f`）；`isSameItemSameComponents` → `isSameItemSameTags`。 |
| `client/renderer/ArsenalGroundedDropRenderer.java` | 1.20.1 不暴露 `ItemEntityRenderer.getSeedForItemStack`，改为确定性本地种子 `entity.getId() * 31 + stack.getCount()`（仅用于 `ItemRenderer.getModel(..., seed)` 的模型 override 随机化，不影响 3D 掉落物姿态逻辑）。 |

### 2.6 实体与其他

| 文件 | 改动 |
| --- | --- |
| `entity/ThousandBladesEntity.java` | `List.getFirst()/getLast()`（Java 21 `SequencedCollection`）→ `get(0)` / `get(size - 1)`；`onRemovedFromLevel()`（NeoForge 1.21 名称）→ Forge 1.20.1 的 `onRemovedFromWorld()`（Forge `IForgeEntity` 中该钩子的旧名，语义相同：实体被移除时清空 active swarm 并同步 `STATE_FULL` 触发逐片飞回重建）。`defineSynchedData()`、`readAdditionalSaveData`/`addAdditionalSaveData`、`getBoundingBoxForCulling`、`shouldRenderAtSqrDistance` 等已为 1.20.1 形态。 |
| `META-INF/jarjar/metadata.json`（**已删除**） | 原 NeoForge 合集包残留：引用 5 个不存在的内嵌 jar（`firefly_sword-3.1.9-mc1.21.1-neoforge.jar`、`castorice_scythe-2.11.7-…`、`cyrene_bow-1.4.18-…`、`aris_gear-1.5.22-…`、`miku_twinblades-1.0.3-…`）。**这是编译期不报错、运行期必崩的问题**：Forge `JarInJarDependencyLocator` 会在加载 `main` 时尝试打开不存在的嵌套 jar 并抛 `ModFileLoadingException / Invalid paths argument, contained no existing paths: []`（已由 `runServer` 复现，见 §3）。删除后 `build/libs` 的 JAR 不含任何 `META-INF/jarjar` 条目；最终 JarJar 打包由主代理统一负责。 |
| `modao_qianren.mixins.json` | `compatibilityLevel` 由 `JAVA_21` 改为 `JAVA_17`（主代理统一处理，已核对最终 JAR 内为该值）。 |
| 资源 | `pack.mcmeta` → `pack_format 15`、`data/modao_qianren/recipes/`、`data/minecraft/tags/items/swords.json` 等 1.20.1 数据包路径由主代理统一转换；本子代理只删除了上述 jarjar 残留，未改其它资源。 |

---

## 3. 验证记录

| 验证项 | 结果 |
| --- | --- |
| `gradlew.bat compileJava --no-daemon --console=plain` | 首次失败（46 条）→ 逐批修复 → **BUILD SUCCESSFUL**；从 46 条逐轮降到 23 条再到 0。 |
| `gradlew.bat build --no-daemon --console=plain`（1.4.67） | **BUILD SUCCESSFUL in 13s**；`reobfJar` 执行成功；旧 1.4.66 产物已从 `build/libs` 清理，只保留 1.4.67。日志：`build/build_agent.log`。 |
| JAR 结构 | 见 §1 自检：mods.toml / MANIFEST(MixinConfigs) / refmap / mixins.json / assets / data 全部存在；无 jarjar 残留。 |
| Refmap 目标解析 | `modao_qianren.refmap.json` 中 7 个 mixin 的目标全部映射到 SRG：`LocalPlayer.m_8107_`（aiStep）、`m_6117_`（isUsingItem→ @Redirect 目标）、`m_264082_`（canStartSprinting）；`ItemRenderer.m_269491_/m_115143_/m_115189_`；`ItemInHandRenderer.m_109382_/m_109335_/m_109371_/m_269530_`；`HumanoidModel.m_7884_/m_6973_`；`LivingEntity.m_21011_`；`ItemEntityRenderer.m_7392_`；`PoseStack.m_85849_`。无未解析条目。 |
| 反编译抽查 | 最终 JAR：`ModaoQianrenItem` 构造正确调用 `SwordItem.<init>(Tier,IF,Properties)`，`canBeDepleted` 已映射为 `m_41465_` 返回 false；`ModaoQianrenClient` 注解为 `Bus.FORGE`、`ModaoQianrenClientRegistrations` 为 `Bus.MOD`；`ModaoLocalPlayerMixin` 的 `@Redirect` 回调内 `getUseItem()` 映射为 `m_21211_`；`AlphaModVertexConsumer` 为 1.20.1 pull 接口。 |
| **专用服务端冒烟测试**（1.4.66 同源码构建，仅版本号不同） | 使用 `gradlew.bat runServer --no-daemon --console=plain`（独立 `run/`，端口 25578、超平坦 `smoketest`）。删除 jarjar 残留后成功：mod 加载并打印 `Initialized Thousand Demon Daggers (魔刀千刃) v1.4.25 All-in-One Arsenal for MC 1.20.1 Forge`；服务端 `Done (1.957s)! For help, type "help"`；无 `NoSuchMethodError`/`NoClassDefFoundError`/mod loading 异常。验证了：无参 `@Mod` 构造、物品/实体/粒子/创造标签注册、`SimpleChannel` 注册与 3 个 payload 类在专用服务端的类加载（含 handler 中客户端类的延迟引用未触发加载）、jarjar 清理有效。日志：`build/runserver_agent.log`。<br>**注**：按主代理“并发内存紧张，不要运行 runClient/runServer”的要求，该测试结束后已立即结束进程树（确认无残留）；1.4.67 版本号变更后未重跑服务端，仅重跑 `build`。 |

---

## 4. 禁用的功能 / 降级 / 软联动

- **无整项功能被禁用**：三阶魔刀千刃、右键碎刃/一阶连段、二阶引导与千刃爆裂、三阶 LMB→RMB 大招、网络同步、`modao_slash` 粒子、3D 碎刃/重建/流光/轮廓渲染、第一/第三人称与挥砍 Mixin、VFX 配置界面均保留并编译进 JAR。
- **MixinExtras 改为标准 `@Redirect`**：未添加任何运行时依赖；不加载 MixinExtras。语义在源码层面等价（见 2.5）。
- **`IConfigScreenFactory` → Forge `ConfigScreenHandler.ConfigScreenFactory`**：等价替换，不降级。
- **Jar-in-Jar 合集内嵌被移除**：本 JAR 是独立 Forge 模组，不再内嵌 `firefly_sword` / `castorice_scythe` / `cyrene_bow` / `aris_gear` / `miku_twinblades`。`arsenal_tab`（“星穹 · 千刃武库”）仍会通过 `BuiltInRegistries.ITEM.getOptional(...)` 把已安装的其它子模组武器加进标签页——**需这些子模组的 Forge 1.20.1 JAR 同时安装**（由主代理最终 JarJar/合集打包负责）。单独安装本 JAR 时标签页只显示三把魔刀千刃，不崩溃。
- **Tier 的 `INCORRECT_FOR_NETHERITE_TOOL` 标签丢弃**：1.20.1 `Tier` 无此字段，且剑不参与方块掉落判定，无影响；`getLevel()` 固定 4。
- **Unbreakable 由 `canBeDepleted()=false` 实现**：不等价于 1.21 数据组件的一点是：`getMaxDamage(stack)` 仍报告 tier 的 3000/5000/9999，但 `ItemStack.isDamageableItem()` 为 false，因此不显示耐久条、也不会被消耗耐久；对玩法是“不可破坏”。无其它逻辑读取该值（已全库 grep）。
- **`ItemEntityRenderer.getSeedForItemStack` 降级为本地种子**：仅影响 3D 掉落物调用 `getModel` 时的 override 随机种子，本模组物品没有随机变体，无可见影响。
- **Iris 软联动**：`ModaoIrisCompat` 保留零硬依赖反射桥（`net.irisshaders.iris.api.v0.IrisApi`，失败时自动回退 `false`）；未在 Iris/ComplementaryReimagined 下实测。
- 本模块没有 SlashBlade 等硬/软编译依赖；YSM 仅出现在注释中，无 API 引用。

---

## 5. 尚未完成的实机验证与风险

按主代理统一安排，**客户端实机（`runClient`）与多模组合集集成测试尚未执行**，以下为已知风险点（编译均已通过，但需客户端运行确认）：

1. **Mixin 运行期应用**：7 个 client mixin 的目标已由 refmap 映射到 SRG，但尚未在客户端启动时验证 `@Inject`/`@Redirect` 是否全部成功 apply（`defaultRequire: 1`，若目标不匹配会明确报错）。重点：
   - `ModaoLocalPlayerMixin` 的 `@Redirect`（`aiStep` / `canStartSprinting`）是否与合集内其它模组对 `LocalPlayer` 的 Mixin 冲突（独立 JAR 无冲突；若最终多模组合并/叠加，需确认与 `CyreneLocalPlayerMixin` 等 `@Redirect` 的优先级关系，本 mixin priority 900）。
   - `ModaoItemRendererMixin`/`ArsenalOutlineItemRendererMixin` 对 `ItemRenderer.render` 的 `popPose()` 注入、`renderStatic` 的 HEAD/RETURN 注入是否与同目录其它武器模组同时安装时互相干扰。
   - `ModaoHumanoidModelMixin`/`ModaoItemInHandRendererMixin` 的动画注入只对 vanilla 第一/第三人称生效。
2. **自定义 RenderType**：`CRYSTAL_SHARD_GLOW`/`ADDITIVE_RIBBON`/`ADDITIVE_WAKE`/`GUI_ADDITIVE`/`GUI_ADDITIVE_GLOW`/`ARSENAL_OUTLINE_*` 与 `modao_qianren:amethyst` 命名 RenderType 均为 1.20.1 `RenderType.create` 手写状态；在 Vanilla、Sodium、Iris（ComplementaryReimagined 等）下的实际显示（尤其 `gbuffers_spidereyes` 路由、HDR bloom、深度/剔除）尚未实机验证。`RegisterNamedRenderTypesEvent` 对 `entityRenderType` 的 `NEW_ENTITY` 格式断言、`RenderType.translucent()` 作为 blockRenderType 的合法性在客户端资源重载时才会触发，需看客户端日志。
3. **OBJ / Composite / SeparateTransforms 模型加载**：`forge:obj`、`forge:composite`（`item_render_order`）、`forge:separate_transforms` 及 9 个 `"standalone"` 追加模型（8 碎刃 + blade-only）在 1.20.1 Forge 模型加载器下能否正确烘焙、贴图/UV/法线是否正确，`ModelResourceLocation(..., "standalone")` 是否能被 `getModel` 命中（若缺失会回退 missing model 显示紫黑块），需客户端启动并手持/释放技能查看日志与画面。
4. **第一/第三人称动画与手部模型**：`ModaoSlashAnimator` 的骨骼/手持/手部渲染逻辑未改动，但 `ItemInHandRenderer`、`HumanoidModel`、`ItemInHandRenderer.renderArmWithItem` 等 1.20.1 行为与 1.21.1 略有差异（例如第一人称手部 `renderRightHand` 签名、`ItemDisplayContext` 变换）；需实机确认手持位置、挥砍、引刀、蓄力姿态不穿模/不错位。
5. **网络与技能流程**：`SimpleChannel` 的 C2S/S2C 数据格式与顺序按原逻辑保留，但未在真实客户端-服务端联机中完整走一遍“右键一阶→连段→二阶引导→左键爆裂→三阶蓄力大招→逐片重建”。注意：`BladeStateSyncPayload` 的 handler 里引用了客户端类 `ModaoBladeReconstructor`（与上游一致，服务端类加载冒烟通过），若在其它加载器/混淆组合下出现 `NoClassDefFoundError`，应把客户端分支再拆到 `Dist.CLIENT` 专用 handler。
6. **GUI 与快捷键**：`ArsenalVfxScreen` 的 1.20.1 适配（背景/滚动/裁剪）、`ConfigScreenHandler.ConfigScreenFactory` 的 Mods→Config 入口、`[U]`/鼠标侧键 5 的 `KeyMapping` 与 `InputEvent` 拦截、`/vfx` 与 `/arsenalvfx` 命令需实机点一遍；`mouseScrolled` 参数差异已按 1.20.1 修正但未实测滚动手感。
7. **不可破坏与耐久表现**：`canBeDepleted()=false` 需确认物品栏无耐久条、`/give` 与铁砧/附魔台等交互正常；`getMaxDamage` 仍返回 tier 耐久值仅作内部参考。
8. **专用服务端回归**：1.4.67 重新构建后未重跑服务端（仅版本号变化）；建议主代理最终集成测试时覆盖一次专用服务端启动 + 客户端进入世界。

---

## 6. 维护提示

- 以后若再同步上游 NeoForge 1.21.1 源码，请勿直接覆盖本目录的 `ModaoQianrenMod.java`、`ModNetworking.java`、`network/*Payload.java`、`ModParticles.java`、`ModaoSlashParticleOptions.java`、`ModItems.java`、`ModaoQianrenItem.java`、`ModaoQianrenClient*.java`、`ModaoLocalPlayerMixin.java`、`AlphaModVertexConsumer.java`、`ArsenalVfxScreen.java`、`ThousandBladesEntity.java`（`onRemovedFromWorld` / List 访问器）与 `META-INF/jarjar/metadata.json`（不应存在）——这些是 1.20.1 专用适配。
- 复现构建只需 `gradlew.bat build --no-daemon --console=plain`（JDK 17）。日志位于 `build/build_agent.log`（编译/构建）、`build/runserver_agent.log`（服务端冒烟，1.4.66 同源）。
- 若未来需要重新引入 JarJar 内嵌子模组，应由主代理用 ForgeGradle `jarJar` 正式生成嵌套 jar 与 `META-INF/jarjar/metadata.json`，**不要**手写或沿用 NeoForge 1.21.1 的残留 metadata。


---

## 最终总集成记录（根代理补充，2026-12-22）

- 本模组的 `src/main/resources/modao_qianren.mixins.json` 已在最终集成时显式加入 `"refmap": "modao_qianren.refmap.json"`（并保留 `compatibilityLevel: JAVA_17`）。原因：仅把 refmap 打进 JAR 不会被 Mixin 自动关联；开发端用 official names 时看似正常，但真实 Forge 安装版运行时使用 SRG 名，缺少 refmap 关联会报 `No refMap loaded` / `InvalidInjectionException`（Aris 的公共 `ArisPlayerFlightMixin` 首先暴露了该问题）。加入后最终安装版服务端加载通过。
- 最终源码重新执行 `gradlew.bat build --no-daemon` 通过；加入 `refmap` 字段后重新执行开发端 `runClient` 启动冒烟，全部已配置 Mixin 成功进入目标类，资源重载无模型缺失、到达标题界面阶段（未进入世界试玩）。
- 最终交付的 `[星愿]Forge1.20.1_1.5.0.jar` 已通过 Forge 官方 installer 安装的真实 1.20.1-47.4.0 专用服务端启动验证：Jar-in-Jar 载入 5 个内嵌子模组，六个模组全部初始化，`Done (2.422s)!`，无 Mixin/依赖错误。
- 额外修复：额外独立模型（8 个碎刃 `modao_shard_01..08` + `modao_blade_only`）改为以普通 `ResourceLocation` 注册到 `ModelEvent.RegisterAdditional` 并用同一 key 取烘焙模型（不再使用带 `standalone` variant 的 `ModelResourceLocation`）。修复前 dev client 日志出现 `blockstates/item/modao_shard_*.json missing` 等模型缺失警告；修复后重新构建并 runClient，日志无任何 ModelBakery/缺失模型警告。构建版号最终为 `1.5.0`（上游基线 1.4.67）。
