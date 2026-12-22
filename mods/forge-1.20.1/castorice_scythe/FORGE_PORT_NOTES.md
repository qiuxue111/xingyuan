# 遐蝶镰刀（Castorice Scythe）Forge 1.20.1 移植说明

- 模组 ID：`castorice_scythe`；版本：`2.11.7`
- 目标环境：**Minecraft 1.20.1 + Forge 47.4.0 + Java 17**，官方 Mojang mappings（`official 1.20.1`）
- 构建工具链：Gradle 8.9（`gradlew.bat`）、ForgeGradle `[6.0.24,6.2)`、MixinGradle 0.7.38、Mixin 0.8.5
- 基线：由 NeoForge 1.21.1 源码复制出的副本；主代理先做过一轮机械改写（Forge 包名、RegistryObject / DeferredRegister、ResourceLocation、1.20.1 VertexConsumer 链等），本说明记录其后为编译通过并适配 1.20.1 运行期所做的全部关键改动。
- 编写时间：2026-12-22 23:12（Asia/Shanghai）

## 1. 交付产物与构建结果

- 产物：`build/libs/castorice_scythe-forge-1.20.1-2.11.7.jar`
  - 大小：**7,007,987 字节**（约 6.68 MiB），共 127 个条目
  - SHA-256：`138AF88E4BA465B6F65270E3EE62743F906B10211F6CFF2E5FDFF9B5950BCCB6`
- 最终构建命令（在 `castorice_scythe` 目录下）：

```powershell
$env:JAVA_HOME='<本地工具目录>/jdk-17'; $env:Path="$env:JAVA_HOME\bin;$env:Path"
Set-Location -LiteralPath 'castorice_scythe'
cmd /c "gradlew.bat build --no-daemon --console=plain > <本地工具目录>/forge_build_castorice_scythe_agent.log 2>&1"
```

- 结果：`compileJava` 通过，`build`（`jar` → `reobfJar` → `addMixinsToJar` → `assemble` → `check`）**BUILD SUCCESSFUL**（最终一次 11s；从零编译首次通过 13s；`reobfJar` 正常执行）。仅有 11 条 warning，全部为 1.21 风格 API 在 1.20.1 的 deprecation/removal 警告（`FMLJavaModLoadingContext.get()`、`new ResourceLocation(String,String)`），不影响运行。
- JAR 内容核对（`System.IO.Compression` 实读最终 JAR）：
  - `META-INF/mods.toml`（`modId="castorice_scythe"`、`version="2.11.7"`、Forge `[47,)`、MC `[1.20.1,1.21)`）
  - `castorice_scythe.refmap.json`（4 个 Mixin 类、全部注入点均已映射到 SRG 名）
  - `castorice_scythe.mixins.json`（`compatibilityLevel: "JAVA_17"`，`client` 侧 4 个 Mixin）
  - `META-INF/MANIFEST.MF`：`MixinConfigs: castorice_scythe.mixins.json`
  - `pack.mcmeta`、`assets/castorice_scythe/`（icon、lang、3 套物品模型 + OBJ/MTL、pollux 龙 OBJ/MTL/骨架 bin、全部贴图）
  - `data/castorice_scythe/recipes/*.json`（3 个配方，1.20.1 的 `recipes/` 单数/复数规范）、`data/minecraft/tags/items/swords.json`（由主代理统一转换，未再改动资源）

## 2. 关键适配一览

### 2.1 网络：NeoForge CustomPacketPayload → Forge 1.20.1 SimpleChannel

- `network/ModNetworking.java` 重写为 `NetworkRegistry.newSimpleChannel(new ResourceLocation(MOD_ID,"main"), ...)` + `SimpleChannel`，协议版本 `"1"`；`register()` 内按序注册 5 条消息（ID 0..4）：
  1. `CastoriceLockOnPayload`（C2S，`int` → `writeVarInt`）
  2. `ButterflyStepPayload`（C2S，`float,float,boolean`）
  3. `ScytheSwingPayload`（C2S，`boolean,int` → `writeBoolean/writeVarInt`）
  4. `CastoriceUltPrimePayload`（C2S，`byte`）
  5. `NewbudSyncPayload`（S2C，`int×4 + boolean` → `writeVarInt×4 + writeBoolean`）
- 5 个 payload record 去掉 `CustomPacketPayload/StreamCodec/ByteBufCodecs`，改为 `encode(FriendlyByteBuf)`、`static decode(FriendlyByteBuf)`、`handle(payload, Supplier<NetworkEvent.Context>)`；handler 统一 `ctx.getSender()`（C2S；S2C 用于 `NewbudSyncPayload` 读取 HUD 数据，不取 sender）、`ctx.enqueueWork(...)`、`ctx.setPacketHandled(true)`。字段顺序 / 可变长编码与 1.21.1 版一致，未改协议语义。
- 发送侧：`PacketDistributor.sendToServer(msg)` → `ModNetworking.sendToServer(msg)`（`CastoriceClientControls` 5 处、`CastoriceSlashAnimator` 1 处）；`PacketDistributor.sendToPlayer(player, msg)` → `ModNetworking.sendToPlayer(player, msg)`（`CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), msg)`，`CastoriceCombatEngine` 1 处）。
- `CastoriceScytheMod` 不再注册 `RegisterPayloadHandlersEvent` 监听器，改为构造末尾直接调用 `ModNetworking.register()`。

### 2.2 `@Mod` 入口与事件总线

- 构造器改为 **无参**：`public CastoriceScytheMod()`，内部 `IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();`（Forge 47.4.0 不支持构造器参数注入，否则运行期 `NoSuchMethodException`）。
- 客户端事件拆分：
  - 新增 `client/CastoriceClientRegistrations.java`（`@EventBusSubscriber(bus = MOD, value = CLIENT)`）：`EntityRenderersEvent.RegisterRenderers`（6 个自定义实体渲染器）、`RegisterNamedRenderTypesEvent`、`RegisterItemDecorationsEvent`（3 阶镰刀）、`RegisterKeyMappingsEvent`（瞬步 / 终极键位）。
  - `client/CastoriceScytheClient.java` 改为 `bus = FORGE`，只保留游戏/渲染总线事件：`ClientPlayerNetworkEvent.LoggingIn/LoggingOut`、`RenderLivingEvent.Post`、`RenderLevelStageEvent`、`RenderGuiEvent.Post`、`ViewportEvent.ComputeCameraAngles`、`RenderTooltipEvent.GatherComponents/Color`。
- **Named RenderType 命名**：Forge 1.20.1 的 `RegisterNamedRenderTypesEvent.register(String,...)` 会自动拼上当前 mod 命名空间，因此把 `CastoriceScytheMod.id("item_emissive_body")` 改为裸名 `"item_emissive_body"` / `"item_emissive_blade"`；注册出的 key 仍是模型 JSON 中引用的 `castorice_scythe:item_emissive_body` / `castorice_scythe:item_emissive_blade`。block 层分别用 `RenderType.cutout()` / `RenderType.translucent()`（1.20.1 中为 chunk 类型），entity 层为模组自定义 `ITEM_EMISSIVE_BODY/BLADE`（`NEW_ENTITY`）。客户端实跑资源重载时未出现模型/render_type 报错，证明命名正确。

### 2.3 Tick / 渲染事件映射

| NeoForge 1.21.1 | Forge 1.20.1（本移植） |
|---|---|
| `ClientTickEvent.Post` | `TickEvent.ClientTickEvent`，仅 `phase == END` 执行 |
| `RenderFrameEvent.Pre` | `TickEvent.RenderTickEvent`，仅 `phase == START` 执行 |
| `ServerTickEvent.Post` | `TickEvent.ServerTickEvent`，仅 `phase == END` 执行 |
| `RenderGuiEvent.getPartialTick().getGameTimeDeltaPartialTick(true)` / `RenderLevelStageEvent` 同款 | 直接 `event.getPartialTick()`（1.20.1 已是 `float`）；涉及 `CastoriceChargeVfxRenderer` 2 处、`CastoriceDomainSkyEffect` 1 处 |

其余渲染事件（`RenderLivingEvent.Post#getPartialTick()`、`ViewportEvent.ComputeCameraAngles`、`RegisterItemDecorationsEvent` 等）在 1.20.1 签名一致，已按 Forge 1.20.1 编译校验。

### 2.4 战斗事件（`core/CastoriceCombatEngine`）

Forge 1.20.1 没有 NeoForge 1.21.1 的 `LivingIncomingDamageEvent` 与 `LivingDamageEvent.Post`，按 Forge 1.20.1 实际事件链（`LivingEntity.hurt` 顶部 → `LivingAttackEvent`；`actuallyHurt` 内护甲前 → `LivingHurtEvent`；护甲/附魔/吸收之后、扣血之前 → `LivingDamageEvent`）拆分：

| 原 NeoForge 1.21.1 逻辑 | Forge 1.20.1 适配 |
|---|---|
| `onLivingIncomingDamage`：玩家月茧/瞬步无敌帧 + `BYPASSES_INVULNERABILITY` 例外，`setCanceled(true)` | `onLivingAttack(LivingAttackEvent)`，保持同样判定与 `setCanceled(true)`（触发点在 `hurt` 顶部，早于护甲） |
| 同上：冥域内敌人受伤 +30%（`setAmount(amount * 1.30F)`） | `onLivingHurt(LivingHurtEvent)`，仅非 `ServerPlayer` 实体（与原逻辑一致：原代码玩家分支提前 return），护甲前乘 1.30；护甲/附魔减伤与输入伤害近似线性，最终数值与 1.21.1 基本等价 |
| `onLivingDamagePost`：玩家实际受伤 → 新蕊 +2..24（`getNewDamage()`） | `onLivingDamage(LivingDamageEvent)`，`getAmount()` 即护甲/附魔/吸收后的最终扣血量（Forge 该事件在扣血前触发、amount 已是最终值），按 `Math.round(amount * 2.5F)` 夹在 2..24；语义与原 `getNewDamage()` 基本一致 |
| `onLivingDeath` / `onLivingHeal` / `PlayerLoggedOutEvent` / `ServerStoppingEvent` | 1.20.1 同名事件，保持未改 |
| `onServerTick(ServerTickEvent.Post)` | `onServerTick(TickEvent.ServerTickEvent)` + END 判定 |

### 2.5 物品、属性与跨模组战力扫描

- `registry/ModItems`：删除 1.21.1 的 `.attributes(SwordItem.createAttributes(...))`（1.20.1 无此 API）；保留耐久/稀有度/防火。未 import 的 `Registries` 已补齐。
- `item/CastoriceScytheItem`：`SwordItem` 构造改为 `super(tier, 3, -2.4F, properties)`（仅作回退基准，实际伤害/攻速由事件注入）；`postHurtEnemy(...)` → Forge 1.20.1 的 `boolean hurtEnemy(ItemStack, LivingEntity, LivingEntity)`（保留 `super.hurtEnemy` 调用与 `onMeleeHit` 触发）。
- `item/CastoriceThanatosScytheItem`：补 `import net.minecraft.world.level.Level;`（`appendHoverText` 在 1.20.1 为 `(ItemStack, Level, List<Component>, TooltipFlag)`）。
- `CastoricePolluxScytheItem` 的 `getUseDuration(ItemStack)` / `onUseTick(Level, LivingEntity, ItemStack, int)` / `releaseUsing(ItemStack, Level, LivingEntity, int)` / `getUseAnimation(ItemStack)`、`use(...)` 均已是 1.20.1 签名，无需修改。
- `core/CastoricePowerScanner`：
  - 移除 `EquipmentSlotGroup`（1.21.1 专属）；`sample.forEachModifier(EquipmentSlot.MAINHAND, ...)` → `sample.getAttributeModifiers(EquipmentSlot.MAINHAND).forEach((attr, mod) -> ...)`；`attr.is(Attributes.ATTACK_DAMAGE)` → `attr == Attributes.ATTACK_DAMAGE`。
  - `onItemAttributeModifiers(ItemAttributeModifierEvent)`：改用 1.20.1 API —— 仅主手（`event.getSlotType() == EquipmentSlot.MAINHAND`）；`event.removeAttribute(ATTACK_DAMAGE)` + `addModifier(new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier", targetTotalAttack - 1.0, ADDITION))`，同时用 `removeAttribute/addModifier(ATTACK_SPEED)` 注入原三档攻速 **-2.4 / -2.2 / -2.0**（T1/T2/T3，来自原 `SwordItem.createAttributes`），达到与 1.21.1 `Item.Properties#attributes` 等价的实际伤害、攻速与提示条“在主手时”数值。`BASE_ATTACK_*_UUID` 为原版 1.20.1 主手修饰符 UUID（`Item.BASE_ATTACK_*_UUID` 在 1.20.1 为 protected，故本地声明）。
  - 扫描逻辑/排除命名空间/保底值（10/50/100）未改；客户端与服务端实跑均正确输出 `scanned 1255 external items | strongest=minecraft:netherite_axe (10 ATK) -> T1=10 | T2=50 | T3=100`。

### 2.6 渲染与 VertexConsumer

- `client/renderer/CastoriceBloomVertexConsumer.java` 按 Forge 1.20.1 拉取式 `VertexConsumer` 接口**重写**：`vertex(double,double,double)`、`color(int,int,int,int)`、`uv(float,float)`、`overlayCoords(int,int)`、`uv2(int,int)`、`normal(float,float,float)`、`endVertex()`、`defaultColor(...)`、`unsetDefaultColor()`；RGB/Alpha 缩放保持原逻辑（`reset(delegate, rgbScale, alphaScale)`）。**不再重写 `putBulkData`**：Forge 的默认 `putBulkData` 默认方法会经 `vertex/color/uv/overlayCoords/uv2/normal/endVertex` 回调本包装器，方块/烘焙四边面同样被缩放（与参考模组 firefly 的最终实现一致）。
- 渲染代码中机械改写留下的 `VertexMatrices.of(...)` / `VertexMatrices.normal(...)` 辅助调用保持不变（1.20.1 的 `vertex(Matrix4f, x,y,z)` / `normal(Matrix3f, x,y,z)` 重载可直接接受其返回值），已通过 1.20.1 编译。
- `CastoriceRenderTypes` 的 `RenderType.create(...)` 自建类型（VOID_TEAR_CORE / AMETHYST_GLASS / ADDITIVE_VOID / ADDITIVE_EDGE / GUI_ADDITIVE / GUI_ADDITIVE_GLOW / ITEM_EMISSIVE_* / ITEM_BLOOM_*）在 1.20.1 API 下编译通过并在客户端启动时完成类初始化 / 命名注册。

### 2.7 Mixin（4 个客户端 Mixin，全部保留）

- `castorice_scythe.mixins.json`：`compatibilityLevel` 已为主代理统一的 `JAVA_17`。实跑日志中 Mixin 0.8.5 会打印一条 DEBUG：“Compatibility level JAVA_17 ... higher than the maximum level supported by this version of mixin (JAVA_13)”，随后自动按可支持级别处理；本次已实跑确认无碍（4 个 Mixin 均成功 mixin）。若后续换用 Mixin 0.8.5 且想消除该 DEBUG，可降到 `JAVA_13`（不影响本模组功能），本次按要求未改。
- **`CastoriceItemRendererMixin`：`@ModifyArgs` → `@Redirect`（关键运行期修复）**
  - 背景：Forge 1.20.1 的 Mixin 0.8.5 在 ModLauncher 下，`@ModifyArgs` 生成的 `org.spongepowered.asm.synthetic.args.Args$1` 会抛 `NoClassDefFoundError`（参考模组 Firefly 客户端实跑已复现，发生在 `RenderType.<clinit>` 阶段）。本模组原第 ~151 行同样使用了 `@ModifyArgs`，必须替换。
  - 改法：对 `ItemRenderer#render(...)` 中 `INVOKE ItemRenderer.renderModelLists(BakedModel;ItemStack;IILcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V` 改为 `@Redirect`；handler 签名为
    `castoriceScythe$captureAndBrighten(ItemRenderer self, BakedModel subModel, ItemStack stack, int combinedLight, int combinedOverlay, PoseStack poseStack, VertexConsumer buffer)`（**实例方法调用点首参必须是目标实例 `ItemRenderer self`**，其余为原调用参数），函数体保持原语义：若为 `CastoriceScytheItem` 则把亮度改为 `LightTexture.FULL_BRIGHT`，并在 bloom 采集开启时记录 `subModel`，最后 `self.renderModelLists(subModel, stack, light, combinedOverlay, poseStack, buffer)`。
  - 其余 `@Inject`（`renderStatic` HEAD/RETURN、`render` HEAD/popPose BEFORE/RETURN）与 `@Shadow renderModelLists` 未改。
- 其余 3 个 Mixin 未改动，但已完成 1.20.1 目标核对：
  - `CastoriceHumanoidModelMixin`：`@Shadow` 7 个 `ModelPart` 字段；`@Inject` `setupAnim(LivingEntity;FFFFF)V`（HEAD/TAIL）与 `setupAttackAnimation`（HEAD，cancellable）—— refmap 已映射为 `m_6973_` / `m_7884_`。
  - `CastoriceItemInHandRendererMixin`：`@Shadow` `minecraft`、`entityRenderDispatcher`；`applyItemArmTransform` / `applyItemArmAttackTransform` / `renderArmWithItem` 及其中 `renderItem(...)` 调用点 —— refmap 已映射为 `m_109382_` / `m_109335_` / `m_109371_` / `m_269530_`。
  - `CastoriceLivingEntitySwingMixin`：`@Inject` `swing(InteractionHand;Z)V` HEAD —— refmap 映射为 `m_21011_`。
- 无 `com.llamalad7`（MixinExtras）导入；无需 MixinExtras。

### 2.8 其他小修

- `CastoriceScytheMod` 启动日志改为正确描述：`Initialized Castorice's Scythe v2.11.7 Forge 1.20.1 port (MC 1.20.1 Forge 47.4.0 | ...)`。
- 纯客户端类发送改用 `ModNetworking` 封装（见 2.1）；未改动任何游戏逻辑数值、技能时序、VFX 参数或资源文件。

## 3. 禁用 / 简化功能与行为差异

**没有整块功能被删除或禁用**：三阶武器（哀悼之镰 / 死龙·玻吕刻斯 / 遗世冥域）、`CastoriceCombatEngine` 的服务端战斗逻辑（新蕊、掌中月茧、冥蝶瞬步、冥域/死龙、终极技、连段/蓄力）、5 条网络同步、全部自定义 VFX 实体与渲染器、3D 镰刀模型与 GUI 装饰、4 个动作 Mixin 均保留。

仅有以下**实现层等价替换 / 细微行为差异**（不涉及玩法删减）：

1. **冥域易伤 +30%**：从 `LivingIncomingDamageEvent.setAmount` 改到 `LivingHurtEvent.setAmount`（都在护甲减伤前，乘算结果近似等价）；触发时机从 `hurt` 顶部稍后移到 `actuallyHurt` 内，对“被闪避/无敌/护盾格挡”的攻击不再处理（原逻辑在这种攻击上也只是改了随后会被丢弃的 amount，无可观察差异）。
2. **玩家无敌帧**（月茧 / 瞬步 Perfect Dodge）：改由 `LivingAttackEvent` 取消，触发早于 `isInvulnerableTo` 判断；保留 `BYPASSES_INVULNERABILITY` 例外与 Perfect Dodge 新蕊奖励逻辑。
3. **受伤回蕊**：改用 `LivingDamageEvent.getAmount()`（护甲/附魔/吸收后的最终扣血值，与 NeoForge `Post.getNewDamage()` 数值基本一致），不再在扣血完成后的事件阶段执行。
4. **属性注入**：1.20.1 无 `Item.Properties#attributes`，攻击伤害与攻速统一由 `ItemAttributeModifierEvent` 动态注入；`SwordItem` 构造的 `(3, -2.4F)` 仅是回退，最终以 `CastoricePowerScanner` 的扫描结果为准（未装其它武器模组时 T1=10 / T2=50 / T3=100，攻速 -2.4 / -2.2 / -2.0）。
5. **Iris HDR Bloom 采集**：`@ModifyArgs` → `@Redirect`，亮度强制满亮与子模型采集语义一致；仅替换注入器实现，未验证实际光影下画面。
6. 未引入任何新依赖（`mods.toml` 仅声明 forge + minecraft，`side="BOTH"`）。

## 4. 验证记录（真实执行，日志已存档）

> 说明：按主代理要求，游戏运行期测试只做了这一次短时冒烟（客户端 + 专用服务端），随后已结束并清理相关进程与 `run/` 目录；主代理将统一做集成实机测试。日志副本在 `smoke-test-logs/`。

### 4.1 编译 / 打包（已验证，可复现）

- `gradlew.bat compileJava --no-daemon --console=plain` → **BUILD SUCCESSFUL**（多次迭代后从 67 条错误降到 0；最终 `compileJava` 通过）。
- `gradlew.bat build --no-daemon --console=plain` → **BUILD SUCCESSFUL**，产出上文 JAR；JAR 内 `mods.toml`、`castorice_scythe.refmap.json`、`castorice_scythe.mixins.json`、`MANIFEST` 与全部 assets/data 已核对（见 §1）。

### 4.2 开发客户端冒烟（`gradlew runClient`，已跑至标题界面）

- 日志：`smoke-test-logs/client-gradle-debug.log`（完整 DEBUG）、`smoke-test-logs/client-latest.log.gz`（Minecraft latest.log）。
- 结果：
  - 4 个 Mixin **全部成功应用**：`Mixing CastoriceLivingEntitySwingMixin ... into net.minecraft.world.entity.LivingEntity`、`Mixing CastoriceItemRendererMixin ... into net.minecraft.client.renderer.entity.ItemRenderer`、`Mixing CastoriceItemInHandRendererMixin ... into net.minecraft.client.renderer.ItemInHandRenderer`、`Mixing CastoriceHumanoidModelMixin ... into net.minecraft.client.model.HumanoidModel`；无 `InvalidInjectionException` / `NoClassDefFoundError` / `InjectionError`。
  - mod 构造、物品/实体注册、CreativeTab 事件、网络频道构造、客户端 MOD 总线注册（实体渲染器、命名 RenderType、ItemDecorator、键位）全部执行；**资源重载无模型 / 贴图 / render_type 报错**，贴图图集正常创建，进入标题界面。
  - 跨模组扫描输出：`scanned 1255 external items | strongest=minecraft:netherite_axe (10 ATK) -> T1=10 (min 10) | T2=50 (min 50) | T3=100 (min 100)`。
  - 该次客户端日志里的 `Initialized ... v2.11.0 (MC 1.21.1 NeoForge ...)` 是修改启动日志文案之前运行的；其后仅改文案并重新构建，不影响行为。
  - 说明：客户端进程在标题界面停留约 20 秒后正常 `Stopping!` 退出（exit 0），期间未进入世界；仅验证了加载/初始化/注册/Mixin 应用与资源烘焙。

### 4.3 专用服务端冒烟（`gradlew runServer`，临时平原世界，端口 25577）

- 日志：`smoke-test-logs/server-latest.log`、`smoke-test-logs/server-gradle-debug.log`。
- 结果：
  - `Initialized Castorice's Scythe v2.11.7 Forge 1.20.1 port ...`、跨模组扫描正常；
  - `Loaded 7 recipes`、`Loaded 1271 advancements`，**无配方/数据包解析错误**；
  - `Done (2.186s)! For help, type "help"`：World 加载完成，`CastoricePowerScanner::onServerStarted` 再次扫描正常，服务端事件总线注册无异常；
  - 唯一 ERROR 为临时测试配置 `level-type=minecraft\:flat` 未给出 `generator-settings.layers` 导致的原版 `DedicatedServerProperties: No key layers in MapLike[{}]`，属测试用 `server.properties` 的配置提示，与模组无关（该临时 `run/` 已整体清理，未留入交付）。
  - 测试后结束服务端进程，`run/` 目录已删除，避免其 `server.properties`（端口/世界名）影响主代理后续集成测试。

### 4.4 未验证（主代理集成测试需覆盖）

- 进入世界后的实际战斗：普攻/连段、蓄力 RMB、终极键（鼠标侧键 5）、月茧死亡拦截、Perfect Dodge、冥域/死龙召唤与下潜爆炸、冥域易伤/回蕊数值。
- 自定义实体（`pollux_dragon`、`nether_butterfly`、`nether_rift`、`scythe_crescent`、`scythe_slash_vfx`、`void_cleft_slash`）的生成、追踪、`SynchedEntityData` 同步、存档读档与渲染；死龙 165 骨 LBS 渲染。
- 1P/3P 持镰姿态/挥砍动画与 `CastoriceItemInHandRendererMixin`、`CastoriceHumanoidModelMixin`、`CastoriceItemRendererMixin` 实际注入点在被调用时的行为（目前只验证了类加载时应用成功）。
- `@Redirect` 后的 Pass-2 Iris HDR Bloom 画面、`CastoriceBloomVertexConsumer` 实际缩放效果、`guiAdditiveGlow` / `ITEM_EMISSIVE_*` 在物品栏/手持/掉落物/展示框中的实际渲染。
- 客户端/服务端网络消息往返：C2S 4 条（锁定目标、冥蝶瞬步、挥砍 VFX、终极键）与 S2C `NewbudSyncPayload` HUD 同步；多人/专用服务端联机。
- 与其它模组共存（含 Firefly 同时安装时的互斥扫描）、Iris/Sodium/ImmediatelyFast 兼容性。
- 服务端用 `compileJava/build` 结果与 `runServer` 的 dev 类一致；但**未在最终安装版 JAR（reobf 后）上启动专用服务端**（`runServer` 使用 dev 类与 refmap 映射，`runClient` 同理）。主代理集成安装测试请以最终 JAR 再确认一次。

## 5. 风险与后续建议（按优先级）

1. **Mixin 注入点未在真实动作路径上触发**：`runClient` 只到标题界面。若进世界后出现注入异常，优先关注：
   - `CastoriceItemRendererMixin` 的 `@Redirect`（`ItemRenderer#render` 的 `renderModelLists` 调用点、`popPose` BEFORE 注入）与 `@Inject` `renderStatic`（只在 3P 手持/展示框触发）；
   - `CastoriceItemInHandRendererMixin` 的 `renderArmWithItem` 注入点（1P 手持时触发）与 `applyItemArmTransform`；
   - `CastoriceHumanoidModelMixin` 的 `setupAttackAnimation` HEAD 取消（挥砍时触发）。
   若有报错，可按 `smoke-test-logs/client-gradle-debug.log` 中 "Mixing ..." 后的注入日志定位；Refmap 已包含全部目标映射。
2. **`@Redirect` handler 首参**：必须是 `ItemRenderer self`（已按主代理确认的 Firefly 实跑规范修正；客户端实跑时该类已成功应用，未出现 "unexpected argument type" 错误）。
3. **事件语义**：见 §3 的 3 处差异，正常游玩预计无可感知差异，但建议集成测试时观察“受到伤害增加新蕊”的数值是否符合预期（现为最终扣血 ×2.5，2..24 夹取）。
4. **无 `@ModifyArgs` / 无 MixinExtras 残留**：已全目录 grep 确认（只剩 `@Redirect/@Inject/@Shadow`）。
5. **Deprecation 警告**：`new ResourceLocation(String,String)` 与 `FMLJavaModLoadingContext.get()` 在 1.20.1 Forge 可用；若后续清理可改 `ResourceLocation.fromNamespaceAndPath` 等（1.20.1 是否提供视 Forge 版本，本次未改以保持最小改动面）。
6. **Flat 世界测试配置的 `No key layers` 错误**与模组无关；正式测试用默认世界类型即可。

## 6. 本次改动文件清单（相对 `castorice_scythe/`）

- 重写：
  - `src/main/java/com/castoricescythe/network/ModNetworking.java`
  - `src/main/java/com/castoricescythe/network/ButterflyStepPayload.java`
  - `src/main/java/com/castoricescythe/network/CastoriceLockOnPayload.java`
  - `src/main/java/com/castoricescythe/network/CastoriceUltPrimePayload.java`
  - `src/main/java/com/castoricescythe/network/NewbudSyncPayload.java`
  - `src/main/java/com/castoricescythe/network/ScytheSwingPayload.java`
  - `src/main/java/com/castoricescythe/client/CastoriceScytheClient.java`
  - `src/main/java/com/castoricescythe/client/renderer/CastoriceBloomVertexConsumer.java`
  - `src/main/java/com/castoricescythe/registry/ModItems.java`
- 新增：
  - `src/main/java/com/castoricescythe/client/CastoriceClientRegistrations.java`
  - `FORGE_PORT_NOTES.md`（本文件）
  - `smoke-test-logs/`（冒烟测试日志副本：`client-gradle-debug.log`、`client-latest.log.gz`、`server-gradle-debug.log`、`server-latest.log`、`build.log`）
- 修改：
  - `src/main/java/com/castoricescythe/CastoriceScytheMod.java`（无参构造 + `FMLJavaModLoadingContext`、`ModNetworking.register()`、启动日志）
  - `src/main/java/com/castoricescythe/core/CastoriceCombatEngine.java`（网络发送 helper、`LivingAttackEvent/LivingHurtEvent/LivingDamageEvent`、`TickEvent.ServerTickEvent`）
  - `src/main/java/com/castoricescythe/core/CastoricePowerScanner.java`（Forge 1.20.1 属性扫描与 `ItemAttributeModifierEvent`）
  - `src/main/java/com/castoricescythe/item/CastoriceScytheItem.java`（`SwordItem` 构造、`hurtEnemy`）
  - `src/main/java/com/castoricescythe/item/CastoriceThanatosScytheItem.java`（补 `Level` import）
  - `src/main/java/com/castoricescythe/client/CastoriceClientControls.java`（发送改 `ModNetworking.sendToServer`）
  - `src/main/java/com/castoricescythe/client/CastoriceSlashAnimator.java`（发送改 `ModNetworking.sendToServer`）
  - `src/main/java/com/castoricescythe/client/renderer/CastoriceChargeVfxRenderer.java`（`getPartialTick()` 直接当 float）
  - `src/main/java/com/castoricescythe/client/renderer/CastoriceDomainSkyEffect.java`（同上）
  - `src/main/java/com/castoricescythe/client/mixin/CastoriceItemRendererMixin.java`（`@ModifyArgs` → `@Redirect`，handler 首参 `ItemRenderer self`）
- 未改动（由主代理统一处理）：`build.gradle`、`gradle.properties`、全部 `src/main/resources/**`（含 `castorice_scythe.mixins.json` 的 `JAVA_17`、`recipes/`、`tags/items/`、`mods.toml` 等）。
- 未触碰：`git_release/`、`交付/`、其它子模组、`tools/forge_port_scripts/`、根目录 README/CHANGELOG；未执行任何 git commit/push。


---

## 最终总集成记录（根代理补充，2026-12-22）

- 本模组的 `src/main/resources/castorice_scythe.mixins.json` 已在最终集成时显式加入 `"refmap": "castorice_scythe.refmap.json"`（并保留 `compatibilityLevel: JAVA_17`）。原因：仅把 refmap 打进 JAR 不会被 Mixin 自动关联；开发端用 official names 时看似正常，但真实 Forge 安装版运行时使用 SRG 名，缺少 refmap 关联会报 `No refMap loaded` / `InvalidInjectionException`（Aris 的公共 `ArisPlayerFlightMixin` 首先暴露了该问题）。加入后最终安装版服务端加载通过。
- 最终源码重新执行 `gradlew.bat build --no-daemon` 通过；加入 `refmap` 字段后重新执行开发端 `runClient` 启动冒烟，全部已配置 Mixin 成功进入目标类，资源重载无模型缺失、到达标题界面阶段（未进入世界试玩）。
- 最终交付的 `[星愿]Forge1.20.1_1.5.0.jar` 已通过 Forge 官方 installer 安装的真实 1.20.1-47.4.0 专用服务端启动验证：Jar-in-Jar 载入 5 个内嵌子模组，六个模组全部初始化，`Done (2.422s)!`，无 Mixin/依赖错误。
