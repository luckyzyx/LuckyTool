package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 强制显示响铃模式磁贴，运行在 SystemUI 进程。
 * 从宿主默认不支持的磁贴列表里移除 ringermode、补写响铃磁贴构造后的 spec，
 * 并让 QSFactory 在创建 ringermode 时直接返回响铃磁贴；
 * 可选目标缺失时只记日志并放行宿主原实现，避免影响其他磁贴。
 */
object ForceDisplayOfRingingStatusToggleTiles : YukiBaseHooker() {

    /** 安装三处 hook：磁贴支持列表、响铃磁贴可用性与 QSFactory 创建入口。 */
    override fun onHook() {
        //Source QSTileHostHelper
        VariousClass(
            "com.oplusos.systemui.qs.helper.QSTileHostHelper",  //C13
            "com.oplus.systemui.qs.helper.QSTileHostHelper"  //C14 C15 C16
        ).toClass().resolve().apply {
            firstMethod { name = "getDfltUnsupportedTileString" }.hook {
                after {
                    val list = result<List<String>>() ?: return@after
                    val new = list.toMutableList().apply {
                        // 宿主默认把 ringermode 算作不支持的磁贴，移除后才会出现在可选列表
                        remove("ringermode")
                    }
                    result = ArrayList(new)
                }
            }
        }

        //Source RingerModeTile
        VariousClass(
            "com.oplusos.systemui.qs.tiles.FlavorOneRingerModeTile",  //C13
            "com.oplus.systemui.qs.tiles.FlavorOneRingerModeTile",  //C14.0 C14.0.1
            "com.oplus.systemui.qs.tiles.ThreeStageRingerModeTile" //C14.1 C15 C16
        ).toClass().resolve().apply {
            //修复实例为Null无法获取spec问题
            firstConstructor().hook {
                after {
                    // 构造完成后补写 spec，宿主后续才能按 ringermode 找到这个磁贴
                    val setTileSpec = firstMethodOrNull { name = "setTileSpec"; superclass() }
                    if (setTileSpec == null) {
                        YLog.debug("ForceDisplayOfRingingStatusToggleTiles -> 未找到 setTileSpec，跳过")
                        return@after
                    }
                    setTileSpec.of(instance).invoke("ringermode")
                }
            }
            // 忽略宿主“该磁贴不可用”的判断，使响铃磁贴始终可选
            firstMethod { name = "isAvailable"; superclass() }.intercept { true }
        }

        //Source OplusQSFactoryImpl
        VariousClass(
            "com.oplusos.systemui.qs.qstileimpl.OplusQSFactoryImpl",  //C13
            "com.oplus.systemui.qs.qstileimpl.OplusQSFactoryImpl",  //C14
            "com.oplus.systemui.qs.tileimpl.OplusQSFactoryImpl"  //C15 C16
        ).toClass().resolve().apply {
            firstMethod {
                name = "createTile"
                parameters(String::class)
            }.hook {
                before {
                    val key = firstArg().get<String>() ?: ""
                    if (key == "ringermode") {
                        // 字段名随版本变化，按名称包含的 provider 关键字匹配
                        val provider = firstFieldOrNull {
//                            name = "mFlavorOneRingerModeTileProvider"
//                            name = "mThreeStageRingerModeTileProvider"
                            name { it.contains("RingerModeTileProvider") }
                        }?.of(instance)?.get() ?: run {
                            YLog.debug("ForceDisplayOfRingingStatusToggleTiles -> 未找到 RingerModeTileProvider，放行原实现")
                            return@before
                        }
                        // 缺少 provider.get 时回退宿主 createTile，避免强制返回空磁贴
                        val get = provider.asResolver().firstMethodOrNull {
                            name = "get"; returnType = Any::class
                        }
                        if (get == null) {
                            YLog.debug("ForceDisplayOfRingingStatusToggleTiles -> 未找到 provider.get，放行原实现")
                            return@before
                        }
                        result = get.invoke()
                    }
                }
            }
        }
    }
}