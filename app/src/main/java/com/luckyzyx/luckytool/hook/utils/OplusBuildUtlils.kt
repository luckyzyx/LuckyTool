package com.luckyzyx.luckytool.hook.utils

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass
import com.highcapable.kavaref.extension.toClassOrNull

/**
 * OplusBuild 相关反射工具：读取宿主 OplusBuild.VERSIONS 与实际 OsdkVersionCodes 字段，
 * 用于把宿主版本号映射成可读的 ColorOS 版本名或版本代号列表。
 * @param classLoader 宿主类加载器，用于解析 com.oplus.os.OplusBuild
 */
@Suppress("unused")
class OplusBuildUtlils(val classLoader: ClassLoader? = null) {

    /** 宿主 OplusBuild 类句柄 */
    val clazz = "com.oplus.os.OplusBuild".toClass(classLoader)

    /** OplusBuild.OsdkVersionCodes 类；部分宿主版本没有该内部类，故允许为 null */
    val osdkVersionCodesClazz = "${clazz.name}\$OsdkVersionCodes".toClassOrNull(classLoader)

    /** ColorOS 版本名候选表，下标与宿主版本号的映射关系对应，末尾的 "null" 用于兜底未知版本 */
    val OSVERSIONS = arrayOf(
        "V1.0", "V1.2", "V1.4", "V2.0", "V2.1", "V3.0", "V3.1", "V3.2", "V5.0", "V5.1",
        "V5.2", "V6.0", "V6.1", "V6.2", "V6.7", "V7", "V7.1", "V7.2", "V11", "V11.1",
        "V11.2", "V11.3", "V12", "V12.1", "V12.2", "V13", "V13.1", "V13.1.1", "V13.2", "V14.0",
        "V14.0.1", "V14.0.2", "V14.1.0", "V15.0.0", "V15.0.1", "V15.0.2", "V16.0.0", "V16.1.0", "V16.2.0", "V17.0.0",
        "null"
    )

    /** 读取宿主 OplusBuild.VERSIONS 数组（宿主实际支持的版本名列表），每次访问重新反射取值。 */
    val getOSVersions get() = clazz.resolve().firstField { name = "VERSIONS" }.get<Array<String>>()

    /** 读取 OsdkVersionCodes 的字段名并排序；内部类缺失时返回 null。 */
    val getOsdkVersionCodes get() = osdkVersionCodesClazz?.fields?.map { it.name }?.sorted()

}