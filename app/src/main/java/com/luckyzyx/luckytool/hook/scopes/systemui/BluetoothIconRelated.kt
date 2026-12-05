package com.luckyzyx.luckytool.hook.scopes.systemui

import android.bluetooth.BluetoothClass
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK

object BluetoothIconRelated : YukiBaseHooker() {

    private val BluetoothController = "com.android.systemui.statusbar.policy.BluetoothController"
    private val StatusBarIconController =
        "com.android.systemui.statusbar.phone.ui.StatusBarIconController"

    override fun onHook() {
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
            firstMethodOrNull { name = "updateBluetoothIcon";parameterCount = 4 }?.hook {
                before {
                    if (!isHide) return@before
                    val isBluetoothEnabled = lastArg().get<Boolean>() ?: false
                    val controller = firstField {
                        type = BluetoothController
                        if (SDK < A14) superclass()
                    }.of(instance).get() ?: return@before
                    val isBluetoothConnected = controller.asResolver().firstMethod {
                        name = "isBluetoothConnected"
                    }.invoke<Boolean>() ?: return@before
                    val hasDevice = !ignoreWearables || hasNonWearableConnected(controller)
                    lastArg().set(isBluetoothEnabled && isBluetoothConnected && hasDevice)
                }
            } ?: run {
                (firstMethodOrNull {
                    name = "updateBluetooth"
                    emptyParameters()
                } ?: firstMethod {
                    name { it.contains("updateBluetooth") }
                    emptyParameters()
                }).hook {
                    before {
                        if (!isHide) return@before
                        val bluetoothController = (firstFieldOrNull { type = BluetoothController }
                            ?: firstField { type = BluetoothController }).of(instance).get()
                            ?: return@before
                        val statusBarIconController = firstField { type = StatusBarIconController }
                            .of(instance).get() ?: return@before
                        val slotBluetooth =
                            firstField { name = "slotBluetooth" }.of(instance).get<String>()
                        val isBluetoothEnabled = bluetoothController.asResolver().firstField {
                            name = "mEnabled"
                        }.get<Boolean>() ?: false
                        val bluetoothConnectionState = bluetoothController.asResolver().firstField {
                            name = "mConnectionState"
                        }.get<Int>()
                        val isConnected = bluetoothConnectionState == 2 &&
                                (!ignoreWearables || hasNonWearableConnected(bluetoothController))
                        if (isBluetoothEnabled && !isConnected) {
                            statusBarIconController.asResolver().firstMethod {
                                name = "setIconVisibility"
                            }.invoke(slotBluetooth, false)
                            result = null
                        }
                    }
                }
            }
        }
    }

    /**
     * 已连接设备中是否有非穿戴设备（BluetoothClass 主类别不是 WEARABLE）
     * 读取失败时按已连接处理，保持系统原有显示
     */
    private fun hasNonWearableConnected(controller: Any): Boolean {
        val devices = controller.asResolver().firstMethodOrNull {
            name = "getConnectedDevices"
            emptyParameters()
            superclass()
        }?.invoke<List<*>>() ?: return true
        //列表为空（如仅 BLE 连接）时无法判断类别，按已连接处理
        if (devices.isEmpty()) return true
        return devices.any { device ->
            val btClass = device?.asResolver()?.firstMethodOrNull {
                name = "getBtClass"
                emptyParameters()
            }?.invoke<BluetoothClass>()
            btClass?.majorDeviceClass != BluetoothClass.Device.Major.WEARABLE
        }
    }
}
