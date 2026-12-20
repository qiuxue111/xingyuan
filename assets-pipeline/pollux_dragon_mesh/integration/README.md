# 死龙·玻吕刻斯的实体渲染接入

适用于同级项目 `castorice_scythe_neoforge_1211`，使用 Java 21、Minecraft 1.21.1 和 NeoForge 21.1.268。原工程的 `PolluxDragonRenderer` 用代码生成几何体，单独复制贴图和模型不会切换为新龙。此处提供可选的客户端适配，原工程保持原样。

## 应用补丁

在模组工程根目录执行。若检查失败，请先比对本地 `PolluxDragonRenderer.java` 的改动。仅复制本资产的两个专用子目录，保留目录层级。

```powershell
$mesh = '..\pollux_dragon_mesh'
$patch = "$mesh\integration\PolluxDragonRenderer.patch"
git apply --no-index --check $patch
if ($LASTEXITCODE -ne 0) { throw '补丁与当前渲染器不匹配' }
foreach ($kind in 'models', 'textures') {
    $target = "src\main\resources\assets\castorice_scythe\$kind\entity"
    New-Item -ItemType Directory -Path $target -Force | Out-Null
    Copy-Item -LiteralPath "$mesh\export\neoforge_1.21.1\$kind\entity\pollux_dragon" -Destination $target -Recurse -Force
}
Copy-Item -LiteralPath "$mesh\integration\PolluxDragonMesh.java" -Destination 'src\main\java\com\castoricescythe\client\renderer\'
git apply --no-index $patch
```

## 运行方式

- 客户端创建渲染器时读取五份 OBJ，资源重载时重新读取。加载器针对本包的同号正索引 `v/vt/vn` 三角面。它按 `usemtl` 绑定贴图，`body` 和 `eyes` 共用身体图，`wings` 使用翼图。MTL 供桌面软件预览。
- 游戏采样用 `(u, 1 − v_obj)`。每个三角形以 A、B、C、C 提交给四边形缓冲区。先绘制两批 `entityTranslucent`，再绘制两批 `eyes`。翼膜另补反向发光面，以便从下方看到翼缘。加法通道的亮度随顶点 RGB 淡出。
- 原渲染器继续处理盘旋、俯冲和缩放。适配器按指定三位小数枢轴挂接各件。与躯干距离不超过 0.000001 的共用顶点固定，邻近点按离接缝的距离用 smoothstep 混合静止和旋转位置，法线同步混合并归一化。下颚、双翼和尾部的过渡半径分别为 0.16、0.72 和 0.50。
- 下颚在 16 刻龙息窗口内绕 X 轴最大张开 22°，尾巴绕 Y 轴摆动 ±7°、绕 X 轴摆动 ±3°。龙息从上下唇尖的动态中点发出，考虑整体缩放、俯仰和朝向。闭口时合体坐标为 `(0, 1.43378365, 1.466998665)`。
- 补丁保留领域和龙息特效，收窄光束起点，按通道依次取得动态缓冲区，并放宽视锥裁剪范围以覆盖空中的龙。

## 验证范围

在独立副本中通过补丁检查和 Java 21 编译。离线测试用真实导出文件载入 34,780 个三角面，核对了四批顶点数、UV 范围、单位法线、开合口发射点及俯冲姿态的接缝。未启动游戏。Iris 与 Complementary 的实际泛光、透明批次交叠和帧率仍需在目标光影设置下检查。
