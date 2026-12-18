package com.luckyzyx.luckytool.hook.scopes.screenshot

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 关闭截图文件命名时对包名的 MD5 加密，还原为原始包名。
 * @property dexKitBridge DexKit 检索桥，仅在 onHook 执行期间可用（由宿主在桥的 use 块内驱动本 hooker）。
 */
class DisableScreenshotPackageNameMd5Encrypt(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 定位 EncryptUtils 中的 queryEncryptName(String) 方法，拦截并直接把原始包名作为返回值。
     */
    override fun onHook() {
        //Source EncryptUtils
        dexKitBridge.findClass {
            matcher {
            addMethod { returnType(classOf<String>()) }
                usingStrings("EncryptUtils", "encryptToMd5", "queryEncryptName")
            }
        }.apply {
            checkDataList("DisableScreenshotPackageNameMd5Encrypt")

            findMethod {
                matcher {
                    paramTypes(classOf<String>())
                    returnType(classOf<String>())
                    usingStrings("queryEncryptName")
                }
            }.apply {
                checkDataList("queryEncryptName")

                // 方法搜索结果为空时放弃 hook
                val method = singleOrNull() ?: return@apply
                method.className.toClass().resolve().apply {
                    firstMethod {
                        name = method.methodName
                        parameters(String::class)
                        returnType = String::class
                    }.hook {
                        before {
                            // 入参为有效包名时跳过加密，直接让方法返回包名本身
                            val packName = firstArg().get<String>() ?: ""
                            if (packName.isNotBlank()) result = packName
                        }
                    }
                }
            }
        }
    }
}