package com.luckyzyx.luckytool.utils

import android.content.Context
import android.os.SystemProperties
import com.android.internal.os.PowerProfile
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.R
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ShellUtils
import java.io.BufferedReader
import java.io.File
import java.io.FileReader
import kotlin.math.roundToInt

/**
 * 设备信息采集与 root 环境查询工具。
 *
 * 通过 root shell（[ShellUtils.fastCmd] / [Shell]）读取 OTA 参数、主板与屏幕信息、Root 实现与 LSPosed
 * 版本，或读取电池 sysfs 计算健康度。多数方法会执行 shell 命令，应放在后台线程调用。
 */
object DeviceUtils {

    /**
     * 汇总 OTA 页面展示用的设备参数（产品名、NV、版本、PCB/SN、GUID 与注册信息）。
     *
     * 每一项由对应的子方法读取，失败值以 "null" 占位；该调用会连续执行多次 shell 命令。
     */
    fun getOTACOnfigs(): String {
        return """
                ${SystemProperties.get("ro.product.name")} ${SystemProperties.get("ro.build.oplus_nv_id")}
                ${getMyManifesstVersion()}
                ${getPcbInfo()} ${getSnInfo()}
                ${getGuid()}
                ${getRecruitId()}
                ${getRegisterId()}
            """.trimIndent()
    }

    /**
     * 读取系统属性 ro.build.version.ota 作为 OS OTA 版本号。
     * @return OTA 版本字符串；属性为空时返回 "null"
     */
    fun getOtaVersion(): String {
        val command = "getprop ro.build.version.ota"
        return ShellUtils.fastCmd(command).ifBlank { "null" }
    }

    /**
     * 从 /data/system/openid_config.xml 提取设备 GUID。
     *
     * 依赖 root 读取系统文件，并用 sed 去掉 value 外壳；读取失败或文件为空时返回 "null"。
     */
    fun getGuid(): String {
        val command =
            "cat /data/system/openid_config.xml | egrep guid | egrep -o 'value=\"[^\"]+\"' | sed 's/\\\"//g,s/value=//g'"
        return ShellUtils.fastCmd(command).ifBlank { "null" }
    }

    /**
     * 读取 Oplus OTA 持久化文件中的招募 ID（record_recruitId）。
     *
     * 数据来自 /data/user/0/com.oplus.ota/shared_prefs/persistent_info.xml；取不到时返回 "null"。
     */
    fun getRecruitId(): String {
        val command =
            "cat /data/user/0/com.oplus.ota/shared_prefs/persistent_info.xml | egrep record_recruitId | egrep -o '>[^<]+<' | tr -d '><'"
        return ShellUtils.fastCmd(command).ifBlank { "null" }
    }

    /**
     * 读取 Oplus OTA 持久化文件中的注册 ID（ota_register_trigger_id）。
     *
     * 与 [getRecruitId] 共用 persistent_info.xml；取不到时返回 "null"。
     */
    fun getRegisterId(): String {
        val command =
            "cat /data/user/0/com.oplus.ota/shared_prefs/persistent_info.xml | egrep ota_register_trigger_id | egrep -o '>[^<]+<' | tr -d '><'"
        return ShellUtils.fastCmd(command).ifBlank { "null" }
    }

    /**
     * 读取主板序列号（优先 /sys/devices/soc0/serial_number，备用 devicetree 的 serialno）。
     *
     * 两个节点都为空时返回 "null"。
     */
    fun getDeviceID(): String {
        val serialCommand = "cat /sys/devices/soc0/serial_number"
        val serialNumber = ShellUtils.fastCmd(serialCommand)
        if (serialNumber.isNotBlank()) return serialNumber
        val serialNoCommand = "cat /sys/firmware/devicetree/base/firmware/android/serialno"
        val serialNo = ShellUtils.fastCmd(serialNoCommand)
        if (serialNo.isNotBlank()) return serialNo
        return "null"
    }

    /**
     * 读取闪存型号（/sys/class/block/sda/device/inquiry），转大写并压缩空白。
     *
     * 读取为空时返回 "null"。
     */
    fun getFlashInfo(): String {
        val command = "cat /sys/class/block/sda/device/inquiry"
        return ShellUtils.fastCmd(command).let {
            if ((it.isNotBlank())) formatSpace(it.replaceSpace.uppercase()) else "null"
        }
    }

    /**
     * 读取 LCD 型号（/proc/devinfo/lcd），去掉制表符后将多行合并为空格并转大写。
     *
     * 读取为空时返回 "null"。
     */
    fun getLcdInfo(): String {
        val command = "cat /proc/devinfo/lcd | sed 's/^.*\t//g; s/$/\n/g; s/\n/ /g;'"
        return ShellUtils.fastCmd(command).let {
            if ((it.isNotBlank())) it.replaceSpace.uppercase() else "null"
        }
    }

    /**
     * 拼接 gsm.serial 与 vendor.gsm.serial 作为 PCB 信息。
     *
     * 两个属性都为空时返回 "null"。
     */
    fun getPcbInfo(): String {
        val command = "echo $(getprop gsm.serial)$(getprop vendor.gsm.serial)"
        return ShellUtils.fastCmd(command).ifBlank { "null" }
    }

    /**
     * 获取设备 SN：在 ro.serialno 与 ro.boot.chipid 中取较短的非空值。
     *
     * 取较短值是为了优先拿到真实序列号而非内部 chipid；两者都为空时返回 "null"。
     */
    fun getSnInfo(): String {
        val command1 = "getprop ro.serialno"
        val sn = ShellUtils.fastCmd(command1)
        val command2 = "getprop ro.boot.chipid"
        val chipid = ShellUtils.fastCmd(command2)
        return listOf(sn, chipid).filter { it.isNotBlank() }  // 过滤掉空字符串
            .minByOrNull { it.length }  // 找出最短的
            ?: "null"  // 如果全部为空，则返回 null 占位
    }

    /** 读取项目名属性 ro.boot.prjname；取不到时返回 "null"。 */
    fun getPrjNameInfo(): String {
        val command = "getprop ro.boot.prjname"
        return ShellUtils.fastCmd(command).ifBlank { "null" }
    }

    /**
     * 读取当前 A/B 分区槽位后缀（去下划线并转大写）。
     *
     * 非 A/B 设备该属性为空，统一返回 "NonAB"。
     */
    fun getSlotInfo(): String {
        val command = "getprop ro.boot.slot_suffix"
        return ShellUtils.fastCmd(command).replace("_", "")
            .takeIf { e -> e.isNotBlank() }?.uppercase() ?: "NonAB"
    }

    /**
     * 判断当前 root shell 是否可用且确实以 root 身份运行。
     *
     * 先看 Shell 是否报告 isRoot，再执行 `id` 确认输出包含 uid/gid/groups 的 root 片段；
     * 仅拿到 su 但未授权时返回 false。
     */
    fun getRootStatus(): Boolean {
        val isSu = Shell.getShell().isRoot
        return isSu && ShellUtils.fastCmd(CommandUtils.id).split(" ").let {
            it.contains(CommandUtils.rootUid) && it.contains(CommandUtils.rootGid)
                    && it.contains(CommandUtils.rootGroup)
        }
    }

    fun getRootVersion(context: Context): String =
        "${context.getString(R.string.root_source)} ${getRootSource()}"

    /**
     * 检测 Root 实现，返回不含字段名的来源和版本。
     *
     * 优先用 `magisk -v/-V` 识别 Magisk；否则用 `su -v/-V` 识别其他 su 实现，
     * 都没有版本输出时标为 SuperSu?，全部失败标为 Other Or Error。
     */
    fun getRootSource(): String {
        val magisk = Shell.cmd("magisk").exec()
        val magiskv = ShellUtils.fastCmd("magisk -v")
        val magiskV = ShellUtils.fastCmd("magisk -V")
        val suh = Shell.cmd("su -h").exec()
        val suv = Shell.cmd("su -v").exec()
        val suV = Shell.cmd("su -V").exec()

        return when {
            magisk.isSuccess -> "$magiskv ($magiskV)"
            suh.isSuccess -> {
                // su 可用但版本命令失败时仍标记为 SuperSu?，避免展示空串
                if (suv.isSuccess || suV.isSuccess) {
                    "${suv.out.firstOrNull()} (${suV.out.firstOrNull()})"
                } else "SuperSu?"
            }

            else -> "Other Or Error"
        }
    }

    fun getFrameWorkVersion(context: Context): String =
        "${context.getString(R.string.framework_version)} ${getFrameworkDescription()}"

    /** 模块描述文件可能只提供名称或版本，缺失的字段不显示。 */
    fun getFrameworkDescription(): String {
        val moduleProp = Shell.cmd("cat ${CommandUtils.lspProp}").exec().out
        val name = moduleProp.find { it.startsWith("name=") }?.substringAfter("=")
        val version = moduleProp.find { it.startsWith("version=") }?.substringAfter("=")
        return listOfNotNull(name, version).joinToString(" ").trim().ifBlank { "—" }
    }

    /**
     * 读取本地电池健康度（百分比）。
     *
     * 优先读 SOH 节点（Android 13 起用 /sys/class/oplus_chg，旧版用 power_supply）；
     * SOH 不在 1..100 时改用 FCC 当前容量除以 [PowerProfile.batteryCapacity] 设计容量估算。
     * 部分机型 FCC 单位异常导致结果偏大，超过 100 时按除以 1000 修正。
     * @param isDebug 为 true 时输出各中间值日志，便于人工核对
     * @return 1..100 的健康度百分比；无法读取时返回 -1
     */
    fun Context.calcLocalHealth(isDebug: Boolean = false): Int {
        val oplusChgSoh = "/sys/class/oplus_chg/battery/battery_soh"
        val oplusChgFcc = "/sys/class/oplus_chg/battery/battery_fcc"
        val powerSupplySoh = "/sys/class/power_supply/battery/batt_soh"
        val powerSupplyFcc = "/sys/class/power_supply/battery/batt_fcc"
        try {
            val sohFile = if (SDK >= A13) File(oplusChgSoh)
            else File(powerSupplySoh)
            LogUtils.d("calcLocalHealth", "sohFile", sohFile.path, isDebug)
            val sohValue = safeOfNull {
                BufferedReader(FileReader(sohFile)).readLine().replaceSpace.toIntOrNull()
            } ?: -1
            LogUtils.d("calcLocalHealth", "sohValue", "$sohValue", isDebug)
            // SOH 在有效百分比范围内直接采用，无需再估算
            if (sohValue in 1..100) return sohValue

            val fccFile = if (SDK >= A13) File(oplusChgFcc)
            else File(powerSupplyFcc)
            LogUtils.d("calcLocalHealth", "curFile", fccFile.path, isDebug)
            val fccValue = safeOfNull {
                BufferedReader(FileReader(fccFile)).readLine().replaceSpace.toIntOrNull()
            } ?: -1
            LogUtils.d("calcLocalHealth", "curValue", "$fccValue", isDebug)
            if (fccValue <= 0) return -1

            val designValue = PowerProfile(this).batteryCapacity
            LogUtils.d("calcLocalHealth", "designValue", "$designValue", isDebug)
            val calc = safeOfNull { (fccValue / designValue * 100.0).roundToInt() } ?: -1
            LogUtils.d("calcLocalHealth", "calc", "$calc", isDebug)
            // 部分机型 FCC 以千分之一为单位，计算值超 100 时换算回百分比
            return if (calc > 100) calc / 1000 else calc
        } catch (e: Exception) {
            YLog.error("Calc Local Health Error", e = e)
            return -1
        }
    }

    /**
     * 读取 QQ 的账号列表（QS 号）。
     *
     * 在 root shell 中列出腾讯 QQ 数据库目录，合并 config_db<N> 与 <N>-IndexQQMsg.db 两种命名里的数字，
     * 去重后返回；需要 root 权限，运行在 IO 调度器。
     */
    suspend fun getQSlist(): ArrayList<String> {
        return com.drake.net.utils.withDefault {
            val configList = ArrayList<String>()
            val indexList = ArrayList<String>()
            val command1 =
                "ls -f /data/data/com.tencent.mobileqq/databases/ | egrep 'config_db([0-9]+)$' | sed 's/config_db//g'"
            val command2 =
                "ls -f /data/data/com.tencent.mobileqq/databases/ | egrep '([0-9]+)-IndexQQMsg.db' | sed 's/-IndexQQMsg.db//g'"
            Shell.cmd(command1).to(configList).exec()
            Shell.cmd(command2).to(indexList).exec()
//        LogUtils.e("getQSlist", "cachelist", "${list.toList()}", true)
            ArrayList(configList.union(indexList))
        }
    }

    /**
     * 读取酷安（CoolApk）偏好文件中记录的用户 ID 列表。
     *
     * 在 root shell 中从 coolapk_preferences_v7.xml 提取 USER_SPAM_<数字> 并去掉前缀；
     * 文件不存在或无记录时返回空列表。
     */
    suspend fun getCSid(): ArrayList<String> {
        val command =
            "cat /data/data/com.coolapk.market/shared_prefs/coolapk_preferences_v7.xml | egrep -o 'USER_SPAM_([0-9]+)' | sed 's/USER_SPAM_//g'"
        return com.drake.net.utils.withDefault {
            ArrayList<String>().apply {
                Shell.cmd(command).to(this).exec()
            }
        }
    }
}
