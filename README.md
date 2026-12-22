# 星愿 (Xingyuan) · Minecraft 武器合集 & 临战爱丽丝武装 · 源码、资产与制作流程仓库

面向 **Minecraft 1.21.1 (NeoForge 21.1.x)** 的高精 3D OBJ 武器与机甲武装模组源码、程序化建模/转换脚本及跨版本移植文档（附一份 **Fabric 26.4.1** 流萤光剑方块版源码作为高版本 API 对照，以及 **Forge 1.20.1** 六合一移植分支作为低版本对照）。

> **透明与合规声明**：本仓库**不包含**任何 AI 生成参考图、网上下载的原始 `.blend` / `.pmx` 模型或原始游戏解包贴图。仓库内包含的**死龙·玻吕刻斯**与**临战爱丽丝武装**转换后 OBJ 资产属于基于社区模型的三次创作，详见 [CREDITS.md](CREDITS.md)。

---

## Forge 1.20.1 移植首版（v1.5.0）

供 **Minecraft 1.20.1 + Forge 47.4.x（构建基线 47.4.0，与「落幕曲」一致）+ Java 17** 使用的六合一分支，完整源码、构建脚本与逐模组移植说明位于 **[mods/forge-1.20.1/](mods/forge-1.20.1/README.md)**。原 NeoForge 1.21.1 源码目录保持不动。

| 子模组 | Forge 1.20.1 版号 | 上游基线 |
| :--- | :--- | :--- |
| 星愿主包 / 魔刀千刃 `modao_qianren` | `1.5.0` | `1.4.67` |
| 流萤光剑 `firefly_sword` | `3.1.9` | `3.1.9` |
| 遐蝶镰刀 / 死龙 `castorice_scythe` | `2.11.7` | `2.11.7` |
| 昔涟之弓 `cyrene_bow` | `1.4.18` | `1.4.18` |
| 临战爱丽丝武装 `aris_gear` | `1.5.22` | `1.5.22` |
| 初音未来·苍律短唐刀双刃 `miku_twinblades` | `1.0.3` | `1.0.3` |

- 每个子工程自带 Gradle Wrapper（Gradle 8.9 + ForgeGradle 6 + MixinGradle）；进入子目录执行 `gradlew.bat build` 即可编译，详见 [Forge 1.20.1 README](mods/forge-1.20.1/README.md)。
- 正式发行主包为 Forge Jar-in-Jar 单文件合集 `[星愿]Forge1.20.1_1.5.0.jar`（内嵌五个子模组，不随源码仓提交二进制 JAR）；每个源码子目录的 `FORGE_PORT_NOTES.md` 记录逐项改动、降级与风险。
- 已知降级：流萤光剑的 SlashBlade 深度软联动禁用；爱丽丝武装的 YSM 运行时状态联动/自动幻化禁用（回落原版角色 + 浮游四件套），GLSL 后处理未实机验证；昔涟两个上游未配置的 Mixin 仍不加载；初音 Curios/Accessories 走反射软兼容、未验证时回退原版头盔槽。其余核心武器/技能/VFX/网络保留。
- 验证范围：六个工程在 JDK 17 + Forge 47.4.0 构建通过；开发端客户端启动冒烟通过（Mixin 成功应用、资源重载无模型报错、到达标题阶段）；真实安装版 Forge 47.4.0 专用服务端加载最终合集 JAR，六模组全部初始化并 `Done (2.422s)!`。**尚未在完整「落幕曲」整合包内逐项试玩技能与光影联动，请先备份并测试。**

---

## 成品预览

| 魔刀千刃（OBJ 紫晶碎刃） | 魔刀千刃（游戏内实机） |
| :---: | :---: |
| ![魔刀千刃正交视图](showcase/modao_orthographic.png) | ![魔刀千刃持刀实机](showcase/modao_ingame_hold.png) |
| ![魔刀千刃碎片拆解](showcase/modao_crystals.png) | ![魔刀千刃爆裂实机](showcase/modao_ingame_burst.png) |

| 遐蝶镰刀（高精曲面版） | 死龙·玻吕刻斯（三次创作转化 OBJ） |
| :---: | :---: |
| ![遐蝶镰刀展示](showcase/castorice_scythe_showcase.png) | ![死龙3/4预览](showcase/pollux_dragon_3quarter.png) |

| 昔涟之弓（双通道 OBJ） | 昔涟「∞」天空雕塑 |
| :---: | :---: |
| ![昔涟之弓四视图](showcase/cyrene_bow_4view.png) | ![昔涟天空雕塑](showcase/cyrene_infinity_sky.png) |

| 临战爱丽丝武装（史蒂夫浮游模式） | 临战爱丽丝武装（18 件装备爆炸图） |
| :---: | :---: |
| ![临战爱丽丝史蒂夫浮游](showcase/aris_gear_steve_turnaround.png) | ![临战爱丽丝爆炸图](showcase/aris_gear_exploded.png) |

| 初音未来·苍律短唐刀双刃（三通道 OBJ） | 初音双大葱拟态（Blockbench 原版方块） |
| :---: | :---: |
| ![初音未来短唐刀展示](showcase/miku_tangdao_showcase.png) | ![初音双大葱拟态](showcase/miku_leek_block_proof.png) |

| 流萤光剑（程序化建模） | 遐蝶镰刀（原版 Java 方块候选） |
| :---: | :---: |
| ![流萤光剑正视](showcase/firefly_sword_front.png) | ![遐蝶镰刀方块版](showcase/castorice_scythe_voxel.png) |

---

## 仓库包含的模组与规模

**星愿 (`Xingyuan 1.4.67`)** 现已整合为 **6 合 1** NeoForge 1.21.1 模组套装（共计 **303 个 Java 文件 / ~61,500 行代码**）：

| 模组目录 | Mod ID | 版本 | MC / 加载器 | Java 规模 | 核心特性 | 模型来源 |
| :--- | :--- | :--- | :--- | ---: | :--- | :--- |
| [mods/neoforge-1.21.1/modao_qianren](mods/neoforge-1.21.1/modao_qianren) | `modao_qianren` | `1.4.67` | 1.21.1 NeoForge | 38 文件 / 8,611 行 | 三阶魔刀千刃、碎刃重组、千刃爆裂、统一特效配置界面（`ArsenalVfxScreen`）、落地发光展示、**兼「星愿」六合一 Jar-in-Jar 总包** | 100% 程序化原创 |
| [mods/neoforge-1.21.1/firefly_sword](mods/neoforge-1.21.1/firefly_sword) | `firefly_sword` | `3.1.9` | 1.21.1 NeoForge | 52 文件 / 10,643 行 | 三阶流萤光剑、连招动画、幻影剑/天穹灾变特效、统一特效开关适配、Iris 双 Pass 泛光、拔刀剑/YSM 软联动 | 100% 程序化原创 |
| [mods/neoforge-1.21.1/castorice_scythe](mods/neoforge-1.21.1/castorice_scythe) | `castorice_scythe` | `2.11.7` | 1.21.1 NeoForge | 45 文件 / 8,672 行 | 三阶遐蝶镰刀、冥蝶/裂隙/领域、165 骨 LBS 死龙实体渲染、统一特效配置适配、Iris 泛光 | 镰刀原创 / 死龙三次创作（基于 Pandappuccino PMX） |
| [mods/neoforge-1.21.1/cyrene_bow](mods/neoforge-1.21.1/cyrene_bow) | `cyrene_bow` | `1.4.18` | 1.21.1 NeoForge | 44 文件 / 7,790 行 | 三阶昔涟之弓、蓄力精准条与落点引导渲染、忆灵/星光箭/「∞」穹顶领域 | 100% 程序化原创 |
| [mods/neoforge-1.21.1/aris_gear](mods/neoforge-1.21.1/aris_gear) | `aris_gear` | `1.5.22` | 1.21.1 NeoForge | 55 文件 / 13,906 行 | 四件套浮游机甲、光之剑电磁炮与三阶超新星主炮、推进飞行与驾驶舱 HUD、自定义世界对比度 GLSL 着色器、内嵌程序化 `aris_chibi` YSM 素体联动 | 浮游机甲三次创作（社区解包 `CH0334_Carrier`） / 超新星主炮与 YSM 素体原创 |
| [mods/neoforge-1.21.1/miku_twinblades](mods/neoforge-1.21.1/miku_twinblades) | `miku_twinblades` | `1.0.3` | 1.21.1 NeoForge | 69 文件 / 11,800+ 行 | 三阶初音苍律短唐刀双刃（二/三阶左键追敌飞刀、右键蓄力光波）、双大葱拟态、音之领域、音乐节拍同步、兼容 Curios/Accessories 饰品栏与原版头盔栏 | 100% 程序化原创（含合成音效） |
| [mods/fabric-26.4.1-reference/firefly_sword](mods/fabric-26.4.1-reference/firefly_sword) | `firefly_sword` | `1.6.0` | 26.4.1 Fabric | 12 文件 / 1,829 行 | 方块模型版流萤光剑（保留作为高版本 `HumanoidRenderState` / Fabric 移植对照组） | 100% 程序化原创 |

---

## 目录结构

```text
.
├── README.md                  # 本说明文档
├── CREDITS.md                 # 原作版权、上游作者与三次创作详细署名
├── WORKFLOW.md                # 完整制作流程（程序化建模 / 原模转换 / 模组工程打包）
├── PORTING_GUIDE.md           # 写给 AI 与开发者的跨版本移植地图（含 Mixin 设计意图）
├── build-all.ps1              # Windows 一键编译全部 NeoForge 1.21.1 模组及四合一合集包
├── showcase/                  # 纯 3D 模型渲染与游戏实机截图
├── mods/
│   ├── neoforge-1.21.1/       # 6 个可独立编译的 NeoForge 1.21.1 模组（含完整 OBJ/贴图/着色器）
│   └── fabric-26.4.1-reference/ # Fabric 26.4.1 参考工程
└── assets-pipeline/           # 各项目的建模/贴图/转换脚本、可编辑 .bbmodel、低模方块版与审计清单
    ├── firefly_sword/
    ├── castorice_scythe_mesh/
    ├── castorice_scythe_voxel/
    ├── cyrene_bow/
    ├── modao_qianren/
    ├── miku_twinblades/
    ├── pollux_dragon_mesh/
    └── aris_gear_mesh/
```

> **去重说明**：为避免 Git 仓库体积翻倍，所有 NeoForge 1.21.1 直接加载的最终 `.obj`、`.mtl` 与贴图统一存放在 `mods/neoforge-1.21.1/<mod>/src/main/resources/assets/...`；`assets-pipeline/` 中保存对应的生成/转换脚本、可编辑 `.bbmodel`、原版方块替代模型以及回读校验清单。

---

## 从源码编译（NeoForge 1.21.1）

### 环境要求
- **JDK 21**（NeoForge 1.21.1 必需；如编译 Fabric 26.4.1 参考版则需 JDK 25）
- 正常访问 Maven Central 与 `https://maven.neoforged.net/releases` 的网络环境

### Windows 一键编译（含「星愿」六合一合集打包）
在仓库根目录运行 PowerShell：

```powershell
.\build-all.ps1
```

脚本会自动：
1. 依次编译 `firefly_sword`（3.1.9）、`castorice_scythe`（2.11.7）、`cyrene_bow`（1.4.18）、`aris_gear`（1.5.22）、`miku_twinblades`（1.0.3）；
2. 将这 5 个子模组 `.jar` 复制到 `mods/neoforge-1.21.1/modao_qianren/bundled_mods/`；
3. 编译 `modao_qianren` 生成「星愿」六合一 Jar-in-Jar 合集包 `[星愿]Neoforge1.21.1_1.4.67.jar`。

### 单独编译任意一个模组
```powershell
cd mods/neoforge-1.21.1/aris_gear
.\gradlew.bat build
```
编译产物位于各自模组的 `build/libs/` 目录。

---

## 延伸阅读

- 想了解这套武器、贴图与拆件模型是怎么做出来的：请看 [WORKFLOW.md](WORKFLOW.md)
- 想把本仓库的资源或模组用 AI / 手动移植到 **Forge 1.20.1 / NeoForge 1.21.4+ / Fabric**：请务必先读 [PORTING_GUIDE.md](PORTING_GUIDE.md)
- 关于死龙、临战爱丽丝及各同人武器的详细署名与使用边界：请看 [CREDITS.md](CREDITS.md)
