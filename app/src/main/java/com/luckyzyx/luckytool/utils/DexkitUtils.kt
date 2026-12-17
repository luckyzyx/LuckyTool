package com.luckyzyx.luckytool.utils

import android.annotation.SuppressLint
import com.highcapable.yukihookapi.hook.log.YLog
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.ClassDataList
import org.luckypray.dexkit.result.FieldDataList
import org.luckypray.dexkit.result.MethodDataList

/**
 * DexKit 桥创建与搜索结果日志检查工具。
 *
 * [DexKitBridge] 只能在 `use {}`（或 [create] 的回调）内使用：回调返回后桥即关闭，
 * 之后再调用 `findClass` / `findMethod` / `findField` 会抛 `DexKitBridge is not valid`。
 * 因此所有查询必须集中在创建回调里一次完成，运行期只保存并使用查询得到的句柄/名称。
 */
object DexkitUtils {

    /**
     * 加载 dexkit 原生库并直接创建一个 DexKit 桥。
     *
     * 调用方负责在查询完成后调用 [DexKitBridge.close]，推荐改用带回调的重载以自动释放。
     * @param appPath 目标 APK 或 dex 文件路径
     * @return 已打开的 DexKit 桥，使用完必须关闭
     */
    fun create(appPath: String): DexKitBridge {
        System.loadLibrary("dexkit")
        return DexKitBridge.create(appPath)
    }

    /**
     * 加载 dexkit 原生库并在回调内独占使用 DexKit 桥，回调返回后自动关闭。
     *
     * 所有 `findClass` / `findMethod` / `findField` 查询都要写在 [result] 回调里；
     * 回调外不得再使用桥或依赖其返回的惰性查询。
     * @param appPath 目标 APK 或 dex 文件路径
     * @param result 在桥有效期内执行的查询回调
     */
    @SuppressLint("DuplicateCreateDexKit")
    fun create(appPath: String, result: (DexKitBridge) -> Unit) {
        System.loadLibrary("dexkit")
        DexKitBridge.create(appPath).use { result(it) }
    }

    /**
     * 检查 `findClass` 搜索结果并写日志，原样返回列表以便链式继续使用。
     *
     * 空结果始终记 error；`size != 1` 时在 `onlyOne` 或调试模式下告警/输出数量，
     * 调试模式额外打印每个命中类的索引与名称。
     * @param instance 查询标识，写入日志便于定位具体 hooker
     * @param onlyOne 是否预期只有一个结果；预期多个时传 false，避免误报 error
     * @param isDebug 为 true 时输出 debug 详情（包含每个结果），否则只在多结果且 onlyOne 时报 error
     * @return 传入的列表本身
     */
    fun ClassDataList.checkDataList(
        instance: String, onlyOne: Boolean = true, isDebug: Boolean = false
    ): ClassDataList {
        when {
            isNullOrEmpty() -> YLog.error("$instance -> findClass isNullOrEmpty")
            size != 1 && (isDebug || onlyOne) -> {
                if (isDebug) {
                    YLog.debug(
                        "$instance -> findClass size ($size) | onlyOne: $onlyOne"
                    )
                } else YLog.error("$instance -> findClass size ($size)")
                if (isDebug) forEachIndexed { index, it ->
                    YLog.debug("$instance -> findClass ($index) | ${it.name}")
                }
            }

            size == 1 -> if (isDebug) YLog.debug(
                "$instance -> findClass ${singleOrNull()?.name}"
            )
        }
        return this
    }

    /**
     * 检查 `findMethod` 搜索结果并写日志，原样返回列表以便链式继续使用。
     *
     * 空结果始终记 error；`size != 1` 时在 `onlyOne` 或调试模式下告警/输出数量，
     * 调试模式额外打印每个命中方法所属类、方法名与签名类型。
     * @param instance 查询标识，写入日志便于定位具体 hooker
     * @param onlyOne 是否预期只有一个结果；预期多个时传 false，避免误报 error
     * @param isDebug 为 true 时输出 debug 详情，否则只在多结果且 onlyOne 时报 error
     * @return 传入的列表本身
     */
    fun MethodDataList.checkDataList(
        instance: String, onlyOne: Boolean = true, isDebug: Boolean = false
    ): MethodDataList {
        when {
            isNullOrEmpty() -> YLog.error("$instance -> findMethod isNullOrEmpty")
            size != 1 && (isDebug || onlyOne) -> {
                if (isDebug) {
                    YLog.debug(
                        "$instance -> findMethod size ($size) | onlyOne: $onlyOne"
                    )
                } else YLog.error("$instance -> findMethod size ($size)")
                if (isDebug) forEachIndexed { index, it ->
                    YLog.debug(
                        "$instance -> findMethod ($index) | ${it.className} | ${it.methodName}"
                    )
                }
            }

            size == 1 -> if (isDebug) {
                val data = singleOrNull()
                YLog.debug(
                    "$instance -> findMethod Method -> ${data?.className} | ${data?.methodName}"
                )
                YLog.debug(
                    "$instance -> findMethod Type -> ${data?.paramTypeNames} | ${data?.returnTypeName}"
                )
            }
        }
        return this
    }

    /**
     * 检查 `findField` 搜索结果并写日志，原样返回列表以便链式继续使用。
     *
     * 空结果始终记 error；`size != 1` 时在 `onlyOne` 或调试模式下告警/输出数量，
     * 调试模式额外打印每个命中字段所属类、字段名与类型。
     * @param instance 查询标识，写入日志便于定位具体 hooker
     * @param onlyOne 是否预期只有一个结果；预期多个时传 false，避免误报 error
     * @param isDebug 为 true 时输出 debug 详情，否则只在多结果且 onlyOne 时报 error
     * @return 传入的列表本身
     */
    fun FieldDataList.checkDataList(
        instance: String, onlyOne: Boolean = true, isDebug: Boolean = false
    ): FieldDataList {
        when {
            isNullOrEmpty() -> YLog.error("$instance -> findField isNullOrEmpty")
            size != 1 && (isDebug || onlyOne) -> {
                if (isDebug) {
                    YLog.debug(
                        "$instance -> findField size ($size) | onlyOne: $onlyOne"
                    )
                } else YLog.error("$instance -> findField size ($size)")
                if (isDebug) forEachIndexed { index, it ->
                    YLog.debug(
                        "$instance -> findField ($index) | ${it.className} | ${it.fieldName} | ${it.typeName}"
                    )
                }
            }

            size == 1 -> if (isDebug) {
                val data = singleOrNull()
                YLog.debug("$instance -> findField Class -> ${data?.className}")
                YLog.debug(
                    "$instance -> findField Field -> ${data?.fieldName} | ${data?.typeName}"
                )
            }
        }
        return this
    }
}