---
name: luckytool-pr-review
description: "LuckyTool 审阅并修正外部 PR 的清单与改法：类名常量与 //Source 标记、KavaRef 抛错式定位替代 toClassOrNull/字符串 call()、链式 intercept 与参数改写、DexKit 先定位类再按结构取方法、KDoc 只讲作用与用法。收到别人提交的 PR、或要把 PR 改到符合本项目约定时加载。"
---

> 同步：本文件与仓库 `skills/luckytool-pr-review/SKILL.md` 双份保存，改动须同时更新两份。

# LuckyTool 外部 PR 审阅与修正

本技能只收 `AGENTS.md` 没写死的那部分。AGENTS.md 已经规定的（链式拦截优先、KavaRef 链式 `resolve()`、
DexKit 桥的生命周期、代码注释全覆盖且只讲作用与用法、提交风格、versionCode）不再重复；这里给的是「历史 PR 合并之后
每次都要追加一次 refactor 的那几处」，以及它们的判定与改法。

## 执行步骤

1. 先读完 PR 全部 diff 与提交信息，不要边看边改。
2. 按下面「红线清单」逐条扫，把命中记下来；同一文件的多个命中合并成一次改写，不逐条提交。
3. 只做约定性改写，不夹带功能变更、不重排无关代码——否则 diff 无法 review，宁可单独提一个 issue。
4. 编译一次：`.\gradlew.bat :app:compileDebugKotlin --console=plain -q`（gradle 会让 versionCode +1，别拆多次跑）。
5. 提交拆分：约定改写走 `refactor(...)`，与功能修复 `fix(...)` 分开；versionCode 的改动搭在这些提交里。

## 红线清单（逐条打勾）

### 1. 类名写进常量，不在 hook 体里内联全名

对照 `app/src/main/java/com/luckyzyx/luckytool/hook/scopes/systemui/ShowMediaCardInNotificationPanel.kt:44-54`：
对象顶部集中放 `private const val`（类全名、prefs key、阈值），hook 体里只用常量；子类名用 `$CUSTOM_CARD.OplusCustomRow` 这样拼。
反例是 PR 里的 `"$CUSTOM_CARD.OplusCustomRowControllerManager".toClassOrNull()?.resolve()` 直接内联。

### 2. 定位用抛错式 `toClass().resolve().apply { }`，不用 `toClassOrNull()?.…?.hook { }`

```kotlin
// PR 里常见写法：链上一处 ?. 就整段静默失效，日志里只剩「hooker 没生效」
"com.oplus.x.Y".toClassOrNull()?.resolve()?.firstMethodOrNull { name = "initPlugin" }?.hook { }

// 本项目写法：类名是常量，条件直接写，缺失就让 YukiHookAPI 报错
QUICK_BACK.toClass().resolve().apply {
    firstMethod {
        name = "shouldTriggerBackKeyEvent"
        parameterCount = 1
        returnType = Boolean::class
    }.intercept { false }
}
```

范例见 `app/src/main/java/com/luckyzyx/luckytool/hook/scopes/android/BackDuringAppLaunch.kt:28-58`。
只有「缺失可接受」的降级路径才用 `*OrNull`，并在注释里写明为什么可缺（例：`ShowMediaCardInNotificationPanel.kt` 里按 DexKit 结果取 class 的那处）。

### 3. 不写字符串反射小工具

PR 里常自带一套 `Any.call(name)` / `Class<*>.findMethod(name) { types -> … }` / `getDeclaredField(…).apply { isAccessible = true }`，
一律换成 KavaRef：

- 方法：`task.asResolver().firstMethod { name = "getWrapper"; superclass() }.invoke<Any>()`
- 字段：`current.asResolver().firstField { name = "finishing"; superclass() }`，多实例用 `finishing.copy().of(it).get<Boolean>()`
- 参数类型：`parameters(Predicate::class, VagueType, Boolean::class, Boolean::class)`（`VagueType` 来自 `com.highcapable.kavaref.condition.type.VagueType`），
  不再手写 `types.size == 4 && types[0] == Predicate::class.java && …`

对照提交 `e727859e9`：它删掉了 PR 自带的 `private fun Any.call` / `Class<*>.findMethod` / `Class<*>.findField` 三个函数。

### 4. 条件直接写在 `firstMethod { }` 里，不包 `method { }`

`firstMethod { method { name = "draw"; parameterCount = 2 } }` → `firstMethod { name = "draw"; parameterCount = 2 }`（提交 `d002dc4ec`）。
同一个 receiver 上也不要拆成外层的 `val clazz` / `val rec` / `val method` 逐级赋值（AGENTS.md 已要求）。

### 5. 能用链式 `intercept { }` 就不用经典 `hook { before { … result = … } }`

- 恒假 / 恒真：`.intercept { false }`，不要 `hook { replaceToFalse() }`
- 要原实现：`.intercept { …; proceed() }`，不要 `before { }`
- 取参与改参：`firstArg()` / `arg(1)` / `firstArg().set(value)`，改完 `proceed()`

确实只能用 `before` / `after`（例如要在原实现之后拿到结果再补数据）时，在注释里写明为什么链式表达不了。
反例见 `608e11c7f` 版本的 ShowMediaCardInNotificationPanel：整文件 `?.hook { before { } }`，`e727859e9`/`f8a415bb8` 之后才统一。

### 6. DexKit 先定位类，再在类上找方法/字段

PR 里常见裸调 `dexKitBridge.findMethod { matcher { name("run") } }`——方法名随混淆变化，C17 换一版就定位不到。
本项目写法（`ShowMediaCardInNotificationPanel.kt:302-330`）：

```kotlin
dexKitBridge.findClass {
    matcher { usingStrings(QS_EXPANDED) }
}.apply {
    checkDataList("$TAG qsExpandedRun class")
}.findMethod {
    matcher {
        name("run")
        paramCount(0)
    }
}.checkDataList("$TAG qsExpandedRun").singleOrNull() ?: return
```

- 每次查询后跟 `checkDataList("$TAG 用途")`，定位失败时日志能直接看出是哪一步（实现见 `app/src/main/java/com/luckyzyx/luckytool/utils/DexkitUtils.kt:41/72/110`）。
- 多版本兜底：`singleOrNull() ?: findClass { matcher { usingStrings(短词汇) } }…singleOrNull() ?: return`（同文件 :380-395）。
- 名字不可靠时按结构取：`runData.invokes.filter { it.descriptor == "(Ljava/lang/String;Z)V" }`、`usingFields`、`it.typeName == classOf<LinkedHashSet<*>>().name`。
- 拿实例：`data.getMethodInstance(loader)`；需要 loader 的查询别把 `loader` 丢掉（`className.toClass(loader)`）。

### 7. 代码注释：全量覆盖、中文、讲因果、标来源位置

反例是 PR 里的中英双语长段（先说中文、再整段英文复述 ColorOS 行为），以及整段没有任何注释的裸代码。本项目要求：

- **所有新增或改写的代码都要有注释**：类 / 对象、常量 / 字段、方法 / 函数缺一不可，改已有逻辑时同步更新对应注释，不留裸成员、不让注释与实现脱节；
- 对象 / 类 KDoc 一行说清「拦什么、效果是什么」或职责与作用范围，需要时再补 2-4 行说明「为什么必须在两处拦」这类因果；流程复杂的按步骤分点列出；
- 常量 / 字段注释说清含义与用途；状态、缓存、时间窗这类写清生命周期或约束；
- 方法 / 函数 KDoc 说清做什么、关键行为与副作用、调用注意点；hook 函数写明拦截目标与改完的效果；
- 每个 hook 点前用 `//Source XxxClass (C17)` 标出被 hook 的宿主（这是运行期定位事实，要保留）；
- 块内注释解释「为什么这样取值 / 为什么这样分支 / 用的时候注意什么」，不解释代码字面意思；关键分支、跳过 / 回退条件、顺序依赖处都要有说明。

范例：`BackDuringAppLaunch.kt` 的对象 KDoc 与 `//Source QuickBackInputPolicy (C17)`；`ShowMediaCardInNotificationPanel.kt` 的 `//1. Source LiveAlertInteractorImpl …`。

### 8. 提前返回与布尔表达式合并

```kotlin
// PR：两段判断
if (devices.isEmpty()) return true
return devices.any { … }
// 本项目
return devices.isEmpty() || devices.any { … }
```

同理 `if (a) false else when (b) { … }` → `!a && when (b) { … }`（提交 `bb3d3b39b`、`97c8364ab`）。

### 9. 新增 hook 的文件结构

- `object XxxRelated : YukiBaseHooker() { … }`，常量在 `companion` 之外的对象顶部（`private const val`），`override fun onHook()` 只做定位与接线；
- 一个 hook 点一个私有函数，函数名说清改的是什么（`hookQsExpandedBlock`、`hookKeyguardShowChanged`、`fillPreviousActivity`）；
- 运行期回调里只用 `onHook` 里解析好的句柄，不回调 DexKit 桥（AGENTS.md 的桥生命周期）；
- 文件结尾不留空行、不补行尾换行。

## 参照实现

- `app/src/main/java/com/luckyzyx/luckytool/hook/scopes/android/BackDuringAppLaunch.kt`：KavaRef 定位 + 链式拦截的最小完备范例（常量、`//Source`、`parameters(..., VagueType, ...)`、`copy().of()` 绑多实例、`proceed()`）。
- `app/src/main/java/com/luckyzyx/luckytool/hook/scopes/systemui/ShowMediaCardInNotificationPanel.kt`：DexKit 结构定位范例（`findClass`→`findMethod`、`checkDataList`、兜底链、按 `invokes`/`usingFields`/`descriptor` 取）。

## 不要做的

- 不要为了「符合约定」顺手重排无关代码或升级依赖：约定改写和功能演进分开提交。
- 不要为了通过编译把抛错式查询换回 `*OrNull`；定位失败本身就是该暴露的信息（AGENTS.md：报错是必然的）。
- 不要把双语 KDoc 当文档留着：本项目的注释是给维护者读的实现说明，不是对外说明。