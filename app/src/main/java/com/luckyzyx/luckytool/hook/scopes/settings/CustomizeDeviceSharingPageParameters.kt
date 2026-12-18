package com.luckyzyx.luckytool.hook.scopes.settings

import android.annotation.SuppressLint
import android.app.Activity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.allViews
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.appcompat.dialog.COUIAlertDialogBuilder
import com.luckyzyx.luckytool.utils.safeOfNull

/**
 * 自定义设备共享页的参数文案。
 * 在宿主设置进程内拦截 ShareAboutPhoneActivity.onCreate，页面创建后遍历共享区域内的文本控件，
 * 为除“分享图片”以外的占位文字挂上点击编辑弹窗，允许当场改写显示内容。
 */
object CustomizeDeviceSharingPageParameters : YukiBaseHooker() {

    /**
     * 定位共享关于手机页，在 onCreate 之后查找 share_view 容器并为其中的 TextView 挂上编辑交互。
     */
    @SuppressLint("DiscouragedApi")
    override fun onHook() {
        //Source ShareAboutPhoneActivity
        "com.oplus.settings.feature.deviceinfo.aboutphone.ShareAboutPhoneActivity".toClass()
            .resolve().apply {
            firstMethod { name = "onCreate" }.hook {
                after {
                    // 实例类型不符或页面缺少 share_view 时保持原样
                    val activity = instance as? Activity ?: return@after
                    val shareViewId = activity.resources.getIdentifier(
                        "share_view", "id", this@CustomizeDeviceSharingPageParameters.packageName
                    ).takeIf { it != 0 } ?: return@after
                    val shareView = activity.findViewById<ViewGroup>(shareViewId) ?: return@after
                    shareView.allViews.forEachIndexed { _, view ->
                        if (view is TextView) {
                            // 资源名取不到（如动态创建的 View）时跳过，不猜测其用途
                            val name = safeOfNull {
                                activity.resources.getResourceEntryName(view.id)
                            }
                            // “分享图片”是功能入口而非参数文案，排除在可编辑文本之外
                            if (name != "share_picture") view.setClickInfo()
                        }
                    }
                }
            }
        }
    }

    /**
     * 给 TextView 挂点击编辑弹窗：标题取当前显示文本，确认后把输入内容写回文本（空白时写入单个空格占位）。
     */
    private fun TextView.setClickInfo() {
        setOnClickListener {
            // 宿主单输入弹窗的构建与调用可能因版本差异抛错，整体兜底并记录日志
            runCatching {
                var editText: EditText? = null
                var dialog: Any? = null
                COUIAlertDialogBuilder(context, "COUIAlertDialog.SingleInput", hostClassLoader).apply {
                    setTitle(text)
                    setNegativeButton(android.R.string.cancel, null)
                    setPositiveButton(android.R.string.ok) { _, _ ->
                        // 输入框可能尚未创建，取不到时按空串处理，避免强转空值崩溃
                        val newText: CharSequence = editText?.text ?: ""
                        text = newText.ifBlank { " " }
                        dialog?.dismiss()
                    }
                    dialog = builder?.show()
                    editText = dialog?.getEditText("edit_text_1")
                    editText?.isSingleLine = false
                    editText?.maxLines = 5
                    editText?.setText(text)
                }
            }.onFailure {
                YLog.error("CustomizeDeviceSharingPageParameters -> 编辑参数弹窗异常", it)
            }
        }
    }
}