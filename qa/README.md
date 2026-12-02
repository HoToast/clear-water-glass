# 复现验收

屏幕截图和帧时间来自 Forge 47.4.29 的隔离测试实例。[结果](../QA.md) · [取景坐标](fixture/camera-positions.json)

## 准备测试世界

1. 创建一个允许命令的 Minecraft Java 1.20.1 创造模式超平坦世界，名称使用 `CWG QA`。
2. 把 [`cwg-qa-pack`](fixture/cwg-qa-pack) 复制到测试存档的 `datapacks` 目录。进入该世界，运行 `/reload` 和 `/function cwg_qa:prepare`。等待场景生成完成，再运行 `/forceload remove all`。
3. 用 `/function cwg_qa:shot/01_glass` 前往第一个固定机位。其余场景使用同一命名空间内的对应机位函数。

## 自动对照（Windows）

运行 `./gradlew.bat build renameVisualQaJar` 生成正式 Mod 和独立截图采集器。准备一个本地 Forge 客户端模板，其目录包含 `saves/CWG QA` 和 `launcher.args`。启动参数使用 `--gameDir .`，其他资源及库路径须在复制后的测试实例中有效。将 `launcher.args` 保留在本机。

```powershell
./qa/Invoke-VisualQa.ps1 -Profile baseline -FixtureClient '路径\Forge 测试客户端'
./qa/Invoke-VisualQa.ps1 -Profile enabled -FixtureClient '路径\Forge 测试客户端'
```

可用 `-JavaExecutable` 指定 Java 17。截图和 `measurements.csv` 写入 `build/qa`。`-Quick` 缩短场景列表，`-Edges` 增加开孔与转向测试，`-Controls` 锁定开放水域、潜水和资源重载的对照机位。兼容性测试使用 `embeddium`、`oculus` 或 `shader` 配置，并通过 `-EmbeddiumJar`、`-OculusJar` 和 `-ShaderPackFile` 提供所需的本地文件。

专用服务器冒烟测试使用 `./qa/Invoke-ServerQa.ps1 -ForgeServerDirectory '路径\Forge 测试服务器'`。指定已安装的 Forge 47.4.29 服务器目录，包含 `libraries` 和服务器所有者已接受的 `eula.txt`。
