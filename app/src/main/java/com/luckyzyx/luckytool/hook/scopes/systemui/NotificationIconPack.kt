package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.scopes.systemui.iconpack.IconPackResolver
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 让通知行内的小图标使用桌面图标包里该应用的图标。
 *
 * 通知行图标由框架接口 `NotificationRowIconView.NotificationIconProvider` 供给，宿主给的实现有三个方法：
 * `getIconType()` 决定这一行画哪种图标（0 = 通知自带的小图标，1 = 应用图标，2 = bridged 通信类），
 * `getLauncherIcon()` 在类型为 1 时被调用来取应用图标。
 *
 * 因此这里做两件事：
 * 1. 类型不是 bridged 时改成 1，让宿主去取「应用图标」；
 * 2. 把取图标那一步换成图标包里的图，取不到再回退宿主行为。
 *
 * 只在图标包确实能给出这个应用的图时才改成 1：取不到时保持宿主原本的类型，
 * 避免把「本该显示通知小图标」的行统一换成应用图标。
 *
 * 图标本身按 [IconPackResolver] 的三层规则取，且是彩色原图——宿主只有在图标被判为灰度时才会上
 * 主题色滤镜（`NotificationIconMaterialWrapper`），彩色图会保持原样。
 */
object NotificationIconPack : YukiBaseHooker() {

    /** 通知图标包开关的 prefs 键；onHook 时读取，之后由 dataChannel 回调实时更新 */
    private val prefKey = "notification_icon_pack_enabled"

    /** 通知行图标提供者匿名类的完整类名，优先按它直接加载 */
    private val iconProviderClass =
        "com.android.systemui.statusbar.notification.row.icon.NotificationRowIconViewInflaterFactory\$createIconProvider\$2"

    /** 提供者中保存通知所属 StatusBarNotification 的字段类型，用于按类型取出通知对象 */
    private val sbnClass = "android.service.notification.StatusBarNotification"

    /** 提供者中保存 Context 的字段类型，用于读取应用图标与包名 */
    private val contextClass = "android.content.Context"

    /**
     * 读取开关并定位通知行图标提供者，拦截图标类型判断与图标获取两个入口：
     * 启用图标包时改用图标包图标，取不到或方法缺失则回退宿主原实现。
     */
    override fun onHook() {
        var enabled = preferences(ModulePrefs).getBoolean(prefKey, false)
        // 设置变化时实时更新开关，回调里只做赋值
        dataChannel.wait<Boolean>(prefKey) { enabled = it }
        YLog.info("NotificationIconPack 已加载，开关=$enabled")

        // 找不到提供者类时整项功能跳过，其余 hooker 不受影响
        val provider = findIconProviderClass() ?: run {
            YLog.warn("NotificationIconPack: 找不到通知行图标提供者 $iconProviderClass")
            return
        }
        //Source NotificationRowIconViewInflaterFactory
        provider.resolve().apply {
            // 决定每一行画哪种图标：非 bridged 且图标包能给出该应用的图时改为 1（应用图标）
            firstMethodOrNull { name = "getIconType"; emptyParameters() }?.intercept {
                if (!enabled) return@intercept proceed()
                //取不到图标包图标时保持宿主判断，避免把通知小图标换成应用图标
                if (themedIcon(instance) == null) return@intercept proceed()
                val type = proceed() as? Int ?: return@intercept proceed()
                // bridged 通信类图标保持宿主类型
                if (type == 2) return@intercept type
                1
            } ?: YLog.error("NotificationIconPack: getIconType not found, skip")
            // 取应用图标时替换为图标包里的图，取不到回退宿主原实现
            firstMethodOrNull { name = "getLauncherIcon"; emptyParameters() }?.intercept {
                if (!enabled) return@intercept proceed()
                themedIcon(instance) ?: proceed()
            } ?: YLog.error("NotificationIconPack: getLauncherIcon not found, skip")
        }
    }

    /**
     * 取该行通知所属应用在图标包里的图标，取不到返回 null。
     * 在运行期回调中执行，实例字段与通知方法都用 *OrNull 查找，缺失时记日志并返回 null，
     * 由调用方回退到宿主原实现。
     */
    private fun themedIcon(provider: Any): Any? {
        //asResolver() 已在配置里绑定当前实例，取出的 resolver 不能再调 of()，否则会抛 Instance already set
        val context = provider.asResolver().firstFieldOrNull { type = contextClass }
            ?.get<Context>() ?: run {
            YLog.error("NotificationIconPack: Context 字段缺失，回退宿主图标")
            return null
        }
        val sbn = provider.asResolver().firstFieldOrNull { type = sbnClass }
            ?.get<Any>() ?: run {
            YLog.error("NotificationIconPack: StatusBarNotification 字段缺失，回退宿主图标")
            return null
        }
        val pkg = sbn.asResolver().firstMethodOrNull { name = "getPackageName"; emptyParameters() }
            ?.invoke<String>() ?: run {
            YLog.error("NotificationIconPack: getPackageName 方法缺失，回退宿主图标")
            return null
        }
        return IconPackResolver.iconFor(context, pkg)
    }

    /**
     * 图标提供者编译后是「函数内的匿名类」，名字带下标（`$createIconProvider$2`），换版本可能变成别的下标。
     * 名字取不到时按外层工厂的嵌套类兜底：认方法名，不认下标。
     */
    private fun findIconProviderClass(): Class<*>? {
        runCatching { iconProviderClass.toClass() }.getOrNull()?.let { return it }
        return runCatching {
            val outer = "com.android.systemui.statusbar.notification.row.icon.NotificationRowIconViewInflaterFactory"
                .toClass()
            // 按嵌套类名中的 createIconProvider 关键字定位匿名提供者类，再用其自身类加载器取回
            outer.declaredClasses
                .firstOrNull { it.name.contains("createIconProvider") }
                ?.let { it.name.toClass(it.classLoader) }
        }.getOrNull()
    }
}