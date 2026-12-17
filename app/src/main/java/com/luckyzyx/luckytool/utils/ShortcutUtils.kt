package com.luckyzyx.luckytool.utils

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import com.highcapable.kavaref.extension.classOf
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.data.ShortcutBean
import com.luckyzyx.luckytool.ui.activity.ShortcutActivity

/**
 * 应用快捷方式工具：生成内置快捷方式列表、维护动态快捷方式的启停，以及发起固定到桌面请求。
 * @property context 用于获取系统服务、解析资源与启动模块页面的上下文
 */
@Suppress("unused")
class ShortcutUtils(val context: Context) {

    /** 系统快捷方式服务，供动态快捷方式的读取与更新使用 */
    var shortcutManager = context.getSystemService(classOf<ShortcutManager>())

    /** 是否安装了 Oplus 游戏空间并声明其游戏盒子封面 Activity，决定是否提供游戏快捷方式 */
    private val existOplusGame =
        context.checkPackName("com.oplus.games") && context.checkResolveActivity(
            Intent().setClassName(
                "com.oplus.games",
                "business.compact.activity.GameBoxCoverActivity"
            )
        )

    /**
     * 获取内置快捷方式定义列表：为每项拼好启动 Intent，并过滤 key 或名称缺失的条目。
     * @receiver Context
     * @return ArrayList<ShortcutBean>
     */
    fun getDefaultShortcutBean(): ArrayList<ShortcutBean> {
        return ArrayList<ShortcutBean>().apply {
            add(
                ShortcutBean(
                    "module_shortcut_status_lsposed", "LSPosed", Icon.createWithResource(
                        context.packageName, android.R.mipmap.sym_def_app_icon
                    )
                )
            )
            if (existOplusGame) {
                add(
                    ShortcutBean(
                        "module_shortcut_status_oplusgames",
                        AppUtils(context).getAppLabel("com.oplus.games").toString(),
                        Icon.createWithResource(context.packageName, R.mipmap.oplusgames_icon)
                    )
                )
            }
            add(
                ShortcutBean(
                    "module_shortcut_status_chargingtest",
                    context.getString(R.string.charging_test),
                    Icon.createWithResource(
                        context.packageName, R.drawable.ic_baseline_charging_station_24
                    )
                )
            )
            add(
                ShortcutBean(
                    "module_shortcut_status_processmanager",
                    context.getString(R.string.process_manager),
                    Icon.createWithResource(context.packageName, android.R.mipmap.sym_def_app_icon)
                )
            )
            add(
                ShortcutBean(
                    "module_shortcut_status_performance",
                    context.getString(R.string.high_performance_mode),
                    Icon.createWithResource(
                        context.packageName, R.drawable.baseline_device_thermostat_24
                    )
                )
            )
            forEachIndexed { _, bean ->
                // 游戏空间快捷方式直接拉起宿主页面，其它项进入模块内的 ShortcutActivity 分发
                val intent = when (bean.key) {
                    "module_shortcut_status_oplusgames" -> Intent(Intent.ACTION_VIEW).apply {
                        putExtra("Shortcut", bean.key)
                        setClassName(
                            "com.oplus.games",
                            "business.compact.activity.GameBoxCoverActivity"
                        )
                    }

                    else -> Intent(Intent.ACTION_VIEW).apply {
                        setClass(context, classOf<ShortcutActivity>())
                        putExtra("Shortcut", bean.key)
                    }
                }
                bean.intent = intent
            }
            removeIf { it.key.isBlank() || it.label.isBlank() }
        }
    }

    /**
     * 读取当前已固定的动态快捷方式列表。
     * @return List<ShortcutInfo>
     */
    fun getEnabledShortcutList(): List<ShortcutInfo> {
        return shortcutManager.dynamicShortcuts
    }

    /**
     * 设置快捷方式启用状态：开启时保留已启用的条目并追加本次选中项，整体写回；
     * 关闭时仅按 ID 移除该项，避免开启一项时误关其它项。
     * @param bean ShortcutBean
     * @param status Boolean
     */
    fun setShortcutStatus(defBeans: ArrayList<ShortcutBean>, bean: ShortcutBean, status: Boolean) {
        if (status) {
            // 保留已开启的快捷方式，并加入本次勾选的快捷方式（避免开启单个时误开启全部）
            val enabledList = getEnabledShortcutList()
            val newList = ArrayList<ShortcutInfo>()
            defBeans.forEach { shortcutBean ->
                val findEnabled = enabledList.find { it.id == shortcutBean.key }
                if (findEnabled != null || shortcutBean.key == bean.key) {
                    newList.add(shortcutBean.toShortcutInfo(context))
                }
            }
            updateDynamicShortcuts(newList)
        } else {
            removeDynamicShortcuts(arrayListOf(bean.key))
        }
    }

    /**
     * 读取 Hide 组件的启用状态：默认或启用（0/1）视为模块图标可见，其余状态返回 false。
     * @receiver Context
     * @return Boolean
     */
    fun getAppIconStatus(): Boolean {
        return when (AppUtils(context).getComponentEnabled(
            ComponentName(context.packageName, "${context.packageName}.Hide")
        )) {
            0 -> true
            1 -> true
            else -> false
        }
    }

    /**
     * 按 id、名称、图标与启动 Intent 构造 ShortcutInfo；icon 或 intent 为空时不设置对应字段。
     * @receiver Context
     * @param id String
     * @param label String
     * @param icon Icon
     * @param intent Intent
     * @return ShortcutInfo
     */
    fun createShortcutInfo(id: String, label: String, icon: Icon?, intent: Intent?): ShortcutInfo {
        return ShortcutInfo.Builder(context, id).apply {
            setShortLabel(label)
            setIcon(icon)
            intent?.let { setIntent(it) }
        }.build()
    }

    /**
     * 请求把快捷方式固定到桌面，并传入系统广播回调用的 PendingIntent。
     * @see [ShortcutManager.requestPinShortcut]
     * @param shortcutInfo ShortcutInfo
     */
    fun requestPinShortcut(shortcutInfo: ShortcutInfo) {
        val intent = shortcutManager.createShortcutResultIntent(shortcutInfo)
        // targetSdk 31 起必须显式声明 PendingIntent 可变性，否则创建时直接抛 IllegalArgumentException
        val callback = PendingIntent.getBroadcast(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        shortcutManager.requestPinShortcut(shortcutInfo, callback.intentSender)
    }

    /**
     * 用给定列表整体替换动态快捷方式；系统拒绝时提示并记录日志，不向上抛异常。
     * @receiver Context
     * @param list Array<out ShortcutInfo>
     */
    private fun updateDynamicShortcuts(list: ArrayList<ShortcutInfo>) = try {
        shortcutManager.dynamicShortcuts = list
    } catch (t: Throwable) {
        context.showToast("Set Dynamic Shortcuts Error!")
        LogUtils.e("updateDynamicShortcuts", "${list.toList()}", t.toString(), true)
    }

    /**
     * 按快捷方式 ID 列表移除动态快捷方式。
     * @receiver Context
     * @param list Array<out String>
     */
    private fun removeDynamicShortcuts(list: ArrayList<String>) {
        shortcutManager.removeDynamicShortcuts(list)
    }
}