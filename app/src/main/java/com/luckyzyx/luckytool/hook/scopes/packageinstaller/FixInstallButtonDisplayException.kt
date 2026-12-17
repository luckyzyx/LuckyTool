package com.luckyzyx.luckytool.hook.scopes.packageinstaller

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import java.security.SecureRandom

/**
 * 修复安装页底部按钮不显示的 hooker 对象，运行在宿主安装器进程。
 *
 * 按钮视图在异常的 cts 状态下会把自己隐藏掉，导致底部操作按钮不可见；
 * 这里在按钮读取无障碍 ID 与文本前，先把 cts 复位为 true 并换一个新的随机数。
 */
object FixInstallButtonDisplayException : YukiBaseHooker() {

    /**
     * 挂点入口：分别为宿主安装器的两个按钮视图类挂上复位回调。
     * 每个类的目标方法与状态成员都在挂点阶段解析一次，失败时只记日志并跳过该类；
     * 运行期回调只复用已解析句柄，不再执行抛错式查找。
     */
    override fun onHook() {
        //Source ConfusedButton
        hookConfusedView("com.android.packageinstaller.oplus.view.ConfusedButton")
        //Source ConfusedTextView
        hookConfusedView("com.android.packageinstaller.oplus.view.ConfusedTextView")
    }

    /**
     * 为指定的按钮视图类挂载 cts 复位逻辑。
     *
     * 拦截视图的 getAccessibilityViewId 与 getText：在原方法执行前把 cts 置回 true，
     * 并给随机数字段写入新的 SecureRandom，让视图重新认为自己是正常状态。
     * 状态成员缺失（被裁剪或改名）时整类跳过；回调内部异常只记日志，不打断宿主取文本与无障碍 ID。
     */
    private fun hookConfusedView(className: String) {
        className.toClass().resolve().apply {
            //状态成员只在挂点阶段解析，回调里用 copy() 绑定每次传入的视图实例
            val setCts = firstMethodOrNull { name = "setCts" }
            val randomField = firstFieldOrNull { type = SecureRandom::class }
            if (setCts == null || randomField == null) {
                YLog.error(
                    "FixInstallButtonDisplayException -> state members not found in $className " +
                        "(setCts=${setCts != null}, secureRandom=${randomField != null})"
                )
                return
            }
            val resetState: (Any) -> Unit = { view ->
                runCatching {
                    setCts.copy().of(view).invoke(true)
                    randomField.copy().of(view).set(SecureRandom())
                }.onFailure {
                    YLog.error("FixInstallButtonDisplayException -> reset cts state failed", it)
                }
            }
            val accessibilityMethod = firstMethodOrNull { name = "getAccessibilityViewId" }
            if (accessibilityMethod != null) {
                accessibilityMethod.hook {
                    before { resetState(instance) }
                }
            } else {
                YLog.error("FixInstallButtonDisplayException -> getAccessibilityViewId not found in $className")
            }
            val textMethod = firstMethodOrNull { name = "getText" }
            if (textMethod != null) {
                textMethod.hook {
                    before { resetState(instance) }
                }
            } else {
                YLog.debug("FixInstallButtonDisplayException -> getText not found in $className")
            }
        }
    }
}