package com.luckyzyx.luckytool.hook.scopes.audioeffectcenter

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * 修复第三方应用调用录音接口时报错（音频效果中心进程）。
 *
 * 拦截 SpatializerManager.setSpkVolParam：当音量发生变化、且设备类型非 2 或空间音效未开启时，
 * 改走三参的 setParameterImp 直接设置音量参数并跳过原实现，避开宿主原实现中会抛异常的分支。
 * 宿主类或任一成员缺失时都放行原实现，不做强制改写。
 */
object FixRecordCallsOnThirdPartyAppsError : YukiBaseHooker() {

    /**
     * 空间音效参数常量类名，用于读取音量参数的索引常量字段。
     */
    private const val SpatializerDefine = "com.oplus.audio.effectcenter.manager.SpatializerDefine"

    /**
     * 装载 setSpkVolParam 的 before hook。
     * 宿主类缺失时直接跳过；回调内字段与方法均使用 *OrNull 查询，缺失时记录日志并回退到原实现。
     */
    override fun onHook() {
        //Source com.oplus.audio.effectcenter.manager.SpatializerManager
        "com.oplus.audio.effectcenter.manager.SpatializerManager".toClassOrNull()?.resolve()
            ?.apply {
                firstMethod { name = "setSpkVolParam" }.hook {
                    before {
                        val level = firstArg().get<Int>() ?: 0
                        // 运行期只做 *OrNull 查找，缺失后直接返回，让宿主原实现继续执行
                        val mSpatializerMode = firstFieldOrNull {
                            name = "mSpatializerMode"
                        }?.of(instance)?.get<AtomicBoolean>() ?: return@before
                        val mSpatializerSpkVol = firstFieldOrNull {
                            name = "mSpatializerSpkVol"
                        }?.of(instance)?.get<AtomicInteger>() ?: return@before
                        val mSpatDeviceManager = firstFieldOrNull {
                            name = "mSpatDeviceManager"
                        }?.of(instance)?.get() ?: return@before
                        val getDeviceForMusicStream = runCatching {
                            mSpatDeviceManager.asResolver().firstMethodOrNull {
                                name = "getDeviceForMusicStream"
                            }?.invoke<Int>()
                        }.onFailure {
                            YLog.error("FixRecordCallsOnThirdPartyAppsError getDeviceForMusicStream failed", it)
                        }.getOrNull() ?: return@before
                        // 音量未变化时无需改写；设备类型非 2 且空间音效开启时交给原实现处理
                        if (level == mSpatializerSpkVol.get()) return@before
                        if (getDeviceForMusicStream != 2 && mSpatializerMode.get()) return@before
                        val index = SpatializerDefine.toClassOrNull()?.resolve()?.firstFieldOrNull {
                            name = "PARAM_SET_SPAT_VOLUME_INDEX"
                        }?.get<Int>()
                        if (index == null) {
                            YLog.error("FixRecordCallsOnThirdPartyAppsError PARAM_SET_SPAT_VOLUME_INDEX missing")
                            return@before
                        }
                        val setParameterImp = firstMethodOrNull {
                            name = "setParameterImp"
                            parameterCount = 3
                        }
                        if (setParameterImp == null) {
                            YLog.error("FixRecordCallsOnThirdPartyAppsError setParameterImp missing")
                            return@before
                        }
                        runCatching {
                            setParameterImp.of(instance).invoke(index, level, mSpatializerSpkVol.get())
                        }.onSuccess {
                            // 仅在替代调用成功后跳过原实现，失败时继续走宿主原流程
                            result = null
                        }.onFailure {
                            YLog.error("FixRecordCallsOnThirdPartyAppsError invoke setParameterImp failed", it)
                        }
                    }
                }
            }
    }
}