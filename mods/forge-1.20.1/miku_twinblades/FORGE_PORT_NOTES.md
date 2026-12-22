# miku_twinblades Forge 1.20.1 移植说明（FORGE_PORT_NOTES）

> 本文件记录「初音未来·苍律短唐刀双刃」`miku_twinblades` 从 NeoForge 1.21.1 移植到 Forge 1.20.1 的改动、验证结果与未验证风险。
> 仅修改本项目副本目录 `projects/xingyuan_forge_1201/miku_twinblades/`；未触碰 `git_release/`、`交付/`、其他子模组、共享脚本或根目录 README/CHANGELOG；未做任何 git commit/push。

## 1. 版本与基线

| 项目 | 值 |
| --- | --- |
| 模组版本 | **1.0.3**（`gradle.properties: mod_version=1.0.3`） |
| 上游基线 | 原仓库 **v1.4.67**（NeoForge 1.21.1 源码，`git_release/mods/neoforge-1.21.1/miku_twinblades`，共 69 个 Java 文件） |
| 目标平台 | Minecraft **1.20.1** + Forge **47.4.0**（与「落幕曲」一致）+ Java **17** |
| Mappings | 官方 Mojang mappings（`mapping_channel=official`，`mapping_version=1.20.1`） |
| 构建工具 | ForgeGradle 6（`[6.0.24,6.2)`）+ MixinGradle 0.7.38 + Java toolchain 17 |
| 构建产物 | `build/libs/miku_twinblades-forge-1.20.1-1.0.3.jar`，**4,252,848 字节**，SHA-256 `45181494922907AFD895CDFED3D929DBDFA7C4099361446F540329C75F8EF1B8` |
| 源码规模 | 71 个 Java 文件 = 上游 69 个 + 新增 `client/MikuClientRegistrations.java`、`network/ClientPacketHandlers.java`、`client/renderer/VertexMatrices.java` − 删除 `registry/ModDataComponents.java` |

> 说明：副本在本次接手前已由主代理完成目录复制与第一轮机械改写（`common_rewrite.py` / `vertex_rewrite.py`：Forge 包名、`DeferredRegister`/`RegistryObject`、`ResourceLocation`、1.20.1 `VertexConsumer` 链式调用等），并已由主代理改好 `build.gradle`、`mixin` 配置与 `data/` 资源路径。本次工作是在该基础上清完剩余 100 条编译错误、补齐运行时事件/Mixin 适配并完成 `build` 验收。

## 2. 构建与产物验证

### 2.1 命令（PowerShell）

```powershell
$env:JAVA_HOME='<本地工具目录>/jdk-17'; $env:Path="$env:JAVA_HOME\bin;$env:Path"
Set-Location -LiteralPath 'miku_twinblades'
cmd /c "gradlew.bat clean build --no-daemon --console=plain > <本地工具目录>/forge_build_miku_twinblades_agent.log 2>&1"
```

- `gradlew.bat clean build --no-daemon --console=plain`：**BUILD SUCCESSFUL in 19s**（12 tasks executed）；之后清理未使用 import 后再次 `gradlew.bat build`：**BUILD SUCCESSFUL in 16s**。编译仅剩 7 条 deprecation/removal 警告（`new ResourceLocation(String,String)`、`FMLJavaModLoadingContext.get()`），无错误。
- `compileJava` 单独验证：**BUILD SUCCESSFUL in 14s**，0 error，Mixin 注解处理器正常生成 refmap。

### 2.2 产物清单（`build/libs/miku_twinblades-forge-1.20.1-1.0.3.jar`）

| 检查项 | 结果 |
| --- | --- |
| JAR 总条目 / class 条目 | 236 / 139 |
| `javazoom/jl/decoder/**`（内嵌 JLayer MP3 解码器） | ✅ 48 个条目（含 `Decoder.class`、`Bitstream.class` 等 43 个 class） |
| `miku_twinblades.refmap.json` | ✅（SRG 重映射后的 Mixin refmap，含 8 个 mixin 的全部注入点） |
| `miku_twinblades.mixins.json` | ✅（`"compatibilityLevel": "JAVA_17"`，8 个 client mixin） |
| `META-INF/mods.toml` | ✅（`modId="miku_twinblades"`，`version="1.0.3"`，`loaderVersion="[47,)"`，forge `[47,)`，minecraft `[1.20.1,1.21)`） |
| `META-INF/MANIFEST.MF` | ✅（`MixinConfigs: miku_twinblades.mixins.json`） |
| 资源 | ✅ `assets/miku_twinblades/**`（含 obj/mtl、模型 JSON、贴图、粒子、音效、语言文件）、`data/miku_twinblades/recipes/*.json`、`data/curios/tags/items/*.json`、`data/accessories/tags/items/*.json`、`pack.mcmeta` |

### 2.3 专用服务端启动冒烟（仅一次，已完成并结束进程）

> 在收到主代理「不要运行 runClient/runServer」提醒**之前**，已对本副本运行过一次 `gradlew.bat runServer --no-daemon --console=plain`（日志 `<本地工具目录>/forge_run_miku_server_01.log`）。收到提醒后立即终止该后台任务，并确认无 `miku_twinblades` 相关 Java 进程残留；之后未再启动任何游戏进程。

- 该次运行使用 **1.0.2** 源码（与最终 1.0.3 相比仅有 `gradle.properties` 的版本号与移除未使用 import 的差异，逻辑完全一致；1.0.3 是 `clean build` 重新编译的产物）。
- 结果：Forge 47.4.0 / Java 17 专用服务端正常启动，日志出现
  `Initialized Miku Twin Tang-Dao · 01 (初音未来·苍律短唐刀双刃) Forge 1.20.1 port`、
  `Preparing miku_twinblades.mixins.json (8)`（无 Mixin 错误）、
  `Done (2.489s)! For help, type "help"`；
  `miku_twinblades` 的 DeferredRegister（items/entities/particles/sounds/creative tab）与 SimpleChannel 12 个消息注册均成功，无启动异常/崩溃。
- **客户端未运行**（按主代理要求留待统一集成实机测试）；所有渲染、Mixin 注入、音频、HUD、模型加载均为静态审查 + 编译/资源校验，见 §7 风险。

## 3. 改动概要

### 3.1 模组入口 / 注册（`MikuTwinBladesMod.java`）

- 改为 **无参构造函数**：`IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();`（Forge 47.4.0 不支持 `@Mod` 构造器注入 `IEventBus`，否则启动报 `NoSuchMethodException`）。
- 保留 `ModItems` / `ModEntities` / `ModParticles` / `ModSounds` 的 `DeferredRegister.register(modEventBus)`；`ModCreativeTabs` 仍按 `!ModList.get().isLoaded("modao_qianren")` 条件注册（独立运行时注册自己的 `miku_twinblades:main` 标签页）。
- 移除 `ModDataComponents.DATA_COMPONENTS` 注册与对应类（见 §3.4）。
- `modEventBus.addListener(ModNetworking::onRegisterPayloads)` 替换为构造器内 `ModNetworking.register()`（Forge SimpleChannel 不再有 NeoForge 的 `RegisterPayloadHandlersEvent`）。
- 仍将 `MikuTwinCombatEngine`、`MikuAccessorySyncHandler` 的静态事件处理器注册到 `MinecraftForge.EVENT_BUS`（FORGE 总线）。

### 3.2 网络层：NeoForge `CustomPacketPayload` → Forge 1.20.1 `SimpleChannel`

- `network/ModNetworking.java` 重写：
  - `NetworkRegistry.newSimpleChannel(new ResourceLocation("miku_twinblades", "main"), () -> "1", "1"::equals, "1"::equals)`，通道名/协议版本保持 `main` / `1`。
  - `register()` 一次性注册 **12 个消息**（C2S 8 个 → S2C 4 个，id 0..11，见下表）。
  - 统一发送 Helper：`sendToServer(msg)`、`sendToPlayer(ServerPlayer, msg)`（`PacketDistributor.PLAYER`）、`sendToPlayersTrackingEntityAndSelf(Entity, msg)`（`PacketDistributor.TRACKING_ENTITY_AND_SELF`）、`sendToAllPlayers(msg)`。
- **12 个 payload 全部改写**为 `encode(FriendlyByteBuf)` / `static decode(FriendlyByteBuf)` / `static handle(msg, Supplier<NetworkEvent.Context>)`；字段名、顺序与线格式与上游 `StreamCodec` 一一对应（`VAR_INT`→`writeVarInt/readVarInt`，`FLOAT`→`writeFloat/readFloat`，`BOOL`→`writeBoolean/readBoolean`，`stringUtf8(48)`→`writeUtf(s,48)/readUtf(48)`，`DomainNoteSpawnPayload` 保持 `int,float,float,float,int,byte,byte,short` 原始布局）。
  - C2S handler：`ServerPlayer player = ctx.getSender(); ctx.enqueueWork(() -> { if (player != null) ... }); ctx.setPacketHandled(true);`
  - S2C handler：`ctx.enqueueWork(() -> ClientPacketHandlers.xxx(msg)); ctx.setPacketHandled(true);`
- 新增 `network/ClientPacketHandlers.java`：**客户端专用** S2C 分发器（转发到 `MikuTwinBladesClient.onTwinStateSynced` / `onSoundDomainStarted`、`MikuDomainNoteSwarm.spawn`、`MikuAccessoryClientState.applySync`），仅在实际收到 S2C 包时延迟加载，专用服务端不会触碰客户端类。
- 调用点替换（6 个文件）：`PacketDistributor.sendToServer/sendToPlayer/sendToPlayersTrackingEntityAndSelf` → `ModNetworking.*`：`client/MikuTwinBladesClient.java`、`entity/MikuSoundDomainEntity.java`、`accessory/MikuAccessorySyncHandler.java`、`core/MikuTwinCombatEngine.java`、`client/music/MikuMusicEngine.java`、`client/music/MikuKeyMappings.java`。

| id | Payload | 方向 | 字段（线序列） | 处理目标 |
| --- | --- | --- | --- | --- |
| 0 | `ThrowInputPayload` | C2S | boolean held | `MikuTwinCombatEngine.onThrowInput` |
| 1 | `MeleeSlashPayload` | C2S | boolean held | `MikuTwinCombatEngine.onMeleeSlashInput` |
| 2 | `ReleaseWaveBeamPayload` | C2S | （无） | `MikuTwinCombatEngine.onReleaseWaveBeam` |
| 3 | `CastSoundDomainPayload` | C2S | boolean hasLrc, varInt songDurationTicks | `MikuTwinCombatEngine.onCastSoundDomain` |
| 4 | `SyncSoundDomainPayload` | C2S | varInt remainingTicks, boolean hasLrc, boolean endNow | `MikuTwinCombatEngine.onSyncSoundDomain` |
| 5 | `LyricStrikePayload` | C2S | utf(48) lyricText, varInt revealTicks | `MikuTwinCombatEngine.onLyricStrike` |
| 6 | `MusicTempoSyncPayload` | C2S | float speedMultiplier, float effectiveBpm, float liveEnergy, boolean playing | `MikuTwinCombatEngine.onMusicTempoSync` |
| 7 | `ToggleWeaponFormPayload` | C2S | boolean preferAccessory | `MikuTwinCombatEngine.onToggleWeaponForm` |
| 8 | `TwinStateSyncPayload` | S2C | varInt playerId, rightPhase, leftPhase, rightSeq, leftSeq, weaponForm; float tempoSpeed | `MikuTwinBladesClient.onTwinStateSynced` |
| 9 | `SoundDomainCuePayload` | S2C | varInt domainEntityId, varInt durationTicks | `MikuTwinBladesClient.onSoundDomainStarted` |
| 10 | `DomainNoteSpawnPayload` | S2C | int domainId, float x,y,z, int targetEntityId, byte variant, byte colorIdx, short lifeTicks | `MikuDomainNoteSwarm.spawn` |
| 11 | `SyncAccessoryVisualPayload` | S2C | varInt playerId, boolean twinTailsActive, varInt tier, varInt weaponForm, boolean rightFloatAirborne, boolean leftFloatAirborne | `MikuAccessoryClientState.applySync` |

### 3.3 客户端事件 / 渲染注册（Forge 1.20.1 事件模型）

- **总线拆分**：`MikuTwinBladesClient`（FORGE 总线：输入、Tick、渲染阶段、Tooltip、PlaySound、登出）与新增 `client/MikuClientRegistrations`（**MOD 总线**，`@Mod.EventBusSubscriber(bus = MOD, value = Dist.CLIENT)`）：
  - 实体渲染器注册 `EntityRenderersEvent.RegisterRenderers`（5 个实体渲染器不变）。
  - 玩家模型层 `EntityRenderersEvent.AddLayers`：1.20.1 的 `getSkins()` 是 `Set<String>`、`getSkin(String)`，已改用 `for (String skin : event.getSkins())`；继续添加 `MikuTwinTailsLayer`。
  - 粒子 `RegisterParticleProvidersEvent.registerSpriteSet(MIKU_NOTE, MikuNoteParticle.Provider::new)`。
  - 额外模型 `ModelEvent.RegisterAdditional`：4 个模型（见 §3.6）。
  - 按键 `RegisterKeyMappingsEvent`（8 个按键不变，仍含 M 播放/切歌/倍频/打拍/开目录/N 拟态/Mouse5 领域）。
  - HUD 覆盖层 `RegisterGuiOverlaysEvent.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "music_rhythm_hud", ...)` 替代 NeoForge `RegisterGuiLayersEvent` + `VanillaGuiLayers.HOTBAR`（`client/music/MikuMusicHudOverlay.java`：`IGuiOverlay.render(ForgeGui, GuiGraphics, float partialTick, int width, int height)`）。
  - 物品装饰器 `RegisterItemDecorationsEvent`（3 把刀不变）。
- **Tick 事件**：
  - `ClientTickEvent.Post` → `TickEvent.ClientTickEvent`（仅 `Phase.END` 执行原逻辑：按键处理、音乐引擎 tick、双刃输入/蓄力/领域）。
  - `RenderFrameEvent.Pre` → `TickEvent.RenderTickEvent`（仅 `Phase.START` 同步暂停状态）。
  - `PlayerTickEvent.Post` → `TickEvent.PlayerTickEvent`（`Phase.END` 且 `event.player` 为 `ServerPlayer`；`MikuTwinCombatEngine` 与 `MikuAccessorySyncHandler` 各一处）。
- 其余 FORGE 事件保持：`InputEvent.InteractionKeyMappingTriggered`、`RenderLevelStageEvent`(AFTER_PARTICLES)、`RenderTooltipEvent.GatherComponents/Color`、`PlaySoundEvent`、`ClientPlayerNetworkEvent.LoggingOut`、`LivingEquipmentChangeEvent`、`PlayerEvent.*`。

### 3.4 物品 / 属性 / DataComponent

- `registry/ModItems.java`：去掉 1.21 的 `.attributes(ItemAttributeModifiers)`（1.20.1 无此 `Item.Properties` API 与 `ItemAttributeModifiers` 组件），保留 `stacksTo(1)`、`fireResistant()`、`rarity(...)`；补齐 `Registries` import。
- `item/MikuTwinBladesItem.java`：
  - 1.20.1 属性等价：重写 `getDefaultAttributeModifiers(EquipmentSlot)`，仅在 `MAINHAND` 追加 `Attributes.ATTACK_DAMAGE`（阶 1/2/3 = **8.0 / 14.0 / 19.0**，`ADDITION`，`BASE_ATTACK_DAMAGE_UUID`）与 `Attributes.ATTACK_SPEED`（**-1.2 / -1.0 / -0.8**，`BASE_ATTACK_SPEED_UUID`）；原 `createAttributes` 数值逻辑保留为 `attackDamageForTier` / `attackSpeedForTier`。
  - **DataComponent 替换**：原 `ModDataComponents.WEAPON_FORM`（`miku_twinblades:weapon_form`，持久化 + 网络同步）改为 `ItemStack` NBT：键 **`MikuWeaponForm`**（int，0=短唐刀，1=双大葱）。`getWeaponForm(stack)` 读 `stack.getTag().getInt(...)`（缺失默认 0），`setWeaponForm(stack, form)` 写 `stack.getOrCreateTag().putInt(...)`。`registry/ModDataComponents.java` 已删除（全模组仅此一处 data component）。
    - 同步性：物品 NBT 随原版背包/装备同步到客户端；此外 `SyncAccessoryVisualPayload` 仍显式同步 `weaponForm`，`TwinStateSyncPayload` 同步手持形态，保持原行为。
  - **头盔槽装备**：`Equipable#getEquipmentSlot()` 与 Forge `IForgeItem#getEquipmentSlot(ItemStack)` 均返回 `EquipmentSlot.HEAD`；移除上游 1.21 风格的 `canEquip(ItemStack, EquipmentSlot, LivingEntity)` 重写（1.20.1 Forge 签名为 `Entity`，且默认实现 `Mob.getEquipmentSlotForItem(stack) == armorType` 会经 `Equipable` 解析为 `HEAD`，故不再需要）。`use(...)` 仍返回 pass，避免右键误换装；`onLeftClickEntity` 2/3 阶仍返回 true 取消近战。
  - 其余（tooltip、`getName` 渐变、`canAttackBlock`、`appendHoverText`）保持。
- `MikuTwinBladesStage2Item` / `Stage3Item` 仅重写 `getTier()`，未改。

### 3.5 Mixin / MixinExtras

- `miku_twinblades.mixins.json`：`compatibilityLevel` 为 **`JAVA_17`**（主代理统一修改）；8 个 client mixin 全部保留、`defaultRequire: 1`；refmap 正常生成并由 `addMixinsToJar` 写入 JAR。
- **MixinExtras 移除**：`MikuItemInHandRendererMixin` 中唯一的 `@WrapWithCondition`（`com.llamalad7.mixinextras.injector.v2`）改写为标准 Mixin **`@Redirect`**，目标仍是 `renderArmWithItem` 内对 `ItemInHandRenderer.renderItem(LivingEntity, ItemStack, ItemDisplayContext, boolean, PoseStack, MultiBufferSource, int)` 的唯一调用；新 handler 先执行原「渲染第一人称手部模型 + 是否隐藏空中刀刃 + 反握姿态」逻辑，允许时再显式调用 `instance.renderItem(...)`，**语义等价，无功能移除**。Forge 1.20.1 无需引入 MixinExtras。
- 8 个 Mixin 与 1.20.1 目标核对（`javap` 核对方法签名，refmap 中已映射为 SRG）：
  - `MikuItemInHandRendererMixin`：`applyItemArmTransform` / `applyItemArmAttackTransform` / `renderHandsWithItems`(endBatch) / `renderArmWithItem`(Redirect) — 1.20.1 均存在且签名一致。
  - `MikuHumanoidModelMixin`：`setupAnim(LivingEntity;FFFFF)V`、`setupAttackAnimation(LivingEntity;F)V` — 一致。
  - `MikuItemInHandLayerMixin`：`ItemInHandLayer.render(...)`、`renderArmWithItem`、`ItemInHandRenderer.renderItem` — 一致。
  - `MikuItemRendererMixin`：`renderStatic(LivingEntity, ...)`（1.20.1 `ItemInHandRenderer.renderItem` 确实调用此重载）、`getModel`、`render(ItemStack,...,BakedModel)` + `popPose` 前注入 — 一致。
  - `MikuItemEntityRendererMixin`：`ItemEntityRenderer.render(ItemEntity,FF,...)`；`@Shadow @Final ItemRenderer itemRenderer` — 一致。
  - `MikuEntityRenderDispatcherMixin`：`render(Entity,DDDFF,...)` — 一致。
  - `MikuCustomHeadLayerMixin`：`CustomHeadLayer.render(PoseStack,...,LivingEntity,FFFFFF)` — 一致。
  - `MikuLivingEntitySwingMixin`：`LivingEntity.swing(InteractionHand;Z)` — 一致。

### 3.6 其它 1.20.1 API 适配

- **额外模型**：`ModelResourceLocation.standalone(ResourceLocation)`（1.21）不存在。`MikuTwinBladesClient` 的 4 个常量改为普通 `ResourceLocation`（`item/miku_tangdao_3d`、`item/miku_tangdao_blade_only`、`item/miku_leek_3d`、`item/miku_twin_leek`），`ModelEvent.RegisterAdditional.register(ResourceLocation)` 直接用其注册；`ModelManager.getModel(ResourceLocation)` 按相同 key 取回（已核对 1.20.1 `ModelBakery` 以注册的 `ResourceLocation` 作为 `topLevelModels`/`bakedRegistry` key）。`MikuBladeFlowRenderer` / `MikuBoomerangRenderer` / `MikuTwinTailsRenderer` / `MikuItemRendererMixin` 的 `getModel(...)` 调用均按 `ResourceLocation` 重载解析。
  - 模型 JSON 保持 `forge:composite` / `forge:obj` / `forge:separate_transforms`（`miku_tangdao_3d.json`、`miku_tangdao_blade_only.json`、`miku_twin_leek.json` 等），为 1.20.1 Forge 支持的 loader 语法。
- **法线变换**：`MikuBladeFlowRenderer` 的 `PoseStack.Pose#transformNormal(float,float,float,Vector3f)`（1.21）→ `outNorm.set(nx,ny,nz).mul(pose.normal())` 并归一化。
- **掉落物模型 seed**：`MikuGroundedDropRenderer` 的 `ItemEntityRenderer.getSeedForItemStack(stack)`（1.20.2+）→ `entity.getId()`，与 1.20.1 `ItemEntityRenderer.render` 实际传入 `getModel(..., entity.getId())` 的行为一致。
- **容器/菜单/配置界面**：经核对，本上游版本**没有** `MenuType`/`Screen`/`IConfigScreenFactory`/`RegisterShadersEvent`/`RegisterGuiLayersEvent` 以外的专有界面代码；HUD 仅 `MikuMusicHudOverlay`，已按 §3.3 适配。
- 第一轮机械改写已覆盖且本次验证无误的部分：`ResourceLocation` 构造、`DeferredRegister`/`RegistryObject`、粒子与音效注册、`VertexConsumer` 1.20.1 链（`.vertex(Matrix4f,...)`/`VertexMatrices.of(mat)`）、`PoseStack`/`RenderType`/`RenderStateShard` 常量、实体 `SynchedEntityData` 定义与保存、`Player.attack`→`onLeftClickEntity`、`LivingEntity` 伤害/击退等。
- 删除/清理：`registry/ModDataComponents.java`；`MikuTwinBladesClient`、`MikuMusicHudOverlay`、`MikuTwinBladesItem` 中因此或迁移后不再使用的 import（不改变逻辑）。
- 新增 `client/renderer/VertexMatrices.java`（主代理第一轮加入的辅助类，提供 1.20.1 `VertexConsumer.vertex(Matrix4f,...)` 适配）。

## 4. 附件 / Capability 实现说明（重要更正）

> 任务简报中提到「`registry/ModAttachments.java` 使用 NeoForge `AttachmentType`、约 20 多处 `player.getData(ModAttachments.ACCESSORY_INVENTORY)`、`MikuAccessoryInventory` / `MikuAccessorySyncHandler` / `MikuAccessoryMenu` / `MikuAccessoryClientState`」。
> 实际核对上游 v1.4.67（`git_release/mods/neoforge-1.21.1/miku_twinblades`，69 个 Java 文件）与副本后确认：**该版本模组源码中不存在 `AttachmentType`、`ModAttachments`、`MikuAccessoryInventory`、`MikuAccessoryMenu`、`getData(...)`/`setData(...)` 或任何 Forge Capability 用法**；`registry/` 下只有 `ModCreativeTabs`、`ModDataComponents`、`ModEntities`、`ModItems`、`ModParticles`、`ModSounds` 六个类。主代理所述应为其他/更新版本的 miku 设计；本副本源文件清单与上游逐文件一致（仅删除 `ModDataComponents`、新增 2 个适配类）。

本版本实际的「饰品」机制是 **物品即饰品**，不需要 Capability/NBT 持久化容器：

1. `accessory/MikuEquippedSlotResolver.java`（未改动逻辑）：
   - ① 原版**头盔槽** `player.getItemBySlot(EquipmentSlot.HEAD)`（主武器实现 `Equipable` + Forge `getEquipmentSlot` 返回 `HEAD`，可放入头盔槽，也支持 shift-click 等原版装备逻辑）；
   - ② **Curios**（`top.theillusivec4.curios.api.*`）通过 `Class.forName` + 反射读取 `getCuriosInventory`→`findCurios` / `getCurios`；
   - ③ **Accessories**（`io.wispforest.accessories.api.AccessoriesCapability`）通过反射读取 `containers`。
   - 反射部分全部由 `ModList.get().isLoaded(...)` 保护且 `try/catch (Throwable)` 兜底；未安装或 API 不匹配时**安全降级为仅原版头盔槽**，不会崩溃。
2. 服务端 `accessory/MikuAccessorySyncHandler.java`：监听装备变更/玩家 Tick，自动锁定附近敌对怪物并从头顶发射浮游飞刀；通过 `SyncAccessoryVisualPayload`（S2C）广播 `active/tier/weaponForm/左右浮游刀是否在空中`；客户端 `client/accessory/MikuAccessoryClientState` 缓存渲染用状态；`MikuTwinTailsLayer` / `MikuEntityRenderDispatcherMixin` 渲染双马尾与浮游双刃/双葱。
3. 因此**本次没有新增 Capability/Provider、没有 `AttachCapabilitiesEvent`、没有 `PlayerEvent.Clone` 数据拷贝、没有 `ModAttachments` 注册需要移除**；也不存在需要降级的「自动扩展饰品栏/自定义饰品界面」（本版本无菜单/界面类）。
4. 唯一从 1.21 组件迁走的状态是武器形态：`ModDataComponents.WEAPON_FORM` → `ItemStack` NBT `MikuWeaponForm`（详见 §3.4），并保留原网络同步（`SyncAccessoryVisualPayload.weaponForm`、`TwinStateSyncPayload.weaponForm`）与 `ItemRendererMixin.getModel` 的拟态模型切换。

## 5. 降级 / 禁用功能清单

**核心功能全部保留，无删除、无禁用、无「安全移除的注入」：**

- 三阶短唐刀（8/14/19 攻击、-1.2/-1.0/-0.8 攻速；1 阶近战+回旋飞刀；2/3 阶左键自动追敌回旋飞刀、右键蓄力音波光束、3 阶音之领域/歌词流星）——全部逻辑保留。
- 双大葱拟态（N 键 / 饰品切换）、3D 唐刀/大葱模型与流光、双马尾+浮游双刃/双葱、第一/第三人称反握与投掷动画、地面掉落 3D 展示、HUD 节奏卡片、MP3/OGG/WAV 解码与节拍分析、LRC 歌词获取、音之领域与歌词流星——全部保留。
- 12 个网络包全部保留且线格式不变；4 个音效、1 个粒子、5 个实体、3 个物品、8 个按键全部保留。
- 8 个 Mixin 全部保留；`@WrapWithCondition` 以 `@Redirect` 等价替代，未移除任何注入或视觉效果。

**保留但属于「软兼容 / 未在 1.20.1 实机验证」的项（不阻塞核心玩法，失败时自动回退或仅影响第三方模组联动）：**

| 项 | 状态 / 说明 |
| --- | --- |
| Curios 反射联动（`MikuEquippedSlotResolver` ①） | 代码按 NeoForge 1.21.1 的 Curios API 类名/方法名编写，**未针对 1.20.1 Curios 版本验证**；若 1.20.1 Curios 方法签名不同，`initCuriosIfNeeded()` 捕获异常后禁用该路径，功能回退为原版头盔槽。建议在装有 1.20.1 Curios 的实例实测。 |
| Accessories 反射联动（`MikuEquippedSlotResolver` ②） | 同上；Accessories 1.20.1 的 `AccessoriesCapability.get/containers` 签名未验证；失败自动回退头盔槽。 |
| YSM（Yes Steve Model）软兼容 | `MikuItemRendererMixin` / `MikuEntityRenderDispatcherMixin` 保留了 YSM 分支（`wasVanillaHumanoidPosedRecently` 等），1.20.1 下未装 YSM 时正常走原版路径；装 YSM 1.20.1 时的行为未验证。 |
| Iris/光影兼容（`MikuIrisCompat`、`FROSTED_GLOW`/`RENDERTYPE_EYES_SHADER` 等） | 渲染类型全部用 1.20.1 存在的 `RenderStateShard` 常量；未在 Iris/Oculus 实测。 |
| 在线 LRC 获取（LRCLIB）与 ffmpeg 转码分支 | 逻辑未改，依赖外部网络/本机 ffmpeg；无网络时自动回退到本地 `.lrc` 或 DSP 人声起点检测。 |
| 音频输出 | `MikuMusicEngine`/`MikuAudioDecoder` 的 OpenAL/JDK Sound 输出与 MP3 解码（内嵌 JLayer）代码未改；专用服务端不会走到，客户端未实机验证。 |
| `miku_twinblades:main` 独立创造标签页 | 保留 `!ModList.get().isLoaded("modao_qianren")` 条件；独立运行时注册，集成进主合集时自动让位给统一 Arsenal 标签页（与原设计一致）。 |

## 6. 上游主要文件对照（本次修改文件）

- 网络：`network/*.java`（13 个文件：`ModNetworking` + 12 payload）、新增 `network/ClientPacketHandlers.java`。
- 主类/注册：`MikuTwinBladesMod.java`、`registry/ModItems.java`、删除 `registry/ModDataComponents.java`。
- 物品：`item/MikuTwinBladesItem.java`。
- 客户端入口/事件：`client/MikuTwinBladesClient.java`、新增 `client/MikuClientRegistrations.java`、`client/music/MikuMusicHudOverlay.java`、`client/music/MikuKeyMappings.java`、`client/music/MikuMusicEngine.java`。
- 战斗/饰品/实体：`core/MikuTwinCombatEngine.java`、`accessory/MikuAccessorySyncHandler.java`、`entity/MikuSoundDomainEntity.java`（其余实体与客户端渲染器由第一轮机械改写完成，本次仅静态核对）。
- Mixin / 渲染：`client/mixin/MikuItemInHandRendererMixin.java`、`client/renderer/MikuBladeFlowRenderer.java`、`client/renderer/MikuGroundedDropRenderer.java`（另有 `client/renderer/VertexMatrices.java` 为主代理第一轮新增）。
- 构建/元数据：`gradle.properties`（`mod_version=1.0.3`）、`build.gradle`（主代理已改 ForgeGradle 6 + MixinGradle + `embedMp3`，本次未改、已确认 JLayer 保留）、`miku_twinblades.mixins.json`（主代理已改 `JAVA_17`）。
- 临时脚本（仅本目录内，可删）：`port_tools/analyze_log.py`（编译日志归类）、`port_tools/gen_payloads.py`（12 个 SimpleChannel payload 生成器，留作复现参考）、`FORGE_PORT_NOTES.md`（本文件）。

## 7. 未实机验证风险（供主代理集成测试）

编译 + 构建 + 资源清单 + 一次专用服务端启动已验证；**完整客户端与游戏内玩法未经本次实机验证**，以下为静态审查后仍存在的风险点，建议主代理客户端冒烟时逐项确认：

1. **客户端 Mixin 注入**（最高优先）：8 个 mixin 在客户端首次加载目标类时由 refmap 重映射；虽然已逐一对 `javap` 1.20.1 目标签名并成功生成 refmap，但 `@Redirect`（`MikuItemInHandRendererMixin`）为本次唯一改写注入，需在进入世界后确认无 `InjectionError`/`InvalidInjectionException` 且第一人称手部与刀模型显示正常。请重点查看 `logs/latest.log` 中 `miku_twinblades.mixins.json` 相关报错。
2. **模型加载**：4 个额外模型改为普通 `ResourceLocation` 注册（`ModelEvent.RegisterAdditional`）；需确认客户端模型烘焙无 `Unable to load model` / missing model 紫色方块，特别是 `forge:composite`+`forge:obj` 的 `miku_tangdao_3d`、`miku_tangdao_blade_only`，以及 `getModel` 对 `LEEK_ITEM_MODEL` 的替换是否生效（N 键切双大葱后 GUI/手持/掉落是否显示大葱）。
3. **武器形态 NBT**：`MikuWeaponForm` 在切换后需确认：客户端手持/模型立即切换、重新登录/掉落后保留、`/give` 新物品默认唐刀；`getDefaultAttributeModifiers` 是否在 1.20.1 正确加成（可看物品栏攻击数值或测试伤害 8/14/19 + 玩家基础 1）。
4. **网络往返**：C2S 8 包（左键近战/投掷、右键蓄力释放、领域施放、歌词、音乐节拍、拟态切换）与 S2C 4 包（双手状态、领域 cue、音符生成、饰品视觉）需实际多人/单人联机测试；字段顺序已按原 `StreamCodec` 对齐，若出现解码错位请以 §3.2 表为准。
5. **音之领域与音频**：3 阶领域触发（Mouse5 长按 ≥0.5s 释放 / 或原组合键逻辑）、MP3 解码（JLayer 内嵌）、LRC 同步、歌词流星、HUD 卡片（`RegisterGuiOverlaysEvent` 注册到 HOTBAR 上方）需实机确认；无 `.mp3` 资源时仅使用用户放入 `config/miku_twinblades/music/` 的曲目（本 JAR 未内置音乐，只有 4 个短音效）。
6. **第三人称/双马尾/浮游飞刀**：`MikuHumanoidModelMixin`（6 骨骼反握/投掷姿态）、`MikuItemInHandLayerMixin`（自动副手镜像刀）、`MikuEntityRenderDispatcherMixin`（YSM 兜底双马尾）与 `MikuAccessorySyncHandler` 自动锁定发射，需实机确认无穿模/错位与无 NPE。
7. **可选模组联动**：Curios/Accessories/YSM/Iris 的 1.20.1 版本兼容性见 §5；不装时核心玩法应正常（头盔槽 + 原版渲染）。
8. **服务端**：仅用 1.0.2 代码做过一次启动冒烟；1.0.3 的 clean build 产物与之逻辑一致但未再跑服务端。Dedicated server 下 `MikuClientRegistrations`（`Dist.CLIENT`）与 `ClientPacketHandlers` 的类加载隔离已按 Forge 规范处理，预期安全，但仍建议主代理集成时顺带 `runServer` 确认一次。

## 8. 结论

- **编译**：`gradlew.bat compileJava --no-daemon --console=plain` → **BUILD SUCCESSFUL**（0 error）。
- **构建**：`gradlew.bat clean build --no-daemon --console=plain` → **BUILD SUCCESSFUL**；产物 `build/libs/miku_twinblades-forge-1.20.1-1.0.3.jar`（4,252,848 字节），已核验内嵌 `javazoom/jl/decoder/**`、`miku_twinblades.refmap.json`、`miku_twinblades.mixins.json`、`META-INF/mods.toml`（version 1.0.3）。
- **功能**：无删除/禁用；三阶双刃、双葱拟态、自动追敌回旋飞刀、音之领域、MP3 节拍、HUD、饰品(头盔槽/反射软兼容)、网络同步与全部 Mixin 均保留。不存在 AttachmentType/Capability 迁移（上游本版本无该机制）。
- **基线**：模组版本 **1.0.3**，基于上游 **v1.4.67**；目标 MC 1.20.1 / Forge 47.4.0 / Java 17。


---

## 最终总集成记录（根代理补充，2026-12-22）

- 本模组的 `src/main/resources/miku_twinblades.mixins.json` 已在最终集成时显式加入 `"refmap": "miku_twinblades.refmap.json"`（并保留 `compatibilityLevel: JAVA_17`）。原因：仅把 refmap 打进 JAR 不会被 Mixin 自动关联；开发端用 official names 时看似正常，但真实 Forge 安装版运行时使用 SRG 名，缺少 refmap 关联会报 `No refMap loaded` / `InvalidInjectionException`（Aris 的公共 `ArisPlayerFlightMixin` 首先暴露了该问题）。加入后最终安装版服务端加载通过。
- 最终源码重新执行 `gradlew.bat build --no-daemon` 通过；加入 `refmap` 字段后重新执行开发端 `runClient` 启动冒烟，全部已配置 Mixin 成功进入目标类，资源重载无模型缺失、到达标题界面阶段（未进入世界试玩）。
- 最终交付的 `[星愿]Forge1.20.1_1.5.0.jar` 已通过 Forge 官方 installer 安装的真实 1.20.1-47.4.0 专用服务端启动验证：Jar-in-Jar 载入 5 个内嵌子模组，六个模组全部初始化，`Done (2.422s)!`，无 Mixin/依赖错误。
