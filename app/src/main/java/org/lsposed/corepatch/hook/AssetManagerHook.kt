package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import android.os.Build
import com.highcapable.yukihookapi.extension.kavaref.toClass
import org.lsposed.corepatch.Config

/**
 * resources.arsc 存储限制绕过 hook（Android 11+）。
 *
 * 拦截 AssetManager.containsAllocatedTable()，开启“跳过资源 arsc 限制”时返回 false，
 * 使未按要求不压缩且 4 字节对齐存储 resources.arsc 的 APK 仍被视为可加载。
 */
object AssetManagerHook : BaseHook() {
    /** 当前 hooker 的显示名称。 */
    override val name = "AssetManagerHook"

    /** Android 11 以下无此限制直接跳过；11+ 定位 containsAllocatedTable 并在执行前改写结果。 */
    @SuppressLint("BlockedPrivateApi")
    override fun hook() {
        // containsAllocatedTable 只在 Android 11 起存在，低版本无需安装。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return

        val assetManagerClazz = "android.content.res.AssetManager".toClass()

        //Source AssetManager
        // Android 11+ 要求已安装 APK 的 resources.arsc 不压缩且按 4 字节对齐存储
        // https://cs.android.com/android/platform/superproject/+/android-11.0.0_r48:frameworks/base/core/java/android/content/res/AssetManager.java;l=828
        // public boolean containsAllocatedTable()
        val containsAllocatedTableMethod =
            assetManagerClazz.getDeclaredMethod("containsAllocatedTable")
        containsAllocatedTableMethod.hook {
            before {
                // 返回 false 即告知宿主没有（按新规范）分配的 arsc 表，从而放宽检查。
                if (Config.isBypassResourceArscRestrictionsEnabled()) {
                    result = false
                }
            }
        }
    }
}