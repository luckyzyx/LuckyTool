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
 *
 * 加密实现在宿主的 EncryptUtils 里：旧版方法名为 queryEncryptName，
 * ColorOS 17 起该方法被混淆改名、方法体内不再带 queryEncryptName 标签，改按 encryptToMd5 标签定位。
 * @property dexKitBridge DexKit 检索桥，仅在 onHook 执行期间可用（由宿主在桥的 use 块内驱动本 hooker）。
 */
class DisableScreenshotPackageNameMd5Encrypt(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位 EncryptUtils 中的包名加密方法，拦截并直接把原始包名作为返回值。 */
    override fun onHook() {
        //Source EncryptUtils -> encryptToMd5 / queryEncryptName
        val classes = dexKitBridge.findClass {
            matcher {
                usingStrings("EncryptUtils", "encryptToMd5")
            }
        }.apply {
            //空结果由 checkDataList 记 error；命中多个类时继续在类列表里按方法签名收窄
            checkDataList("DisableScreenshotPackageNameMd5Encrypt", onlyOne = false)
        }
        if (classes.isNullOrEmpty()) return

        //旧版宿主的方法体内带 queryEncryptName 标签，优先命中它
        val legacyMethod = classes.findMethod {
            matcher {
                paramTypes(classOf<String>())
                returnType(classOf<String>())
                usingStrings("queryEncryptName")
            }
        }.singleOrNull()
        //ColorOS 17 起方法名被混淆、方法体内没有 queryEncryptName，改按 encryptToMd5 标签定位同签名的加密方法
        val method = legacyMethod ?: classes.findMethod {
            matcher {
                paramTypes(classOf<String>())
                returnType(classOf<String>())
                usingStrings("encryptToMd5")
            }
        }.apply {
            checkDataList("queryEncryptName")
        }.singleOrNull() ?: return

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