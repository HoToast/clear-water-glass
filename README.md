# Clear Water Glass

适用于 Minecraft Java 1.20.1 和 Forge 47.4.29 的客户端 Mod。从 [GitHub Releases](https://github.com/HoToast/clear-water-glass/releases) 下载 `clear_water_glass-1.0.0+forge-1.20.1.jar`，放入客户端的 `mods` 目录。

This is an unofficial mod for Minecraft and is not approved by or associated with Mojang or Microsoft.

## 配置

启动游戏后可在实例的 `config/clear_water_glass-client.toml` 中设置以下参数。保存后重新启动客户端即可应用。

| 参数 | 默认值 | 效果 |
|---|---:|---|
| `enabled` | `true` | 开启隔玻璃观察时的水体清晰效果。 |
| `waterOpacity` | `0.4` | 将命中的水体像素的不透明度乘以该值。范围为 `0.0` 到 `1.0`，其中 `1.0` 等同原版。 |

支持原版普通玻璃、普通玻璃板、染色玻璃和染色玻璃板。效果使用玩家视点周围的玻璃，并在视点浸入流体时停用。Forge 原版地形渲染路径支持该功能。装有 Embeddium、Rubidium 或 Oculus，或资源包替换原版地形着色器时，客户端会使用该环境原有的渲染路径。

## 构建与实测

已验证的构建环境使用 JDK 21 启动 Gradle，使用 JDK 17 工具链编译。Windows 上运行 `./gradlew.bat build`，macOS 和 Linux 上运行 `./gradlew build`。正式 JAR 在 `build/libs`，文件名无 `-unobfuscated` 后缀。`renameVisualQaJar` 任务单独生成测试采集器。

视觉对照、帧时间和各渲染器的实测结果见[验收报告](QA.md)。测试场景和 Windows 复测说明见 [QA 目录](qa/README.md)。

## 许可证

项目源码、脚本和测试场景使用 [MIT 许可证](LICENSE)。验收截图展示 Minecraft 游戏画面，Gradle Wrapper 随附其自身的许可。
