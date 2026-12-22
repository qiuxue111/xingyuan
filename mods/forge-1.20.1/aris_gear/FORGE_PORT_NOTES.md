# 「临战爱丽丝武装」aris_gear Forge 1.20.1 移植说明

> 文档编码：UTF-8。最后更新：2026-12-22 23:16（Asia/Shanghai）。

## 1. 目标基线与产物

| 项目 | 值 |
| --- | --- |
| 目标运行环境 | Minecraft **1.20.1** + **Forge 47.4.0** + **Java 17**（与「落幕曲」一致） |
| 映射 | 官方 Mojang mappings（`mapping_channel=official`, `mapping_version=1.20.1`） |
| 模组版本 | 1.5.22（`mod_id=aris_gear`，`mod_name=Aris Armed Gear`） |
| 源码基线 | 原 NeoForge 1.21.1 版 `aris_gear` 副本（`common_rewrite.py` / `vertex_rewrite.py` 第一轮机械改写后继续人工适配） |
| 修改范围 | **仅** `projects/xingyuan_forge_1201/aris_gear/` 及其 `build/`、`FORGE_PORT_NOTES.md`；未修改 `git_release/`、`交付/`、其他子模组、共享脚本与根目录 README/CHANGELOG；未执行 git commit/push |
| 构建产物 | `build/libs/aris_gear-forge-1.20.1-1.5.22.jar` |
| 产物大小 | **2,437,164 bytes** |
| SHA-256 | `A8DB8E2E631FB3447F2D5110BC45CAA41A25AFAF42A0AFE8641E9C613E87E636` |
| 构建结果 | **`gradlew.bat build` → BUILD SUCCESSFUL**（compileJava / processResources / jar / reobfJar / build 全部通过） |

## 2. 构建命令、日志与核对结果

```powershell
$env:JAVA_HOME='<本地工具目录>/jdk-17'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
Set-Location -LiteralPath 'aris_gear'
# 并行构建时系统提交内存紧张，临时把 Gradle 堆降到 1.5G；内存充足时直接用默认 gradle.properties（-Xmx3G）即可
cmd /c "gradlew.bat build --no-daemon --console=plain -Dorg.gradle.jvmargs=""-Xmx1536m -Dfile.encoding=UTF-8 -Duser.language=en -Duser.country=US"" > <本地工具目录>/forge_build_aris_gear_agent.log 2>&1"
```

- 最终一次 `build`：`BUILD SUCCESSFUL in 18s`，11 个任务（含 `compileJava`、`processResources`、`jar`、`reobfJar`、`build`）；日志见 `tools/forge_build_aris_gear_agent.log`。
- 编译告警仅剩 4 条 Forge 1.20.1 的 deprecation 提示（`FMLJavaModLoadingContext.get()`、`ResourceLocation(String,String)`），无 Mixin 目标告警、无 `Unable to locate ... mapping` 告警。
- 期间出现过一次 Gradle 守护进程 **JVM 原生内存 OOM**（`hs_err_pid51952.log`，系统并行构建过多；非代码错误）；降低堆后重跑通过，崩溃日志已清理。
- **未运行 `runClient` / `runServer`**（按主代理统一安排，实机集成测试由主代理完成；本子代理只做 compileJava/build 与静态核对）。

JAR 核对（用 `System.IO.Compression` 逐项检查）：

- 总条目 **188**，其中 `.class` **96** 个；
- 必需文件均存在：`META-INF/mods.toml`（展开占位符正确：`modId="aris_gear"`、`version="1.5.22"`、`forge [47,)`、`minecraft [1.20.1,1.21)`）、`aris_gear.refmap.json`、`aris_gear.mixins.json`、`pack.mcmeta`；
- 额外 YSM 资源已打包：`aris_gear_ysm/aris_chibi.zip`（ZIP 内 8 个条目：animations/lang/models/textures/ysm.json）；
- 3 个核心着色器文件、全部 `gear_parts/*.obj`、全部 vfx 贴图、物品模型与语言文件均在 JAR 内；
- `aris_gear.mixins.json`：`compatibilityLevel = JAVA_17`，已移除不再存在的 `ArisAbstractClientPlayerMixin`；
- Manifest 含 `MixinConfigs: aris_gear.mixins.json`；
- 16 个资源 JSON 全部可被 `ConvertFrom-Json` 解析（含本次改动的 `aris_world_contrast.json` 与中英语言文件）；
- 反混淆核对（解包最终 JAR 后用 `javap`）：`ArisGearMod` 仅有 `public ArisGearMod()` 无参构造；Mixin 类的 `@Shadow` 字段/方法已被 reobfJar 正确重映射为 SRG 名（如 `Camera` 的 `f_90559_`/`m_90572_`、`HumanoidModel` 的 `f_102808_` 等），`@Inject` 目标写入 refmap（`PlayerRenderer#setupRotations` → `m_7523_`、`getTextureLocation` → `m_5478_`、`ItemRenderer#renderStatic` → `m_269491_`、`ItemRenderer#render` → `m_115143_`、`ItemInHandRenderer` 三个目标、`GameRenderer#getFov` → `m_109141_`、`Player#getFlyingSpeed` → `m_274460_` 等）。

## 3. 改动概要

### 3.1 模组入口与注册

- `ArisGearMod` 改为 **无参构造函数** + `FMLJavaModLoadingContext.get().getModEventBus()`（Forge 47.4.0 通过无参构造实例化 `@Mod` 类，带参构造会在启动时 `NoSuchMethodException`）。
- 网络注册从 `RegisterPayloadHandlersEvent` 改为在构造阶段调用 `ArisNetworking.register()`（`SimpleChannel`）。
- 移除 `ModArmorMaterials.ARMOR_MATERIALS` 的 `DeferredRegister` 注册（1.20.1 无 `ARMOR_MATERIAL` 注册表）；`ModItems` / `ModEntities` 的 `DeferredRegister` 保持注册到 mod bus。
- 启动日志改为 Forge 1.20.1 版本说明。

### 3.2 网络（NeoForge CustomPacketPayload → Forge SimpleChannel）

- `ArisNetworking`：`NetworkRegistry.newSimpleChannel(new ResourceLocation("aris_gear","main"), "1")`；5 个 payload 按原方向注册（3 个 S2C + 2 个 C2S）；提供 `sendToServer`、`sendToPlayer`（`PacketDistributor.PLAYER`）、`sendToPlayersTrackingEntityAndSelf`（`PacketDistributor.TRACKING_ENTITY_AND_SELF`）。
- 5 个 payload 去掉了 `CustomPacketPayload / Type / StreamCodec / IPayloadContext`，改为 `encode(FriendlyByteBuf)` / `decode(FriendlyByteBuf)` / `handle(payload, Supplier<NetworkEvent.Context>)`；**字段与线序完全沿用原实现**（VarInt/Byte/Boolean/Float/Int/Long 顺序逐一对照），只换传输封装；handler 内使用 `ctx.enqueueWork(...)` + `ctx.setPacketHandled(true)`。
- 新增 `client/ArisClientPacketHandler`：所有对 `ArisClientState`、`ArisSupernovaClientState`、`ArisUltimateClientTrails` 的调用集中在此；S2C payload 仅在 `FMLEnvironment.dist == Dist.CLIENT` 分支里引用它，避免专用服务器加载客户端类。
- 所有 `PacketDistributor.sendToPlayer / sendToPlayersTrackingEntityAndSelf / sendToServer` 调用点（`ArisSupernovaCombat`、`ArisUltimateBeamManager`、`ArisFlightController`、`ArisSupernovaClientActions`、`ArisGearClient`）改走 `ArisNetworking`。

### 3.3 事件（1.21 → 1.20.1）

- `PlayerTickEvent.Post` → `TickEvent.PlayerTickEvent` + `event.phase == TickEvent.Phase.END`，`event.getEntity()` → `event.player`（`ArisSupernovaCombat`、`ArisFlightController`、`ArisYsmMorphController`）。
- `ServerTickEvent.Post` → `TickEvent.ServerTickEvent` + END（`ArisUltimateBeamManager`）。
- `ClientTickEvent.Post` → `TickEvent.ClientTickEvent` + END（`ArisGearClient`）。
- `LivingIncomingDamageEvent` → `LivingAttackEvent`（`ArisSupernovaCombat` 的屏障无敌拦截；保留 `HIGHEST` 优先级、`DamageTypes.GENERIC_KILL` 放行逻辑与格挡音效）。
- **总线拆分**：原 `ArisGearClient` 同时挂着 MOD-bus 注册事件与 FORGE-bus 游戏事件。新增 `client/ArisClientRegistrations`（`@Mod.EventBusSubscriber(bus = MOD, value = CLIENT)`）承接着色器、实体渲染器、按键映射、物品装饰器、重载监听器、玩家渲染层；`ArisGearClient` 显式改为 `bus = FORGE` 并保留命令、FOV、HUD、Tooltip、输入、登出清理等游戏事件。
- 原 1.21.1 版没有 `RegisterGuiLayersEvent` / `VanillaGuiLayers` 用法：HUD 一直是在 `RenderGuiEvent.Post` 直接绘制；1.20.1 同样可用，未做注册降级。
- `ReloadListener` 使用 1.20.1 的 `ResourceManagerReloadListener`（`onResourceManagerReload(ResourceManager)`），原接口在 1.20.1 已存在。

### 3.4 物品 / 护甲 / 材质

- `ModArmorMaterials`：1.20.1 的 `ArmorMaterial` 是接口、没有 `ARMOR_MATERIAL` registry。改为静态 `ArmorMaterial` 实现 `ArisAlloyArmorMaterial`（护甲值 boots 3 / leggings 6 / chest 8 / helmet 3，韧性 3.0、击退抗性 0.1、附魔值 18、下界合金修复材料），直接传给 `ArmorItem`。
- `ArisArmorItem`：构造参数 `Holder<ArmorMaterial>` → `ArmorMaterial`；`appendHoverText` 补 `net.minecraft.world.level.Level` 导入（1.20.1 签名 `(ItemStack, Level, List<Component>, TooltipFlag)`）；`ArmorItem.Type` switch 去掉 1.20.1 不存在的 `BODY` 分支；**新增 `getArmorTexture` 覆写**，显式返回 `aris_gear:textures/models/armor/aris_empty_layer_1.png` / `_layer_2.png`，保持原「香草盔甲盒不可见、只显示 OBJ 浮游机甲」的设计（1.21.1 用 `ArmorMaterial.Layer`）。
- `ModItems`：补 `Registries` 导入；`ArmorItem.Type#getDurability(42)`（1.21 新 API）改为等价的 1.20.1 数值：头盔 `11*42`、胸甲 `16*42`、护腿 `15*42`、靴子 `13*42`；其余物品（电磁炮/超新星三阶）的 `Properties`（耐久、稀有度、抗火）不变。
- `ArisRailgunItem` / `ArisSupernovaCombat`：`LivingEntity.getSlotForHand(hand)` → `hurtAndBreak(n, player, p -> p.broadcastBreakEvent(hand))`（1.20.1 `Player#broadcastBreakEvent(InteractionHand)` 存在）。
- `ArisSupernovaClientActions`：`SoundEvents.NOTE_BLOCK_BASS` 在 1.20.1 是 `Holder<SoundEvent>`，改为 `.value()`。
- `ArisSupernovaMuzzleRenderer`：`ItemStack.isSameItemSameComponents` → `ItemStack.isSameItemSameTags`（1.20.1 等价）。
- 其它物品/实体注册（`ModEntities`）与 NBT 同步数据（`defineSynchedData()` 无参版本）经核对符合 1.20.1。

### 3.5 客户端渲染 / 着色器 / 时间参数

- 时间参数：`Minecraft.getTimer().getGameTimeDeltaPartialTick(true)`（1.20.1 `Timer` 无此方法）→ `Minecraft.getFrameTime()`；`RenderLevelStageEvent/RenderGuiEvent#getPartialTick()` 在 1.20.1 直接返回 `float`，改为直接使用（`ArisEclipseSkyEffect`、`ArisUltimateTrailRenderer`、`ArisLaserBarrierRenderer`、`ArisSupernovaHud`、`ArisSupernovaClientActions`、`ArisSupernovaMuzzleRenderer`）。
- 1.21 的 `Tesselator#begin(...) → BufferBuilder`、`BufferBuilder#build()/buildOrThrow() → MeshData` 全部迁移为 1.20.1：`Tesselator.getInstance().getBuilder()` → `bb.begin(...)` → `bb.endOrDiscardIfEmpty()/end()` → `BufferUploader.drawWithShader(RenderedBuffer)`。涉及 `ArisUltimateTrailRenderer`（后处理 Overlay 的 6 个批次）、`ArisEclipseSkyEffect`（AFTER_SKY 天空穹顶）、`ArisWorldContrastPostEffect`（全屏 4 色后处理四边形）。
- `RenderSystem.getModelViewStack()` 在 1.20.1 返回 `PoseStack`（非 1.21 的 `Matrix4fStack`）：`pushMatrix/popMatrix/identity/mul` 改为 `pushPose/popPose/last().pose().identity()/mulPoseMatrix(...)`。
- `RenderLevelStageEvent` 没有 `getModelViewMatrix()`：`ArisEclipseSkyEffect`（AFTER_SKY）与 `ArisUltimateTrailRenderer`（AFTER_PARTICLES，快照矩阵）改用 `event.getPoseStack().last().pose()`（AFTER_SKY 时该 PoseStack 顶已是相机视图矩阵；后处理快照 `SNAP_MV_MAT` 由 `mat` 直接拷贝，避免 1.20.1 下重复乘相机旋转）。
- `aris_world_contrast` 核心着色器：仍通过 `RegisterShadersEvent` + `new ShaderInstance(event.getResourceProvider(), aris_gear:aris_world_contrast, DefaultVertexFormat.POSITION)` 注册；1.20.1 JSON 要求 `attributes` 字段，已补 `"attributes": []`；`vertex/fragment` 的命名空间写法经核对可按 `assets/aris_gear/shaders/core/aris_world_contrast.{vsh,fsh}` 解析。注册失败时已有 `try/catch` 安全降级。
- `ArisSupernovaMuzzleRenderer` 保留 1.20.1 `RenderSystem.getModelViewMatrix() * poseStack.last().pose()` 的「Eye-Space 枪口」计算（1.20.1 也有该 API）；该处与 `ArisItemDecorator`、HUD 的顶点链沿用第一轮 `VertexMatrices.of(...)` 改写，编译通过。
- 官方 Mojang 皮肤解析：1.20.1 无 `PlayerSkin` record / `AbstractClientPlayer#getSkin()`。`ArisOfficialSkinCache` 改为只解析并返回 `ResourceLocation` 皮肤贴图；通过 `PlayerRenderer#getTextureLocation(AbstractClientPlayer)` 的 Mixin 注入替换贴图。仍保留异步 Mojang/ashcon 拉取、64×32→64×64 归一化、离线回退；**slim/wide 模型不再随官方皮肤切换**（见降级项）。
- 删除 `ArisAbstractClientPlayerMixin`（其目标 `getSkin` 在 1.20.1 不存在），相关逻辑并入 `ArisPlayerRendererMixin`。
- `ArisCameraMixin`：1.20.1 `Camera#setRotation(float,float)` 只有 yaw/pitch。保留 `detached`、`setPosition`、`setRotation` 影子成员，并在有 roll 时按原 `rotationYXZ(-yaw, pitch, roll)` 重写相机四元数、重建 `forwards/up/left` 基底，尽量保留空中电影镜头的横滚。
- `ArisItemRendererMixin`：1.20.1 `ItemRenderer#render` 有一次额外的嵌套 `popPose()`（发光/动画贴图分支），故把 `renderMuzzleEffects` 的注入点限定为 `popPose` 的 **ordinal = 1**（最外层收尾处），避免重复渲染/错误姿态。
- `ArisPlayerRendererMixin`：`setupRotations` 的 1.20.1 方法描述符改为 `(AbstractClientPlayer, PoseStack, FFF)V`（1.21.1 多一个 `scale` 参数）。

### 3.6 资源 / 语言

- `aris_gear.mixins.json`：`compatibilityLevel` 统一为 `JAVA_17`（沿用主代理修改），移除 `ArisAbstractClientPlayerMixin`。
- `assets/aris_gear/shaders/core/aris_world_contrast.json`：新增 `"attributes": []`。
- `zh_cn.json` / `en_us.json`：把 YSM 相关 tooltip 与「未检测到 YSM」提示改为如实说明「Forge 1.20.1 移植版暂未启用 YSM 联动幻化」。
- `aris_gear_ysm/aris_chibi.zip` 原样保留并已打包。

## 4. 降级 / 禁用功能清单（重要）

1. **YSM 运行时状态读取 / 自动幻化（已禁用，安全降级）**
   - 原实现依赖 NeoForge 1.21.1 的 `yes_steve_model:model_id` `AttachmentType`（`INBTSERIALIZABLE`）读取玩家 YSM 模型、纹理、disabled 状态；**Forge 1.20.1 没有 `AttachmentType` API**，且 YSM 在 Forge 1.20.1 上也没有可无依赖访问的稳定公共 API，因此：
     - `ArisYsmBridge.isYsmLoaded()` 固定返回 `false`（运行时联动总开关）；`readPlayerYsmModel(...)` 固定返回 `Optional.empty()`；
     - `ArisYsmMorphController` 的装备自动变身、手动 `[H]` 切换、`/arisgear morph on|off|reload`、YSM Steve/Alex 临时隐藏、登录恢复与重试逻辑全部保持代码但**不会触发**（不会发出 `/ysm` 命令，也不会反复重试）；
     - 按 `[H]` 或执行 `/arisgear morph` 时会提示「未检测到 YSM 或当前 Forge 1.20.1 移植版已停用 YSM 状态联动」；
     - 仍保留的 YSM 相关能力：普通 `ModList` 检测（仅用于日志）、当检测到 `yes_steve_model` 时仍会在 `FMLCommonSetupEvent` 中把内置 `aris_chibi.zip` 解压到 `config/yes_steve_model/custom/aris_chibi/`（带已有外部包保护与 SHA-256 版本戳）、JAR 仍打包该资源；但**不会**在游戏内自动切换到该模型。
   - 玩家完全回落到「原版 Steve/Alex + 浮游四件套」模式；所有主功能（护甲、炮、飞行、HUD、浮游机甲渲染）不依赖 YSM。
2. **官方 Mojang 皮肤覆盖（部分保留）**
   - 保留：手持超新星主炮时异步拉取官方皮肤 PNG 并替换 `PlayerRenderer` 的贴图、64×32 旧皮肤转 64×64、丢失网络时回退启动器皮肤。
   - 降级：不再能按官方皮肤切换 **slim/wide 手臂模型**（1.20.1 的 `PlayerRenderer` 在构造时按本地皮肤固定 slim/wide 模型）；若玩家本地模型与官方皮肤模型不一致，仅手臂粗细观感略有差异。
3. **自定义 GLSL 后处理 / 全屏 4 色崩塌（已移植，但未实机验证；自带失败回退）**
   - `aris_world_contrast` 仍注册并生效于 `RenderGuiEvent.Pre`；如果 `ShaderInstance` 构造/编译抛错，会记录一次错误并令 `contrastShader=null`：`renderIfActive` 返回 false，3D 世界崩塌与后处理叠加跳过；非 Iris 时仍走天空穹顶/雾效，Iris 时退回原简单暮光渐变 wash。不会因着色器失败崩游戏。
   - Iris/Sodium 下的实际 GL 状态、FBO blit、矩阵语义未经实机验证（详见第 5 节）。
4. **NeoForge 专属 API 清理**
   - `RegisterGuiLayersEvent`、`VanillaGuiLayers`、`IConfigScreenFactory`、`PayloadRegistrar`、`CustomPacketPayload`、`StreamCodec`、`AttachmentType`、`PacketDistributor.sendTo*`、`PlayerSkin`、`MeshData`、`Matrix4fStack`、`getGameTimeDeltaPartialTick` 等均已不再出现在源码（仅保留在注释说明中）。
   - 本模组原本就没有 `RegisterGuiLayersEvent` / `IConfigScreenFactory` 代码，未额外删除 HUD 功能。
5. **未降级、仍保留的主功能**
   - 四件套护甲（属性、耐久、修复材料、透明香草层 + 浮游 OBJ 网格与 `ArisFloatingGearLayer` RenderLayer、`RenderPlayerEvent.Pre` 回退渲染路径、动态飞行姿态）；
   - 光之剑电磁炮 T1 / 超新星 T2 / T3（开火、蓄力、无敌蓝激光屏障、1000 格『光！啊！』炮塔扫射与地面流光、镜头、HUD、拖尾与后处理）；
   - 推进飞行 4 阶段加速（12→200 m/s）、能量、按键、`/arisgear kit|boots|refill`、`/ariscam`；
   - 全部网络同步（状态、超新星同步、终极拖尾流、切换模式、超新星动作）；
   - 物品装饰器、动态 Tooltip、按键映射、实体渲染器。

## 5. 未实机验证风险（请主代理集成测试时重点看）

1. **Mixin 运行期注入**：编译期 Mixin AP 已无告警、refmap 与 reobf 后 `@Shadow`/`@Inject` 目标均已核对，但**未启动客户端**。重点核对：`ArisCameraMixin`（`Camera.setup` TAIL、roll 四元数与 `forwards/up/left` 重建）、`ArisItemRendererMixin`（`popPose` ordinal=1；若 1.20.1 实际字节码/其他模组 Mixin 改变调用次数，可能注入失败或位置偏移）、`ArisPlayerRendererMixin`（`setupRotations` 与 `getTextureLocation`）。
2. **GLSL / GL 状态**：`aris_world_contrast` 的 `attributes: []`、命名空间 `vertex/fragment` 解析、`BufferUploader.drawWithShader` 的全屏四边形；`ArisWorldContrastPostEffect` 的 FBO blit + 切换投影/模型视图 + 恢复；`ArisEclipseSkyEffect` 在 AFTER_SKY 的模型视图替换。若有问题，预期表现为特效异常/回退，而非必崩（`renderIfActive` 有 try/catch；着色器注册有 try/catch），但 `ArisEclipseSkyEffect.onRenderSkyDome` 的 GL 状态代码没有总 try/catch，需留意。
3. **1.20.1 矩阵语义**：`ArisUltimateTrailRenderer` 的 `SNAP_MV_MAT = event.getPoseStack().last().pose()` 假设 AFTER_PARTICLES 的 PoseStack 顶就是相机 model-view（与 1.20.1 Forge 的 `RenderLevelStageEvent` 约定及 firefly_sword 参考实现一致）。若游戏内后处理叠加层出现旋转/缩放错位，请优先核对此处与 `ArisWorldContrastPostEffect` 的 `mvStack` 恢复逻辑。
4. **枪口计算**：`ArisSupernovaMuzzleRenderer` 保留 `RenderSystem.getModelViewMatrix() * poseStack.last().pose()`；该 Eye-Space 不变式在 1.20.1 的第一人称（手部 stack 重置为单位矩阵+bob）与第三人称（相机视图+实体局部矩阵）下语义需实机确认。若光束起点偶发偏移，检查此处（服务端有 4.5 格安全校验会回退到默认枪口，不会产生非法坐标）。
5. **网络**：C2S 开火/蓄力/开镜与 S2C 同步只在单机/局域网跑过才可确认；SimpleChannel 的协议版本 `"1"` 需客户端/服务端一致（同 JAR 内一致）。专用服务器需确认 3 个 S2C payload 的客户端 handler 不触发客户端类加载（已用 `FMLEnvironment.dist == Dist.CLIENT` + `ArisClientPacketHandler` 隔离，但仍建议开一次 dedicated server 验证）。
6. **环境兼容**：Iris / Sodium / ImmediatelyFast / YSM（若共存）下本轮均未测试；`ArisRenderTypes` 使用的 `RenderStateShard` 常量与 1.20.1 匹配，但自定义 RenderType 与光影管线的交互是最大不确定项。
7. **HUD / 装饰器布局**：`GuiGraphics` 的 1.20.1 行为（`bufferSource`/`flush`、`GUI_ADDITIVE`、`guiAdditiveGlow`）未实机确认；预期能绘制，但需看缩放/图层顺序。
8. **官方皮肤覆盖**：`PlayerRenderer#getTextureLocation` 注入只覆盖贴图；无 `PlayerSkin.Model` 切换能力（见降级项 2）。
9. **YSM**：如需重新启用，须先针对目标 Forge 1.20.1 的 YSM 版本确认状态存储/API 与 `/ysm` 命令兼容性；当前不做任何反射探测。
10. **版本 pin**：Mixin 的 `@Shadow` 字段/方法基于 Forge 47.4.0 的 1.20.1 映射；升级 Forge 版本后需重新核对 refmap 与 reobf 结果。

## 6. 主要改动文件索引

| 文件 | 改动 |
| --- | --- |
| `ArisGearMod.java` | 无参构造 + `FMLJavaModLoadingContext`；`ArisNetworking.register()`；移除护甲材料 DeferredRegister；日志 |
| `network/ArisNetworking.java` | 重写为 Forge SimpleChannel 注册 + 发送辅助 |
| `network/ArisStateSyncPayload.java`、`ArisSupernovaSyncPayload.java`、`ArisUltimateTrailPayload.java`、`ArisToggleModePayload.java`、`ArisSupernovaActionPayload.java` | 改为 `FriendlyByteBuf` 编解码 + `NetworkEvent.Context` handler；字段/线序不变 |
| `client/ArisClientPacketHandler.java`（新增） | 客户端 S2C 解包处理集中隔离 |
| `client/ArisClientRegistrations.java`（新增） | MOD-bus：着色器/实体渲染器/按键/装饰器/重载监听器/玩家层 |
| `client/ArisGearClient.java` | 显式 FORGE-bus；TickEvent；`ArisNetworking.sendToServer`；移除已迁移的 MOD-bus 方法 |
| `client/ArisOfficialSkinCache.java` | `PlayerSkin` → `ResourceLocation` 贴图覆盖 |
| `client/mixin/ArisAbstractClientPlayerMixin.java`（删除） | 1.20.1 无 `getSkin()`；并入 `PlayerRenderer` 注入 |
| `client/mixin/ArisPlayerRendererMixin.java` | 1.20.1 `setupRotations` 签名 + `getTextureLocation` 皮肤注入 |
| `client/mixin/ArisCameraMixin.java` | 2 参 `setRotation` + 四元数 roll + 重建视图基向量 |
| `client/mixin/ArisItemRendererMixin.java` | 枪口 VFX 注入限定 `popPose` ordinal=1 |
| `resources/aris_gear.mixins.json` | `JAVA_17`；移除旧 mixin 条目 |
| `client/renderer/ArisEclipseSkyEffect.java` | partial tick、PoseStack 模型视图、Tesselator/BufferBuilder |
| `client/renderer/ArisWorldContrastPostEffect.java` | Tesselator/BufferBuilder、PoseStack 模型视图栈 |
| `client/renderer/ArisUltimateTrailRenderer.java` | 6 处 `MeshData/build()` → `RenderedBuffer/endOrDiscardIfEmpty()`；partial tick；快照矩阵 |
| `client/renderer/ArisLaserBarrierRenderer.java`、`ArisSupernovaMuzzleRenderer.java`、`client/ArisSupernovaClientActions.java`、`client/ArisSupernovaHud.java` | partial tick API；`isSameItemSameTags`；`NOTE_BLOCK_BASS.value()`；网络发送 |
| `combat/ArisSupernovaCombat.java`、`ArisUltimateBeamManager.java`、`flight/ArisFlightController.java` | TickEvent / LivingAttackEvent；`ArisNetworking`；`broadcastBreakEvent` |
| `compat/ArisYsmBridge.java`、`ArisYsmMorphController.java` | YSM 状态桥安全降级（`isYsmLoaded=false` / `readPlayerYsmModel=empty`，保留包解压）；TickEvent |
| `item/ArisArmorItem.java`、`ArisRailgunItem.java`、`registry/ModArmorMaterials.java`、`registry/ModItems.java` | 1.20.1 护甲材质/构造/贴图/耐久/工具提示 |
| `resources/assets/aris_gear/shaders/core/aris_world_contrast.json` | 增加 `"attributes": []` |
| `resources/assets/aris_gear/lang/zh_cn.json`、`en_us.json` | YSM 降级说明文案 |
| `FORGE_PORT_NOTES.md`（本文件） | 移植说明与验收记录 |

其余源码文件（如 `ArisCockpitHud`、`ArisFlightHud`、`ArisUltimateCameraController`、`ArisLaserBeamRenderer`、`ArisObjMesh`、`ArisRenderTypes`、`ArisTerrainSurface`、`ArisTextGradient` 等）经第一轮机械改写与 1.20.1 API 核对后**无需额外修改**或仅随上述接口被动编译通过。


---

## 最终总集成记录（根代理补充，2026-12-22）

- 本模组的 `src/main/resources/aris_gear.mixins.json` 已在最终集成时显式加入 `"refmap": "aris_gear.refmap.json"`（并保留 `compatibilityLevel: JAVA_17`）。原因：仅把 refmap 打进 JAR 不会被 Mixin 自动关联；开发端用 official names 时看似正常，但真实 Forge 安装版运行时使用 SRG 名，缺少 refmap 关联会报 `No refMap loaded` / `InvalidInjectionException`（Aris 的公共 `ArisPlayerFlightMixin` 首先暴露了该问题）。加入后最终安装版服务端加载通过。
- 最终源码重新执行 `gradlew.bat build --no-daemon` 通过；加入 `refmap` 字段后重新执行开发端 `runClient` 启动冒烟，全部已配置 Mixin 成功进入目标类，资源重载无模型缺失、到达标题界面阶段（未进入世界试玩）。
- 最终交付的 `[星愿]Forge1.20.1_1.5.0.jar` 已通过 Forge 官方 installer 安装的真实 1.20.1-47.4.0 专用服务端启动验证：Jar-in-Jar 载入 5 个内嵌子模组，六个模组全部初始化，`Done (2.422s)!`，无 Mixin/依赖错误。
- 额外说明：最终公共 Mixin `ArisPlayerFlightMixin` 与 6 个客户端/访问器 Mixin 在开发端均成功加载；安装版服务端在加入 refmap 关联后不再报 `ArisPlayerFlightMixin` 注入失败。
