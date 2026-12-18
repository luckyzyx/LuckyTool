package com.luckyzyx.luckytool.hook.scopes.systemui

import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/** ConstraintLayout#PARENT_ID，写死 0 以免依赖 constraintlayout 编译期依赖 */
private const val CONSTRAINT_PARENT_ID = 0

/** 分离式（新版）通知中心头部：把顶部的日期与时钟改为居中显示 */
object CenterNotificationCenterHeaderDateTime : YukiBaseHooker() {

    /** 设置项键名：是否启用分离式通知中心头部日期时间居中 */
    private const val CENTER_DATETIME_KEY = "center_notification_center_header_datetime"

    /** 读取开关，开启后 hook 头部初始化方法，在初始化结束后把日期、时钟两个视图设为水平居中 */
    override fun onHook() {
        if (!preferences(ModulePrefs).getBoolean(CENTER_DATETIME_KEY, false)) return

        //Source OplusQSSimpleHeader（分离式通知中心头部，dateView / clockView 同属 settings_button_container 这个 ConstraintLayout）
        VariousClass(
            "com.oplusos.systemui.separate.OplusQSSimpleHeader",
            "com.oplus.systemui.separate.OplusQSSimpleHeader"
        ).toClass().resolve().apply {
            val onInitMethod = firstMethodOrNull { name = "onInit"; emptyParameters() }
            if (onInitMethod == null) {
                YLog.error("CenterNotificationCenterHeaderDateTime onInit method not found")
                return@apply
            }
            onInitMethod.hook {
                after {
                    //不写死控件 id：直接取头部持有的日期、时钟字段，取不到就跳过
                    listOf("dateView", "clockView").forEach { fieldName ->
                        val field = firstFieldOrNull { name = fieldName }
                        if (field == null) {
                            YLog.error("CenterNotificationCenterHeaderDateTime $fieldName field not found")
                            return@forEach
                        }
                        val view = field.of(instance).get<View>() ?: return@forEach
                        centerHorizontally(view)
                    }
                }
            }
        }
    }

    /**
     * 让 view 在其 ConstraintLayout 父容器里水平居中。
     * 同时给出 start / end 双向约束并把水平偏移设成 0.5，之后文字宽度变化（如 9:41 → 10:41）由约束自动重排，
     * 不需要每次测量后重算 translationX；LayoutParams 上没有这些字段（不是 ConstraintLayout）时静默跳过。
     */
    private fun centerHorizontally(view: View) {
        val params = view.layoutParams ?: return
        val resolver = params.asResolver()
        val startToStart = resolver.firstFieldOrNull { name = "startToStart" } ?: return
        val endToEnd = resolver.firstFieldOrNull { name = "endToEnd" } ?: return
        val horizontalBias = resolver.firstFieldOrNull { name = "horizontalBias" } ?: return
        startToStart.set(CONSTRAINT_PARENT_ID)
        endToEnd.set(CONSTRAINT_PARENT_ID)
        horizontalBias.set(0.5f)
        view.requestLayout()
    }
}