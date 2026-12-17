package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import android.app.Application
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.log.YLog
import org.lsposed.corepatch.Config
import org.lsposed.corepatch.Constant

/**
 * ApkSignatureVerifier 的 V1 签名校验兜底 hook。
 *
 * 在“绕过签名验证”开启时，若 verifyV1Signature 抛出签名错误（错误码 -103）或通过
 * ParseResult 返回错误，则改用已安装包或 APK 内 AndroidManifest 的 v1 证书构造新的
 * SigningDetails 并伪装为成功结果，使旧签名包能继续通过验证；同时在 Android 11+
 * 把最低签名方案版本强制为 0。
 */
@SuppressLint(
    "PrivateApi",
    "SoonBlockedPrivateApi",
    "BlockedPrivateApi",
    "DiscouragedPrivateApi",
)
object ApkSignatureVerifierHook : BaseHook() {

    /** hook 名称，用于日志输出与框架识别。 */
    override val name = "ApkSignatureVerifierHook"

    /**
     * 解析 ApkSignatureVerifier、SigningDetails、StrictJarFile、ParseInput 的相关成员，
     * 再安装 verifyV1Signature 与 getMinimumSignatureSchemeVersionForTargetSdk 的 hook。
     * 反射查找全部集中在 hook() 内完成，运行期回调只使用这里解析出的可空句柄。
     */
    override fun hook() {
        val apkSignatureVerifierClazz =
            "android.util.apk.ApkSignatureVerifier".toClass()

        val signingDetailsClazz =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                "android.content.pm.SigningDetails".toClass()
            } else {
                "android.content.pm.PackageParser\$SigningDetails".toClass()
            }
        // SigningDetails(Signature[] signatures, int signatureSchemeVersion)
        //Source ApkSignatureVerifier
        val signingDetailsConstructor =
            signingDetailsClazz.declaredConstructors.first { constructor ->
                constructor.parameterCount == 2 &&
                    constructor.parameterTypes[0].componentType == Signature::class.java &&
                    constructor.parameterTypes[1] == Int::class.java
            }.apply { isAccessible = true }

        // PackageParserException 的 error 字段保存错误码，-103 表示签名校验失败
        val packageParserExceptionClazz =
            "android.content.pm.PackageParser\$PackageParserException".toClass()
        val errorField = packageParserExceptionClazz.getDeclaredField("error").apply {
            isAccessible = true
        }

        // StrictJarFile 用于直接打开 APK 并读取 AndroidManifest.xml 条目
        val strictJarFileClazz = "android.util.jar.StrictJarFile".toClass()
        val strictJarFileConstructor = strictJarFileClazz.getDeclaredConstructor(
            String::class.java, Boolean::class.java, Boolean::class.java
        ).apply { isAccessible = true }
        val findEntryMethod = strictJarFileClazz.declaredMethods.first { method ->
            method.name == "findEntry" &&
                method.parameterCount == 1 &&
                method.parameterTypes[0] == String::class.java
        }.apply { isAccessible = true }
        val closeMethod = strictJarFileClazz.getDeclaredMethod("close").apply {
            isAccessible = true
        }
        // convertToSignatures 把 loadCertificates 得到的 Certificate[][] 转为 Signature[]
        val convertToSignaturesMethod =
            apkSignatureVerifierClazz.declaredMethods.first { method ->
                method.name == "convertToSignatures" && method.parameterCount == 1
            }.apply { isAccessible = true }

        // ParseResult 只在 Android 10+ 存在，用于解析新版本 verifyV1Signature 的返回值
        val parseResultClazz = "android.content.pm.parsing.result.ParseResult".toClassOrNull()
        val parseResultIsErrorMethod = parseResultClazz?.getMethod("isError")
        val parseResultGetErrorCodeMethod = parseResultClazz?.getMethod("getErrorCode")
        val parseResultGetResultMethod = parseResultClazz?.getMethod("getResult")
        // SigningDetailsWithDigests 只在部分版本存在；存在时返回值需再包一层
        val signingDetailsWithDigestsClazz =
            "android.util.apk.ApkSignatureVerifier\$SigningDetailsWithDigests".toClassOrNull()
        val signingDetailsWithDigestsConstructor = signingDetailsWithDigestsClazz
            ?.getDeclaredConstructor(signingDetailsClazz, Map::class.java)
            ?.apply { isAccessible = true }

        // ActivityThread.currentApplication() 用于取 PackageManager 读取已安装包的旧签名
        val activityThreadClazz = "android.app.ActivityThread".toClassOrNull()
        val currentApplicationMethod = activityThreadClazz?.let { clazz ->
            runCatching { clazz.getDeclaredMethod("currentApplication") }.getOrNull()
        }

        // loadCertificates 在 Android 9 为 2 参、Android 13 起为 3 参（多一个 ParseInput）
        val loadCertificatesMethod2 = apkSignatureVerifierClazz.declaredMethods.firstOrNull { method ->
            method.name == "loadCertificates" && method.parameterCount == 2
        }?.apply { isAccessible = true }
        val loadCertificatesMethod3 = apkSignatureVerifierClazz.declaredMethods.firstOrNull { method ->
            method.name == "loadCertificates" && method.parameterCount == 3
        }?.apply { isAccessible = true }

        // ParseInput 的 reset / success 用于把错误结果改写为成功结果
        val parseInputClazz = "android.content.pm.parsing.result.ParseInput".toClassOrNull()
        val parseInputResetMethod = parseInputClazz?.let { clazz ->
            runCatching { clazz.getMethod("reset") }.getOrNull()
        }
        val parseInputSuccessMethod = parseInputClazz?.let { clazz ->
            runCatching { clazz.getMethod("success", Any::class.java) }.getOrNull()
        }

        // https://cs.android.com/android/platform/superproject/+/android-9.0.0_r59:frameworks/base/core/java/android/util/apk/ApkSignatureVerifier.java;l=162
        // private static PackageParser.SigningDetails verifyV1Signature(String apkPath, boolean verifyFull)
        // https://cs.android.com/android/platform/superproject/+/android-12.0.0_r34:frameworks/base/core/java/android/util/apk/ApkSignatureVerifier.java;l=355
        // private static SigningDetailsWithDigests verifyV1Signature(String apkPath, boolean verifyFull)
        // https://cs.android.com/android/platform/superproject/+/android-13.0.0_r74:frameworks/base/core/java/android/util/apk/ApkSignatureVerifier.java;l=362
        // private static ParseResult<SigningDetailsWithDigests> verifyV1Signature(ParseInput input, String apkPath, boolean verifyFull)
        //Source ApkSignatureVerifier
        apkSignatureVerifierClazz.declaredMethods
            .filter { method -> method.name == "verifyV1Signature" }
            .forEach { verifyV1SignatureMethod ->
                verifyV1SignatureMethod.hook {
                    after {
                        if (Config.isBypassVerificationEnabled()) {
                            // 整个兜底过程包一层保护，任何反射/解析失败都只记日志并保留宿主原结果
                            runCatching {
                                val throwable = this.throwable
                                var parseError: Int? = null
                                // Android 10+：verifyV1Signature 返回 ParseResult，错误码在其 errorCode 中
                                if (parseResultClazz != null &&
                                    verifyV1SignatureMethod.returnType == parseResultClazz
                                ) {
                                    val parseResult = result
                                    if (parseResult != null &&
                                        parseResultIsErrorMethod?.invoke(parseResult) == true
                                    ) {
                                        parseError = parseResultGetErrorCodeMethod?.invoke(parseResult) as? Int
                                    }
                                }

                                // 既没有异常也没有 ParseResult 错误时无需兜底
                                if (throwable == null && parseError == null) return@runCatching

                                var signaturesBefore: Any? = null
                                // 旧签名参数位置：2 参签名在 0，3 参签名（含 ParseInput）在 1
                                val apkPath = args.getOrNull(if (parseError == null) 0 else 1) as? String
                                if (apkPath == null) {
                                    YLog.error("ApkSignatureVerifierHook: apkPath is null")
                                }
                                // use previous signatures, get from package manager
                                if (apkPath != null && Config.isUsePreviousSignaturesEnabled()) {
                                    try {
                                        val application = currentApplicationMethod?.invoke(null) as? Application
                                        if (application == null) {
                                            YLog.error("ApkSignatureVerifierHook: currentApplication is unavailable")
                                        } else {
                                            val packageManager = application.packageManager
                                            if (packageManager == null) {
                                                YLog.debug("Cannot get the Package Manager... Are you using MiUI?")
                                            } else {
                                                val packageInfo = packageManager.getPackageArchiveInfo(
                                                    apkPath,
                                                    0
                                                )
                                                packageInfo?.let { info ->
                                                    val installedPackageInfo = packageManager.getPackageInfo(
                                                        info.packageName,
                                                        PackageManager.GET_SIGNING_CERTIFICATES
                                                    )
                                                    signaturesBefore = installedPackageInfo.signingInfo
                                                        ?.signingCertificateHistory
                                                }
                                            }
                                        }
                                    } catch (t: Throwable) {
                                        YLog.debug("cannot get signatures from installed package: ${t.message}")
                                    }
                                }
                                // if previous signatures not found, parse it from apk
                                if (apkPath != null && signaturesBefore == null && Config.isBypassDigestEnabled()) {
                                    try {
                                        // verifyV1Signature(String apkPath, boolean verifyFull)
                                        // verifyV1Signature(ParseInput input, String apkPath, boolean verifyFull) // Android 13
                                        val originalJarFile = strictJarFileConstructor.newInstance(
                                            apkPath,
                                            true,
                                            false
                                        )
                                        try {
                                            val manifestEntry = findEntryMethod.invoke(
                                                originalJarFile, "AndroidManifest.xml"
                                            )

                                            //  9 private static Certificate[][] loadCertificates(StrictJarFile jarFile, ZipEntry entry)
                                            // 13 private static ParseResult<Certificate[][]> loadCertificates(
                                            //     ParseInput input, StrictJarFile jarFile, ZipEntry entry)
                                            val loadCertificatesMethod =
                                                if (parseError == null) loadCertificatesMethod2
                                                else loadCertificatesMethod3
                                            if (loadCertificatesMethod == null) {
                                                YLog.error("ApkSignatureVerifierHook: loadCertificates method not found")
                                            } else {
                                                val lastCerts = if (parseError == null) {
                                                    loadCertificatesMethod.invoke(
                                                        null, originalJarFile, manifestEntry
                                                    )
                                                } else {
                                                    val certs = loadCertificatesMethod.invoke(
                                                        null,
                                                        args.getOrNull(0),
                                                        originalJarFile,
                                                        manifestEntry
                                                    )
                                                    if (certs == null) {
                                                        YLog.error("ApkSignatureVerifierHook: loadCertificates returned null")
                                                        null
                                                    } else {
                                                        parseResultGetResultMethod?.invoke(certs)
                                                    }
                                                }
                                                if (lastCerts != null) {
                                                    signaturesBefore = convertToSignaturesMethod.invoke(
                                                        null, lastCerts
                                                    )
                                                } else {
                                                    YLog.error("ApkSignatureVerifierHook: loaded certificates are null")
                                                }
                                            }
                                        } finally {
                                            runCatching { closeMethod.invoke(originalJarFile) }
                                        }
                                    } catch (t: Throwable) {
                                        YLog.error("Unexpected error while parsing signatures", t)
                                    }
                                }

                                val signingDetailsArgs: Array<Any> = arrayOf(
                                    signaturesBefore ?: arrayOf(Signature(Constant.SIGNATURE)),
                                    1,
                                )
                                var newResult =
                                    signingDetailsConstructor.newInstance(*signingDetailsArgs)

                                // 修复 java.lang.ClassCastException: Cannot cast
                                // PackageParser$SigningDetails to SigningDetailsWithDigests
                                if (signingDetailsWithDigestsConstructor != null) {
                                    newResult = signingDetailsWithDigestsConstructor.newInstance(
                                        newResult, null
                                    )
                                }

                                // -103 为签名校验失败错误码；异常路径下直接替换为兜底 SigningDetails
                                if (throwable != null) {
                                    val cause = throwable.cause
                                    if (throwable.javaClass == packageParserExceptionClazz &&
                                        runCatching { errorField.getInt(throwable) }.getOrDefault(-1) == -103
                                    ) {
                                        // 新 API 中给 result 赋值会同时清除 throwable，无需再显式置空
                                        result = newResult
                                    }
                                    if (cause?.javaClass == packageParserExceptionClazz &&
                                        runCatching { errorField.getInt(cause) }.getOrDefault(-1) == -103
                                    ) {
                                        result = newResult
                                    }
                                }
                                // ParseResult 错误路径：reset 输入后以 success 包住兜底结果
                                if (parseError == -103) {
                                    val input = args.getOrNull(0)
                                    if (input == null ||
                                        parseInputResetMethod == null ||
                                        parseInputSuccessMethod == null
                                    ) {
                                        YLog.error("ApkSignatureVerifierHook: ParseInput or reset/success method unavailable")
                                    } else {
                                        parseInputResetMethod.invoke(input)
                                        result = parseInputSuccessMethod.invoke(input, newResult)
                                    }
                                }
                            }.onFailure {
                                YLog.error("ApkSignatureVerifierHook: failed to patch verifyV1Signature result", it)
                            }
                        }
                    }
                }
            }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // No signature found in package of version " + minSignatureSchemeVersion
            // + " or newer for package " + apkPath
            // https://cs.android.com/android/platform/superproject/+/android-11.0.0_r48:frameworks/base/core/java/android/util/apk/ApkSignatureVerifier.java;l=460
            // public static int getMinimumSignatureSchemeVersionForTargetSdk(int targetSdk)
            //Source ApkSignatureVerifier
            val getMinimumSignatureSchemeVersionForTargetSdkMethod = runCatching {
                apkSignatureVerifierClazz.getDeclaredMethod(
                    "getMinimumSignatureSchemeVersionForTargetSdk", Int::class.java
                )
            }.onFailure {
                YLog.error("ApkSignatureVerifierHook: getMinimumSignatureSchemeVersionForTargetSdk not found", it)
            }.getOrNull()
            if (getMinimumSignatureSchemeVersionForTargetSdkMethod != null) {
                getMinimumSignatureSchemeVersionForTargetSdkMethod.hook {
                    before {
                        // 返回 0 表示不限制最低签名方案版本
                        if (Config.isBypassVerificationEnabled()) {
                            result = 0
                        }
                    }
                }
            }
        }
    }
}