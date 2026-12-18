package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * AI 单元路由（Router）所在进程的云侧能力开关控制。
 * 拦截 Router.getDefaultConfiguration 返回的默认配置列表，把云侧 AIGC 图像分割与局部重绘单元
 * 改为启用并清空白名单限制，使原本被禁用或仅限白名单机型的设备也能使用这两个单元。
 */
object HookAIUnit : YukiBaseHooker() {

    /**
     * 定位 Router.getDefaultConfiguration 并在返回后修改配置列表。
     * 列表项的方法按实例在运行期解析，缺失时只记日志并跳过该项，不向宿主抛出查找异常。
     */
    override fun onHook() {
        //Source Router
        "com.oplus.aiunit.router.Router".toClass().resolve().apply {
            firstMethod { name = "getDefaultConfiguration" }.hook {
                after {
                    //返回不是列表或列表为空时保持宿主原结果，直接放行
                    val list = result<List<Any>>()?.takeIf { it.isNotEmpty() } ?: return@after
                    list.forEachIndexed { index, it ->
                        //运行期按实例解析宿主方法，缺失时跳过当前配置项，避免异常逃逸到宿主
                        val unitName = it.asResolver().firstMethodOrNull { name = "getUnitName" }
                            ?.invoke<String>()
                        if (unitName == null) {
                            YLog.debug("HookAIUnit getUnitName missing at index $index, skip")
                            return@forEachIndexed
                        }
                        //只放开云侧图像分割与局部重绘两个单元，其余配置项原样保留
                        when (unitName) {
                            "cloud_aigc_segmentation", "cloud_aigc_sdinpainting" -> {
                                //setDisabled(false) 取消单元禁用，setWhiteModels("") 清空白名单以放开所有机型
                                val setDisabled = it.asResolver()
                                    .firstMethodOrNull { name = "setDisabled" }
                                if (setDisabled != null) setDisabled.invoke(false)
                                else YLog.debug("HookAIUnit setDisabled missing: $unitName")

                                val setWhiteModels = it.asResolver()
                                    .firstMethodOrNull { name = "setWhiteModels" }
                                if (setWhiteModels != null) setWhiteModels.invoke("")
                                else YLog.debug("HookAIUnit setWhiteModels missing: $unitName")
                            }
                        }
                    }
                }
            }
        }
    }
}