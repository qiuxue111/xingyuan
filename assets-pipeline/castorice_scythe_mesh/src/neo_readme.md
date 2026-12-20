# 遐蝶镰刀 · NeoForge 1.21.1 物品资源

打包目标为 Minecraft 1.21.1 和 NeoForge 21.1.268。模型资源名为 `castorice_scythe:item/castorice_scythe`。资源包只包含模型和贴图，不会自动注册物品或改动现有的流萤光剑。

## 接入方式

- 模组已经注册了 `castorice_scythe:castorice_scythe` 物品时，可加载项目根目录的 `castorice_scythe_neoforge_1.21.1.zip`。压缩包根目录提供版本号为 34 的 `pack.mcmeta`。
- 编入模组时，将 `neoforge_1.21.1/assets/castorice_scythe` 放入该模组的 `src/main/resources/assets/`。保留资源命名空间，以免破坏材质和几何引用。
- 若已有物品使用其他 ID，例如 `example:moon_scythe`，仍可保留上述资源，并用以下内容作为该物品的 `assets/example/models/item/moon_scythe.json`。这里给出的 ID 是示例。

```json
{
  "parent": "castorice_scythe:item/castorice_scythe"
}
```

## 材质、坐标与显示

入口为 `assets/castorice_scythe/models/item/castorice_scythe.json`。它使用 `neoforge:composite`，按主体、晶刃的顺序加载两个 `neoforge:obj` 子模型。两张 PNG 均位于 `assets/castorice_scythe/textures/item/`。

| 部位 | OBJ 与同名 MTL | 贴图槽位 | 渲染设置 |
| --- | --- | --- | --- |
| 瓷白花托、宝珠、藤蔓、长柄与尾苞 | `castorice_scythe_body.obj` | `#0` | `minecraft:solid`，全不透明，保留环境明暗 |
| 弯月晶刃 | `castorice_scythe_blade.obj` | `#1` | `minecraft:translucent`，PNG 控制透明度，启用自发光 |

晶刃的 MTL 使用 `Ka 1 1 1`，子模型启用 `emissive_ambient` 并关闭 `shade_quads`。本机 21.1.268 的 `ObjModel.makeQuad` 据此将顶点的天空光和方块光都设为 15。实际材质的光晕和透明排序依赖游戏渲染环境。该设置不照亮周边方块。

通用 OBJ 使用 Y 向上、+Z 朝前，中心在 (0, 8, 0)。转换公式为 `((x+8)/16, y/16, (z+8)/16)`。贴图坐标转换为 `(u, 1-v)`，加载时保留 `flip_v=false`。三角面与逐顶点法线保留，NeoForge 在烘焙时重复末顶点以生成四顶点记录。若需在建模软件中编辑，应打开obj 目录下的通用 OBJ 或 Blockbench 工程，避免游戏专用材质槽位和 V 轴方向导致预览错误。

手持姿势按照方块版实拍中校正过的手掌位置，结合网格的握柄坐标重新设置。GUI 和展示框按实际网格旋转后的正交边界居中，最长边占 15 个模型单位。手持效果仍需游戏内确认。

## 重建与复核

在项目根目录使用 Python 3.10 或更高版本，依赖为 NumPy 和 Pillow。

```powershell
python src/pack_neo.py
python src/pack_neo.py --verify-only
```

第一条命令读取 `obj/` 和 `textures/` 中的主体、晶刃资源，更新本项目的独立资源目录、ZIP 和 `checks/neoforge_1.21.1.json`。第二条命令只读核对当前输入、解包目录和 ZIP。报告包含文件哈希、模型引用、三角面、UV、法线、边界边及贴图透明度检查。拓扑警告按完全重合的位置计算，UV 接缝保留。脚本不启动游戏，不测量帧率，也不验证物品注册。

