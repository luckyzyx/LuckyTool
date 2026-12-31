package com.luckyzyx.luckytool.hook.scopes.launcher

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 自定义桌面网格与抽屉布局：读取文件夹/抽屉行列设置，在桌面配置初始化（InvariantDeviceProfile、
 * GridOption、OplusInvariantDeviceProfile）与文件夹预览尺寸读取时覆盖宿主默认行列数。
 * 运行在桌面宿主进程；字段缺失或写入失败只记日志，保留宿主原配置。
 */
object HookDeviceProfileOption : YukiBaseHooker() {

    /**
     * 读取布局开关与行列数，分别拦截 `initGrid`、`GridOption` 构造与 `OplusInvariantDeviceProfile`
     * 的网格初始化方法，在 after 中写回行列字段；开启同步预览且列数 >3 时同步文件夹预览列数。
     * 运行期回调内字段查询全部使用 `firstFieldOrNull`，任一字段缺失不会中断宿主初始化。
     */
    override fun onHook() {
        val osCode = getOSVersionCode

        val enableFolder = preferences(ModulePrefs).getBoolean("enable_folder_layout_adjustment", false)
        val folderRow = preferences(ModulePrefs).getInt("set_icon_rows_in_folder", 4)
        val folderColumn = preferences(ModulePrefs).getInt("set_icon_columns_in_folder", 3)
        val syncPreview =
            preferences(ModulePrefs).getBoolean("sync_folder_icon_column_number_preview", false)

        val enableDrawer = preferences(ModulePrefs).getBoolean("enable_drawer_layout_adjustment", false)
        val drawerColumn = preferences(ModulePrefs).getInt("set_icon_columns_in_drawer", 4)

        //Source InvariantDeviceProfile
        "com.android.launcher3.InvariantDeviceProfile".toClass().resolve().apply {
            method { name = "initGrid" }.hookAll {
                after {
                    // 宿主重新计算网格后覆盖行列值；字段缺失或写入失败只记日志
                    runCatching {
                        if (enableFolder) {
                            firstFieldOrNull { name = "numFolderRows" }?.of(instance)?.set(folderRow)
                                ?: YLog.debug("HookDeviceProfileOption -> 未找到 numFolderRows，跳过")
                            firstFieldOrNull { name = "numFolderColumns" }?.of(instance)?.set(folderColumn)
                                ?: YLog.debug("HookDeviceProfileOption -> 未找到 numFolderColumns，跳过")
                        }
                        if (enableDrawer) {
                            firstFieldOrNull { name = "numAllAppsColumns" }?.of(instance)?.set(drawerColumn)
                                ?: YLog.debug("HookDeviceProfileOption -> 未找到 numAllAppsColumns，跳过")
                            // C17 起回落路径会按场景读取数据库抽屉列数，与普通列数一并覆盖；旧版没有该字段
                            firstFieldOrNull { name = "numDatabaseAllAppsColumns" }?.of(instance)?.set(drawerColumn)
                        }
                    }.onFailure { YLog.debug("HookDeviceProfileOption -> initGrid 覆盖行列失败", it) }
                }
            }
        }

        //Source InvariantDeviceProfile GridOption
        "com.android.launcher3.InvariantDeviceProfile\$GridOption".toClass().resolve().apply {
            firstConstructor { parameterCount { it in 2..3 } }.hook {
                after {
                    // 网格选项对象构造后立即覆盖字段，后续布局计算直接读到模块设置
                    runCatching {
                        if (enableFolder) {
                            firstFieldOrNull { name = "numFolderRows" }?.of(instance)?.set(folderRow)
                                ?: YLog.debug("HookDeviceProfileOption -> 未找到 numFolderRows，跳过")
                            firstFieldOrNull { name = "numFolderColumns" }?.of(instance)?.set(folderColumn)
                                ?: YLog.debug("HookDeviceProfileOption -> 未找到 numFolderColumns，跳过")
                            if (syncPreview && folderColumn > 3) {
                                firstFieldOrNull { name = "numFolderPreview" }?.of(instance)?.set(folderColumn)
                                    ?: YLog.debug("HookDeviceProfileOption -> 未找到 numFolderPreview，跳过")
                            }
                        }
                        if (enableDrawer) {
                            firstFieldOrNull { name = "numAllAppsColumns" }?.of(instance)?.set(drawerColumn)
                                ?: YLog.debug("HookDeviceProfileOption -> 未找到 numAllAppsColumns，跳过")
                            // C17 起回落路径会按场景读取数据库抽屉列数，与普通列数一并覆盖；旧版没有该字段
                            firstFieldOrNull { name = "numDatabaseAllAppsColumns" }?.of(instance)?.set(drawerColumn)
                        }
                    }.onFailure { YLog.debug("HookDeviceProfileOption -> GridOption 覆盖行列失败", it) }
                }
            }
        }

        //Source OplusInvariantDeviceProfile
        "com.android.launcher3.OplusInvariantDeviceProfile".toClass().resolve().apply {
            // 17 起网格初始化方法改名成 initGrid*，旧版是 injectInitGrid*，按版本选匹配方式
            (if (osCode >= 40) method { name { it.startsWith("initGrid") } }
            else method { name { it.startsWith("injectInitGrid") } }).hookAll {
                after {
                    // Oplus 子类字段有的声明在子类、有的只在父类：先在当前类查，再按需回退父类
                    runCatching {
                        if (enableFolder) {
//                        field { name = "numFolderRows" }.get(instance).set(3)
                            val rowsField = firstFieldOrNull { name = "numFolderRows" }
                                ?: firstFieldOrNull { name = "numFolderRows"; superclass() }
                            rowsField?.of(instance)?.set(folderRow)
                                ?: YLog.debug("HookDeviceProfileOption -> 未找到 numFolderRows，跳过")
                            val columnsField = firstFieldOrNull { name = "numFolderColumns" }
                                ?: firstFieldOrNull { name = "numFolderColumns"; superclass() }
                            columnsField?.of(instance)?.set(folderColumn)
                                ?: YLog.debug("HookDeviceProfileOption -> 未找到 numFolderColumns，跳过")
                            if (syncPreview && folderColumn > 3) {
                                firstFieldOrNull { name = "numFolderPreview" }?.of(instance)?.set(folderColumn)
                                    ?: YLog.debug("HookDeviceProfileOption -> 未找到 numFolderPreview，跳过")
                            }
                        }
                        if (enableDrawer) {
                            firstFieldOrNull { name = "numAllAppsColumns"; superclass() }?.of(instance)
                                ?.set(drawerColumn)
                                ?: YLog.debug("HookDeviceProfileOption -> 未找到 numAllAppsColumns，跳过")
                            // C17 起回落路径会按场景读取数据库抽屉列数，与普通列数一并覆盖；旧版没有该字段
                            firstFieldOrNull { name = "numDatabaseAllAppsColumns"; superclass() }
                                ?.of(instance)?.set(drawerColumn)
                        }
                    }.onFailure { YLog.debug("HookDeviceProfileOption -> Oplus 网格覆盖行列失败", it) }
                }
            }
        }

        //Source FolderInfo
        "com.android.launcher3.model.data.FolderInfo".toClass().resolve().apply {
            firstMethodOrNull { name = "getPreviewRow" }?.hook {
                before {
                    if (!(enableFolder && syncPreview)) return@before
                    // 单格文件夹的预览行数改为配置的文件夹行数；span 字段缺失时保持宿主原返回值
                    runCatching {
                        val spanX = firstFieldOrNull { name = "spanX"; superclass() }
                            ?.of(instance)?.get<Int>() ?: run {
                            YLog.debug("HookDeviceProfileOption -> 未找到 spanX，跳过")
                            return@before
                        }
                        val spanY = firstFieldOrNull { name = "spanY"; superclass() }
                            ?.of(instance)?.get<Int>() ?: run {
                            YLog.debug("HookDeviceProfileOption -> 未找到 spanY，跳过")
                            return@before
                        }
                        if (spanX == 1 && spanY == 1) result = folderRow
                    }.onFailure { YLog.debug("HookDeviceProfileOption -> 覆盖预览行数失败", it) }
                }
            }
            firstMethodOrNull { name = "getPreviewColumn" }?.hook {
                before {
                    if (!(enableFolder && syncPreview)) return@before
                    // 单格文件夹的预览列数改为配置的文件夹列数；span 字段缺失时保持宿主原返回值
                    runCatching {
                        val spanX = firstFieldOrNull { name = "spanX"; superclass() }
                            ?.of(instance)?.get<Int>() ?: run {
                            YLog.debug("HookDeviceProfileOption -> 未找到 spanX，跳过")
                            return@before
                        }
                        val spanY = firstFieldOrNull { name = "spanY"; superclass() }
                            ?.of(instance)?.get<Int>() ?: run {
                            YLog.debug("HookDeviceProfileOption -> 未找到 spanY，跳过")
                            return@before
                        }
                        if (spanX == 1 && spanY == 1) result = folderColumn
                    }.onFailure { YLog.debug("HookDeviceProfileOption -> 覆盖预览列数失败", it) }
                }
            }
        }

        //Source AllAppsParam
        "com.android.launcher.layoutparam.AllAppsParam".toClassOrNull()?.resolve()?.apply {
            firstMethod { name = "getNumAllAppsColumns" }.hook {
                before {
                    // 宿主读抽屉列数时直接返回模块设置
                    runCatching { if (enableDrawer) result = drawerColumn }
                        .onFailure { YLog.debug("HookDeviceProfileOption -> 覆盖抽屉列数失败", it) }
                }
            }
        }

        //Source DeviceProfile.mAllAppsParam
        // C17 起抽屉列数由 AllAppsParam 按 ActivityContext 计算，手机分支每次读取偏好，原有字段覆盖只影响回落路径
        if (enableDrawer && osCode >= 40) hookDrawerColumnsByAllAppsParam(drawerColumn)
    }

    /**
     * 拦截 C17 的抽屉列数读取：抽屉列数由 `DeviceProfile.mAllAppsParam` 指向的 AllAppsParam
     * 实现类按 `ActivityContext` 计算，手机分支会在每次调用时读取 `drawer_layout_columns` 偏好，
     * 只改 `InvariantDeviceProfile` 的字段不会生效。这里从 `mAllAppsParam` 字段取得实现类，
     * 定位参数为 `ActivityContext`、返回 `Int` 的列数方法并直接返回模块设置的列数；
     * 任务栏抽屉使用独立的列数字段，仍走原实现。定位失败只记日志，保留原有字段覆盖。
     * @param drawerColumn 模块设置的抽屉列数
     */
    private fun hookDrawerColumnsByAllAppsParam(drawerColumn: Int) {
        runCatching {
            val paramType = "com.android.launcher3.DeviceProfile".toClass().resolve()
                .firstFieldOrNull { name = "mAllAppsParam" }?.self?.type
                ?: run {
                    YLog.debug("HookDeviceProfileOption -> 未找到 mAllAppsParam 字段，跳过抽屉列数拦截")
                    return
                }
            val activityContextType = "com.android.launcher3.views.ActivityContext".toClass()
            val columnMethod = paramType.resolve().firstMethodOrNull {
                parameters(activityContextType)
                returnType = Int::class
            } ?: run {
                YLog.debug("HookDeviceProfileOption -> 未找到 AllAppsParam 列数方法，跳过抽屉列数拦截")
                return
            }
            // 任务栏抽屉沿用宿主自己的任务栏列数，其余场景（手机、副屏）都返回模块设置的抽屉列数
            val taskbarContextType = "com.android.launcher3.taskbar.BaseTaskbarContext".toClass()
            columnMethod.intercept {
                if (taskbarContextType.isInstance(firstArg())) proceed() else drawerColumn
            }
        }.onFailure {
            YLog.debug("HookDeviceProfileOption -> 拦截抽屉列数方法失败", it)
        }
    }
}