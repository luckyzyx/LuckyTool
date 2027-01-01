package com.luckyzyx.luckytool.hook.scopes.cloudservice

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 禁用云服务中的强制备份应用列表。
 *
 * 把「第三方应用」备份选项的样式改为开关样式，并让强制选择开关恒返回 false，
 * 使用户可以自行决定是否把第三方应用纳入云备份。
 *
 * 宿主结构跨版本差异：
 * - ColorOS 16 及以前：备份选项模型在 backuprestore.bswitch 包下，样式由 BackupRestoreOptUiData.getOptStyle 决定；
 * - ColorOS 17 起：模型迁到 server.config 包，老的 getForceSelect / BackupRestoreOptUiData 已不存在，
 *   样式改由 backup.util.y.d(optId) 返回，因此该版本只改写样式。
 */
object DisableForcedBackupAppList : YukiBaseHooker() {

    /** 第三方应用备份选项的 optId，宿主用它区分这个选项 */
    private const val THIRD_APP_OPT_ID = "backup_switch_key_third_app"

    /** 定位选项样式枚举与备份选项数据类，分别改写强制选择结果与第三方应用选项样式。 */
    override fun onHook() {
        //取开关样式对应的枚举常量；取到后提前解析 getStyle 并缓存返回值，避免在回调里查找
        val styleClass = "com.heytap.cloud.backuprestore.bswitch.BackupRestoreOptUiStyle"
            .toClassOrNull() ?: return
        if (!styleClass.isEnum) return
        val switchStyle = styleClass.enumConstants?.find { it.toString() == "STYLE_SWITCH" } ?: return
        val switchStyleValue = switchStyle.asResolver().firstMethodOrNull { name = "getStyle" }
            ?.invoke() ?: run {
            YLog.error("DisableForcedBackupAppList -> 未找到 getStyle 方法")
            return
        }

        //旧版宿主：备份选项 bean 的强制选择开关恒为关闭；ColorOS 17 已无该类，缺失时跳过
        "com.heytap.cloud.backuprestore.bswitch.BackupRestoreOpt".toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull { name = "getForceSelect" }?.intercept { false }
        }

        //旧版宿主：第三方应用选项的样式改成开关样式；ColorOS 17 已移除该类，缺失时跳过
        "com.heytap.cloud.backuprestore.bswitch.bean.BackupRestoreOptUiData".toClassOrNull()?.resolve()?.apply {
            //optId 字段在安装期解析一次；运行期对每个传入实例 copy() 后再绑定读取
            val optIdField = firstFieldOrNull { name = "optId" }
            if (optIdField == null) {
                YLog.error("DisableForcedBackupAppList -> 未找到 optId 字段")
                return@apply
            }
            firstMethodOrNull { name = "getOptStyle" }?.hook {
                before {
                    //读取或类型转换失败时只记日志，保持宿主原样式
                    runCatching {
                        val optId = optIdField.copy().of(instance).get<String>()
                        //只改写第三方应用选项，其余选项保持宿主返回的样式
                        if (optId == THIRD_APP_OPT_ID) {
                            result = switchStyleValue
                        }
                    }.onFailure {
                        YLog.error("DisableForcedBackupAppList -> 读取 optId 失败", it)
                    }
                }
            } ?: YLog.error("DisableForcedBackupAppList -> 未找到 getOptStyle 方法")
        }

        //ColorOS 17：选项样式统一由 backup.util.y.d(optId) 返回，命中第三方应用时改成开关样式
        "com.heytap.cloud.backup.util.y".toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "d"
                parameters(String::class)
                returnType = Int::class
            }?.intercept {
                //其余选项保持宿主原样式
                if ((firstArg() as? String) == THIRD_APP_OPT_ID) switchStyleValue else proceed()
            }
        }
    }
}