# 昔涟之弓（Cyrene's Bow）Forge 1.20.1 移植说明

- 模组 ID：`cyrene_bow`；版本：`1.4.18`（`gradle.properties` 基线）
- 目标环境：**Minecraft 1.20.1 + Forge 47.4.0（二进制兼容 47.4.x）+ Java 17**，官方 Mojang mappings（`official 1.20.1`）
- 构建工具链：Gradle 8.9（`gradlew.bat`）、ForgeGradle `[6.0.24,6.2)`、MixinGradle 0.7.38、Mixin 0.8.5、Mixin AP `0.8.5:processor`
- 基线：由 `git_release/mods/neoforge-1.21.1/cyrene_bow/` 复制出的副本；主代理先做过一轮机械改写（Forge 包名、`RegistryObject`/`DeferredRegister`、`ResourceLocation`、1.20.1 `VertexConsumer` 链、`SynchedEntityData`、`data/` 路径与配方等），本说明记录其后为编译通过并适配 1.20.1 运行期所做的全部关键改动。
- 修改范围：仅本目录 `projects/xingyuan_forge_1201/cyrene_bow/` 内的副本文件；未改动 `git_release/`、`交付/`、其他子模组、`tools/` 共享脚本及根目录 README/CHANGELOG，未做 git commit/push。
- 编写时间：2026-12-22 23:16（Asia/Shanghai）

## 1. 交付产物与构建结果

- 产物：`build/libs/cyrene_bow-forge-1.20.1-1.4.18.jar`
  - 大小：**11,296,689 字节**（约 10.77 MiB），JAR 共 **147 个条目**（其中 55 个 `.class`）
  - SHA-256：`97B46F6A407D90BF879C09D185C393A3EF628ED8CEC7FA40F71668EDA6B9974E`
- 最终构建（从零 `clean` 后重建）：在 `cyrene_bow` 目录下执行

```powershell
$env:JAVA_HOME='<本地工具目录>/jdk-17'; $env:Path="$env:JAVA_HOME\bin;$env:Path"
Set-Location -LiteralPath 'cyrene_bow'
cmd /c "gradlew.bat clean --no-daemon --console=plain"
cmd /c "gradlew.bat build --no-daemon --console=plain > build\final-build-agent.log 2>&1"
```

- 结果：`compileJava` 通过；`build`（`compileJava` → `processResources` → `classes` → `jar` → `reobfJar` → `addMixinsToJar` → `assemble` → `check`）**BUILD SUCCESSFUL in 20s**，`reobfJar` 正常执行。
- 仅有 7 条 warning，全为 1.20.1 上仍可用的 1.21 风格 API 的 deprecation/removal 提示（`FMLJavaModLoadingContext.get()` 1 处、`new ResourceLocation(String,String)` 6 处），不影响编译与运行。日志见 `build/final-build-agent.log`。
- JAR 内容核对（实际解包最终 JAR）：
  - `META-INF/mods.toml`：`modId="cyrene_bow"`、`version="1.4.18"`、Forge `[47,)`、MC `[1.20.1,1.21)`
  - `META-INF/MANIFEST.MF`：`MixinConfigs: cyrene_bow.mixins.json`
  - `cyrene_bow.mixins.json`：`compatibilityLevel: "JAVA_17"`（主代理统一改），`client` 侧列出 `CyreneItemRendererMixin`、`CyreneLocalPlayerMixin`（与原 1.21.1 基线完全一致），`injectors.defaultRequire: 1`
  - `cyrene_bow.refmap.json`：4 个 Mixin 类的全部方法 / 调用点均已映射到 SRG 名（详见 §4）
  - `pack.mcmeta`（`pack_format: 15`，1.20.1 正确）
  - `assets/cyrene_bow/`：icon、`zh_cn`/`en_us` 语言、18 个物品模型 JSON、OBJ/MTL（弓身、翼、棱镜、弓弦、箭、天空穹顶 OBJ）、全部贴图（含 `.mcmeta`）
  - `data/cyrene_bow/recipes/*.json`（3 个配方）、`data/c/tags/items/tools/bow.json`、`data/minecraft/tags/items/bow_enchantable.json`（主代理统一转换的 1.20.1 `recipes/`、`tags/items/` 路径，未再改动资源；JSON 内容已核对为合法的 1.20.1 格式）

## 2. 关键适配一览

### 2.1 `@Mod` 入口与事件总线（运行期要点）

- `CyreneBowMod` 构造器改为**无参**：`public CyreneBowMod()` 内部 `IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();`。Forge 47.4.0 通过无参构造实例化 `@Mod` 类，不支持 `public CyreneBowMod(IEventBus)` 注入（否则运行期 `NoSuchMethodException`，已在专用服务器冒烟中验证无参构造可正常加载）。
- `ModItems.ITEMS`、`ModEntities.ENTITIES` 的 `DeferredRegister` 仍注册到 `modEventBus`；`BuildCreativeModeTabContentsEvent`、`FMLLoadCompleteEvent` 监听保留。
- 不再有 `RegisterPayloadHandlersEvent` 监听；构造末尾直接调用 `ModNetworking.register()`。
- `MinecraftForge.EVENT_BUS.register(CyrenePowerScanner.class)` 与 `CyreneCombatEngine.class` 保留（FORGE 总线）。

### 2.2 网络：NeoForge CustomPacketPayload → Forge 1.20.1 SimpleChannel

- `network/ModNetworking.java` 重写为 `NetworkRegistry.newSimpleChannel(new ResourceLocation(MOD_ID, "main"), ...)` + `SimpleChannel`，协议版本 `"1"`；`register()` 幂等，按序注册 5 条消息（ID 0..4）：

| ID | 方向 | Payload | 编码 |
|---|---|---|---|
| 0 | C2S | `CastDomainPayload` | `boolean` |
| 1 | C2S | `CyreneAimSyncPayload` | `double ×3` |
| 2 | C2S | `TriggerStreamPayload` | `boolean + 可选 origin 3×double + boolean + 可选 aim 3×double` |
| 3 | C2S | `CyreneUltPrimePayload` | `byte action + boolean hasTarget + 可选 3×double` |
| 4 | S2C | `RecollectionSyncPayload` | `varInt ×4 + boolean + varInt` |

- 5 个 payload record 去掉 `CustomPacketPayload`/`StreamCodec`/`ByteBufCodecs`，改为 `encode(FriendlyByteBuf)`、`static decode(FriendlyByteBuf)`、`handle(payload, Supplier<NetworkEvent.Context>)`。handler 统一 `ctx.getSender()` 取 `ServerPlayer`（仅 C2S）、`ctx.enqueueWork(...)` 回到主线程执行、`ctx.setPacketHandled(true)`；字段顺序 / 可变长编码与 1.21.1 版一致，协议语义未改。
- 发送侧：
  - `PacketDistributor.sendToServer(msg)` → `ModNetworking.sendToServer(msg)`（`CyreneBowClient` 7 处、`CyrenePrecisionBar` 1 处）
  - `PacketDistributor.sendToPlayer(player, msg)` → `ModNetworking.sendToPlayer(player, msg)`（`CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), msg)`，`CyreneCombatEngine.syncHud` 1 处）

### 2.3 客户端事件拆分（MOD bus / FORGE bus）

- 新增 `client/CyreneBowClientRegistrations.java`（`@Mod.EventBusSubscriber(modid = MOD_ID, bus = Bus.MOD, value = Dist.CLIENT)`），承载所有 MOD 总线注册事件：
  - `FMLClientSetupEvent`：`ItemProperties.register(...)` 注册三把弓的 `cyrene_bow:pulling` 拉弓谓词
  - `EntityRenderersEvent.RegisterRenderers`：5 个自定义实体渲染器（星光箭、乐土领域、无限新星、忆灵、炫彩流光）
  - `RegisterNamedRenderTypesEvent`：注册 `item_emissive_body` / `item_emissive_wings` / `item_soft_emissive_body` / `item_soft_emissive_wings` 四个具名 RenderType
  - `RegisterItemDecorationsEvent`：三把弓的 `CyreneItemDecorator`
  - `RegisterKeyMappingsEvent`：X（乐土领域）、鼠标侧键 5（终结技）两枚按键
- `client/CyreneBowClient.java` 改为 FORGE 总线订阅者（`@EventBusSubscriber(modid = MOD_ID, value = Dist.CLIENT)`，默认 FORGE bus），只保留游戏/渲染事件：`TickEvent.ClientTickEvent`、`InputEvent.MouseButton.Pre`、`InputEvent.Key`、`ComputeFovModifierEvent`、`RenderGuiEvent.Post`、`RenderLevelStageEvent`、`ClientPlayerNetworkEvent.LoggingIn/LoggingOut`、`RenderTooltipEvent.GatherComponents/Color`。
- **具名 RenderType 命名**：Forge 1.20.1 的 `RegisterNamedRenderTypesEvent.register(String, RenderType, RenderType)` 内部用 `new ResourceLocation(ModLoadingContext.getActiveNamespace(), name)` 拼命名空间（已用 `javap -c` 核对），因此传裸名 `"item_emissive_body"` 等，最终 key 仍为模型 JSON 引用的 `cyrene_bow:item_emissive_body` 等。
  - 同处已核对 Forge 的两个 `Preconditions`：第 2 个参数（chunk 层）必须为 `BLOCK` 格式且属于 chunk 层 → 传 `RenderType.cutout()` / `RenderType.translucent()`；第 3 个参数（entity 层）必须为 `NEW_ENTITY` 格式 → 模组自定义 4 个 RenderType 均为 `DefaultVertexFormat.NEW_ENTITY`。全部满足，注册不会抛 `IllegalArgumentException`。
- 事件映射：
  - `ClientTickEvent.Post` → `TickEvent.ClientTickEvent`，仅 `event.phase == TickEvent.Phase.END` 执行（原方法体不变）
  - `PlayerTickEvent.Post` → `TickEvent.PlayerTickEvent`，仅 `phase == END` 且 `event.player instanceof ServerPlayer`（原 `event.getEntity()` 在 1.20.1 为 `event.player` 字段）
  - `RenderLevelStageEvent.getPartialTick()` 在 1.20.1 直接是 `float` → `CyreneChargeLandingRenderer` 去掉 `.getGameTimeDeltaPartialTick(true)`
  - 1.20.1 `Timer` 没有 `getGameTimeDeltaPartialTick(boolean)` → 统一改用 `Minecraft.getFrameTime()`（`CyreneBowDrawRenderer` 2 处、`CyreneHumanoidModelMixin` 1 处、`CyreneItemInHandRendererMixin` 1 处）

### 2.4 物品与弓类行为

- `CyreneBowOriginItem`（以及继承它的 Elysium / Infinity 两阶）：
  - `getUseDuration(ItemStack)`（去掉 1.21 的 `LivingEntity` 参数）、`appendHoverText(ItemStack, Level, List<Component>, TooltipFlag)`（1.21 的 `TooltipContext` → 1.20.1 的 `Level`）、`use` / `onUseTick` / `releaseUsing` / `getUseAnimation` 均改为 1.20.1 签名。
  - 1.20.1 Forge 只有两参 `onEntitySwing(ItemStack, LivingEntity)`（无 `InteractionHand`）→ 改为两参。该钩子在 1.20.1 由 `LivingEntity.swing(hand)` 对**被挥动那只手**的 `ItemStack` 触发（已用 `javap -c` 核对 `LivingEntity.swing` 字节码），普通攻击恒为右手；与原实现“仅主手触发”的实际效果一致。Shift + 左键释放乐土领域 / 左键星弧逻辑保留不变。
  - **超级类由 `Item` 改为 `BowItem`**：1.20.1 的 `EnchantmentCategory.BOW.canEnchant` 以 `item instanceof BowItem` 判定（已用 `javap -c` 核对 `EnchantmentCategory$11`），1.21.1 的数据标签 `bow_enchantable` 在 1.20.1 不生效；改为 `extends BowItem` 后，力量 / 冲击 / 火矢 / 无限等原版弓附魔可正常附到三阶弓上。所有 `use` / `releaseUsing` / `onUseTick` / `getUseDuration` / `getUseAnimation` / `appendHoverText` / `onEntitySwing` 均仍由自身覆写，`BowItem` 自带的原版射箭路径不会被调用；`ProjectileWeaponItem.getEnchantmentValue()` 仍为 1，与原 `Item` 默认值相同。
- `registry/ModItems.java`：补齐 `import net.minecraft.core.registries.Registries;`；`DeferredRegister.create(Registries.ITEM, MOD_ID)` + `RegistryObject`；未改耐久/稀有度/防火（原 1.21.1 版未给弓设置 `.attributes(...)`，1.20.1 无需额外属性事件）。
- 箭与技能伤害继续走模组自身 `CyrenePowerScanner` + 自定义实体伤害，不依赖原版 `BowItem` 的箭伤害；因此即使附上力量/火矢等，**自定义星光箭/技能箭不会自动继承原版弓附魔的加成/点燃效果**（与原 1.21.1 行为一致，属于既有设计）。

### 2.5 服务端战斗事件与跨模组战力扫描

| 原 NeoForge 1.21.1 | Forge 1.20.1（本移植） |
|---|---|
| `onLivingDamagePost(LivingDamageEvent.Post)`，`event.getNewDamage()` | 1.20.1 没有 `LivingDamageEvent.Post`；改为 `onLivingDamage(LivingDamageEvent)`，`event.getAmount()`（Forge 该事件在护甲/附魔/吸收结算后、实际扣血前触发，amount 即最终扣血量，语义与原 `Post` 的 `getNewDamage()` 基本等价）。真实伤害递归由原有 `APPLYING_TRUE_DAMAGE` ThreadLocal 守卫拦截，不会自激。 |
| `onPlayerTick(PlayerTickEvent.Post)` | `onPlayerTick(TickEvent.PlayerTickEvent)` + `phase == END` + `event.player` |
| `target.getType().is(EntityTypeTags.UNDEAD)` | 1.20.1 无 `EntityTypeTags.UNDEAD`；改为 `target.getMobType() == MobType.UNDEAD`（1.20.1 `LivingEntity.getMobType()` 对亡灵生物返回 `MobType.UNDEAD`） |
| `ServerStoppingEvent` / `LivingDeathEvent` / `PlayerEvent.PlayerLoggedOutEvent` | 1.20.1 同名事件，保持不变（编译已校验） |
| `SoundEvents.XXX.value()`（1.21 `Holder`） | 1.20.1 直接为 `SoundEvent` → 去掉 `.value()`（`CyreneCombatEngine` 2 处、`InfinityNovaEntity` 2 处） |

- `core/CyrenePowerScanner`：1.21 `ItemStack.forEachModifier(EquipmentSlot, BiConsumer)` → 1.20.1 `sample.getAttributeModifiers(EquipmentSlot.MAINHAND).forEach((attr, mod) -> ...)`；`AttributeModifier.amount()/operation()` → `getAmount()/getOperation()`；`ADD_VALUE/ADD_MULTIPLIED_BASE/ADD_MULTIPLIED_TOTAL` → 1.20.1 的 `ADDITION/MULTIPLY_BASE/MULTIPLY_TOTAL`。扫描范围、排除名单（自身、`castorice_scythe`、`firefly_sword`、`modao_qianren`）与 15% / 55% / 100% 及下限 12 / 48 / 100 的数值公式未改。

### 2.6 实体

- 5 个实体（`StarlightArrowEntity`、`ElysiumDomainEntity`、`InfinityNovaEntity`、`MemSpiritEntity`、`IridescentStreamEntity`）的 `defineSynchedData(SynchedEntityData.Builder)` 已改为 1.20.1 的 `defineSynchedData()` + `this.entityData.define(...)`；`defineId` 静态声明保留。其余 `readAdditionalSaveData` / `addAdditionalSaveData` / `hurt` / `tick` / `getAddEntityPacket` 等 1.20.1 签名一致。
- `InfinityNovaEntity` 原本覆写 1.21 的 `onRemovedFromLevel()` 做“提前移除时清理临时光源 + 通知终结技结束”；1.20.1 `Entity` 没有该可覆写钩子，且 `setRemoved` 是 `final`：
  - 改为覆写 `remove(Entity.RemovalReason)`（1.20.1 `Entity.discard()` / `kill()` 都经由 `remove(...)`，已核对字节码），在 `super.remove(reason)` 且此前未移除时执行清理。
  - 抽出幂等的 `finishUltimateCleanup()`（新增瞬时字段 `ultimateCleanupDone`），超时路径 `tick()` 与提前移除路径共用，避免重复 `clearAllPlacedLights` / `onUltimateEnded`（重复调用会重复播“终结技就绪”音效与多发一次 HUD 同步）。
- 实体注册 `ModEntities`：`DeferredHolder` → `RegistryObject`，`EntityType.Builder` 链在 1.20.1 同名可用，未改字段/追踪范围。

### 2.7 渲染：VertexConsumer 与 Mixin

- `client/renderer/SoftEmissiveVertexConsumer` 按 1.20.1 pull 式 `VertexConsumer` 重写（`vertex(double,double,double)`/`color`/`uv`/`overlayCoords`/`uv2`/`normal`/`endVertex`/`defaultColor`/`unsetDefaultColor`，参考 `firefly_sword` 的 `FireflyBloomVertexConsumer` 模板）；Forge 1.20.1 的默认 `putBulkData` 会经由这些包装方法走，无需重写 `putBulkData`，RGB/alpha 缩放对烘焙四边形同样生效。保留原有 `reset(delegate, rgbScale)` 与 `reset(delegate, rgbScale, alphaScale)` 两个重载。
- 渲染/粒子代码中的 1.21 `addVertex(...)/setColor/setUv/setLight/setNormal` 已由主代理脚本改写为 1.20.1 链式 `vertex(Matrix4f, x,y,z).color(...).uv(...).overlayCoords(...).uv2(...).normal(...).endVertex()`，并新增 `client/renderer/VertexMatrices.java`（`Matrix4f` / `PoseStack.Pose` 归一化为 `pose.pose()`，供 `vertex(Matrix4f, ...)` 使用）。抽查 diff 确认每条顶点都以 `.endVertex()` 收尾，ARGB 颜色、UV、overlay、uv2、法线语义保持。
- `CyreneItemRendererMixin`：
  - `@ModifyArgs`（Mixin 0.8.5 在 ModLauncher 下会生成 `org.spongepowered.asm.synthetic.args.Args$1` 导致 `NoClassDefFoundError`）→ 改为同调用点的 **`@Redirect`**，handler 签名按 `@Redirect` 实例调用的要求带上目标实例首参：
    ```java
    private void cyreneBow$applyFullEmissive100(
            ItemRenderer self, BakedModel subModel, ItemStack stack, int combinedLight, int combinedOverlay,
            PoseStack poseStack, VertexConsumer buffer)
    ```
    内部对 `CyreneBowOriginItem` 强制 `LightTexture.FULL_BRIGHT`、在 bloom 捕获开启时记录 `subModel`，最后 `self.renderModelLists(subModel, stack, light, combinedOverlay, poseStack, buffer)`。与主代理实机修好的 `FireflyItemRendererMixin` 完全同构。
  - 其余 `@Inject` 保留：`renderStatic(...)` HEAD/RETURN（第三人称蓄力放大、实体栈维护）、`render(...)` HEAD/RETURN（bloom 捕获/清理）、`render(...)` 内 `PoseStack.popPose()` 前（Pass-2 Iris HDR 叠加 + 弓弦/搭箭渲染）。`@Shadow renderModelLists` 保留。
- `CyreneLocalPlayerMixin`：`@Redirect LocalPlayer.aiStep` 与 `canStartSprinting` 中的 `LocalPlayer.isUsingItem()`，取消蓄力时 0.2x 减速与禁疾跑。目标方法名与调用点已静态核对（见 §4）。
- **另外两个 Mixin 源文件**（`CyreneHumanoidModelMixin` 第三人称 6 骨弓手姿态、`CyreneItemInHandRendererMixin` 第一人称开弓位移）已随基线保留并完成 1.20.1 API 适配（`Timer` → `getFrameTime()`；`setupAnim` / `setupAttackAnimation` / `applyItemArmTransform` 等目标经 refmap 解析到 1.20.1 SRG 名）。**与原 1.21.1 基线一样，它们没有列在 `cyrene_bow.mixins.json` 的 `client` 数组中，因此不会在运行时加载**——这是继承自原版的既有状态，不是本次移植新增的禁用。若后续要启用，需把它们加入 mixins.json（不要改 `required`/`defaultRequire` 语义）并重新构建以让 AP 重新生成包含 `@Shadow` 字段映射的 refmap，且必须实机验证。

## 3. 功能保留 / 降级与语义差异

- **保留**：三阶弓（Origin / Elysium / Infinity）及其抽卡/蓄力/拉弓谓词、左键快速星弧与 Shift+左键乐土领域、Tier 3 终结技（侧键 5 蓄力→松开，客户端落点解析 + 服务端释放）、追忆（24/12）与 HUD 同步、精准蓄力条与 Tier 2/3 连发炫彩流光、星光箭 4 模式、忆灵、无限新星/60m 领域、临时 Lv15 光源场的放置与回收、跨模组战力扫描与 15%/55%/100% 缩放、全部 RenderType/OBJ 模型/粒子/贴图、Iris 反射 bloom 叠加（`CyreneIrisCompat` 无硬依赖）与鞋带/弓弦/搭箭渲染、3 个配方与 `c:tools/bow` 标签。
- **没有整体禁用或删除任何玩法模块**；本次未改任何数值、冷却、伤害公式或客户端输入逻辑（除 §2 所列 API 签名/事件映射外，逻辑体保持原样）。
- **语义近似（需留意）**：
  1. 领域真实伤害改为在 1.20.1 `LivingDamageEvent` 中触发（原 1.21.1 `LivingDamageEvent.Post` 在扣血之后）。若同一次命中在后续被其他模组取消/改写，触发时序可能略有差异；再次 `hurt` 触发的递归已被 ThreadLocal 守卫屏蔽。若原伤害直接把目标打死，外层 `actuallyHurt` 仍会继续完成扣血。
  2. `InfinityNovaEntity` 的提前移除清理改挂在 `remove(RemovalReason)`；**区块卸载 / 世界卸载**走的是 `EntityInLevelCallback` 的 `setRemoved`（`final`，无法覆写），不会触发该清理；但临时光源节点与 `placedLights` 已写入 NBT，读档后恢复并在溶解阶段继续回收，`ULT_*`/`ACTIVE_ULT_NOVA_ID` 等缓存也自带陈旧条目清理（`getUltimateTicksLeft` 对不存在/已移除实体会清除标记）。极端情况下（读档前临时光源方块残留）属于已知残余风险。
  3. `onEntitySwing` 丢失了 `InteractionHand` 参数；由于 1.20.1 是对“被挥动那只手的物品”回调，实际与原来的主手守卫等价（详见 §2.4）。
  4. 原版弓附魔在 1.20.1 现在可附到三阶弓上（`extends BowItem` 的效果），但自定义星光箭/技能不读取 `Power`/`Flame` 等附魔（沿用模组自身伤害计算）。
  5. `data/minecraft/tags/items/bow_enchantable.json` 与 `data/c/tags/items/tools/bow.json` 在 1.20.1 中仍会被数据包加载，但原版 1.20.1 不读取这两个标签（前者是 1.21 名称，后者是 NeoForge 的 `c:` 约定）；保留为兼容占位，无副作用。弓附魔可附性由 §2.4 的 `BowItem` 继承解决。
  6. 4 个具名 RenderType 的 chunk 层参数从 1.21 的单一类型拆分改为 1.20.1 的 (chunkType, entityType)：`cutout()`/`translucent()` 只作为注册校验与回退用，实际物品渲染仍按模型/实体层走模组自定义的 `ITEM_EMISSIVE_*` / `ITEM_SOFT_EMISSIVE_*`。若这些 RenderType 在无 Iris 的 Vanilla/Sodium 下表现与原版 1.21 有视觉差异，属于未实机验证项。

## 4. Mixin 静态核对（Mixin 0.8.5 / MC 1.20.1 映射字节码）

- `cyrene_bow.mixins.json`：`compatibilityLevel: "JAVA_17"`、`package: com.cyrenebow.client.mixin`、`required: true`、`defaultRequire: 1`；`client` 列表与原版一致，仅 `CyreneItemRendererMixin`、`CyreneLocalPlayerMixin`。
- `cyrene_bow.refmap.json`（最终 JAR 内）实际解析结果：

| Mixin 类 | 目标（官方名 → SRG） | 结论 |
|---|---|---|
| `CyreneItemRendererMixin` | `renderStatic(LivingEntity,ItemStack,ItemDisplayContext,Z,PoseStack,MultiBufferSource,Level,III)V` → `m_269491_` | 1.20.1 `ItemRenderer.renderStatic` 同描述符存在；HEAD/RETURN 注入点合法 |
| 同上 | `render(ItemStack,ItemDisplayContext,Z,PoseStack,MultiBufferSource,II,BakedModel)V` → `m_115143_` | 存在；HEAD/RETURN 合法 |
| 同上（`@Redirect` 目标） | `ItemRenderer.renderModelLists(BakedModel,ItemStack,II,PoseStack,VertexConsumer)V` → `m_115189_` | `javap -c` 确认 `ItemRenderer.render` 中存在该 `invokevirtual` 调用点（偏移 439）；handler 首参为 `ItemRenderer self`（与 `javap -p` 编译结果一致） |
| 同上（`@Inject` 目标） | `PoseStack.popPose()V` → `m_85849_` | `ItemRenderer.render` 中有两处 `popPose`（偏移 385 的指南针/时钟浮光路径、偏移 475 的收尾路径）；我们的 handler 以 `CYRENE_CAPTURE_BLOOM` 与物品类型为守卫，只在捕获到本模组弓子模型后于收尾处生效，浮光路径处直接返回 |
| 同上（`@Shadow`） | `renderModelLists(...)` | 1.20.1 `ItemRenderer` 存在同名同签名 public 方法 |
| `CyreneLocalPlayerMixin` | `aiStep()V` → `m_8107_`、`canStartSprinting()Z` → `m_264082_`、`LocalPlayer.isUsingItem()Z` → `m_6117_` | `javap -c -p` 确认 `aiStep`（偏移 165）与 `canStartSprinting`（偏移 22）均以常量池 `LocalPlayer.isUsingItem:()Z` 调用；`@Redirect` 目标 owner/name/desc 匹配 |
| （未启用）`CyreneHumanoidModelMixin` | `setupAnim(LivingEntity;FFFFF)V` → `m_6973_`、`setupAttackAnimation(LivingEntity;F)V` → `m_7884_` | 1.20.1 `HumanoidModel` 存在；类未列入 mixins.json，不加载 |
| （未启用）`CyreneItemInHandRendererMixin` | `applyItemArmTransform(PoseStack;HumanoidArm;F)V` → `m_109382_` | 1.20.1 `ItemInHandRenderer` 存在（private）；类未列入 mixins.json，不加载 |

- 运行时冒烟证据：客户端启动日志到达 `OpenAL initialized` → `Sound engine started` → 各 `TextureAtlas` 创建，全程无 `Mixin apply failed` / `InvalidInjectionException` / `NoClassDefFoundError` / `NoSuchMethodError` / crash report。`ItemRenderer` 在 `Minecraft` 构造器中即被 `new`（`javap -c` 确认），所以 `CyreneItemRendererMixin`（含改为 `@Redirect` 的 bloom 注入）在到达上述日志前已实际完成类加载与注入；若签名不匹配会在此阶段直接崩。**注意：此次客户端为早期冒烟，未进入世界、未到标题画面完整确认，之后按主代理统一安排终止，不算完整实机验证。**

## 5. 验证记录

1. **编译 / 构建（已通过）**
   - 迭代过程：初始日志约 49 条错误 → 重写网络/事件/物品/渲染消费者/Mixin 后逐轮 `compileJava`（中间一度 18 条 → 1 条 → 0 条）→ `build` 成功；最后执行 `clean` 后重新 `build` 仍 `BUILD SUCCESSFUL in 20s`。
   - 最终日志：`build/final-build-agent.log`（`BUILD SUCCESSFUL`，无 error）。
2. **JAR 结构核对（已通过）**
   - §1 列出的必需条目全部存在；`reobfJar` 已执行；`cyrene_bow.refmap.json` 已打入 JAR 且映射到 SRG（§4）。
3. **专用服务器冒烟（已通过，早于主代理的统一冻结令）**
   - 本目录曾以 `gradlew runServer` 启动一次 1.20.1 Forge 47.4.0 专用服务器（测试用 `run/` 已删除，日志归档于 `build/smoketest-runserver.log`）：
     - 模组构造：`Initialized Cyrene's Bow - Oath of Infinity (昔涟之弓 · 『∞』的誓约) Forge 1.20.1 port`
     - `ModNetworking.register()` 5 条消息注册、`ModItems`/`ModEntities` 注册均无异常
     - `Done (2.002s)! For help, type "help"`，无模组相关 ERROR/WARN，无 crash report
   - 说明：该次日志中的 `No key layers in MapLike[{}]` 是测试用 `run/server.properties` 写了不完整的 flat 设置导致的原版告警，与模组无关；`run/` 测试残留已清理。
4. **客户端冒烟（部分，按主代理要求提前终止）**
   - 曾启动一次 `runClient`（日志归档于 `build/smoketest-runclient.log`，共 64 行）：到达 `Sound engine started` 与 blocks/particles 等图集创建，无任何 Mixin/注册/模组异常；随后按主代理“释放内存、不要跑客户端”的指示核对了进程命令行并 `taskkill` 掉本模组的客户端及其 Gradle 包装进程（已确认无残留 cyrene 进程）。`run/` 测试残留已清理。
   - **未进入世界、未实际召唤实体、未渲染弓/技能、未触发网络包、未验证 HUD 与 Mixin 在实际游戏中的表现。**
5. **静态核对（已做）**
   - 1.20.1 映射 JAR 的 `javap -c -p`：`ItemRenderer.render/renderStatic/renderModelLists`、`LocalPlayer.aiStep/canStartSprinting/isUsingItem` 常量池、`LivingEntity.swing`、`EnchantmentCategory$11`(BOW)、`RegisterNamedRenderTypesEvent.register` 命名与前置条件、`Entity.setRemoved/remove`、`RenderSystem.getModelViewMatrix`（仍为视图矩阵，`mv = viewMatrix * pose` 的 Eye-Space 解析语义与 1.21 一致）。
   - 与原 1.21.1 源做逐文件 diff 审查（35 个文件变更，均为包名/API 映射/上述适配 + 原始资源与 4 个 Mixin 源文件的保留），未发现脚本误改逻辑或丢文件；原版 44 个 Java 源文件在副本中一一对应（另新增 `CyreneBowClientRegistrations`、`VertexMatrices` 两个 1.20.1 适配类）。

## 6. 未实机验证风险（重要）

1. **世界内行为未验证**：本次没有进入存档测试，以下均只经过编译/静态核对/启动阶段冒烟，不能视为已验收的实机功能：
   - 抽弓/蓄力条/精准判定、左键快速星弧与 Shift+左键领域、侧键 5 蓄力→松开终结技的客户端-服务端完整链路；C2S/S2C 5 条 SimpleChannel 消息的实际收发与 `ctx.enqueueWork` 线程切换；
   - 星光箭/炫彩流光/乐土领域/无限新星/忆灵 5 类实体的生成、追踪、伤害、击退、临时光源块放置与回收、区块卸载/重载清理；
   - `LivingDamageEvent` 内嵌真实伤害的数值/时序与 `APPLYING_TRUE_DAMAGE` 守卫、死亡与掉落链路。
2. **`CyreneLocalPlayerMixin` 未在进入世界后验证**：`LocalPlayer` 只有在加入世界时才加载；其两个 `@Redirect` 的目标方法与常量池调用点已在 1.20.1 字节码中核对存在，refmap 也映射成功，但 Mixin 实际应用结果与“蓄力不减速/可疾跑”手感只能实机确认。如进世界即崩在 `CyreneLocalPlayerMixin`，请优先检查 1.20.1 `aiStep`/`canStartSprinting` 是否被其他模组 Mixin 改写导致冲突。
3. **渲染与着色器未目视验证**：`RegisterNamedRenderTypesEvent` 命名与前置条件、模型 JSON 的 `render_type`、OBJ 加载（`forge:obj`/`forge:composite`/`forge:separate_transforms`）、`ITEM_EMISSIVE_*`/`ITEM_SOFT_EMISSIVE_*`/`ITEM_BLOOM_*`/`ADDITIVE_VFX` 等在 1.20.1 的观感，以及 Iris/Complementary 下 Pass-2 HDR bloom、无 Iris 时 Pass-1 自发光是否与 1.21.1 一致，均未目视确认；`@Redirect` bloom 捕获的 `subModel.getRenderTypes(stack, true)` 在 1.20.1 Forge 的复合模型上是否返回与原期望一致的子渲染类型，也需实机观察。
4. **`@Redirect` 运行期注入**：签名已按 Firefly 实机通过的格式修正（`ItemRenderer self` 首参），且客户端冒烟已实际加载 `ItemRenderer` 未报错；但该 Mixin 的 handler 在 `render()` 收尾的 `popPose` 前实际执行、加亮/Pass-2 路径是否正常，仍属未实机验证。
5. **未启用 Mixin**：`CyreneHumanoidModelMixin`（第三人称弓手动作）与 `CyreneItemInHandRendererMixin`（第一人称开弓姿态）沿用原版配置**不加载**，因此 1.20.1 上实际只有 `CyreneItemRendererMixin` 的第三人称蓄力放大、弓体自发光/布料式渲染与 `CyreneLocalPlayerMixin` 的移速修正生效；原版 1.21.1 也同样没有启用这两个类。若需要在 1.20.1 上补齐动作 Mixin，必须另行启用 + 重新构建 + 实机验证（见 §2.7）。
6. **实体移除钩子差异**：`InfinityNovaEntity` 的清理改挂 `remove(RemovalReason)`；区块/世界卸载节点下的“临时光源块清理”依赖 NBT 恢复与溶解回收，存在极短残留窗口（§3.2）。
7. **附魔**：改为 `extends BowItem` 后原版附魔台可对三阶弓附弓类附魔，但自定义箭不继承原版附魔效果；若整合包另有“弓类标签/附魔”数据驱动逻辑，可能仍按标签判断（`c:tools/bow` 不是 1.20.1 Forge 标准标签，如需兼容可另加 `forge:tools/bow` 等，但本次按“不改资源”要求未动）。
8. **环境相关**：Forge 47.4.0 上 Mixin 0.8.5 对 `@ModifyArgs` 的已知问题已通过 `@Redirect` 规避；其余 `@Redirect`/`@Inject` 与“投影/优化模组”的兼容性未测。
9. 本次未修改 `gradle.properties` 的版本号（沿用基线 `1.4.18`），也未改动 `build.gradle` 的依赖/任务配置。

## 7. 修改文件清单（相对 `cyrene_bow/src/main/java`）

- 入口：`com/cyrenebow/CyreneBowMod.java`（无参构造 + `FMLJavaModLoadingContext` + `ModNetworking.register()`）
- 网络：`network/ModNetworking.java`、`CastDomainPayload.java`、`CyreneAimSyncPayload.java`、`TriggerStreamPayload.java`、`CyreneUltPrimePayload.java`、`RecollectionSyncPayload.java`（全部重写为 SimpleChannel / FriendlyByteBuf）
- 客户端：`client/CyreneBowClient.java`（FORGE bus + 事件映射 + `ModNetworking`）、新增 `client/CyreneBowClientRegistrations.java`（MOD bus 注册）、`client/CyrenePrecisionBar.java`（发送侧 + VertexConsumer 链）
- 物品：`item/CyreneBowOriginItem.java`（1.20.1 签名、`extends BowItem`、两参 `onEntitySwing`）
- 核心：`core/CyreneCombatEngine.java`（事件/网络/声音/亡灵判定）、`core/CyrenePowerScanner.java`（属性扫描 API）
- 实体：`entity/InfinityNovaEntity.java`（移除清理钩子 + 幂等清理 + 声音）、其余 4 个实体仅 `defineSynchedData()` 改造（脚本）
- 注册：`registry/ModItems.java`（补 `Registries` 导入等）、`registry/ModEntities.java`（`RegistryObject`）
- 渲染器：`client/renderer/SoftEmissiveVertexConsumer.java`（重写为 1.20.1 API）、`CyreneBowDrawRenderer.java`（partial tick、`isSameItemSameTags`、顶点链）、`CyreneChargeLandingRenderer.java`（partial tick、顶点链）、`InfinityNovaRenderer.java`/`IridescentStreamRenderer.java`/`MemSpiritRenderer.java`/`ElysiumDomainRenderer.java`/`CyreneItemDecorator.java`/`CyreneInfinitySkyMesh.java`/`StarlightArrowRenderer.java`（顶点链 / `ResourceLocation` / 导入，脚本改写）、新增 `VertexMatrices.java`
- Mixin：`client/mixin/CyreneItemRendererMixin.java`（`@ModifyArgs` → `@Redirect`，含 `ItemRenderer self` 首参）、`CyreneHumanoidModelMixin.java` 与 `CyreneItemInHandRendererMixin.java`（partial tick 适配，未启用）、`CyreneLocalPlayerMixin.java`（无需改动，目标已核对）
- 混合：`client/CyreneVfxSettings.java`（`FMLPaths` 包名，脚本）
- 资源：未新增/删除；仅主代理统一转换的 `mixins.json`/`data/` 路径随副本保留（`compatibilityLevel` 已为 `JAVA_17`）

> 复现提示：本目录的 Gradle 构建只依赖 `gradlew.bat` 与 JDK 17；建议在内存充足时一次只跑一个 Gradle 命令。`build/smoketest-*.log` 为本次移植的启动冒烟留档，`run/` 测试目录已删除。


---

## 最终总集成记录（根代理补充，2026-12-22）

- 本模组的 `src/main/resources/cyrene_bow.mixins.json` 已在最终集成时显式加入 `"refmap": "cyrene_bow.refmap.json"`（并保留 `compatibilityLevel: JAVA_17`）。原因：仅把 refmap 打进 JAR 不会被 Mixin 自动关联；开发端用 official names 时看似正常，但真实 Forge 安装版运行时使用 SRG 名，缺少 refmap 关联会报 `No refMap loaded` / `InvalidInjectionException`（Aris 的公共 `ArisPlayerFlightMixin` 首先暴露了该问题）。加入后最终安装版服务端加载通过。
- 最终源码重新执行 `gradlew.bat build --no-daemon` 通过；加入 `refmap` 字段后重新执行开发端 `runClient` 启动冒烟，全部已配置 Mixin 成功进入目标类，资源重载无模型缺失、到达标题界面阶段（未进入世界试玩）。
- 最终交付的 `[星愿]Forge1.20.1_1.5.0.jar` 已通过 Forge 官方 installer 安装的真实 1.20.1-47.4.0 专用服务端启动验证：Jar-in-Jar 载入 5 个内嵌子模组，六个模组全部初始化，`Done (2.422s)!`，无 Mixin/依赖错误。
