package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Intent
import android.os.Handler
import android.telephony.SubscriptionManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.SDK
import java.lang.ref.WeakReference

/**
 * 长按快捷设置磁贴时打开指定页面。
 *
 * 按 Android 版本在 QSTileImpl 上分流：A13 走 mClickHandler 发空消息，其它版本走 mHandler 带坐标引用消息；
 * 另外拦截蜂窝网络磁贴的长按 Intent，在未锁定 SIM 时改为打开运营商网络设置。
 */
object LongPressTileOpenThePage : YukiBaseHooker() {
    /** 模块入口：按 SDK 版本装载 QSTileImpl 长按 hook，并安装蜂窝磁贴长按 Intent 的 hook。 */
    override fun onHook() {
        if (SDK == A13) loadHooker(LongPressTileV13)
        else loadHooker(LongPressTile)

        loadHooker(HookCellularTileIntent)
    }

    /** Android 13 之前 QSTileImpl 的长按处理：用 mHandler 投递携带点击坐标弱引用的消息。 */
    object LongPressTile : YukiBaseHooker() {
        /** 拦截 QSTileImpl.longClick，向 mHandler 发送长按消息并跳过原实现；字段缺失时保留原实现。 */
        override fun onHook() {
            //Source QSTileImpl
            "com.android.systemui.qs.tileimpl.QSTileImpl".toClass().resolve().apply {
                firstMethod { name = "longClick";parameterCount = 1 }.hook {
                    before {
                        // mHandler 是投递长按消息的唯一通道，取不到时无法通知宿主，回退原实现
                        val handler = runCatching {
                            firstFieldOrNull { name = "mHandler" }?.of(instance)?.get<Handler>()
                        }.getOrNull()
                        if (handler == null) {
                            YLog.error("LongPressTileOpenThePage: mHandler not found, fallback to original")
                            return@before
                        }
                        handler.obtainMessage(4, 0, 0, WeakReference(firstArg().get()))
                            ?.sendToTarget()
                        result = null
                    }
                }
            }
        }
    }

    /** Android 13 及以上 QSTileImpl 的长按处理：用 mClickHandler 发送空消息 4。 */
    object LongPressTileV13 : YukiBaseHooker() {
        /** 拦截 QSTileImpl.longClick，向 mClickHandler 发送长按消息并跳过原实现；字段缺失时保留原实现。 */
        override fun onHook() {
            //Source QSTileImpl
            "com.android.systemui.qs.tileimpl.QSTileImpl".toClass().resolve().apply {
                firstMethod { name = "longClick";parameterCount = 1 }.hook {
                    before {
                        // mClickHandler 缺失时无法触发长按，回退原实现避免宿主行为被静默跳过
                        val handler = runCatching {
                            firstFieldOrNull { name = "mClickHandler" }?.of(instance)?.get<Handler>()
                        }.getOrNull()
                        if (handler == null) {
                            YLog.error("LongPressTileOpenThePage: mClickHandler not found, fallback to original")
                            return@before
                        }
                        handler.sendEmptyMessage(4)
                        result = null
                    }
                }
            }
        }
    }

    /**
     * 蜂窝网络磁贴的长按 Intent：未锁定 SIM 时改为打开「网络运营商设置」。
     * 宿主类名在 C13 / C14 不同，用 [VariousClass] 兼容两个版本。
     */
    object HookCellularTileIntent : YukiBaseHooker() {
        /** 拦截 OplusCellularTile.getLongClickIntent：锁定 SIM 或状态字段缺失时保留原 Intent，否则返回运营商设置 Intent。 */
        override fun onHook() {
            //Source OplusCellularTile
            VariousClass(
                "com.oplusos.systemui.qs.tiles.OplusCellularTile", //C13
                "com.oplus.systemui.qs.tiles.OplusCellularTile" //C14
            ).toClass().resolve().apply {
                firstMethod { name = "getLongClickIntent" }.hook {
                    before {
                        // 依赖字段缺失时无法判断是否锁定 SIM，回退原实现，避免强制进入错误分支
                        val mLockSimState = runCatching {
                            firstFieldOrNull { name = "mLockSimState" }?.of(instance)
                                ?.get<Boolean>()
                        }.getOrNull()
                        if (mLockSimState == null) {
                            YLog.error("LongPressTileOpenThePage: mLockSimState not found, fallback to original")
                            return@before
                        }
                        if (mLockSimState) return@before
                        val intent = Intent("android.settings.NETWORK_OPERATOR_SETTINGS")
                        val subId = SubscriptionManager.getDefaultDataSubscriptionId()
                        if (subId != -1) intent.putExtra("android.provider.extra.SUB_ID", subId)
                        result = intent
                    }
                }
            }
        }
    }
}