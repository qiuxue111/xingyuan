# Bundled Sub-Mods (Jar-in-Jar Staging Directory)

Git 仓库不直接提交二进制 `.jar`。如需构建四合一合集包（魔刀千刃 + 流萤光剑 + 遐蝶镰刀 + 昔涟之弓），
请运行仓库根目录的 `build-all.ps1`（或分别编译以下三个子模组并将产物复制到本目录）：

- `firefly_sword-3.1.4-mc1.21.1-neoforge.jar`
- `castorice_scythe-2.11.2-mc1.21.1-neoforge.jar`
- `cyrene_bow-1.4.7-mc1.21.1-neoforge.jar`

然后再在 `mods/neoforge-1.21.1/modao_qianren/` 执行 `./gradlew.bat build`。
