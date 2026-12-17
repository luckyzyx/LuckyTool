package com.luckyzyx.luckytool.hook.scopes.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.appcompat.dialog.COUIAlertDialogBuilder
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.dp

/**
 * 自定义处理器页面介绍内容：支持替换顶部图片与三段介绍文字。
 * 在宿主设置进程内拦截 ProcessorDetailPreference.onBindViewHolder，绑定完成后按开关替换图片，
 * 并为三段文字挂上点击编辑弹窗、长按清除自定义文案的交互。
 */
@SuppressLint("DiscouragedApi")
object CustomProcessorPageIntroductionParameters : YukiBaseHooker() {

    /**
     * 读取图片 / 文字替换开关，定位处理器详情偏好项并拦截其 onBindViewHolder 的绑定后时机。
     */
    override fun onHook() {
        val replaceImage =
            preferences(ModulePrefs).getBoolean("custom_processor_image_path_switch", false)
        val imagePath = preferences(ModulePrefs).getString("customize_processor_image_path", "")
        val replaceText = preferences(ModulePrefs).getBoolean("custom_processor_introduction_text", false)

        //Source ProcessorDetailPreference
        "com.oplus.settings.feature.deviceinfo.processordetail.ProcessorDetailPreference".toClass()
            .resolve().apply {
                firstMethod { name = "onBindViewHolder" }.hook {
                    after {
                        val viewHolder = firstArg().get() ?: return@after
                        // 运行期只做安全查询：取不到上下文就跳过，不干扰正常绑定
                        val context = firstMethodOrNull { name = "getContext"; superclass() }
                            ?.of(instance)?.invoke<Context>() ?: return@after

                        // 开关打开时用自定义图片替换顶部图片；资源不存在或文件解码失败时保持原图
                        if (replaceImage) {
                            context.resources.getIdentifier(
                                "iv_top", "id",
                                this@CustomProcessorPageIntroductionParameters.packageName
                            ).takeIf { e -> e != 0 }?.let {
                                viewHolder.findViewOrNull<ImageView>(it)
                            }?.apply {
                                val bitmap = BitmapFactory.decodeFile(imagePath)
                                if (bitmap != null) {
                                    val drawableFactory = RoundedBitmapDrawableFactory.create(
                                        resources, bitmap
                                    )
                                    drawableFactory.cornerRadius = 12F.dp
                                    setImageDrawable(drawableFactory)
                                }
                            }
                        }

                        // 开关打开时为三段介绍文字挂上编辑交互；找不到对应 TextView 的段落跳过
                        if (replaceText) {
                            "tv_processor_description_1".let { key ->
                                context.resources.getIdentifier(
                                    key, "id",
                                    this@CustomProcessorPageIntroductionParameters.packageName
                                ).takeIf { e -> e != 0 }?.let {
                                    viewHolder.findViewOrNull<TextView>(it)
                                }?.setClickInfo(key)
                            }

                            "tv_processor_description_2".let { key ->
                                context.resources.getIdentifier(
                                    key, "id",
                                    this@CustomProcessorPageIntroductionParameters.packageName
                                ).takeIf { e -> e != 0 }?.let {
                                    viewHolder.findViewOrNull<TextView>(it)
                                }?.setClickInfo(key)
                            }

                            "tv_processor_description_3".let { key ->
                                context.resources.getIdentifier(
                                    key, "id",
                                    this@CustomProcessorPageIntroductionParameters.packageName
                                ).takeIf { e -> e != 0 }?.let {
                                    viewHolder.findViewOrNull<TextView>(it)
                                }?.setClickInfo(key)
                            }
                        }
                    }
                }
            }
    }

    /**
     * 在宿主 ViewHolder 上按资源 id 调用 findViewById；方法缺失或未命中时记录日志并返回 null。
     */
    private fun <T> Any.findViewOrNull(id: Int): T? {
        // 用 OrNull 查询避免回调内抛异常，失败即安全跳过
        val view = asResolver().firstMethodOrNull {
            name = "findViewById"; parameters(Int::class)
        }?.invoke<T>(id)
        if (view == null) {
            YLog.debug("CustomProcessorPageIntroductionParameters -> findViewById 缺失或未命中 id=$id")
        }
        return view
    }

    /**
     * 给介绍文字挂上交互：点击弹单行输入框编辑并持久化到模块偏好，长按清除自定义文案恢复宿主默认值。
     * 偏好键与传入的 [key] 一致，位于 `注册包名_lt_preferences` 私有文件中。
     */
    @SuppressLint("ApplySharedPref")
    private fun TextView.setClickInfo(key: String) {
        val sp = context.getSharedPreferences(
            context.packageName + "_lt_preferences", Context.MODE_PRIVATE
        )
        sp.getString(key, "").takeIf { e -> !e.isNullOrBlank() }?.let { text = it }
        setOnClickListener {
            // 弹窗构建与宿主对话框交互可能因版本差异抛错，整体兜底并记录日志
            runCatching {
                var editText: EditText? = null
                var dialog: Any? = null
                COUIAlertDialogBuilder(context, "COUIAlertDialog.SingleInput", hostClassLoader).apply {
                    setTitle(text)
                    setNegativeButton(android.R.string.cancel, null)
                    setPositiveButton(android.R.string.ok) { _, _ ->
                        // 输入框可能尚未创建，取不到时按空串处理，避免强转空值崩溃
                        val newText: CharSequence = editText?.text ?: ""
                        if (newText.isNotBlank()) {
                            text = newText
                            val edit = sp.edit()
                            edit.putString(key, newText.toString())
                            // 仅当持久化成功时才关闭弹窗，失败保留输入内容供重试
                            if (edit.commit()) dialog?.dismiss()
                        }
                    }
                    dialog = builder?.show()
                    editText = dialog?.getEditText("edit_text_1")
                    editText?.isSingleLine = false
                    editText?.maxLines = 5
                    editText?.setText(text)
                }
            }.onFailure {
                YLog.error("CustomProcessorPageIntroductionParameters -> 编辑介绍文字弹窗异常", it)
            }
        }
        setOnLongClickListener {
            runCatching {
                // 长按移除自定义文案并同步写盘，宿主随后显示默认介绍
                sp.edit(commit = true) { remove(key) }
            }.onFailure {
                YLog.error("CustomProcessorPageIntroductionParameters -> 清除介绍文字失败", it)
            }
            true
        }
    }
}