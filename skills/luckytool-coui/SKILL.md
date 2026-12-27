---
name: luckytool-coui
description: "LuckyTool 接入 COUI-Kit 的约定：JitPack 渠道与版本、主题接线（进程级 M3 适配与局部 COUI 预设）、界面缩放和列表尺寸、SDK 门槛、背景源、浮层规则、Robolectric 渲染验证。修改 COUI 相关代码或升级依赖前加载。"
---

> 同步：本文件与 DSH 本地技能 `luckytool-coui`（$DSH_HOME/skills/luckytool-coui/SKILL.md）双份保存，改动须同时更新两份。

# LuckyTool × COUI-Kit 接入约定

本技能记录 LuckyTool 项目接入 COUI-Kit 的既定方案与红线。修改 COUI 相关代码（主题、脚手架、导航栏、弹层、依赖升级）前先读本技能；与项目 `AGENTS.md` 的通用约定（hook 拦截器、KavaRef、DexKit、代码注释、versionCode、提交风格）配合使用，不重复其内容。

## 依赖渠道与版本（硬事实）
- 坐标走 JitPack：`com.github.itoseo.coui-kit`（coui / coui-material3 / coui-icons 三件套同版本）。
- 当前版本：`gradle/libs.versions.toml` 中 `coui = "17.0.3-alpha2"`。底栏标签依赖 17.0.2 的 `showLabels`，搜索历史使用 17.0.3-alpha1 新增的 `Chip`。
- 按 [COUI-Kit 发布规则](https://github.com/ItosEO/COUI-Kit#readme)，版本号前两位跟随 ColorOS 基线，第三位表示该基线下的正式版序号。三个模块同版本发布，正式版同时发布到 Maven Central（`io.github.itoseo`）和 JitPack。
- 预览版使用下一正式版的 `-alphaN` 后缀（如 `17.0.1-alpha1`），仅发布到 JitPack。LuckyTool 的正式版和预览版依赖均使用 [JitPack 坐标](https://github.com/ItosEO/COUI-Kit/blob/main/docs/guide/getting-started.md#jitpack)。
- 升级流程：先查 JitPack 构建状态与 GitHub tag diff（Release 未必有，以 tag 为准），再改 toml，然后一次 gradle 跑完验证（见「构建与红测」）。
- 依赖基线正好对齐：17.0.0 按 compose 1.13.0 / material3 1.5.0 / kotlin 2.4.20 构建，项目 `compose-bom = 2026.11.01`（→ compose 1.13.0）、`material3 = 1.5.0`、`kotlin = 2.4.21` 覆盖得了；它额外带入 `androidx.navigation3:navigation3-ui:1.2.1`（compile 作用域），项目未用也无影响。
- alpha25→17.0.0 唯一的破坏性变更，项目已迁移：
  - `InputDialog` 删掉 `value: TextFieldValue` / `onValueChange` 重载，只留 `state: TextFieldState` 入口；`app/src/main/java/com/luckyzyx/luckytool/ui/compose/components/style/CouiDialogStyle.kt:164` 改用 `rememberSyncedTextFieldState(value, onValueChange)`。
  - `clearContentDescription` 变为可选（省略时库给中英双语文案），项目仍显式传 `.orEmpty()`：调用方没给描述时清空键没有朗读文本。
- 17.0.0→17.0.1-alpha1→17.0.1 无破坏性变更：alpha1 只动了 `coui/src/main/java/com/itos/coui/effect/CouiFloatingSurfaces.kt` 的浮动表面渲染（Android 14+ 跳过采样范围外的上游图层、复用光晕与无模糊材质输出）。
- 17.0.1 正式版相对 alpha1 的实质变化（tag `v17.0.1-alpha1`→`v17.0.1`）：`Button` 重构为尾随内容槽主入口（旧 `text: String` 重载保留但标 `@Deprecated`）、新增 `com.itos.coui.icon.Icon` 与 `com.itos.coui.progressbar.ProgressBar`、`ConicGlowProgressBar` 拆出渲染与运动模块、新增 `couiGlassPanel` 便捷入口、`SegmentedControl` 普通填色分支放开到 API 31、`CouiTopAppBarDefaults` 补多窗口状态栏测量、`CouiSpring` 修 120Hz 隔帧掉帧；`coui/theme/CouiContent.kt` 的 `CouiIcon`（internal）被删，`CouiTheme.contentColor` 转公开。
- 其余公开 API 变化对项目无感：
  - `CouiDialogActionStyle` / `CouiDialogActionColors` 改为 `com.itos.coui.button` 中 `CouiButtonStyle` / `CouiButtonColors` 的 typealias，源码调用不变；`Dialog` 新增 `Transparent` 操作层级，主操作取 `controlAccent`。
  - 新增 `com.itos.coui.button.Button`（胶囊文字按钮）与 `com.itos.coui.textfield`（`TextField` / `TextFieldSelector` / `UnderlinedTextField`）；`Button` 由 `app/src/main/java/com/luckyzyx/luckytool/ui/compose/components/coui/CouiActionButtons.kt` 的 `CouiTextButton`（Transparent 层级）/ `CouiFilledButton`（Primary 层级）使用，17.0.1 起走尾随 `content` 槽：`CouiText(text = text, kind = CouiTextKind.Button)` 取 `ProvideCouiContent` 给的启用/禁用内容色，不再用 `@Deprecated` 的 `text:` 重载；`UnderlinedTextField` 由 `app/src/main/java/com/luckyzyx/luckytool/ui/compose/components/coui/CouiTextField.kt` 的薄适配层使用（COUI 线的输入行），`TextField` / `TextFieldSelector` 仍未使用。
  - 库的下划线输入行没有整体 `isError` 角色，只有 counter 的红：错误态要把 `CouiTextFieldDefaults.underlinedColors(isDark)` 的 `text` / `indicator` / `focusedIndicator` 换成 `errorCounter`，见 `app/src/main/java/com/luckyzyx/luckytool/ui/compose/components/coui/CouiTextField.kt`。
  - `TopAppBarButton` 可在顶栏外使用（新增显式 `backdrop: CouiBackdrop` 重载，缺省时回落 `ProvideCouiBackdrop`）；菜单位置计算支持 `offset` 与 RTL，并新增 `rememberCouiMenuAnchor(horizontalMargin)`。
  - `CouiText` 解析字体族改为 `as? Typeface`，解析失败回落系统字体（原来失败会抛 ClassCastException）；`couiLineSpacing` 转 internal。
  - `CouiSpotlight` 新增 `SpotlightPreset.TransparentMedium1`。

## 主题接线与运行时切换
- 沿用 KernelSU 和 COUI-Kit Demo 的接入方式。仅在 `UiMode.Coui.isAvailable` 时由 `App.onCreate` 调用一次 `Coui.initialize(defaultStyle = CouiMaterial3Style())`。进程内重复注册会抛异常，页面和主题切换时只调整组合树。
- `AppTheme` 按 `ui_mode` 分派 COUI 与 Material，两条外观线和 COUI 的两种取色路径共用一份 `movableContentOf`，保留导航栈与页面状态。
- `coui_dynamic_color` 默认关闭。`CouiAppTheme` 在 `MaterialExpressiveTheme` 内用局部 `CouiTheme` 指定原生预设，`materialTint` 取卡片色。`couiMaterialColorScheme` 提供与预设一致的 Material 弹层配色。普通深色保留灰底，AMOLED 使用黑底。
- 开启跟随 Material 配色时，由 `rememberAppColorScheme` 处理壁纸、种子色、调色风格及纯黑选项。将 `background` 和 `surface` 设为 `surfaceContainer`，保留 `surfaceBright` 作为卡片色。只下发 `LocalCouiDarkTheme`，让全局适配器在组件处读取当前 M3 主题，避免局部 `CouiTheme` 遮蔽取色结果。

## 界面缩放与列表尺寸
- `page_scale` 缺省为 1。主题页和外壳共用 `ShellSettingsController` 的读取结果。显示为 100% 时原样使用系统 `LocalDensity`，其他值只缩放一次并保留系统字体缩放。
- 一级页折叠后，无返回键的标题起点取 `CouiCollapsingAppBarDefaults.titleOnlyStart`。二级页使用 `TopAppBar`，标题继承 `LocalCouiTextStyle`。
- `show_bottom_bar_labels` 默认开启。悬浮底栏直接传 `showLabels`，平铺底栏同步切换。仅显示图标时保留各页签的无障碍名称。
- 优先用 `CouiPageDefaults` 和 `Item` 默认尺寸。分隔线按相邻可见行的图标槽计算。无图标时取 `rowPadding`，带图标时取 `rowPadding + iconSize + iconSpacing`。普通行、应用选择器、功能及应用列表的槽宽分别为 24dp、44dp、48dp。带前导槽的自定义行传 `custom(hasLeading = true)`。
- COUI 设置页和首页的标准行保留 24dp 图标槽。`Modifier.couiLeadingIcon()` 按 KernelSU 设置页的比例（0.95 × 0.92）将槽内图形缩至约 21dp。分类徽标只缩放内部图形，应用原图、行尾操作和点击区域保持不变。
- COUI 首页行首图标参考 KernelSU，按 [Lucide Studio 的 DuoFill 图库](https://studio.lucide.dev/icons?style=duofill) 使用实色轮廓和 20% 不透明度的填充。设置页的捐赠行复用首页礼物图标。其余设置项和功能分类沿用 [Fill 图库](https://studio.lucide.dev/icons?style=fill)。逐枚核对浅色和深色下的镂空、断点与相邻线条，避免直接填充描边路径造成误连。
- 以当前可见条目计算首尾。多项卡片的首项顶部和尾项底部各增加 2dp，同时调整行内留白与最小高度，按压和点击区域覆盖到边缘。单项卡片保持默认行高。

## SDK 门槛（红线 1）
库 minSdk=31，调用前判 `Build.VERSION.SDK_INT`：
- 34+（UPSIDE_DOWN_CAKE）才可用：NavigationBar / Fab / TopAppBarButton / TopAppBarSearch / ChipTab / ChipTabRow / MessageInputBar / couiShadow / CouiFloatingRenderer / CouiShadowRenderer。
- 33+（TIRAMISU）才可用：RuntimeShader 模糊、轮廓光、CouiMetaballRenderer、弹窗面板材质。
- `SegmentedControl` 17.0.1 起普通填色分支只要求 API 31（仅 `backdrop` 透明模糊模式要 34，低版本 `check` 抛错并回落 `renderer = null`）；项目 COUI 线整体门槛仍是 34，现有判定不用改。
- 项目 COUI 外观线整体门槛在 `app/src/main/java/com/luckyzyx/luckytool/ui/theme/UiMode.kt:22`：`isAvailable = this != Coui || SDK_INT >= UPSIDE_DOWN_CAKE`，新增 COUI 入口沿用同一判定。

## 背景源（红线 2）
- `CouiAppTheme` 用 `ProvideCouiMenuBackdrop` 录制整个窗口。菜单和 `BottomSheet` 自动使用窗口源，普通弹窗和输入弹窗显式传入窗口源及 `CouiDialogDefaults.material`。顶栏与底栏使用 `Scaffold` 的独立正文源。
- 顶栏菜单与单个触发按钮放入同一 `Box`，省略触点锚点，使用 `DpOffset(0.dp, 4.dp)`。设置行和大面积按钮仍可按触点定位。
- 轮廓光由 `LocalCouiContourGlowEnabled` 统一控制。关闭轮廓光时保留材质和模糊。独立按钮从同级滚动正文采样，录制范围排除按钮本身。弹窗内的次按钮使用 `CouiButtonDefaults.secondaryColors()`，先与主题表面色合成，使取消按钮保持可见。
- 禁止自采样背景；API33+ 弹层用窗口源时传 material + backdrop。

## 浮层与 Renderer（红线 5/6）
- 独立 Renderer 禁止跨节点共享；需要同一成员作用于多个实例时 `copy()` 重新绑，与 KavaRef 约定一致。
- 普通弹窗和输入弹窗通过 `DialogHost` 传递 `visible`，卡片退场后再释放请求。不要在宿主外包 `if (visible)`。嵌套弹窗通过 `childDialogs` 取父卡片与窗口叠加后的背景。

## 17.0.1 新增组件：接入现状
- `com.itos.coui.icon.Icon`（ImageVector / Painter / ImageBitmap 三重载）：已接入，COUI 分支的图标统一走它，Material 分支保持 `androidx.compose.material3.Icon`（同文件两者共存时用 import 别名）。
  - 默认色调不同：material3 取 `LocalContentColor.current`，库版取 `CouiTheme.contentColor`。替换没有显式 `tint` 的调用点时，要把原来隐式生效的颜色显式传进去。
  - 三个重载的首个参数都是 `modifier`：位置参数写法会把 painter 当成 modifier 而编译失败，调用必须用命名参数（`painter = ...` / `imageVector = ...`）。
  - 无障碍语义与 material3 等价：库版委托 `androidx.compose.foundation.Image`，内容描述非空时同样暴露 `contentDescription` 与 `Role.Image`（`CouiIconSemanticsTest` 用 Robolectric 断言钉住），换用后无需补 `semantics`。
- `com.itos.coui.progressbar.ProgressBar`：未接入。它是 `@RequiresApi(33)` 的横向媒体进度条（0..1 确定进度、可拖动 seek、可选锥光着色器），没有环形与不确定形态；`app/src/main/java/com/luckyzyx/luckytool/ui/compose/components/coui/CouiProgress.kt` 的环形/条形指示器全是不定长进度，其中 `CouiLinearProgressIndicator` 目前没有调用点。等出现跑在 API 33+ 的真实确定进度再用。
- 横竖屏共用 COUI `Dialog`。动作列表保留标准取消按钮，只有进度弹窗使用 `Modifier.couiDialogPanel`。API 34 及以上且窗口源和独立渲染器可用时使用 `couiGlassPanel`，其他情况使用主题表面色。
- `CouiCollapsingAppBarState` 的搜索退场折叠修复（`canScrollBackward` / `keepCollapsedOnSearchExit`，逻辑在 `updateSearch`）：不适用于本项目。`app/src/main/java/com/luckyzyx/luckytool/ui/compose/components/coui/CouiPageScaffold.kt` 是自研折叠，只按滚动量改 `logicalFraction`、用 `restoreCollapsedFraction` 还原，从不使用库的 state，因此不存在「搜索退场强制恢复展开」这条路径。

## Robolectric 渲染验证
- `PageTopAppBarTest` 覆盖 API 31 至 35 的两套界面。API 33 和 34 的 Robolectric 无法解析 Compose 模糊着色器，曾导致 4 例失败。仅这两个版本的测试使用 `ProvideCouiTopAppBarBlur(useComposeBlur = false)` 切换到库内 COUI 后端，保留折叠和恢复断言。应用使用库的默认后端。
- 软件画布无法绘制轮廓光使用的 `RuntimeShader`。布局截图可关闭轮廓光，核对模糊和光效时使用硬件加速窗口的 `PixelCopy`。Robolectric 无法创建 `MeshSpecification` 时，不能据此判断真机上的悬浮阴影效果。

## 构建与提交
- 任何 gradle 任务都会让 `app/version.properties` 的 versionCode +1（`app/build.gradle.kts:28` 配置阶段自增，改写逻辑在 :191-201），验证时能一次跑完就别拆多次。
- 升级/修改 COUI 相关代码：跑 `./gradlew.bat :app:testDebugUnitTest --console=plain -q` 一次验证；静态检查用 `:app:compileDebugKotlin`。
- 提交遵循项目 `AGENTS.md`：conventional 前缀 + 双语 message，一次提交一个逻辑改动；versionCode 变更随代码提交、不单独提交。

## 关键文件地图
- `gradle/libs.versions.toml` — coui 版本与坐标。
- `app/src/main/java/com/luckyzyx/luckytool/ui/App.kt` — 进程级默认样式注册。
- `app/src/main/java/com/luckyzyx/luckytool/ui/theme/CouiAppTheme.kt` — COUI 原生预设与 M3 取色分支。
- `app/src/main/java/com/luckyzyx/luckytool/ui/theme/CouiPalette.kt` — 原生预设与配套的 Material 色板。
- `app/src/main/java/com/luckyzyx/luckytool/ui/theme/UiMode.kt` — 外观线开关与 SDK 门槛。
- `app/src/main/java/com/luckyzyx/luckytool/ui/compose/components/UiStyle.kt` — COUI 悬浮底栏与渲染失败时的平铺底栏。
