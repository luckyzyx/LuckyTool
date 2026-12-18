package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.log.YLog
import org.lsposed.corepatch.Config
import java.security.cert.Certificate

/**
 * StrictJarVerifier 的 JAR 摘要与签名校验 hook。
 *
 * 负责：
 * - 开启“绕过签名验证”时让 verifyMessageDigest 与 verify 直接返回 true；
 * - 构造完成后关闭 signatureSchemeRollbackProtectionsEnforced，跳过回滚保护；
 * - 开启“绕过摘要校验”且未启用“沿用旧签名”时，在 verifyBytes 后自行解析 PKCS7，
 *   用块内签名者证书链作为 verifyBytes 的返回值。
 */
object StrictJarVerifierHook : BaseHook() {

    /** hook 名称，用于日志输出与框架识别。 */
    override val name = "StrictJarVerifierHook"

    /**
     * 解析 StrictJarVerifier、PKCS7、SignerInfo 的相关成员并安装 hook。
     * 解析在 hook() 内完成，运行期回调只使用已解析的反射句柄。
     */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    override fun hook() {
        val strictJarVerifierClazz = "android.util.jar.StrictJarVerifier".toClass()

        // https://cs.android.com/android/platform/superproject/main/+/main:frameworks/base/core/java/android/util/jar/StrictJarVerifier.java;l=529
        // private static boolean verifyMessageDigest(byte[] expected, byte[] encodedActual)
        //Source StrictJarVerifier
        val verifyMessageDigestMethod =
            strictJarVerifierClazz.declaredMethods.first { m -> m.name == "verifyMessageDigest" && m.returnType == Boolean::class.java }
        verifyMessageDigestMethod.hook {
            before {
                // 返回 true 表示条目消息摘要校验通过
                if (Config.isBypassVerificationEnabled()) {
                    result = true
                }
            }
        }

        // https://cs.android.com/android/platform/superproject/main/+/main:frameworks/base/core/java/android/util/jar/StrictJarVerifier.java;l=502
        // private boolean verify(
        //     Attributes attributes,
        //     String entry,
        //     byte[] data,
        //     int start,
        //     int end,
        //     boolean ignoreSecondEndline,
        //     boolean ignorable)
        //Source StrictJarVerifier
        val verifyMethod =
            strictJarVerifierClazz.declaredMethods.first { m -> m.name == "verify" && m.returnType == Boolean::class.java }
        verifyMethod.hook {
            before {
                // 返回 true 表示条目签名校验通过
                if (Config.isBypassVerificationEnabled()) {
                    result = true
                }
            }
        }

        //Source StrictJarVerifier
        val strictJarVerifierConstructor = strictJarVerifierClazz.declaredConstructors.firstOrNull()
        if (strictJarVerifierConstructor == null) {
            YLog.error("StrictJarVerifierHook: StrictJarVerifier constructor not found")
            return
        }
        val signatureSchemeRollbackProtectionsEnforcedField =
            strictJarVerifierClazz.declaredFields.first { f -> f.name == "signatureSchemeRollbackProtectionsEnforced" }
        signatureSchemeRollbackProtectionsEnforcedField.isAccessible = true
        strictJarVerifierConstructor.hook {
            after {
                if (Config.isBypassVerificationEnabled()) {
                    val verifier = instanceOrNull ?: return@after
                    // 关闭签名方案回滚保护；反射失败只记日志，保持宿主默认行为
                    runCatching { signatureSchemeRollbackProtectionsEnforcedField.set(verifier, false) }
                        .onFailure {
                            YLog.error("StrictJarVerifierHook: failed to disable signature scheme rollback protection", it)
                        }
                }
            }
        }

        val pkcs7Clazz = "sun.security.pkcs.PKCS7".toClass()
        val pkcs7Constructor = pkcs7Clazz.declaredConstructors.first { c ->
            c.parameterTypes.size == 1 && c.parameterTypes[0] == ByteArray::class.java
        }
        val getSignerInfosMethod = pkcs7Clazz.getDeclaredMethod("getSignerInfos")
        val signerInfoClazz = "sun.security.pkcs.SignerInfo".toClass()
        val getCertificateChainMethod =
            signerInfoClazz.getDeclaredMethod("getCertificateChain", pkcs7Clazz)

        // https://cs.android.com/android/platform/superproject/main/+/main:frameworks/base/core/java/android/util/jar/StrictJarVerifier.java;l=324
        // static Certificate[] verifyBytes(byte[] blockBytes, byte[] sfBytes)
        //Source StrictJarVerifier
        val verifyBytesMethod = strictJarVerifierClazz.getDeclaredMethod(
            "verifyBytes", ByteArray::class.java, ByteArray::class.java
        )
        verifyBytesMethod.hook {
            after {
                if (Config.isBypassDigestEnabled() && !Config.isUsePreviousSignaturesEnabled()) {
                    val blockBytes = args.getOrNull(0) as? ByteArray
                    if (blockBytes == null) {
                        YLog.error("StrictJarVerifierHook: verifyBytes blockBytes is null")
                        return@after
                    }
                    // 自行解析 PKCS7 签名块：失败时保持原 result，不把异常抛回宿主
                    val certificates = runCatching {
                        val block = pkcs7Constructor.newInstance(blockBytes)
                        val signerInfo = getSignerInfosMethod.invoke(block) as? Array<*>
                            ?: return@runCatching null
                        if (signerInfo.isEmpty()) return@runCatching null
                        val signer = signerInfo[0] ?: return@runCatching null
                        // libcore 的 SignerInfo.getCertificateChain 返回 ArrayList<X509Certificate>（List 而非数组），
                        // 需转换为 Certificate[] 以匹配 verifyBytes 的声明返回类型，否则框架返回值类型校验会抛
                        // ClassCastException: Return value's type from hook callback does not match the hooked method
                        val certs = getCertificateChainMethod.invoke(signer, block) as? List<*>
                            ?: return@runCatching null
                        certs.map { it as? Certificate ?: return@runCatching null }.toTypedArray()
                    }.onFailure {
                        YLog.error("StrictJarVerifierHook: failed to parse PKCS7 signer certificate chain", it)
                    }.getOrNull()
                    // 解析成功才覆盖返回值；新 API 中给 result 赋值会同时清除 throwable，无需显式置空
                    if (certificates != null) result = certificates
                }
            }
        }
    }
}