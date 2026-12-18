package com.luckyzyx.luckytool.utils

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.os.Build
import android.widget.Toast
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * 预测性返回手势开关。
 *
 * `ApplicationInfo.setEnableOnBackInvokedCallback` 不是公开 API，反射调用前需要经 HiddenApiBypass
 * 添加豁免；豁免申请失败时退回 best-effort（失败即静默忽略）。
 *
 * 自 targetSdk 提升到 37（>= 33）后，系统默认即为应用派发预测性返回回调；本工具据此在启动期
 * 把 `enable_predictive_back` 偏好同步到 ApplicationInfo。默认开启（opt-out）：偏好为 true 时
 * 保持系统默认的预测性返回，false 时回落旧返回。开关切换用 [applyImmediately] 即时生效。
 */
object PredictiveBackUtils {

    /** 当前系统是否达到反射改写预测性返回 flag 的版本门槛（Android 14 / API 34 及以上） */
    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    /**
     * 返回失败原因而不是静默吞掉：该 flag 是否真的写进去决定了系统是否再画预测性返回预览，
     * 排查“关掉开关后返回动画依旧缩放/虚化”时必须能区分「写入失败」和「系统不理会」。
     */
    fun apply(context: Context, enable: Boolean): Result<Unit> {
        if (!isSupported()) return Result.failure(IllegalStateException("SDK ${Build.VERSION.SDK_INT} 不支持预测性返回"))
        return runCatching {
            // 目标是系统隐藏 API，先为 ApplicationInfo 类添加豁免，避免被 hidden API 策略拦截
            HiddenApiBypass.addHiddenApiExemptions("Landroid/content/pm/ApplicationInfo;")
            classOf<ApplicationInfo>().resolve().firstMethod {
                name = "setEnableOnBackInvokedCallback"; parameters(classOf<Boolean>())
            }.of(context.applicationInfo).invoke(enable)
        }
    }

    /**
     * 即时生效：反射改写 ApplicationInfo 后重建当前 Activity。
     *
     * 该 flag 在 [android.view.Window] 构造时只读一次并缓存到 final 字段，
     * 因此仅改写 ApplicationInfo 不会影响已存在的窗口；必须重建 Activity 让新窗口
     * 重新读取更新后的 flag。仅用于设置页开关切换，进程启动期同步用 [apply]。
     */
    fun applyImmediately(context: Context, enable: Boolean) {
        if (!isSupported()) return
        val result = apply(context, enable)
        // 先把写入结果告知用户，再重建界面，避免重建打断提示展示
        Toast.makeText(
            context,
            if (result.isSuccess) "预测性返回：已写入 ${if (enable) "开启" else "关闭"}，界面已重建"
            else "预测性返回：写入失败 — ${result.exceptionOrNull()?.message}",
            Toast.LENGTH_LONG,
        ).show()
        context.findActivity()?.recreate()
    }

    /** 沿 ContextWrapper 链向上找到宿主 Activity；找不到时返回 null（调用方据此跳过重建） */
    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}