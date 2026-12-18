package com.luckyzyx.luckytool.hook.scopes.exsystemservice

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 屏蔽「安全警告」弹窗（anti_root_dialog）。
 *
 * 触发链路：内核侧判定有提权或破坏行为 -> oplus_kevent 走 binder 调 anti_root_dialog ->
 * IAntiRootDialog.displayDialog(uid) -> Handler 取 uid -> 构造 COUI 对话框（标题「安全警告」）。
 * 宿主类名与成员名全混淆，只有 displayDialog 实现体内留了一条固定 Debug 日志，因此按该字符串定位。
 * 拦在 displayDialog 入口，后续 uid 分支（普通提示 / 强制重启提示）都不会再走到。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位弹窗方法
 */
class RemoveAntiRootDialog(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位与日志输出共用到的固定字符串和日志标签 */
    companion object {

        /** displayDialog(int uid) 实现体里的 Debug 日志，只取单词做包含匹配 */
        private const val DISPLAY_DIALOG_LOG = "displayDialog"

        /** 本 hook 日志标签，用于定位查询日志与失败记录 */
        private const val LOG_NAME = "RemoveAntiRootDialog"
    }

    /** 先按日志字符串定位类，再在类内匹配 displayDialog(Int) 并跳过原实现 */
    override fun onHook() {
        //先按字符串定位到类，再在类内挑 displayDialog(int)，避免同名字符串跨类撞车
        dexKitBridge.findClass {
            matcher {
                usingStrings(DISPLAY_DIALOG_LOG)
            }
        }.apply {
            checkDataList("$LOG_NAME find displayDialog class")
            findMethod {
                matcher {
                    usingStrings(DISPLAY_DIALOG_LOG)
                    paramTypes(classOf<Int>())
                    returnType(Void.TYPE)
                }
            }.apply {
                checkDataList("$LOG_NAME find displayDialog")
                //可能匹配到多个实现，取唯一命中；未命中时记录日志并放弃挂载
                singleOrNull()?.let { data ->
                    data.className.toClass().resolve().apply {
                        //跳过原实现即不再向 Handler 投递弹窗消息，binder 调用方仍拿到正常返回
                        firstMethod {
                            name = data.methodName
                            parameters(Int::class)
                        }.intercept { null }
                    }
                } ?: YLog.error("$LOG_NAME -> 未找到 displayDialog 方法")
            }
        }
    }
}