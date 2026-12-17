package com.luckyzyx.luckytool.service

import android.content.Intent
import android.os.IBinder
import android.os.Parcel
import android.os.ServiceManager
import android.view.DisplayInfo
import com.highcapable.kavaref.extension.classOf
import com.luckyzyx.luckytool.IRefreshRateController
import com.luckyzyx.luckytool.data.DisplayMode
import com.luckyzyx.luckytool.hook.utils.DisplayManagerUtils
import com.luckyzyx.luckytool.hook.utils.DynamicDisplayInfoUtils
import com.luckyzyx.luckytool.service.base.BaseControllerService
import com.luckyzyx.luckytool.utils.LogUtils
import com.topjohnwu.superuser.ipc.RootService

/**
 * 刷新率控制器服务：在 root 进程中通过 SurfaceFlinger 私有 transaction 查询/设置刷新率显示与
 * 分辨率模式，并读取设备支持的显示模式列表。SurfaceFlinger 不可用时各方法安全返回默认值。
 */
object RefreshRateService : BaseControllerService<IRefreshRateController>() {
    /** 日志 TAG */
    override val TAG = "RefreshRateService"
    /** RootService 实现类 */
    override var controllerService: Class<*> = classOf<RefreshRateControllerService>()

    /** 将 RootService 返回的 binder 转为 IRefreshRateController */
    override fun getController(iBinder: IBinder?): IRefreshRateController? {
        return IRefreshRateController.Stub.asInterface(iBinder)
    }

    /**
     * RootService 侧实现：通过 SurfaceFlinger 私有 transaction 与 DisplayManager 读取显示信息，
     * 对外暴露刷新率显示开关、支持模式列表、刷新率模式及 HDR/SDR 比率覆盖层控制。
     */
    @Suppress("PrivatePropertyName", "ConstPropertyName")
    class RefreshRateControllerService : RootService() {
        /** 本服务实例的日志 TAG */
        private val TAG = "RefreshRateControllerService"
        /** 是否输出高频调试日志（包含详细参数与成功路径） */
        val isDebug = false

        /** SurfaceFlinger 私有 transaction 协议常量与懒加载服务句柄 */
        companion object {
            /** SurfaceFlinger 系统服务名 */
            private const val serviceName = "SurfaceFlinger"
            /** ISurfaceComposer 的 interface token */
            private const val interfaceName = "android.ui.ISurfaceComposer"

            /** HDR/SDR 比率覆盖层 开启(1) / 关闭(0) / 查询(2)，与开发者选项里的同名开关共用 */
            private const val codeHdrSdrRatio = 1043
            /** 刷新率显示 transaction：写 1 开启 / 0 关闭 / 2 查询 */
            private const val codeRefreshRateDisplay = 1034
            /** 设置刷新率模式 transaction：写入 modeId；-1 表示恢复自动模式 */
            private const val codeSetRefreshRateMode = 1035

            /** 懒加载的 SurfaceFlinger binder 句柄；首次使用时从 ServiceManager 获取，为空表示服务不可用 */
            private val surfaceFlinger by lazy {
                ServiceManager.getService(serviceName)
            }
        }

        /** 绑定 AIDL 接口，暴露刷新率显示、支持模式与 HDR/SDR 覆盖层控制能力 */
        override fun onBind(intent: Intent) = object : IRefreshRateController.Stub() {

            /** 查询刷新率显示开关状态；SurfaceFlinger 不可用或 transaction 异常时返回 false */
            override fun getRefreshRateDisplay(): Boolean {
                val sf = surfaceFlinger
                if (sf == null) {
                    LogUtils.d(TAG, "getRefreshRateDisplay", "surfaceFlinger is null", isDebug)
                    return false
                }
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                return try {
                    data.writeInterfaceToken(interfaceName)
                    data.writeInt(2) // 2 表示查询当前开关状态
                    sf.transact(codeRefreshRateDisplay, data, reply, 0)
                    reply.readBoolean()
                } catch (e: Exception) {
                    LogUtils.e(TAG, "getRefreshRateDisplay", "$e", true)
                    false
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }

            /** 开启或关闭刷新率显示；SurfaceFlinger 不可用或 transaction 失败时只记日志并跳过 */
            override fun setRefreshRateDisplay(status: Boolean) {
                val sf = surfaceFlinger
                if (sf == null) {
                    LogUtils.d(TAG, "setRefreshRateDisplay", "surfaceFlinger is null", isDebug)
                    return
                }
                val data = Parcel.obtain()
                try {
                    data.writeInterfaceToken(interfaceName)
                    data.writeInt(if (status) 1 else 0) // 1 开启 / 0 关闭
                    sf.transact(codeRefreshRateDisplay, data, null, 0)
                } catch (e: Exception) {
                    LogUtils.e(TAG, "setRefreshRateDisplay", "$e", true)
                } finally {
                    data.recycle()
                }
            }

            /**
             * 读取默认显示（displayId 0）的支持模式列表：先取 DisplayInfo，再解析 DynamicDisplayInfo，
             * 逐个转换并跳过解析失败的条目；任何一步失败都返回已收集到的列表（可能为空）。
             */
            override fun getSupportModes(): ArrayList<DisplayMode> {
                val list = ArrayList<DisplayMode>()
                val context = this@RefreshRateControllerService
                return try {
                    DisplayManagerUtils(null).apply {
                        val displayManager = getDisplayManagerService(context)
                        val display = displayManager.getDisplay(0)
                        val displayInfo = DisplayInfo()
                        // 取不到显示信息时直接返回空列表
                        if (!display.getDisplayInfo(displayInfo)) {
                            LogUtils.d(TAG, "getSupportModes", "getDisplayInfo -> false", true)
                            return@apply
                        }
                        val dynamicInfo = getDynamicDisplayInfo(displayInfo)
                        // 动态显示信息为空说明当前宿主不支持该查询
                        if (dynamicInfo == null) {
                            LogUtils.d(
                                TAG,
                                "getSupportModes",
                                "dynamicInfo is null, address = ${displayInfo.address}",
                                true
                            )
                            return@apply
                        }
                        DynamicDisplayInfoUtils(dynamicInfo).apply {
                            val allDisplayModes = getSupportedDisplayModes()
//                            LogUtils.d(
//                                TAG,
//                                "getSupportModes",
//                                "supportedDisplayModes size = ${allDisplayModes.size}",
//                                true
//                            )
                            allDisplayModes.forEach {
                                val mode = getDisplayMode(it)
                                if (mode == null) {
                                    // 单个模式解析失败不影响其余模式
                                    LogUtils.d(
                                        TAG, "getSupportModes", "parse mode failed -> $it", true
                                    )
                                } else {
                                    list.add(mode.second)
                                    LogUtils.d(TAG, "getSupportModes", "Mode is add", isDebug)
                                }
                            }
                        }
                    }
                    LogUtils.d(TAG, "getSupportModes", "Final size ${list.size}", true)
                    list
                } catch (e: Exception) {
                    LogUtils.e(TAG, "getSupportModes", "$e", true)
                    list
                }
            }

            /**
             * 设置刷新率模式；modeId 为负值时视为恢复自动模式，不记录失败日志。
             * SurfaceFlinger 不可用或 transaction 异常时安全跳过。
             */
            override fun setRefreshRateMode(modeId: Int) {
                val sf = surfaceFlinger
                if (sf == null) {
                    LogUtils.d(TAG, "setRefreshRateMode", "surfaceFlinger is null", isDebug)
                    return
                }
                val data = Parcel.obtain()
                try {
                    data.writeInterfaceToken(interfaceName)
                    data.writeInt(modeId)
                    sf.transact(codeSetRefreshRateMode, data, null, 0)
                } catch (e: Exception) {
                    // 负值代表恢复自动模式，部分设备不支持该请求，不作为错误上报
                    if (modeId >= 0) LogUtils.e(TAG, "setRefreshRateMode", "$e", true)
                } finally {
                    data.recycle()
                }
            }

            /** 以 modeId = -1 恢复自动刷新率模式；失败不影响调用方 */
            override fun resetRefreshRateMode() {
                try {
                    setRefreshRateMode(-1)
                } catch (_: Exception) {
//                LogUtils.e(tag, "resetRefreshRateMode", "$e", true)
                }
            }

            /** 查询 HDR/SDR 比率覆盖层是否开启；不支持 code 1043 或异常时返回 false */
            override fun getHdrSdrRatioOverlay(): Boolean {
                val obtain = Parcel.obtain()
                val obtain2 = Parcel.obtain()
                return try {
                    obtain.writeInterfaceToken(interfaceName)
                    obtain.writeInt(2) // 2 表示查询
                    // 更早的 SurfaceFlinger 没有 code 1043，transact 返回 false 且 reply 为空
                    if (surfaceFlinger?.transact(codeHdrSdrRatio, obtain, obtain2, 0) != true
                        || obtain2.dataSize() < 4
                    ) {
                        LogUtils.d(TAG, "getHdrSdrRatioOverlay", "not supported", isDebug)
                        false
                    } else obtain2.readBoolean()
                } catch (e: Exception) {
                    LogUtils.e(TAG, "getHdrSdrRatioOverlay", "$e", true)
                    false
                } finally {
                    obtain2.recycle()
                    obtain.recycle()
                }
            }

            /** 开启或关闭 HDR/SDR 比率覆盖层；SurfaceFlinger 不可用时静默跳过，异常只记日志 */
            override fun setHdrSdrRatioOverlay(enabled: Boolean) {
                val obtain = Parcel.obtain()
                try {
                    obtain.writeInterfaceToken(interfaceName)
                    obtain.writeInt(if (enabled) 1 else 0)
                    surfaceFlinger?.transact(codeHdrSdrRatio, obtain, null, 0)
                } catch (e: Exception) {
                    LogUtils.e(TAG, "setHdrSdrRatioOverlay", "$e", true)
                } finally {
                    obtain.recycle()
                }
            }
        }
    }
}