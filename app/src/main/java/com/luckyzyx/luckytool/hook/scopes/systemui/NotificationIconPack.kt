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

    private val prefKey = "notification_icon_pack_enabled"

    private val iconProviderClass =
        "com.android.systemui.statusbar.notification.row.icon.NotificationRowIconViewInflaterFactory\$createIconProvider\$2"

    private val sbnClass = "android.service.notification.StatusBarNotification"

    private val contextClass = "android.content.Context"

    override fun onHook() {
        var enabled = preferences(ModulePrefs).getBoolean(prefKey, false)
        dataChannel.wait<Boolean>(prefKey) { enabled = it }
        YLog.info("NotificationIconPack 已加载，开关=$enabled")

        val provider = findIconProviderClass() ?: run {
            YLog.warn("NotificationIconPack: 找不到通知行图标提供者 $iconProviderClass")
            return
        }
        provider.resolve().apply {
            firstMethodOrNull { name = "getIconType"; emptyParameters() }?.intercept {
                if (!enabled) return@intercept proceed()
                //取不到图标包图标时保持宿主判断，避免把通知小图标换成应用图标
                if (themedIcon(instance) == null) return@intercept proceed()
                val type = proceed() as? Int ?: return@intercept proceed()
                if (type == 2) return@intercept type
                1
            }
            firstMethodOrNull { name = "getLauncherIcon"; emptyParameters() }?.intercept {
                if (!enabled) return@intercept proceed()
                themedIcon(instance) ?: proceed()
            }
        }
    }

    /** 取该行通知所属应用在图标包里的图标，取不到返回 null */
    private fun themedIcon(provider: Any): Any? {
        val context = provider.asResolver().firstFieldOrNull { type = contextClass }
            ?.of(provider)?.get<Context>() ?: return null
        val sbn = provider.asResolver().firstFieldOrNull { type = sbnClass }
            ?.of(provider)?.get<Any>() ?: return null
        val pkg = sbn.asResolver().firstMethod { name = "getPackageName"; emptyParameters() }
            .invoke<String>() ?: return null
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
            outer.declaredClasses
                .firstOrNull { it.name.contains("createIconProvider") }
                ?.let { it.name.toClass(it.classLoader) }
        }.getOrNull()
    }
}