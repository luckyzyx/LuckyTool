package com.luckyzyx.luckytool.hook.utils

import android.os.IBinder
import android.os.ServiceManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.toClass

/**
 * 兼容不同 ColorOS 版本的充电服务反射工具：C12/C13 使用带 V1_0 包名的 ICharger，
 * C14 起改用新包名并通过 ServiceManager 取服务再 asInterface；提供实例获取与充电信息查询。
 * @param classLoader 宿主类加载器，用于解析充电服务接口类
 */
@Suppress("PrivatePropertyName")
class IChargerUtils(val classLoader: ClassLoader?) {

    /** C12/C13 的充电服务接口类名（带 V1_0 包名） */
    private val CLASS_OPLUS_CHARGER = "vendor.oplus.hardware.charger.V1_0.ICharger" //C12 C13

    /** C14/C15 起使用的充电服务接口类名（新包名） */
    private val CLASS_OPLUS_CHARGER_NEW = "vendor.oplus.hardware.charger.ICharger" //C14 C15

    /** 新版本充电服务的 Stub 类名，用于通过 asInterface 把 IBinder 转成接口实例 */
    private val CHARGER_STUB_CLASS = "vendor.oplus.hardware.charger.ICharger\$Stub"

    /** 新版本充电服务在 ServiceManager 中注册的服务名 */
    private val CHARGER_SERVICE_NAME = "vendor.oplus.hardware.charger.ICharger/default"

    /** 按宿主版本解析出的充电服务接口类，老版本取带 V1_0 的类，新版本取新包名的类 */
    val clazz = VariousClass(CLASS_OPLUS_CHARGER, CLASS_OPLUS_CHARGER_NEW)
        .load(classLoader)

    /**
     * 获取充电服务实例：老版本调用接口类的静态 getService，
     * 新版本从 ServiceManager 取服务 IBinder 再经 Stub.asInterface 转换；失败时抛出异常暴露问题。
     */
    fun getInstance(): Any? {
        return if (clazz.name == CLASS_OPLUS_CHARGER) {
            clazz.resolve().firstMethod { name = "getService";emptyParameters() }.invoke()
        } else {
            val service = ServiceManager.getService(CHARGER_SERVICE_NAME)
            CHARGER_STUB_CLASS.toClass(classLoader).resolve().firstMethod {
                name = "asInterface";parameters(IBinder::class)
            }.invoke(service)
        }
    }

    /** 在已获取的充电服务实例上调用 queryChargeInfo，返回宿主原始充电信息字符串。 */
    fun queryChargeInfo(ins: Any?): String? {
        return clazz.resolve().firstMethod {
            name = "queryChargeInfo";emptyParameters()
        }.of(ins).invoke<String>()
    }
}