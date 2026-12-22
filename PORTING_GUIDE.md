# 跨版本与跨加载器移植指南（写给 AI 与开发者）

> **更新（v1.5.0）**：本仓库已完成 **Forge 1.20.1 / Java 17 / Forge 47.4.0** 六合一移植首版，实际源码与逐模组落地说明见 [mods/forge-1.20.1/](mods/forge-1.20.1/README.md)。下文保留为最初移植前的难度评估与通用设计意图参考；真实踩坑与最终方案（无参 `@Mod` 构造、`SimpleChannel`、`JAVA_17`、`@ModifyArgs`→`@Redirect`、Mixin 配置显式 `refmap`、`VertexConsumer` pull 式 API、额外独立模型注册等）见各 Forge 子目录的 `FORGE_PORT_NOTES.md`。

这份文档专门面向**希望使用 AI（或手动）将本仓库模组适配到其他 Minecraft 版本 / 加载器**的开发者。  
先给出务实预期，再提供逐模块的移植地图，避免把时间浪费在盲目修改编译报错上。

---

## 一、先说真实难度（不要对 AI 抱有“一键完美移植”的幻想）

本仓库 6 个 NeoForge 1.21.1 模组合计约 **6.2 万行 Java**，并非普通注册物品的简单模组，而是包含 **34+ 个客户端底层 Mixin、大量 `PoseStack/VertexConsumer/RenderType` 手写渲染、自定义 GLSL 后处理着色器（`aris_world_contrast`）、165 骨 LBS 蒙皮计算、实时音乐节拍分析与 Iris 光影反射兼容**。

请按你的目标对号入座：

| 移植目标 | 真实难度 | 推荐策略 |
| :--- | :--- | :--- |
| **1. 仅用本仓库的 OBJ / 贴图 / BBModel，让 AI 在新版本做一个“精简版武器模组”**（保留模型与基础技能，砍掉复杂 Mixin 和 Iris 双 Pass） | ⭐⭐ 低～中 | **最推荐新手！** 直接复用 `assets-pipeline/` 与 `src/main/resources/` 资源，由 AI 按目标版本原生 API 写轻量模组 |
| **2. 单把武器完整移植到 Forge 1.20.1** | ⭐⭐⭐⭐ 中高 | **每次只迁一个子模组**，绝不一次性迁 4 合 1；需逐项降级 `DataComponents`、`CustomPacketPayload`、`VertexConsumer` 并进游戏反复调试 |
| **3. 单把武器完整移植到 NeoForge 1.21.4 / 1.21.5 / 1.21.8+** | ⭐⭐⭐⭐⭐ 高 | **不能直接修旧 Mixin！** 1.21.2+ `EntityRenderState`、1.21.4+ 物品渲染重构（`BakedModel` 体系大改）、1.21.5+ `RenderPipeline` 导致所有 `*ItemRendererMixin` 与 `*RenderTypes` 必须按新架构重写 |
| **4. 完整移植到 Fabric（任意版本）** | ⭐⭐⭐⭐⭐ 高 | Fabric **不内置 `neoforge:obj` 物品模型加载器**。要么降级为方块 JSON（参考本仓库 `mods/fabric-26.4.1-reference/firefly_sword`），要么自写客户端 OBJ 加载/渲染器 |
| **5. 不跑游戏客户端，指望 AI 一次性盲改全仓库并零 Bug 运行** | ❌ 几乎不可能 | **必然翻车**：编译能过，但进游戏极易 Mixin 崩溃、第一人称持握歪斜、透明排序炸穿或光影下过曝。**必须有“拉起客户端 → 截屏/抓日志 → 喂给 AI”的闭环** |

---

## 二、哪些代码可以直接复用？哪些是版本强绑定层？

把仓库喂给 AI 时，**千万不要让 AI 漫无目的地扫全项目**，请按以下两层切分任务：

### 层 1：近乎零版本依赖（80%～100% 可直接照搬）
- **全部 3D 模型与贴图资源**：`models/**/*.obj`、`.mtl`、`textures/**/*.png`、`aris_gear_mounts.json`、`pollux_skeleton.bin`、语言文件 `lang/*.json`
- **程序化建模与贴图脚本**：`assets-pipeline/**`
- **纯数学与战斗逻辑**：
  - `KeyframeTrack.java` / `ModaoKeyframeTrack.java`（关键帧插值数学）
  - `*SwingState.java`、`*SlashAnimator.java` 中的姿态角度计算公式
  - `*CombatEngine.java` / `*PowerScanner.java` / `ArisFlightController.java` 的核心数值、冷却、命中与物理推力逻辑（仅需替换少量实体/伤害 API 调用）
  - `*TextGradient.java`（渐变名称工具）

### 层 2：强绑定 MC 1.21.1 / NeoForge（移植核心改动区）
1. **注册表与数据组件** (`registry/`, `item/`, `data/*/recipe/`):
   - 1.21.1 使用 `DeferredRegister.Items` / `DataComponents`；1.21.1 配方目录名为单数 `recipe/`（1.20.1 为复数 `recipes/`）。
   - 降级 1.20.1：将 `DataComponents` 全部改回 `ItemStack#getOrCreateTag()` (NBT)。
2. **网络通信** (`network/`):
   - 1.21.1 使用 `CustomPacketPayload` + `StreamCodec` + `RegisterPayloadHandlersEvent`。
   - 降级 1.20.1 Forge：改写为 `SimpleChannel` (`NetworkRegistry.newSimpleChannel`) + `FriendlyByteBuf`。
   - 迁移 Fabric：改写为 `PayloadTypeRegistry` + `ClientPlayNetworking` / `ServerPlayNetworking`。
3. **客户端 Mixin** (`client/mixin/`): **全项目最脆弱的部分，见第三节设计意图对照表**。
4. **底层渲染器与光影兼容** (`client/renderer/`):
   - 1.21.1 的 `VertexConsumer` 使用 `addVertex / setColor / setUv / setOverlay / setLight / setNormal`；
   - 1.20.1 使用 `vertex / color / uv / overlayCoords / uv2 / normal / endVertex`；
   - 1.21.2+ `EntityRenderer#render` 改为 `extractRenderState` + `render(RenderState, ...)` 两阶段架构；
   - 1.21.5+ `RenderType.create(...)` 迁移至 Blaze3D `RenderPipeline`。
5. **物品 OBJ 加载方式** (`models/item/*_3d.json`):
   - 当前使用 `"loader": "neoforge:obj"` + `"flip_v": true/false`（注意：武器 OBJ 多数为 `flip_v: true`，爱丽丝电磁炮为 `flip_v: false`，请以各 JSON 实际字段为准）。
   - 1.20.1 Forge 将 `"neoforge:obj"` 改为 `"forge:obj"`。
   - Fabric 无内置 OBJ 物品加载器，需改用方块模型 JSON（本仓库已为流萤光剑、遐蝶镰刀、魔刀千刃提供了方块版资源！）或自写 `ArisObjMesh` 风格的客户端 OBJ 加载器。

---

## 三、全部客户端 Mixin 的设计意图对照表（重点喂给 AI！）

> **给 AI 的核心提示**：跨大版本移植时，**不要试图机械保留下面的方法签名**！请读取“设计意图”，用目标 MC 版本的现代 API 或新签名等价实现。

| Mixin 类型（涉及模组） | 1.21.1 目标类与方法 | 设计意图（为什么要钩这里？） | 跨版本替换思路 |
| :--- | :--- | :--- | :--- |
| **`*ItemRendererMixin` / `ArsenalOutlineItemRendererMixin`**<br>(firefly / castorice / cyrene / modao / aris / miku) | `ItemRenderer#render(..., BakedModel)` + `@ModifyArgs` 拦截 `renderModelLists` | **解决光影双 Pass 泛光与流光描边**：Pass-1 保持武器本体 100% 不透明实心（避免草地/天空透穿），同时将光照拉满（`FULL_BRIGHT`）；当检测到 Iris 光影开启且不在阴影 Pass 时，Pass-2 叠加一层 `RenderType.eyes` / 加法混合顶点消费器（`*BloomVertexConsumer`）触发 Complementary/Iris HDR 泛光 | **1.20.1**：签名基本一致，仅微调参数。<br>**1.21.4+**：`BakedModel` 渲染入口已重构为 `ItemStackRenderState` / `SpecialModelRenderer`，**必须放弃拦截 `renderModelLists`**，改用新版的自定义 `SpecialModelRenderer` 或 `ItemModel` 提交双层 `RenderType`！ |
| **`*ItemInHandRendererMixin`**<br>(firefly / castorice / cyrene / modao / aris / miku) | `ItemInHandRenderer#applyItemArmTransform`、`applyItemArmAttackTransform`、`renderArmWithItem` | **接管第一人称持握与连招挥砍**：在持有本模组武器并处于自定义连招/蓄力/碎刃/双持反握状态时，取消原版呆板的挥手曲线，改为写入 `*SlashAnimator` 计算的 3D 关键帧位移与旋转矩阵 | **1.20.1**：类名和方法名几乎一致。<br>**1.21.4+ / 26.x**：参考本仓库 [FirstPersonHandsAndItemsRendererMixin.java](mods/fabric-26.4.1-reference/firefly_sword/src/client/java/com/fireflysword/client/mixin/FirstPersonHandsAndItemsRendererMixin.java)，注意类名与方法名变更（如 `applyItemSwingAnimation`）。 |
| **`*HumanoidModelMixin`**<br>(firefly / castorice / cyrene / modao / aris / miku) | `HumanoidModel#setupAnim(LivingEntity, ...)`、`setupAttackAnimation` | **接管第三人称人物骨骼姿态**：让玩家双手持大剑/镰刀/双短唐刀/举炮瞄准、播放多段连招挥砍姿态或爱丽丝飞行倾角 | **1.21.2+ / 26.x**：`setupAnim` 参数改为 `HumanoidRenderState`！直接参考本仓库 [HumanoidModelMixin.java (26.4.1)](mods/fabric-26.4.1-reference/firefly_sword/src/client/java/com/fireflysword/client/mixin/HumanoidModelMixin.java) 的写法，需同步在 `extractRenderState` 阶段把自定义动画状态塞进 RenderState。 |
| **`ItemInHandLayerMixin`**<br>(firefly / miku) | `ItemInHandLayer` | 微调第三人称手持大剑或双刃在左右手臂上的挂点偏移、反握与旋转 | 1.21.2+ 改为从 `ArmedEntityRenderState` 读取物品与状态（可参考 `fabric-26.4.1-reference` 同名文件）。 |
| **`*ItemEntityRendererMixin`**<br>(modao / miku) | `ItemEntityRenderer` | 自定义武器掉落物在地面的竖立/流光展示渲染（`ArsenalGroundedDropRenderer`） | 1.21.2+ 需适配 `ItemEntityRenderState`；移植精简版时可直接跳过此 Mixin。 |
| **`ArisCameraMixin` / `ArisPlayerRendererMixin` / `ArisAbstractClientPlayerMixin` / `ArisPlayerFlightMixin`**<br>(aris) | `Camera` / `PlayerRenderer` / `AbstractClientPlayer` / `Player` | 实现超新星主炮大招运镜、爱丽丝玩家皮肤/浮游层挂接与推进器无鞘翅滑翔物理 | 跨版本时相机和 `PlayerRenderer` 签名变动较大；建议先保证普通物品与浮游层跑通后再逐一接入运镜与着色器。 |
| **`MikuEntityRenderDispatcherMixin`**<br>(miku) | `EntityRenderDispatcher` | 在玩家周围渲染光波双马尾与悬浮自动索敌双刃/双葱饰品层 | 1.21.2+ 可优先考虑使用 NeoForge/Fabric 标准的 `RenderLayer` 注册替代直接 Mixin 分发器。 |
| **`*LivingEntitySwingMixin`**<br>(firefly / castorice / modao / miku) | `LivingEntity#swing(InteractionHand, boolean)` | 监听玩家左键挥动触发自定义连招段数切换与客户端动画同步 | 该方法跨版本最稳定，1.20.1 ~ 26.x 几乎无需大改。 |
| **`CyreneLocalPlayerMixin` / `ModaoLocalPlayerMixin`**<br>(cyrene / modao) | `LocalPlayer` (`@Redirect` / `@Inject`) | 调整拉弓蓄力或挥刀时的移动减速与输入行为 | 升级版本前先查目标版本 `LocalPlayer#aiStep` 字节码，确认目标调用点是否改名（`@Redirect` 极易因小版本微调失效，建议优先换 `@WrapOperation` 或事件）。 |

---

## 四、特殊资产的跨版本注意事项

1. **爱丽丝武装 (`aris_gear`)**：
   - 使用自写轻量化解析器 `ArisObjMesh.java` + `ArisMeshLibrary.java` 直接读取 42 个 OBJ 与 `aris_gear_mounts.json`，通过 `ArisFloatingGearLayer`（`RenderLayer`）挂在 `PlayerRenderer` 上。
   - **好处**：不依赖 `neoforge:obj`（只有手持电磁炮 `aris_railgun.json` 用了 `neoforge:obj`），因此**角色与四件套浮游装甲本体非常容易移植到 Fabric 或 1.20.1**，只需适配 `RenderLayer` 注册与 `VertexConsumer` 写法！
2. **死龙·玻吕刻斯 (`castorice_scythe`)**：
   - 同样使用自写 `PolluxDragonMesh.java` 加载 5 个 OBJ + `pollux_skeleton.bin`（165 骨实时 CPU LBS 蒙皮），通过 `EntityRenderer` 逐三角形提交给 `MultiBufferSource`。
   - **移植关键**：UV 采样使用 `(u, 1 - v_obj)`，每个三角形按 `A, B, C, C` 写入四边形缓冲（`QUADS` 模式），无需改动任何模型文件即可跨加载器复用。
3. **软联动模块 (`firefly_sword/compat/`)**：
   - `compat/slashblade/` 与 `compat/ysm/` 是可选软联动。**跨版本移植时强烈建议先删掉或 Stub 掉 `compat/` 包**，等武器本体在目标版本跑通后再单独做联动，否则光依赖解析就能卡死 AI。

---

## 五、推荐给 AI 的实战移植流程（防烂尾操作手册）

如果你打算用 AI 助手把某个模组迁到其他版本，请按以下顺序分步指令，**不要一句“帮我把整个仓库迁到 1.20.1”**：

1. **第一步：选定单个子模组 + 搭最小可运行空壳**
   - 先用目标版本的官方 MDK 建好能正常启动游戏进入测试世界的空模组（例如先只迁 `modao_qianren` 或 `aris_gear`）。
2. **第二步：先迁“静态模型 + 物品注册”（跑通真机验证 1）**
   - 把 `assets/`、`data/`、`registry/ModItems` 和物品基础类迁过去，**先注释掉所有 Mixin 和实体特效**。
   - 启动游戏确认：物品在创造栏可见、图标正确、拿在手里 3D 模型大小和朝向正常（若歪了截屏给 AI 调 `display` 偏移）。
3. **第三步：迁“实体与技能逻辑 + 网络同步”（跑通真机验证 2）**
   - 迁入 `core/`、`network/`、`entity/` 与对应的 `EntityRenderer`，进游戏测试技能释放、伤害与同步。
4. **第四步：最后迁“第一/第三人称动作 Mixin 与光影泛光”（跑通真机验证 3）**
   - 对照本指南第三节的“设计意图”，让 AI 针对目标版本逐个重写动作 Mixin 和发光层；每加一个 Mixin 就启动一次客户端核验，切忌 5 个 Mixin 一起塞进去然后面对一堆报错盲猜。
