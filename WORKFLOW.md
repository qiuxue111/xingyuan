# 制作流程说明 (Creation Workflow)

本文档记录本仓库中 Minecraft 模组与 3D 资产的完整生产管线，方便社区开发者复现、微调参数，或将其作为 AI 辅助制作参考。

整个项目包含 **三条核心管线**：
1. **管线 A：纯程序化 3D 建模与贴图生成**（流萤光剑、遐蝶镰刀、昔涟之弓、魔刀千刃）
2. **管线 B：社区原模拆件、骨骼提取与材质重绘**（死龙·玻吕刻斯、临战爱丽丝武装）
3. **管线 C：NeoForge 1.21.1 模组工程、自定义渲染管线与 Jar-in-Jar 合集打包**

---

## 管线 A：纯程序化武器建模与贴图管线

适用项目：`firefly_sword`、`castorice_scythe_mesh`、`castorice_scythe_voxel`、`cyrene_bow`、`modao_qianren`、`miku_twinblades`

### 设计思路
传统手工在 Blockbench 里拉高精曲面或数百个斜角零件非常耗时，且迭代修改困难。本仓库采用 **“代码定义几何 + 程序化绘制贴图 + 自动化回读审计”** 的工作流：

1. **几何参数化构建（Python）**：
   - 使用 Python + `numpy` / `scipy` / `shapely` 定义武器轮廓样条、截面厚度、倒角、镂空通孔与碎刃拓扑：
     - 流萤光剑：`assets-pipeline/firefly_sword/scripts/build_sword.py` + `export_neoforge_1211_obj.py`
     - 遐蝶镰刀曲面版：`assets-pipeline/castorice_scythe_mesh/src/sculpt.py` + `export.py`
     - 遐蝶镰刀方块版：`assets-pipeline/castorice_scythe_voxel/scripts/sculpt.py` + `export.py`
     - 昔涟之弓与天空雕塑：`assets-pipeline/cyrene_bow/scripts/sculpt_bow.py` + `sculpt_infinity_sky.py`
     - 魔刀千刃（含 8 种独立紫晶碎片）：`assets-pipeline/modao_qianren/scripts/build_obj.py` + `build_lowpoly.py`
     - 初音未来苍律短唐刀 & 双大葱拟态：`assets-pipeline/miku_twinblades/scripts/build_obj.py` + `build_leek_blockbench.py` + `make_mod_assets.py`（同步程序化合成 `.ogg` 挥砍/接刃音效）
   - **双通道分离导出**：将不透明主体（如刀柄、花托、弓脊）与半透明/自发光部分（如光剑刃、晶刃、晶翼、紫晶碎刃）拆成独立的 `.obj` / `.mtl`，便于游戏内分别设置材质通道和 Iris 光影双 Pass 泛光。
2. **程序化图集与特效纹理（Python Pillow / Node `@napi-rs/canvas`）**：
   - 直接按 UV 坐标绘制渐变、晶体折面（如魔刀千刃的 Voronoi 碎裂晶面 `crystal_material.py`）、金属高光、GUI 图标、斩击帧动画与粒子贴图：
     - `firefly_sword/scripts/make_texture.py`、`make_gui_icons.py`、`make_slash_sprites.py`、`make_vfx_textures.py`
     - `castorice_scythe_mesh/src/materials.cjs`
     - `cyrene_bow/scripts/make_smooth_textures.py`、`make_prism_anim.py`、`make_sky_infinity_tex.py`
3. **打包与几何自检**：
   - 每个项目同步导出通用 `.obj`/`.mtl`、可二次手工编辑的 `.bbmodel`（Blockbench 5.0 格式）以及 NeoForge 1.21.1 `neoforge:obj` 模型 JSON（部分武器还附带原版方块版 JSON 供 Fabric 或低配使用）。
   - 自动脚本校验闭合性、法线朝向、UV 范围、包围盒与资源路径回读（检查结果保存在各项目 `audits/` 或 `checks/` 目录）。

### 本地复现依赖（Python / Node）
```bash
# Python 3.10+
pip install numpy scipy pillow shapely opencv-python numba

# 仅 castorice_scythe_mesh 与 pollux_dragon_mesh 的纹理脚本需要 Node.js 20+
cd assets-pipeline/castorice_scythe_mesh
npm install
```
> 注：部分旧预览/对照脚本（如 `compare.cjs`、`verify_art.py`、`render_proofs.py`）原本会读取本地参考图或 Blockbench MCP 脚本（通过环境变量 `MC_MODELING_SKILL_SCRIPTS` 指定）。本公开仓库已剔除所有参考图，不影响直接编译模组或单独运行几何/贴图生成脚本。

---

## 管线 B：基于上游原模型的拆件与重制管线（三次创作）

> 本仓库**不含原始下载模型**，仅提供转换脚本与转换后的 Minecraft 适配资产。如需从零重新运行转换脚本，需自行合法获取 [CREDITS.md](CREDITS.md) 中注明的上游源模型。

### 1. 死龙·玻吕刻斯 (`assets-pipeline/pollux_dragon_mesh/`)
- **输入（需自备）**：通过环境变量 `POLLUX_PMX_ZIP` 指向 `Pollux_by_Pandappuccino` 压缩包（内含 `Pollux.pmx` 与原贴图）。
- **步骤**：
  1. `python src/export_mesh.py`：解析 PMX 2.0 顶点、骨骼权重与层次树，按最大骨权重把 34,780 个三角面拆分为 `body / jaw / wing_l / wing_r / tail` 5 个 OBJ，统一变换至 Minecraft 坐标系（+Y 向上、+Z 朝前、CCW 绕序、V 轴翻转），并导出 UV 空间属性。
  2. `node src/atlas.cjs`：按 UV 岛、亮度与色度离线光栅化重绘半透明紫化龙影贴图（`*_spectral.png`）与加法泛光遮罩（`*_glow.png`）。
  3. 集成至 `castorice_scythe` 模组：客户端 `PolluxDragonMesh.java` 加载 5 份 OBJ 与 165 骨 LBS 骨架数据 `pollux_skeleton.bin`，在 `PolluxDragonRenderer.java` 中先绘制 `entityTranslucent` 龙体，再以 `RenderType.eyes` 叠加自发光层。

### 2. 临战爱丽丝武装 (`assets-pipeline/aris_gear_mesh/`)
- **输入（需自备）**：放置原始 `CH0334_Carrier` `.blend` 与贴图至 `assets-pipeline/aris_gear_mesh/source/`。
- **步骤**：
  1. `python src/make_textures.py`：修复面部嘴部遮片并重绘对称微笑贴图。
  2. `blender -b source/<model>.blend --python src/build_aris_mesh.py`：无头调用 Blender 按关节与连通块拆分人物素体、4 件套合并槽位、18 个细粒度可动子件与电磁炮组件，自动为开放护甲薄壳生成 3.2mm 内衬封边并剔除多余皮肤过渡面。
  3. `python src/pack_neoforge.py` 与 `python src/export_bbmodel.py`：生成双模式挂点配置 `aris_gear_mounts.json`、NeoForge 资源结构与 Blockbench 总览工程。
  4. `python src/verify_roundtrip.py`：全量回读核验全部 OBJ、挂点引用与 `.bbmodel` 结构。

---

## 管线 C：NeoForge 1.21.1 模组工程与合集打包

### 架构共性
6 个 NeoForge 1.21.1 模组采用统一的现代化 NeoForge (`net.neoforged.moddev 2.0.88`, JDK 21) 分层结构：
- `registry/`：物品、实体、粒子、创造模式物品栏、盔甲材质注册
- `item/`：武器/装备物品定义（多阶切换、右键技能、按键蓄力）
- `core/`：战斗状态机、连招关键帧插值轨道（`KeyframeTrack`）、伤害与扫描逻辑（**基本无版本依赖**）
- `network/`：MC 1.21 `CustomPacketPayload` + `StreamCodec` 双端状态同步
- `entity/`：技能投射物、领域、召唤物与千刃碎片实体
- `client/mixin/`：第一/第三人称手持姿态、攻击挥动动画与 `ItemRenderer` 双 Pass Iris HDR 泛光注入
- `client/renderer/`：自定义实体渲染器、`RenderType` 封装、OBJ 加载器与零硬依赖反射式 `IrisCompat`

### 「星愿」六合一 Jar-in-Jar 打包
`mods/neoforge-1.21.1/modao_qianren` 同时承担合集总包（`mod_name=星愿`）与统一特效配置中心（`ArsenalVfxConfig` / `ArsenalVfxScreen`）角色：
- `src/main/resources/META-INF/jarjar/metadata.json` 声明内嵌的 5 个子模组版本（流萤光剑、遐蝶镰刀、昔涟之弓、临战爱丽丝武装、初音未来苍律双刃）；
- `build.gradle` 在打包 `jar` 时自动将 `bundled_mods/*.jar` 打入 `META-INF/jarjar/`；
- 运行根目录的 `.\build-all.ps1` 即可从纯源码一键完成全套编译与六合一封装。
