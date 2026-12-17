package com.luckyzyx.luckytool.hook.scopes.systemui

import android.bluetooth.BluetoothClass
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK

/**
 * 按用户设置隐藏未连接蓝牙时的状态栏蓝牙图标，运行在系统界面进程。
 * 开关来自模块 prefs，并通过 dataChannel 实时更新。宿主各版本更新蓝牙图标的方法不同：
 * 优先拦截 updateBluetoothIcon(4 参)，不存在时（C14 起）改为拦截 updateBluetooth* 无参方法，
 * 在宿主更新前根据蓝牙连接状态（可选忽略穿戴设备）隐藏蓝牙图标槽位。
 */
object BluetoothIconRelated : YukiBaseHooker() {

    /** 蓝牙控制器类名，用于定位宿主持有的控制器字段 */
    private val BluetoothController = "com.android.systemui.statusbar.policy.BluetoothController"

    /** 状态栏图标控制器类名，用于定位隐藏图标所需的控制器字段 */
    private val StatusBarIconController =
        "com.android.systemui.statusbar.phone.ui.StatusBarIconController"

    /** 安装 hook：读取开关与 dataChannel 更新，并按版本选择图标更新方法的拦截方式 */
    override fun onHook() {
        // 是否隐藏未连接时的蓝牙图标；onHook 时读取 prefs，dataChannel 回调中更新
        var isHide = preferences(ModulePrefs).getBoolean("hide_icon_when_bluetooth_not_connected", false)
        dataChannel.wait<Boolean>("hide_icon_when_bluetooth_not_connected") { isHide = it }
        //智能手表等穿戴设备不计为已连接
        var ignoreWearables =
            preferences(ModulePrefs).getBoolean("hide_bluetooth_icon_ignore_wearables", false)
        dataChannel.wait<Boolean>("hide_bluetooth_icon_ignore_wearables") { ignoreWearables = it }

        //Source PhoneStatusBarPolicyEx
        VariousClass(
            "com.oplusos.systemui.statusbar.phone.PhoneStatusBarPolicyEx", //C13
            "com.oplus.systemui.statusbar.phone.OplusPhoneStatusBarPolicyExImpl" //C14
        ).toClass().resolve().apply {
            val updateBluetoothIcon = firstMethodOrNull {
                name = "updateBluetoothIcon"
                parameterCount = 4
            }
            if (updateBluetoothIcon != null) {
                updateBluetoothIcon.hook {
                    before {
                        if (!isHide) return@before
                        val isBluetoothEnabled = lastArg().get<Boolean>() ?: false
                        // 运行期按实例取控制器与连接状态，缺失时记录日志并放行原实现
                        val controller = firstFieldOrNull {
                            type = BluetoothController
                            if (SDK < A14) superclass()
                        }?.of(instance)?.get() ?: run {
                            YLog.error("BluetoothIconRelated 未找到蓝牙控制器字段")
                            return@before
                        }
                        val isBluetoothConnected = controller.asResolver().firstMethodOrNull {
                            name = "isBluetoothConnected"
                        }?.invoke<Boolean>() ?: run {
                            YLog.error("BluetoothIconRelated 未找到 isBluetoothConnected 方法")
                            return@before
                        }
                        val hasDevice = !ignoreWearables || hasNonWearableConnected(controller)
                        lastArg().set(isBluetoothEnabled && isBluetoothConnected && hasDevice)
                    }
                }
            } else {
                // C14 起没有 updateBluetoothIcon 时，退回按名称前缀匹配无参的 updateBluetooth 方法
                val updateBluetooth = firstMethodOrNull {
                    name = "updateBluetooth"
                    emptyParameters()
                } ?: firstMethodOrNull {
                    name { it.contains("updateBluetooth") }
                    emptyParameters()
                }
                if (updateBluetooth == null) {
                    YLog.error("BluetoothIconRelated 未找到蓝牙图标更新方法")
                    return@apply
                }
                updateBluetooth.hook {
                    before {
                        if (!isHide) return@before
                        // 运行期按实例查找所需字段/方法，任一缺失都记录日志并退回宿主原实现
                        val bluetoothController = firstFieldOrNull { type = BluetoothController }
                            ?.of(instance)?.get() ?: run {
                            YLog.error("BluetoothIconRelated 未找到蓝牙控制器字段")
                            return@before
                        }
                        val statusBarIconController = firstFieldOrNull {
                            type = StatusBarIconController
                        }?.of(instance)?.get() ?: run {
                            YLog.error("BluetoothIconRelated 未找到状态栏图标控制器字段")
                            return@before
                        }
                        val slotBluetooth = firstFieldOrNull { name = "slotBluetooth" }
                            ?.of(instance)?.get<String>() ?: run {
                            YLog.error("BluetoothIconRelated 未找到 slotBluetooth 字段")
                            return@before
                        }
                        val isBluetoothEnabled = bluetoothController.asResolver()
                            .firstFieldOrNull { name = "mEnabled" }
                            ?.get<Boolean>() ?: false
                        val bluetoothConnectionState = bluetoothController.asResolver()
                            .firstFieldOrNull { name = "mConnectionState" }
                            ?.get<Int>() ?: run {
                            YLog.error("BluetoothIconRelated 未找到 mConnectionState 字段")
                            return@before
                        }
                        // 2 对应 BluetoothAdapter.STATE_CONNECTED
                        val isConnected = bluetoothConnectionState == 2 &&
                                (!ignoreWearables || hasNonWearableConnected(bluetoothController))
                        if (isBluetoothEnabled && !isConnected) {
                            val setIconVisibility = statusBarIconController.asResolver()
                                .firstMethodOrNull { name = "setIconVisibility" }
                                ?: run {
                                    YLog.error("BluetoothIconRelated 未找到 setIconVisibility 方法")
                                    return@before
                                }
                            setIconVisibility.invoke(slotBluetooth, false)
                            // 置空结果以跳过原实现，避免原实现随后又把图标显示出来
                            result = null
                        }
                    }
                }
            }
        }
    }

    /**
     * 已连接设备中是否有非穿戴设备（BluetoothClass 主类别不是 WEARABLE）。
     * 读取失败或列表为空（如仅 BLE 连接）时按已连接处理，保持系统原有显示。
     */
    private fun hasNonWearableConnected(controller: Any): Boolean {
        val devices = controller.asResolver().firstMethodOrNull {
            name = "getConnectedDevices"
            emptyParameters()
            superclass()
        }?.invoke<List<*>>() ?: return true
        //列表为空（如仅 BLE 连接）时无法判断类别，按已连接处理
        return devices.isEmpty() || devices.any { device ->
            val btClass = device?.asResolver()?.firstMethodOrNull {
                name = "getBtClass"
                emptyParameters()
            }?.invoke<BluetoothClass>()
            // 取不到设备类别时按非穿戴处理，避免误隐藏图标
            btClass?.majorDeviceClass != BluetoothClass.Device.Major.WEARABLE
        }
    }
}