# 流萤光剑（Firefly Sword）Forge 1.20.1 移植说明（FORGE_PORT_NOTES）

> 版本：**3.1.9**（Forge 1.20.1 移植版，与上游 NeoForge 1.21.1 同名版本对应）
> 基线：`git_release/mods/neoforge-1.21.1/firefly_sword`（NeoForge 1.21.1，Java 21）
> 目标：Minecraft **1.20.1** + Forge **47.4.0**（兼容 47.x，与「落幕曲」一致）+ **Java 17** + 官方 Mojang mappings
> 边界：仅修改 `projects/xingyuan_forge_1201/firefly_sword/` 副本；原始 `git_release` 未改动。

## 1. 构建与运行验证

- 构建：`gradlew.bat build --no-daemon --console=plain`（JDK 17）→ **BUILD SUCCESSFUL**。
- 产物：`build/libs/firefly_sword-forge-1.20.1-3.1.9.jar`，约 448 KiB；含 `META-INF/mods.toml`、`firefly_sword.refmap.json`、`firefly_sword.mixins.json`、`pack.mcmeta`、OBJ/MTL/贴图/粒子/语言/配方/标签资源。
- Mixin 重映射：5 个客户端 Mixin 全部生成 SRG 映射（`HumanoidModel#setupAnim/setupAttackAnimation`、`ItemRenderer#render/renderModelLists`、`ItemInHandRenderer#applyItemArmTransform/applyItemArmAttackTransform/renderArmWithItem`、`ItemInHandLayer#renderArmWithItem`、`LivingEntity#swing`）。
- **开发端专用服务端**（Forge 47.4.0 / JDK 17）：`Done (1.989s)!`，日志出现模组初始化、跨模组武器扫描（1255 项）与服务器启动完成。
- **开发端客户端**：5 个 Mixin 全部成功应用（无 `InvalidInjectionException` / `NoClassDefFoundError`），`Sound engine started`、全部纹理图集创建完成并到达标题界面/Realms 检查；无模组相关 ERROR。
- **安装版（生产）服务端**：使用 Forge 1.20.1-47.4.0 installer 安装的真实服务端加载本模组的 reobf JAR，成功 `Done (2.463s)!`；之后因测试机上多个并行 JVM 导致系统提交内存不足而由操作系统拒绝内存，属测试环境资源问题，不是模组加载错误。
- 未完成：进入世界后的完整实机试玩（各技能连段、弹道命中、锁定/闪避、第三人称动作、Iris 泛光、YSM 联动）。这些只做了编译、静态签名核对与启动期 Mixin 验证，不能视为已测试通过。

## 2. 关键适配

1. **构建**：ForgeGradle 6.0.x（`net.minecraftforge:forge:1.20.1-47.4.0`，official mappings）+ MixinGradle 0.7.38 + Mixin 0.8.5 注解处理器；`mods.toml` 改为 Forge 1.20.1 的 `javafml`/`[47,)` 格式；`pack.mcmeta` format 15。
2. **模组入口**：Forge 不能注入 `IEventBus` 构造参数，改为无参构造 `FireflySwordMod()` + `FMLJavaModLoadingContext.get().getModEventBus()`；`ModNetworking.register()` 在构造阶段注册网络。
3. **注册表**：`DeferredRegister.Items`/`DeferredItem`/`DeferredHolder` → Forge `DeferredRegister<Item>`/`RegistryObject`；`Item.Properties.attributes(...)` 在 1.20.1 不存在，改由 `ItemAttributeModifierEvent` 动态写入三档攻击伤害与攻速（-2.2 / -2.1 / -1.9）；保留 1.21 版跨模组战力扫描算法与保底 10/50/100。
4. **物品**：`SwordItem` 1.20.1 构造 `(Tier, int, float, Properties)`；`postHurtEnemy` → `hurtEnemy`；`getUseDuration(ItemStack)` 单参；`appendHoverText(ItemStack, Level, List<Component>, TooltipFlag)`；`igniteForSeconds(float)` → `setSecondsOnFire(int)`。
5. **网络**：3 个 C2S `CustomPacketPayload`/`StreamCodec`（锁定同步、SAM 闪避、超新星终极键）改为 Forge `SimpleChannel`（`firefly_sword:main`，协议 `"1"`），`FriendlyByteBuf` 编解码 + `NetworkEvent.Context`，handler 保持 `enqueueWork`/`setPacketHandled(true)`；客户端统一经 `ModNetworking.sendToServer(...)`。
6. **粒子**：`FireflySlashParticleOptions` 改为 1.20.1 `ParticleOptions`（`writeToNetwork(FriendlyByteBuf)`、`Codec`、`ParticleOptions.Deserializer`），`ModParticles` 用 `new ParticleType<>(true, DESERIALIZER)`；客户端继续 `registerSpriteSet`。
7. **事件总线**：Forge `@Mod.EventBusSubscriber` 默认 FORGE bus，故拆分 `FireflyClientRegistrations`（`bus = MOD`：粒子提供器、实体渲染器、Named RenderType、物品装饰器、键位）与 `FireflySwordClient`（`bus = FORGE`：tick/render/tooltip 等）。`ClientTickEvent.Post` → `TickEvent.ClientTickEvent(END)`，`RenderFrameEvent.Pre` → `TickEvent.RenderTickEvent(START)`，`ServerTickEvent.Post` → `TickEvent.ServerTickEvent(END)`；`LivingIncomingDamageEvent` → `LivingAttackEvent`；`RenderGuiEvent.getPartialTick()` 直接是 float。
8. **渲染**：1.21 `VertexConsumer.addVertex(...).setColor(...).setUv(...).setLight(...).setOverlay(...).setNormal(...)` 链式调用统一改写为 1.20.1 `vertex(...).color(...).uv(...).uv2(...).overlayCoords(...).normal(...).endVertex()`；`VertexMatrices` 辅助类用重载把 `Matrix4f`/`PoseStack.Pose` 解包为 1.20.1 `vertex(Matrix4f, ...)` 与 `normal(Matrix3f, ...)` 所需参数；`FireflyBloomVertexConsumer` 按 1.20.1 pull 式 `VertexConsumer` 重写；`RenderLevelStageEvent` 无 `getModelViewMatrix()`，改用 `event.getPoseStack().last().pose()`（带 null 回退）；`Pose.transformNormal` 改 `Vector3f.mul(pose.normal())`。
9. **Mixin**：JSON `compatibilityLevel` 改 `JAVA_17`。`FireflyItemRendererMixin` 的 `@ModifyArgs` 在 Forge 1.20.1 / Mixin 0.8.5 + ModLauncher 下运行期会抛 `NoClassDefFoundError: org/spongepowered/asm/synthetic/args/Args$1`，已等价改写为标准 `@Redirect`（handler 首参 `ItemRenderer self`，原参数 `BakedModel, ItemStack, int, int, PoseStack, VertexConsumer`，内部 `self.renderModelLists(...)`），语义保持：对模组武器拉满亮度并按条件采集子模型做 Pass-2 泛光。
10. **资源**：模型 `neoforge:obj` / `neoforge:composite` / `neoforge:separate_transforms` → `forge:*`；配方位于 `data/firefly_sword/recipes/`，1.21 的 `result.id` → `result.item`；`forge:conditions` → `conditions`，`forge:mod_loaded` / `forge:not` 条件保留；标签移到 `tags/items/`。

## 3. 禁用 / 简化功能与行为差异

- **SlashBlade（拔刀剑）深度软联动在 Forge 1.20.1 版禁用**：上游 `compat/slashblade/` 的 7 个类直接依赖 `SlashBlade: Resharped 2.2.3-1.21.1` 的 1.21.1 API（`mods.flammpfeil.slashblade.*` 的 capability/entity/slasharts），与 Forge 1.20.1 上可能的拔刀剑版本不兼容，且 1.20.1 API 无法仅靠改包名保证二进制一致。该可选联动未复制进 Forge 工程，`FireflySwordMod` 不再调用其初始化；三阶武器本体、逐帧动画、自家 VFX 实体、锁定/闪避、双剑招式与全息提示全部为独立实现，不依赖 SlashBlade。涉及该联动的两条配方仍按 `forge:mod_loaded(slashblade)` 条件控制：未安装拔刀剑时使用独立的 `firefly_sword_resonant_standalone` 配方。
- **YSM（Yes Steve Model）软兼容**：`CompatManager.isYsmLoaded()` 保留 `ModList` 检测，客户端对原版 `HumanoidModel`/`ItemInHandLayer` 的 Mixin 正常生效；YSM 在 1.20.1 上替换玩家渲染器时的具体表现未实机验证（上游代码已含 `RenderPlayerEvent` 被 YSM 取消时的说明）。
- **Iris/Oculus 泛光**：Mixin 与自定义 Named RenderType 已按 1.20.1 API 注册并在启动期通过，但在带光影的客户端中的实际 Pass-2 泛光效果未实机验证。
- **Gradle 版本属性**：`gradle.properties`/`mods.toml` 的展示文案为 Forge 1.20.1 移植版；其它未列出的物品数值、技能时序、VFX 参数均保持上游实现。

## 4. 已知风险（需真实进世界/整合包验证）

- 技能连段、弹道/实体生成与命中、SimpleChannel 往返、锁定与摄像机、第三人称动作等游戏内流程未逐项测试。
- 自定义 RenderType、OBJ 物品模型在真实世界中的朝向/透明度/泛光观感未测试；第一人称镜头外的手部动画依赖 Mixin，已通过启动期注入校验。
- 与「落幕曲」中其他 1.20.1 模组（尤其是 YSM、SlashBlade、Oculus/Iris、Sodium 类优化模组）的运行时交互未在完整整合包中验证。
- 本模组不宣称已完成上述实机兼容；请在正式整合包环境备份存档后先行验证。


---

## 最终总集成记录（根代理补充，2026-12-22）

- 本模组的 `src/main/resources/firefly_sword.mixins.json` 已在最终集成时显式加入 `"refmap": "firefly_sword.refmap.json"`（并保留 `compatibilityLevel: JAVA_17`）。原因：仅把 refmap 打进 JAR 不会被 Mixin 自动关联；开发端用 official names 时看似正常，但真实 Forge 安装版运行时使用 SRG 名，缺少 refmap 关联会报 `No refMap loaded` / `InvalidInjectionException`（Aris 的公共 `ArisPlayerFlightMixin` 首先暴露了该问题）。加入后最终安装版服务端加载通过。
- 最终源码重新执行 `gradlew.bat build --no-daemon` 通过；加入 `refmap` 字段后重新执行开发端 `runClient` 启动冒烟，全部已配置 Mixin 成功进入目标类，资源重载无模型缺失、到达标题界面阶段（未进入世界试玩）。
- 最终交付的 `[星愿]Forge1.20.1_1.5.0.jar` 已通过 Forge 官方 installer 安装的真实 1.20.1-47.4.0 专用服务端启动验证：Jar-in-Jar 载入 5 个内嵌子模组，六个模组全部初始化，`Done (2.422s)!`，无 Mixin/依赖错误。
