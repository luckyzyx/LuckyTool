package com.luckyzyx.luckytool.hook.scopes.cloudservice

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 禁用云服务中的强制备份应用列表。
 *
 * 把「第三方应用」备份选项的样式改为开关样式，并让 getForceSelect 恒返回 false，
 * 使用户可以自行决定是否把第三方应用纳入云备份。
 */
object DisableForcedBackupAppList : YukiBaseHooker() {

    /** 定位选项样式枚举与备份选项数据 bean，分别改写强制选择结果与第三方应用选项样式 */
    override fun onHook() {
        //备份恢复选项样式枚举类的全名
        val backupRestoreOptUiStyle =
            "com.heytap.cloud.backuprestore.bswitch.BackupRestoreOptUiStyle"

        //宿主版本不匹配时枚举类可能不存在或不是枚举，直接跳过本 hook
        val uiStyleEnum = backupRestoreOptUiStyle.toClassOrNull() ?: run {
            YLog.debug("DisableForcedBackupAppList clazz is null!")
            return
        }
        if (!uiStyleEnum.isEnum) {
            YLog.debug("DisableForcedBackupAppList enum is error!")
            return
        }
        //取开关样式对应的枚举常量；取到后提前解析 getStyle 并缓存返回值，避免在回调里查找
        val switchStyle = uiStyleEnum.enumConstants?.find { it.toString() == "STYLE_SWITCH" }
            ?: return
        val switchStyleValue = switchStyle.asResolver().firstMethodOrNull { name = "getStyle" }
            ?.invoke() ?: run {
            YLog.error("DisableForcedBackupAppList -> 未找到 getStyle 方法")
            return
        }

        //Source BackupRestoreOpt
        "com.heytap.cloud.backuprestore.bswitch.BackupRestoreOpt".toClass().resolve().apply {
            //强制选择开关恒为关闭
            firstMethodOrNull { name = "getForceSelect" }?.intercept { false }
        }

        //Source BackupRestoreOptUiData
        "com.heytap.cloud.backuprestore.bswitch.bean.BackupRestoreOptUiData".toClass().resolve()
            .apply {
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
                            if (optId == "backup_switch_key_third_app") {
                                result = switchStyleValue
                            }
                        }.onFailure {
                            YLog.error("DisableForcedBackupAppList -> 读取 optId 失败", it)
                        }
                    }
                } ?: YLog.error("DisableForcedBackupAppList -> 未找到 getOptStyle 方法")
            }
    }
}