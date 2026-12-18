package com.luckyzyx.luckytool.service

import android.content.Intent
import android.os.IBinder
import android.os.Parcel
import android.os.ServiceManager
import android.os.SystemProperties
import com.highcapable.kavaref.extension.classOf
import com.luckyzyx.luckytool.IGlobalFuncController
import com.luckyzyx.luckytool.service.base.BaseControllerService
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.formatSpace
import com.luckyzyx.luckytool.utils.replaceSpace
import com.topjohnwu.superuser.ipc.RootService
import java.io.File

/**
 * 全局功能控制器服务：在 root 进程中读取设备版本 / 序列号 / 硬件信息等系统属性与节点，
 * 并通过 SurfaceFlinger 私有 transaction 控制 HDR/SDR 比率覆盖层。
 */
object GlobalFuncService : BaseControllerService<IGlobalFuncController>() {
    /** 日志 TAG */
    override val TAG = "GlobalFuncService"
    /** RootService 实现类 */
    override var controllerService: Class<*> = classOf<GlobalFuncControllerService>()

    /** 将 RootService 返回的 binder 转为 IGlobalFuncController */
    override fun getController(iBinder: IBinder?): IGlobalFuncController? {
        return IGlobalFuncController.Stub.asInterface(iBinder)
    }

    /** RootService 侧实现：把 AIDL 请求转发到常驻服务对象上的信息读取与 SurfaceFlinger 调用 */
    class GlobalFuncControllerService : RootService() {
        /** 本服务实例的日志 TAG */
        private val TAG = "GlobalFuncControllerService"

        /** SurfaceFlinger 私有 transaction 与设备信息读取所需的常量 */
        companion object {
            /** SurfaceFlinger 系统服务名 */
            private const val SURFACE_FLINGER_SERVICE_KEY = "SurfaceFlinger"
            /** ISurfaceComposer 的 interface token */
            private const val SURFACE_COMPOSER_INTERFACE_KEY = "android.ui.ISurfaceComposer"

            /** SurfaceFlinger 私有 transaction：HDR/SDR 比率覆盖层 开启(1) / 关闭(0) / 查询(2) */
            private const val SURFACE_FLINGER_CODE_HDR_SDR_RATIO = 1043
            /** 开关类 transaction 的关闭参数 */
            private const val SETTING_VALUE_OFF = 0
            /** 开关类 transaction 的开启参数 */
            private const val SETTING_VALUE_ON = 1
            /** 开关类 transaction 的查询参数 */
            private const val SETTING_VALUE_QUERY = 2
        }

        /** 绑定 AIDL 接口，暴露设备信息读取与 HDR/SDR 覆盖层控制能力 */
        override fun onBind(intent: Intent) = object : IGlobalFuncController.Stub() {

            /** 读取指定路径的文本文件；文件不存在、不是普通文件或读取失败时返回空串 */
            override fun getFileText(dir: String): String {
                return runCatching {
                    val file = File(dir)
                    if (file.exists() && file.isFile) file.readText() else ""
                }.onFailure { LogUtils.e(TAG, "getFileText", "$dir: $it", true) }
                    .getOrDefault("")
            }

            /** 读取系统 OTA 版本号属性，缺失时返回 "null" */
            override fun getOtaVersion(): String {
                return SystemProperties.get("ro.build.version.ota", "null")
            }

            /** 读取 my_manifest 版本属性，优先 `ro.oplus.image.my_manifest.version`，为空时回退另一个属性 */
            override fun getManifestVersion(): String {
                val str = SystemProperties.get("ro.oplus.image.my_manifest.version", "")
                val str2 = SystemProperties.get("ro.oplus.version.my_manifest", "")
//            return SystemProperties.get("ro.build.version.ota", "null")
                return str.ifBlank { str2 }
            }

            /** 读取机型市场名称属性，缺失时返回 "null" */
            override fun getMarketName(): String {
                return SystemProperties.get("ro.vendor.oplus.market.name", "null")

            }

            /** 读取 sda 的 inquiry 信息作为闪存型号，空白时返回 "null" */
            override fun getFlashInfo(): String {
                val text = getFileText("/sys/class/block/sda/device/inquiry")
                return if (text.isBlank()) "null" else formatSpace(text)
            }

            /** 拼接 gsm.serial 与 vendor.gsm.serial 并去除空白，得到主板 PCB 信息 */
            override fun getPcbInfo(): String {
                val gms = SystemProperties.get("gsm.serial", "")
                val vendor = SystemProperties.get("vendor.gsm.serial", "null")
                return (gms + vendor).replaceSpace

            }

            /** 读取设备序列号属性，缺失时返回 "null" */
            override fun getSnInfo(): String {
                return SystemProperties.get("ro.serialno", "null")
            }

            /** 读取芯片 ID 属性；`ro.boot.chipecid` 读取后未使用，保持原返回逻辑以兼容现有展示 */
            override fun getChipInfo(): String {
                val chipid = SystemProperties.get("ro.boot.chipid", "null")
                val chipecid = SystemProperties.get("ro.boot.chipecid", "null")
                return chipid
            }

            /** 读取项目代号属性，缺失时返回 "null" */
            override fun getPrjNameInfo(): String {
                return SystemProperties.get("ro.boot.prjname", "null")
            }

            /** 读取 A/B 分区后缀并去掉下划线转大写；为空时返回 "NonAB" 表示非 A/B 设备 */
            override fun getSlotInfo(): String {
                return SystemProperties.get("ro.boot.slot_suffix", "").replace("_", "")
                    .takeIf { e -> e.isNotBlank() }?.uppercase() ?: "NonAB"
            }

            /** 读取 CPU 平台信息属性，缺失时返回 "null" */
            override fun getCpuInfo(): String {
                return SystemProperties.get("ro.product.oplus.cpuinfo", "null")
            }

            /** 查询 HDR/SDR 比率覆盖层是否开启；服务缺失、transaction 不支持或异常时返回 false */
            override fun getHdrSdrRatioOverlay(): Boolean {
                val surfaceFlinger =
                    ServiceManager.getService(SURFACE_FLINGER_SERVICE_KEY) ?: return false
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                return try {
                    data.writeInterfaceToken(SURFACE_COMPOSER_INTERFACE_KEY)
                    data.writeInt(SETTING_VALUE_QUERY)
                    // 更早的 SurfaceFlinger 没有 code 1043，transact 返回 false 且 reply 为空
                    if (!surfaceFlinger.transact(
                            SURFACE_FLINGER_CODE_HDR_SDR_RATIO, data, reply, 0
                        ) || reply.dataSize() < 4
                    ) return false
                    reply.readBoolean()
                } catch (e: Exception) {
                    LogUtils.e(TAG, "getHdrSdrRatioOverlay", "$e", true)
                    false
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }

            /** 开启或关闭 HDR/SDR 比率覆盖层；服务缺失或 transaction 失败时静默跳过，异常记日志 */
            override fun setHdrSdrRatioOverlay(enabled: Boolean) {
                val surfaceFlinger =
                    ServiceManager.getService(SURFACE_FLINGER_SERVICE_KEY) ?: return
                val data = Parcel.obtain()
                try {
                    data.writeInterfaceToken(SURFACE_COMPOSER_INTERFACE_KEY)
                    data.writeInt(if (enabled) SETTING_VALUE_ON else SETTING_VALUE_OFF)
                    surfaceFlinger.transact(SURFACE_FLINGER_CODE_HDR_SDR_RATIO, data, null, 0)
                } catch (e: Exception) {
                    LogUtils.e(TAG, "setHdrSdrRatioOverlay", "$e", true)
                } finally {
                    data.recycle()
                }
            }
        }
    }
}