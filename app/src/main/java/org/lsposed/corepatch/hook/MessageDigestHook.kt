package org.lsposed.corepatch.hook

import com.highcapable.yukihookapi.extension.kavaref.toClass
import org.lsposed.corepatch.Config

/**
 * 摘要比较绕过 hook。
 *
 * 拦截 java.security.MessageDigest.isEqual，开启“跳过签名校验”时无条件返回 true，
 * 让宿主把两份摘要视为一致，从而跳过基于摘要的完整性比对。宿主校验代码运行所在进程均会命中。
 */
object MessageDigestHook : BaseHook() {
    /** 当前 hooker 的显示名称。 */
    override val name = "MessageDigestHook"

    /** 定位 `MessageDigest.isEqual` 并在原方法执行前把结果改写为 true。 */
    override fun hook() {
        val messageDigestClazz = "java.security.MessageDigest".toClass()
        //Source MessageDigest
        // https://cs.android.com/android/platform/superproject/main/+/main:libcore/ojluni/src/main/java/java/security/MessageDigest.java;l=518
        // public static boolean isEqual(byte[] digesta, byte[] digestb)
        val isEqualMethod = messageDigestClazz.getDeclaredMethod(
            "isEqual", ByteArray::class.java, ByteArray::class.java
        )
        isEqualMethod.hook {
            before {
                // 仅开启绕过校验时短路比较，否则沿用宿主自己的比较结果。
                if (Config.isBypassVerificationEnabled()) {
                    result = true
                }
            }
        }
    }
}