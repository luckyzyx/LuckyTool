package com.luckyzyx.luckytool.hook.scopes.systemui

import android.annotation.SuppressLint
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.provider.Settings
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.createInstance
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.sysui.DependencyUtils
import com.luckyzyx.luckytool.hook.utils.sysui.FlavorOneFeatureUtils
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 在电源菜单里显示「手动锁定」按钮。
 *
 * 宿主只在未设置安全锁的情况下决定是否显示该项，这里在电源菜单初始化/显示时重新计算：
 * 设备满足显示条件（未锁定、强认证状态允许、非儿童/学习模式等）就把 mShouldShowManuallyLock 置 true
 * 并打开手动锁定开关，否则置 false。同时同步面板状态并在解锁流程结束时清除手动锁定标记。
 *
 * Android 15 起入口改为 initManuallyLock / setForManuallyLock；更早版本走构造器与 showOrHideDialog 里的字段同步。
 * FlavorOne 设备不处理。
 */
object ShowManualLockButtonPowerMenu : YukiBaseHooker() {

    /** 日志统一前缀 */
    private const val TAG = "ShowManualLockButtonPowerMenu"

    /** 宿主 OsBinderCacheUtils 的类名，用于取当前系统用户 id */
    val OsBinderCacheUtils = "com.android.systemui.oplusutils.OsBinderCacheUtils"

    /** 宿主 LockPatternUtils 的类名，用于创建实例并查询强认证状态 */
    val LockPatternUtils = "com.android.internal.widget.LockPatternUtils"

    /** 读取系统版本：Android 15 起装载新的手动锁定入口实现，更早装载旧版字段同步实现。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (osCode >= 35) loadHooker(ManualLockButton)
        else loadHooker(ManualLockButtonV14)
    }

    /** 判断当前是否 FlavorOne 设备；查询失败按非 FlavorOne 处理，保持常规逻辑。 */
    private fun isFlavorOneDevice(loader: ClassLoader?): Boolean =
        runCatching { FlavorOneFeatureUtils(loader).isFlavorOneDevice() == true }.getOrDefault(false)

    /** 读取当前系统用户 id；宿主类或方法缺失时返回 null，由调用方放弃本次修改。 */
    private fun getCurrentUserId(): Int? = runCatching {
        OsBinderCacheUtils.toClass().resolve()
            .firstMethodOrNull { name = "getCurrentUserId" }?.invoke<Int>()
    }.onFailure { YLog.debug("$TAG getCurrentUserId failed", it) }.getOrNull()

    /** 读取指定用户的强认证状态；类或方法缺失时返回 null，调用方据此跳过改动。 */
    private fun getStrongAuthForUser(context: Context, userId: Int): Int? = runCatching {
        LockPatternUtils.toClass().createInstance(context, isPublic = false)
            .asResolver()
            .firstMethodOrNull { name = "getStrongAuthForUser" }
            ?.invoke<Int>(userId)
    }.onFailure { YLog.debug("$TAG getStrongAuthForUser failed", it) }.getOrNull()

    /**
     * Android 15 及以上的手动锁定实现。
     *
     * hook ShutdownViewControl 的手动锁定初始化、OplusGlobalActionsDialog 的显示流程、
     * KeyguardUpdateMonitor 的构造与 setKeyguardGoingAway、KeyguardViewMediator 的解锁动画结束回调，
     * 在显示前重新计算按钮可见性，并在解锁完成时清除手动锁定状态。
     */
    object ManualLockButton : YukiBaseHooker() {

        /** 在电源菜单初始化和解锁流程的各个回调里维护手动锁定按钮的可见性与状态。 */
        @SuppressLint("MissingPermission")
        override fun onHook() {
            //Source ShutdownViewControl
            "com.oplus.systemui.shutdown.ShutdownViewControl".toClass().resolve().apply {
                firstConstructor { parameters(Context::class) }.hook {
                    after {
                        // FlavorOne 设备布局不同，不处理
                        if (isFlavorOneDevice(hostClassLoader)) return@after
                        val context = firstArg().get<Context>() ?: return@after
                        // 运行期回调里全部走 *OrNull：任一宿主依赖缺失就放弃改动，保持宿主原逻辑
                        val isManuallyLockedOn = getManuallyLockedStatus() ?: return@after
                        val currentUserId = getCurrentUserId() ?: return@after
                        val strongAuthForUser = getStrongAuthForUser(context, currentUserId)
                            ?: return@after
                        // 儿童模式与学习中心同时开启时不允许手动锁定
                        val isChildren = runCatching {
                            Settings.Global.getInt(
                                context.contentResolver, "children_mode_on", 0
                            ) == 1
                        }.getOrDefault(false)
                        val isStudy = runCatching {
                            Settings.Global.getInt(
                                context.contentResolver, "STUDY_CENTER_MODE", 0
                            ) == 1
                        }.getOrDefault(false)
                        val canBeSeen = runCatching { manuallyLockCanBeSeen(context) }
                            .getOrDefault(false)
                        if (canBeSeen && !isManuallyLockedOn && strongAuthForUser != 1 && (!isChildren || !isStudy)) {
                            firstFieldOrNull { name = "mShouldShowManuallyLock" }?.of(instance)
                                ?.set(true) ?: YLog.debug("$TAG mShouldShowManuallyLock not found")
                            firstFieldOrNull { name = "mOplusShutdownView" }?.of(instance)
                                ?.get<Any?>()?.asResolver()?.firstMethodOrNull {
                                    name = "setManuallyLockEnable"; parameters(Boolean::class)
                                }?.invoke(true)
                        } else {
                            firstFieldOrNull { name = "mShouldShowManuallyLock" }?.of(instance)
                                ?.set(false) ?: YLog.debug("$TAG mShouldShowManuallyLock not found")
                            firstFieldOrNull { name = "mOplusShutdownView" }?.of(instance)
                                ?.get<Any?>()?.asResolver()?.firstMethodOrNull {
                                    name = "setManuallyLockEnable"
                                }?.invoke(false)
                        }
                    }
                }
            }

            //Source OplusGlobalActionsDialog
            "com.oplus.systemui.shutdown.OplusGlobalActionsDialog".toClass().resolve().apply {
                firstMethod { name = "showOrHideDialog" }.hook {
                    after {
                        if (isFlavorOneDevice(hostClassLoader)) return@after
                        // 把面板里的锁屏工具对象、对话框和关闭视图控制同步给扩展对象，并挂上监听器
                        val mExt = firstFieldOrNull { name = "mExt" }?.of(instance)
                            ?.get<Any?>() ?: return@after
                        val listener = mExt.asResolver()
                            .firstFieldOrNull { name = "mOnManuallyLock" }?.get<Any?>()
                        val mLockPatternUtils = firstFieldOrNull { name = "mLockPatternUtils" }
                            ?.of(instance)?.get<Any?>()
                        runCatching {
                            mExt.asResolver().firstFieldOrNull { name = "mLockPatternUtils" }
                                ?.set(mLockPatternUtils)
                        }.onFailure { YLog.debug("$TAG sync mLockPatternUtils failed", it) }
                        val mDialog = firstFieldOrNull { name = "mDialog" }?.of(instance)
                            ?.get<Any?>()
                        runCatching {
                            mExt.asResolver().firstFieldOrNull { name = "mDialog" }?.set(mDialog)
                        }.onFailure { YLog.debug("$TAG sync mDialog failed", it) }
                        val mShutdownViewControl = firstFieldOrNull { name = "mShutdownViewControl" }
                            ?.of(instance)?.get<Any?>()
                        runCatching {
                            mShutdownViewControl?.asResolver()?.firstMethodOrNull {
                                name = "setOnManuallyLockListener"
                            }?.invoke(listener)
                        }.onFailure { YLog.debug("$TAG setOnManuallyLockListener failed", it) }
                    }
                }
            }

            //Source KeyguardUpdateMonitor
            "com.android.keyguard.KeyguardUpdateMonitor".toClass().resolve().apply {
                firstConstructor().hook {
                    after {
                        if (isFlavorOneDevice(hostClassLoader)) return@after
                        val mContext = firstFieldOrNull { name = "mContext" }?.of(instance)
                            ?.get<Context>() ?: return@after
                        val mHandler = firstFieldOrNull { name = "mHandler" }?.of(instance)
                            ?.get<Handler>() ?: return@after
                        // 宿主手动锁定对象的 onCreate 只应在锁屏监控初始化时调用一次
                        runCatching {
                            getOplusManuallyLock()?.asResolver()?.firstMethodOrNull {
                                name = "onCreate"
                            }?.invoke(mContext, mHandler)
                        }.onFailure { YLog.debug("$TAG OplusManuallyLock.onCreate failed", it) }
                    }
                }
                firstMethod { name = "setKeyguardGoingAway" }.hook {
                    before {
                        if (isFlavorOneDevice(hostClassLoader)) return@before
                        val isManuallyLockedOn = getManuallyLockedStatus() ?: return@before
                        val bool = firstArg().get<Boolean>() ?: false
                        // 锁屏即将退场（解锁）时清掉手动锁定标记，避免下次亮屏仍处于已锁定态
                        if (bool && isManuallyLockedOn) setManuallyLockedStatus(false)
                    }
                }
            }

            //Source KeyguardViewMediator
            "com.android.systemui.keyguard.KeyguardViewMediator".toClass().resolve().apply {
                firstMethod { name = "handleStartKeyguardExitAnimation" }.hook {
                    after {
                        if (isFlavorOneDevice(hostClassLoader)) return@after
                        val isManuallyLockedOn = getManuallyLockedStatus() ?: return@after
                        // 解锁动画结束同样代表用户已离开锁屏，清掉手动锁定标记
                        if (isManuallyLockedOn) setManuallyLockedStatus(false)
                    }
                }
            }
        }
    }

    /**
     * Android 14 及以下的手动锁定实现。
     *
     * hook ShutdownViewControl.initManuallyLock、OplusGlobalActionsDialog.showOrHideDialog、
     * KeyguardUpdateMonitor 与 KeyguardViewMediator，在初始化时计算可见性并同步手动锁定状态。
     */
    object ManualLockButtonV14 : YukiBaseHooker() {

        /** 在电源菜单初始化与解锁流程回调里维护手动锁定按钮的可见性与状态。 */
        override fun onHook() {
            //Source ShutdownViewControl
            "com.oplus.systemui.shutdown.ShutdownViewControl".toClass().resolve().apply {
                firstMethod { name = "initManuallyLock" }.hook {
                    after {
                        if (isFlavorOneDevice(hostClassLoader)) return@after
                        val context = firstArg().get<Context>() ?: return@after
                        // 运行期回调里全部走 *OrNull：任一步缺失就跳过，保持宿主默认行为
                        val manuallyLockCanBeSeen = firstMethodOrNull {
                            name = "manuallyLockCanBeSeen"
                        }?.of(instance)?.invoke<Boolean>(context) ?: run {
                            YLog.debug("$TAG manuallyLockCanBeSeen not found")
                            return@after
                        }
                        val isManuallyLockedOn = getManuallyLockedStatus() ?: return@after
                        val currentUserId = getCurrentUserId() ?: return@after
                        val strongAuthForUser = getStrongAuthForUser(context, currentUserId)
                            ?: return@after
                        val isChildren = runCatching {
                            Settings.Global.getInt(
                                context.contentResolver, "children_mode_on", 0
                            ) == 1
                        }.getOrDefault(false)
                        val isStudy = runCatching {
                            Settings.Global.getInt(
                                context.contentResolver, "STUDY_CENTER_MODE", 0
                            ) == 1
                        }.getOrDefault(false)
                        if (manuallyLockCanBeSeen && !isManuallyLockedOn && strongAuthForUser != 1 && (!isChildren || !isStudy)) {
                            firstFieldOrNull { name = "mShouldShowManuallyLock" }?.of(instance)
                                ?.set(true) ?: YLog.debug("$TAG mShouldShowManuallyLock not found")
                            firstFieldOrNull { name = "mOplusShutdownView" }?.of(instance)
                                ?.get<Any?>()?.asResolver()?.firstMethodOrNull {
                                    name = "setManuallyLockEnable"; parameters(Boolean::class)
                                }?.invoke(true)
                        } else {
                            firstFieldOrNull { name = "mShouldShowManuallyLock" }?.of(instance)
                                ?.set(false) ?: YLog.debug("$TAG mShouldShowManuallyLock not found")
                            firstFieldOrNull { name = "mOplusShutdownView" }?.of(instance)
                                ?.get<Any?>()?.asResolver()?.firstMethodOrNull {
                                    name = "setManuallyLockEnable"
                                }?.invoke(false)
                        }
                    }
                }
            }

            //Source OplusGlobalActionsDialog
            "com.oplus.systemui.shutdown.OplusGlobalActionsDialog".toClass().resolve().apply {
                firstMethod { name = "showOrHideDialog" }.hook {
                    after {
                        if (isFlavorOneDevice(hostClassLoader)) return@after
                        // 把对话框相关对象交给扩展对象并注册手动锁定回调
                        val mExt = firstFieldOrNull { name = "mExt" }?.of(instance)
                            ?.get<Any?>() ?: return@after
                        val mLockPatternUtils = firstFieldOrNull { name = "mLockPatternUtils" }
                            ?.of(instance)?.get<Any?>()
                        val mDialog = firstFieldOrNull { name = "mDialog" }?.of(instance)
                            ?.get<Any?>()
                        val mShutdownViewControl = firstFieldOrNull { name = "mShutdownViewControl" }
                            ?.of(instance)?.get<Any?>()
                        runCatching {
                            mExt.asResolver().firstMethodOrNull { name = "setForManuallyLock" }
                                ?.invoke(mLockPatternUtils, mDialog, mShutdownViewControl)
                            mExt.asResolver().firstMethodOrNull { name = "registerForManuallyLock" }
                                ?.invoke()
                        }.onFailure { YLog.debug("$TAG setForManuallyLock failed", it) }
                    }
                }
            }

            //Source KeyguardUpdateMonitor
            "com.android.keyguard.KeyguardUpdateMonitor".toClass().resolve().apply {
                firstConstructor().hook {
                    after {
                        if (isFlavorOneDevice(hostClassLoader)) return@after
                        val mContext = firstFieldOrNull { name = "mContext" }?.of(instance)
                            ?.get<Context>() ?: return@after
                        val mHandler = firstFieldOrNull { name = "mHandler" }?.of(instance)
                            ?.get<Handler>() ?: return@after
                        runCatching {
                            getOplusManuallyLock()?.asResolver()?.firstMethodOrNull {
                                name = "onCreate"
                            }?.invoke(mContext, mHandler)
                        }.onFailure { YLog.debug("$TAG OplusManuallyLock.onCreate failed", it) }
                    }
                }
                firstMethod { name = "setKeyguardGoingAway" }.hook {
                    before {
                        if (isFlavorOneDevice(hostClassLoader)) return@before
                        val isManuallyLockedOn = getManuallyLockedStatus() ?: return@before
                        val bool = firstArg().get<Boolean>() ?: false
                        if (bool && isManuallyLockedOn) setManuallyLockedStatus(false)
                    }
                }
            }

            //Source KeyguardViewMediator
            "com.android.systemui.keyguard.KeyguardViewMediator".toClass().resolve().apply {
                firstMethod { name = "handleStartKeyguardExitAnimation" }.hook {
                    after {
                        if (isFlavorOneDevice(hostClassLoader)) return@after
                        val isManuallyLockedOn = getManuallyLockedStatus() ?: return@after
                        if (isManuallyLockedOn) setManuallyLockedStatus(false)
                    }
                }
            }
        }
    }

    /**
     * 判断当前设备是否具备显示手动锁定按钮的条件：已录入人脸或指纹且对应系统开关打开，
     * 指纹同时未被设备策略禁用。
     */
    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun manuallyLockCanBeSeen(context: Context): Boolean {
        val currentUserId = getCurrentUserId() ?: 0
        // 人脸：已录入模板且人脸解锁开关打开
        val faceManager = context.getSystemService("face")
        val hasEnrolledTemplates = runCatching {
            faceManager?.asResolver()?.firstMethodOrNull {
                name = "hasEnrolledTemplates"; parameters(Int::class)
            }?.invoke<Boolean>(currentUserId) ?: false
        }.getOrDefault(false)
        val z = faceManager != null && hasEnrolledTemplates && runCatching {
            Settings.Secure.getInt(
                context.contentResolver, "oplus_customize_face_unlock_switch", -1
            ) == 1
        }.getOrDefault(false)
        // 指纹：硬件存在、已录入、开关打开且未被设备策略禁用
        val i2 = runCatching {
            Settings.Secure.getInt(
                context.contentResolver, "oplus_customize_fingerprint_unlock_switch", -1
            )
        }.getOrDefault(-1)
        val fingerprintManager = context.getSystemService("fingerprint")
        val isHardwareDetected = runCatching {
            fingerprintManager?.asResolver()?.firstMethodOrNull {
                name = "isHardwareDetected"; emptyParameters()
            }?.invoke<Boolean>() ?: false
        }.getOrDefault(false)
        val hasEnrolledFingerprints = runCatching {
            fingerprintManager?.asResolver()?.firstMethodOrNull {
                name = "hasEnrolledFingerprints"; parameters(Int::class)
            }?.invoke<Boolean>(currentUserId) ?: false
        }.getOrDefault(false)
        return z || (isHardwareDetected && hasEnrolledFingerprints && i2 == 1 && !isFpDisabledByDPM(
            context,
            currentUserId
        ))
    }

    /** 查询设备策略是否禁用了该用户的锁屏指纹（getKeyguardDisabledFeatures 的 32 位标志）；查询失败按未禁用处理。 */
    private fun isFpDisabledByDPM(context: Context, userId: Int): Boolean {
        val service = context.getSystemService(classOf<DevicePolicyManager>())
        val getKeyguardDisabledFeatures = runCatching {
            service.asResolver().firstMethodOrNull {
                name = "getKeyguardDisabledFeatures"; parameters(ComponentName::class, Int::class)
            }?.invoke<Int>(null, userId) ?: 0
        }.getOrDefault(0)
        return (getKeyguardDisabledFeatures and 32) != 0
    }

    /** 通过 DependencyUtils 取宿主的 OplusManuallyLockEx 实例；宿主类/依赖缺失或调用失败时返回 null。 */
    private fun getOplusManuallyLock(): Any? {
        val loader = hostClassLoader ?: return null
        val shutDownDependency = "com.android.systemui.shutdown.ShutDownDependencyEx"
            .toClassOrNull(loader) ?: return null
        return runCatching {
            val dependency = DependencyUtils(loader, true).getDependency(shutDownDependency)
            dependency?.asResolver()?.firstMethodOrNull { name = "getOplusManuallyLockEx" }?.invoke()
        }.onFailure { YLog.debug("$TAG getOplusManuallyLock failed", it) }.getOrNull()
    }

    /** 读取宿主当前是否处于手动锁定开启状态；宿主对象或方法缺失时返回 null。 */
    private fun getManuallyLockedStatus(): Boolean? {
        return runCatching {
            getOplusManuallyLock()?.asResolver()?.firstMethodOrNull {
                name = "isManuallyLockedOn"
            }?.invoke<Boolean>()
        }.onFailure { YLog.debug("$TAG getManuallyLockedStatus failed", it) }.getOrNull()
    }

    /** 写入宿主的手动锁定开启状态；宿主对象或方法缺失时跳过。 */
    @Suppress("SameParameterValue")
    private fun setManuallyLockedStatus(status: Boolean) {
        runCatching {
            getOplusManuallyLock()?.asResolver()?.firstMethodOrNull {
                name = "setManuallyLockedOn"
            }?.invoke(status)
        }.onFailure { YLog.debug("$TAG setManuallyLockedStatus failed", it) }
    }
}