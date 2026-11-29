# HyperWidgetKit

HyperOS 桌面小组件玻璃背景的独立 LSPosed 模块。把原 `HyperModifier` 里的小组件玻璃能力拆出来，独立成套设置页，可单独安装、单独维护。

- 包名：`com.aritxonly.hyperwidgetkit`
- 作用域：`com.miui.home`、`com.miui.personalassistant`、`com.android.systemui`（第三方小组件提供方按需勾选）
- 运行环境：HyperOS 3 / Android 17，arm64-v8a，LSPosed API 102

## 来源与致谢

本项目的功能设计与代码来源自上游 Modifier 项目：小组件玻璃的 native hook、规则编码、桌面缓存协议等均移植自该项目的 `widgetglass` 模块，设置页、独立包名与后续改动是在此基础上的拆分与重构。

上游仓库：<https://github.com/AritxOnly/HyperModifier>

如果上游作者有不同意见，请通过仓库 Issue 联系。

## 功能

**三段式设置页**

- 默认：玻璃背景总开关、默认材质（系统高级材质 / 通透玻璃）、安卓组件入口置顶
- 应用：按包名列出所有声明了 AppWidget 的应用，支持搜索，按「已启用 → 已添加未启用 → 未添加」分组，组间有分割线
- 组件：按组件列出，按「已添加 → 未添加」分组；每行一个四态胶囊，循环「跟随应用 → 系统 → 通透 → 不启用」，不重建列表、不换位

**材质语义**

| 档位 | 效果 |
| --- | --- |
| 不启用（0） | 不加玻璃，保持原样 |
| 系统高级材质（1） | 打开 `supportBackgroundBlur`，保留组件自带底色 |
| 通透玻璃（2） | 额外打开 `usingFolderGlassStyle`，并清掉 RemoteViews 的 `android.R.id.background` |
| 自定义（3） | 仅应用级可用，由原生规则解析 |

差异只出现在**自带底色**的组件上。全透明组件（例如纯文字 Tasker 组件）两种材质视觉一致，因为它没有底色可去。

**即时生效**

- 设置页每次落盘后广播 `com.aritxonly.hyperwidgetkit.REFRESH_GLASS` 给 SystemUI
- SystemUI 收到后重新读取 `content://com.aritxonly.hyperwidgetkit.settings` 的 provider 快照并立即向桌面发布
- 桌面 native 解析后写入 `/data/user_de/0/com.miui.home/cache/mhm_widget_glass_styles`
- 不再需要为了“让开关生效”去重启系统界面

**其它**

- 底栏：悬浮胶囊三段导航（默认 / 应用 / 组件）+ 独立圆形重启按钮，无下侧阴影
- 重启作用域：只列桌面与系统界面，后台 `kill -9`
- 统一自绘开关：蓝色轨道 + 白色正圆点，开在右，带 160ms 过渡
- 未认证应用的组件 pin：第三方应用触发 `requestPinAppWidget` 时，不再进入负一屏「正在努力适配中」页，而是由 `PickerDetailViewModel` hook 直接注入本地原生组件列表（预览图用 data URI），可正常「添加到桌面」

## 工作原理

```
设置页 (UI)
  ├─ 写 prefs: android_widget_glass_styles / widget_glass_enabled / widget_glass_material
  ├─ provider 快照: content://com.aritxonly.hyperwidgetkit.settings (method=snapshot)
  └─ 广播 REFRESH_GLASS ─────────────┐
                                      ▼
SystemUI (carrier)  ── 打包规则 ──▶ 广播 com.android.systemui.fsgesture（带 control 标志）
                                      ▼
桌面 com.miui.home (native libmhm_desktop_clock.so)
  ├─ widget_hooks.cpp 覆写小组件注册表: supportBackgroundBlur / usingFolderGlassStyle
  └─ 写缓存 mhm_widget_glass_styles，供后续布局使用
```

补充说明：

- 玻璃是 **provider 侧** 改写：`AndroidWidgetGlassHooks` 在组件所属应用进程里改 RemoteViews，不在桌面进程加 view。
- 真正的模糊来自桌面 native：Java 层只负责清底与规则下发。
- 规则优先级：实例（`pkg/class#id`）> 组件（`pkg/class`）> 包名（`pkg`）；无显式规则时回落到「玻璃开 → 1，时钟玻璃 → 2」。

## 目录结构

```
.
├─ widgetkit/                     # 唯一模块
│  ├─ build.gradle.kts
│  ├─ proguard-rules.pro
│  └─ src/main
│     ├─ AndroidManifest.xml
│     ├─ java/com/aritxonly/myhypermodifier/
│     │  ├─ app/                  # 设置页、开关、选择存储、provider
│     │  └─ runtime/              # hooks、carrier、规则编解码、桌面清单桥
│     ├─ cpp/                     # native：native_init 注入的 libmhm_desktop_clock.so
│     └─ resources/META-INF/xposed/
│        ├─ module.prop
│        ├─ java_init.list
│        ├─ native_init.list
│        └─ scope.list
├─ docs/
│  ├─ 设置页方案与变更.md          # 需求演进、实现细节、真机验证与坑
│  ├─ 小组件现状.md
│  └─ 乘趣无感钥匙采集.md
├─ gradle/wrapper/
├─ build.gradle.kts
├─ settings.gradle.kts
├─ gradle.properties
└─ signing.properties.example
```

## 构建

前置：

- JDK 21
- Android SDK：`compileSdk 37`、`build-tools` 对应当前 AGP
- NDK `28.2.13676358`
- CMake `3.22.1`

```bash
# 写入本机 SDK 路径（该文件已被 gitignore）
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew :widgetkit:assembleDebug
# 产物：widgetkit/build/outputs/apk/debug/widgetkit-debug.apk
```

Release 签名从 `signing.local.properties` 读取（参考 `signing.properties.example`），也可用 Gradle 属性或环境变量 `HYPERMODIFIER_SIGNING_PASSWORD` 注入。

## 安装与作用域

1. 安装 APK，在 LSPosed 中启用模块。
2. 勾选作用域：`com.miui.home`、`com.android.systemui`、`com.miui.personalassistant`；需要给某个第三方组件加玻璃时，再勾选该组件所属应用。
3. 首次启用或更新 APK 后，重启一次桌面与系统界面，让两边都加载新代码。

日常改设置不需要重启系统界面；只有装新包、改模块代码、改作用域时才需要。

## 设置项与键值

`shared_prefs/modifier_settings.xml`：

| 键 | 类型 | 说明 |
| --- | --- | --- |
| `widget_glass_enabled` | bool | 玻璃总开关 |
| `widget_glass_material` | int | 默认材质 1 / 2 |
| `android_widget_glass_styles` | string | 每行 `target\tmode`，target 为包名、`pkg/class` 或 `pkg/class#id` |
| `widgetkit_catalog_enabled` | bool | 「安卓组件入口置顶」 |

桌面缓存：

- `/data/user_de/0/com.miui.home/cache/mhm_widget_glass_styles`
- `/data/user_de/0/com.miui.home/cache/mhm_deadliner_widgets`
- `/data/user_de/0/com.miui.home/cache/mhm_deadliner_clock_glass`

## 已知限制

- 两种材质在纯透明组件上看不出区别，属预期。
- 桌面重启后部分组件的 RemoteViews 不会自动重建（例如 Tasker 的 WidgetV2 更新周期是一天），表现为只剩玻璃底、文字空白；长按该组件即可让它重新拉取内容。
- 更新 APK 后如果 SystemUI 没重启，会出现“配置发不出去、桌面玻璃整体消失”；日志里看不到 `glass config published` 就是这种情况。
- 原生逻辑强依赖 HyperOS 桌面注册表结构，跨大版本（HyperOS 4 及以上）需要重新核对 ABI。
- 设备需 arm64；x86_64 模拟器不适用。

## 文档

- [设置页方案与变更](docs/设置页方案与变更.md)：需求逐条落地、分组/配色/开关/底栏、发布链路与真机验证记录

## 许可

见 [LICENSE](LICENSE) 与 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

