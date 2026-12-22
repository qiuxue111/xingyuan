# 版权声明与三次创作来源说明 (Credits & Attribution)

本仓库是一个**免费、非商用的 Minecraft 模组开发与 3D 建模技术分享仓库**。  
为尊重原作 IP 与社区创作者的劳动成果，仓库中**不包含任何直接下载的原始 3D 模型文件（`.blend` / `.pmx`）、原始游戏解包贴图或 AI 生成参考图**，仅公开本项目的原创代码、程序化生成脚本，以及经过二次/三次深度加工转换的 Minecraft 适配资产。

> **严禁将本仓库中的任何同人模型、贴图或衍生资产用于商业用途、付费售卖或去署名再分发。**

---

## 一、涉及外部原模型转化（三次创作）的资产清单

以下两项资产的 `.obj` 模型与适配贴图是在外部社区二次创作/游戏解包模型基础上，经本项目脚本拆件、拓扑修补、骨骼提取或重绘材质转换而来，**特此明确注明上游来源**：

### 1. 死龙·玻吕刻斯（Pollux Dragon）
- **位置**：
  - 转换后适配资产：`mods/neoforge-1.21.1/castorice_scythe/src/main/resources/assets/castorice_scythe/{models,textures}/entity/pollux_dragon/`
  - 转换脚本与接入说明：`assets-pipeline/pollux_dragon_mesh/`
- **原作版权方**：米哈游 / HoYoverse（《崩坏：星穹铁道 / Honkai: Star Rail》角色遐蝶之忆灵「死龙·玻吕刻斯 / Pollux」）
- **二次创作（上游模型来源）**：**Pandappuccino** — 社区 MMD 格式转制模型 `Pollux_by_Pandappuccino`（原始包内含 `Pollux.pmx` 与原颜色贴图，**本仓库未包含原始 PMX 与原贴图**）
- **本仓库三次创作内容**：
  1. 编写 `src/pmx.py`、`src/export_mesh.py` 从 PMX 绑定姿态按最大骨权重拆分 5 个刚性/可动分件（`body / jaw / wing_l / wing_r / tail`），校正绕序与法线并对齐至 Minecraft 坐标系；
  2. 提取并压缩生成 165 骨层次 LBS 蒙皮骨架数据 `pollux_skeleton.bin`；
  3. 编写 `src/atlas.cjs` 基于 UV 岛、原色亮度与色度重新着色生成半透明紫化龙影贴图（`*_spectral.png`）与自发光遮罩（`*_glow.png`）；
  4. 原创编写 NeoForge 1.21.1 客户端实体动画与渲染器 `PolluxDragonRenderer.java`、`PolluxDragonMesh.java`（含实时颈部追踪、俯冲、龙息发射与接缝平滑混合）。

### 2. 临战爱丽丝武装（Aris Armed Gear / `CH0334_Carrier`）
- **位置**：
  - 转换后适配资产：`mods/neoforge-1.21.1/aris_gear/src/main/resources/assets/aris_gear/{models,textures}/`
  - 拆件脚本、挂点配置与 Blockbench 总览工程：`assets-pipeline/aris_gear_mesh/`
- **原作版权方**：NEXON Games / Yostar（《蔚蓝档案 / Blue Archive》角色「临战爱丽丝」，内部代号 `CH0334_Carrier`）
- **二次创作（上游模型来源）**：社区解包转制模型（源自《蔚蓝档案》`CH0334_Carrier` Q 版模型，**本仓库未包含原始 `.blend` 与原始 `CH0334_Carrier_*.png` 贴图**）
- **本仓库三次创作内容**：
  1. 编写 Blender 无头自动化拆件脚本 `src/build_aris_mesh.py`，将原模型按人体关节、四件套护甲槽位及 18 个细粒度可动子件拆分为 42 个 Minecraft 坐标系 OBJ；
  2. 自动为所有护甲薄壳开放背面补齐 3.2mm 深色内衬与封边，剔除原网格中紧贴上臂的 54 面皮肤过渡面及嘴部白色遮片；
  3. 重修面部贴图与双模式挂点配置 `aris_gear_mounts.json`（同时支持原版史蒂夫浮游装甲与爱丽丝贴合模式）；
  4. 原创编写 NeoForge 1.21.1 飞行控制、客户端状态同步、OBJ 加载器、浮游装备层、超新星主炮模型（`aris_supernova_railgun.obj`）、世界对比度 GLSL 着色器与尾焰渲染器（55 个 Java 类，13,906 行代码），并内嵌通过 `ysm-ai-engine` 程序化生成的 Q 版素体包 `aris_chibi.zip`（CC-BY-NC-SA 4.0，不含原 `.blend` 资产）。

---

## 二、纯程序化从零建模（无第三方 3D 原模）的同人武器

以下四把武器及其特效模型的 3D 几何（OBJ / Voxel JSON / BBModel）与贴图**完全由本仓库内的 Python / Node.js 脚本通过数学曲线与程序化纹理从零生成**，未使用任何外部 3D 模型或游戏解包文件；但其外观设计灵感与角色世界观归属各自原作版权方：

| 模组 / 武器 | 建模方式 | 原作 IP 版权归属 |
| :--- | :--- | :--- |
| **流萤光剑** (`firefly_sword`) | Python 纯程序化方块+OBJ双通道建模与贴图生成 | 米哈游 / HoYoverse（《崩坏：星穹铁道》流萤） |
| **遐蝶镰刀主体** (`castorice_scythe`) | Python 截面放样曲面建模 + Node Canvas 程序化图集绘制（另含纯方块版） | 米哈游 / HoYoverse（《崩坏：星穹铁道》遐蝶） |
| **昔涟之弓 & 「∞」天空雕塑** (`cyrene_bow`) | Python 纯程序化曲面建模与虹彩晶翼贴图生成 | 米哈游 / HoYoverse（《崩坏：星穹铁道》昔涟） |
| **魔刀千刃** (`modao_qianren`) | Python 纯程序化唐刀+8 种独立碎刃建模与 Voronoi 紫晶材质生成 | 啊哈娱乐 / 小疯映画（《刺客伍六七》） |
| **初音未来·苍律短唐刀双刃 & 双大葱** (`miku_twinblades`) | Python 纯程序化三通道短唐刀 OBJ + 16 帧动态流光贴图 + Blockbench 原版方块大葱 + 程序合成 `.ogg` 音效 | Crypton Future Media, Inc.（初音未来 / Hatsune Miku） |

---

## 三、代码与资产许可边界说明

- **原创源码（Java 模组代码、Python/Node 建模与转换脚本、文档）**：版权归本仓库作者所有。目前 `gradle.properties` 中默认标记为 `All Rights Reserved`（仅供个人学习、交流与非商用二次适配/跨版本移植；如需改用 MIT / GPL 等正式开源协议，请以仓库根目录最终 `LICENSE` 为准）。
- **同人衍生 3D 模型与贴图（尤其上述死龙与临战爱丽丝转化资产）**：受限于原作 IP 与上游转制协议，**仅限非商用个人学习与社区分享**，不随代码进入可商用许可范围。如版权方或上游创作者提出下架请求，将第一时间配合移除对应资产。
