package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.os.Build
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.log.YLog
import org.lsposed.corepatch.Config
import java.lang.reflect.Field

/**
 * SharedUserSetting 的共享用户签名合并 hook。
 *
 * 仅在 Android 11 及以上、且“绕过摘要校验”和“绕过共享用户校验”同时开启时生效：
 * 在 removePackage / addPackage 执行前扫描共享用户下其余包的签名，若目标包与共享用户当前签名
 * 互不兼容，则用其余包的签名谱系合并出新签名写回共享用户，避免共享用户签名不一致导致安装失败。
 * 系统共享用户（FLAG_SYSTEM）不修改签名。
 */
object SharedUserSettingHook : BaseHook() {

    /** hook 名称，用于日志输出与框架识别。 */
    override val name = "SharedUserSettingHook"

    /**
     * 解析 SharedUserSetting、PackageSignatures、SigningDetails 的相关成员，并 hook
     * removePackage 与 addPackage。解析集中在 hook() 内完成，运行期回调只使用已解析句柄。
     */
    @SuppressLint("PrivateApi")
    override fun hook() {
        // 共享用户签名合并逻辑仅存在于 Android 11 及以上
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return

        val sharedUserSettingClazz =
            "com.android.server.pm.SharedUserSetting".toClass()
        // uidFlags 记录共享用户的标志位，用于判断是否为系统共享用户
        val uidFlagsField = sharedUserSettingClazz.getDeclaredField("uidFlags")
        uidFlagsField.isAccessible = true
        // 12 final ArraySet<PackageSetting> packages;
        // 13 private final WatchedArraySet<PackageSetting> mPackages, get ArraySet mStorage
        val packagesField =
            sharedUserSettingClazz.declaredFields.first { f -> f.name == "packages" || f.name == "mPackages" }
        packagesField.isAccessible = true

        // PackageSignatures 保存包或共享用户的签名，其中 mSigningDetails 是真实的 SigningDetails
        val packageSignaturesClazz =
            "com.android.server.pm.PackageSignatures".toClass()
        val signingDetailsField = packageSignaturesClazz.getDeclaredField("mSigningDetails")
        signingDetailsField.isAccessible = true

        val signingDetailsClazz = signingDetailsField.type
        // checkCapability(SigningDetails oldDetails, int flags)：判断签名是否具备指定能力
        val checkCapabilityMethod =
            signingDetailsClazz.getDeclaredMethod(
                "checkCapability", signingDetailsClazz, Int::class.java
            )
        // mergeLineageWith 在 Android 13 起多了一个 capability 参数
        val mergeLineageWithMethod =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                signingDetailsClazz.getDeclaredMethod(
                    "mergeLineageWith", signingDetailsClazz, Int::class.java
                )
            } else {
                signingDetailsClazz.getDeclaredMethod("mergeLineageWith", signingDetailsClazz)
            }

        /**
         * 合并两份签名谱系：Android 13+ 传入 MERGE_RESTRICTED_CAPABILITY(2) 以保留受限能力。
         * 反射调用失败时记录日志并返回 null，调用方据此放弃写回共享用户签名。
         */
        fun mergeLineageWith(first: Any, second: Any): Any? =
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    mergeLineageWithMethod.invoke(first, second, 2 /* MERGE_RESTRICTED_CAPABILITY */)
                } else {
                    mergeLineageWithMethod.invoke(first, second)
                }
            }.onFailure {
                YLog.error("SharedUserSettingHook: failed to merge signing lineage", it)
            }.getOrNull()

        //Source SharedUserSetting
        val removePackageMethod =
            sharedUserSettingClazz.declaredMethods.first { m -> m.name == "removePackage" }
        removePackageMethod.hook {
            before {
                // 未同时开启摘要与共享用户绕过时不改写签名
                if (!Config.isBypassDigestEnabled() || !Config.isBypassSharedUserEnabled()) {
                    return@before
                }
                val thisObject = instanceOrNull ?: return@before
                // 系统共享用户的签名不允许被改写
                val uidFlags = runCatching { uidFlagsField.get(thisObject) as? Int }
                    .onFailure { YLog.error("SharedUserSettingHook: failed to read uidFlags", it) }
                    .getOrNull() ?: return@before
                if (uidFlags and ApplicationInfo.FLAG_SYSTEM != 0) {
                    return@before // do not modify system's signature
                }
                val toRemove = args.getOrNull(0) ?: return@before
                var removed = false
                val sharedUserSig = getSigningDetails(thisObject) ?: return@before
                var newSignatures: Any? = null

                val packagesSettings = runCatching { packagesField.get(thisObject) }
                    .onFailure { YLog.error("SharedUserSettingHook: failed to read packages field", it) }
                    .getOrNull()
                if (packagesSettings == null) {
                    YLog.error("SharedUserSettingHook: packages field is null")
                    return@before
                }
                val packageStorage = getPackageStorage(packagesSettings)
                val valueAtMethod =
                    packageStorage.javaClass.declaredMethods.firstOrNull { m -> m.name == "valueAt" }
                val sizeMethod =
                    packageStorage.javaClass.declaredMethods.firstOrNull { m -> m.name == "size" }
                if (valueAtMethod == null || sizeMethod == null) {
                    YLog.error("SharedUserSettingHook: valueAt or size not found on package storage")
                    return@before
                }
                val pkgSize = runCatching { sizeMethod.invoke(packageStorage) as? Int }
                    .onFailure { YLog.error("SharedUserSettingHook: failed to read package storage size", it) }
                    .getOrNull() ?: return@before
                if (pkgSize == 0) return@before
                for (i in 0 until pkgSize) {
                    val pkg = runCatching { valueAtMethod.invoke(packageStorage, i) }
                        .onFailure { YLog.error("SharedUserSettingHook: failed to read package at index $i", it) }
                        .getOrNull() ?: continue
                    // skip the removed package
                    if (pkg == toRemove) {
                        removed = true
                        continue
                    }
                    val packagesSignatures = getSigningDetails(pkg) ?: continue
                    // 用原方法双向比较包签名与共享用户签名；任一方向具备能力即说明已有兼容签名，保持原签名
                    val b1 = runCatching {
                        checkCapabilityMethod.invokeOriginal(packagesSignatures, sharedUserSig, 0) as? Boolean
                    }.onFailure {
                        YLog.error("SharedUserSettingHook: checkCapability failed", it)
                    }.getOrNull() ?: return@before
                    val b2 = runCatching {
                        checkCapabilityMethod.invokeOriginal(sharedUserSig, packagesSignatures, 0) as? Boolean
                    }.onFailure {
                        YLog.error("SharedUserSettingHook: checkCapability failed", it)
                    }.getOrNull() ?: return@before
                    // if old signing exists, return
                    if (b1 || b2) {
                        return@before
                    }
                    // otherwise, choose the first signature we meet, and merge with others if possible
                    // https://cs.android.com/android/platform/superproject/main/+/main:frameworks/base/services/core/java/com/android/server/pm/ReconcilePackageUtils.java;l=193;drc=c9a8baf585e8eb0f3272443930301a61331b65c1
                    // respect to system
                    newSignatures = if (newSignatures == null) packagesSignatures
                    else mergeLineageWith(newSignatures, packagesSignatures)
                }
                if (!removed || newSignatures == null) return@before
                setSigningDetails(thisObject, newSignatures)
            }
        }

        //Source SharedUserSetting
        val addPackageMethod =
            sharedUserSettingClazz.declaredMethods.first { m -> m.name == "addPackage" }
        addPackageMethod.hook {
            before {
                // 未同时开启摘要与共享用户绕过时不改写签名
                if (!Config.isBypassDigestEnabled() || !Config.isBypassSharedUserEnabled()) {
                    return@before
                }
                val thisObject = instanceOrNull ?: return@before
                // 系统共享用户的签名不允许被改写
                val uidFlags = runCatching { uidFlagsField.get(thisObject) as? Int }
                    .onFailure { YLog.error("SharedUserSettingHook: failed to read uidFlags", it) }
                    .getOrNull() ?: return@before
                if (uidFlags and ApplicationInfo.FLAG_SYSTEM != 0) {
                    return@before // do not modify system's signature
                }
                val toAdd = args.getOrNull(0) ?: return@before
                var added = false
                val sharedUserSig = getSigningDetails(thisObject) ?: return@before
                var newSignatures: Any? = null
                val packagesSettings = runCatching { packagesField.get(thisObject) }
                    .onFailure { YLog.error("SharedUserSettingHook: failed to read packages field", it) }
                    .getOrNull()
                if (packagesSettings == null) {
                    YLog.error("SharedUserSettingHook: packages field is null")
                    return@before
                }
                val packageStorage = getPackageStorage(packagesSettings)
                val valueAtMethod =
                    packageStorage.javaClass.declaredMethods.firstOrNull { m -> m.name == "valueAt" }
                val sizeMethod =
                    packageStorage.javaClass.declaredMethods.firstOrNull { m -> m.name == "size" }
                if (valueAtMethod == null || sizeMethod == null) {
                    YLog.error("SharedUserSettingHook: valueAt or size not found on package storage")
                    return@before
                }
                val pkgSize = runCatching { sizeMethod.invoke(packageStorage) as? Int }
                    .onFailure { YLog.error("SharedUserSettingHook: failed to read package storage size", it) }
                    .getOrNull() ?: return@before
                if (pkgSize == 0) return@before
                for (i in 0 until pkgSize) {
                    var pkg = runCatching { valueAtMethod.invoke(packageStorage, i) }
                        .onFailure { YLog.error("SharedUserSettingHook: failed to read package at index $i", it) }
                        .getOrNull() ?: continue
                    // skip the added package
                    if (pkg == toAdd) {
                        added = true
                        pkg = toAdd
                    }
                    val packagesSignatures = getSigningDetails(pkg) ?: continue
                    // 用原方法双向比较包签名与共享用户签名；任一方向具备能力即说明已有兼容签名，保持原签名
                    val b1 = runCatching {
                        checkCapabilityMethod.invokeOriginal(packagesSignatures, sharedUserSig, 0) as? Boolean
                    }.onFailure {
                        YLog.error("SharedUserSettingHook: checkCapability failed", it)
                    }.getOrNull() ?: return@before
                    val b2 = runCatching {
                        checkCapabilityMethod.invokeOriginal(sharedUserSig, packagesSignatures, 0) as? Boolean
                    }.onFailure {
                        YLog.error("SharedUserSettingHook: checkCapability failed", it)
                    }.getOrNull() ?: return@before
                    // if old signing exists, return
                    if (b1 || b2) return@before
                    // otherwise, choose the first signature we meet, and merge with others if possible
                    // https://cs.android.com/android/platform/superproject/main/+/main:frameworks/base/services/core/java/com/android/server/pm/ReconcilePackageUtils.java;l=193;drc=c9a8baf585e8eb0f3272443930301a61331b65c1
                    // respect to system
                    newSignatures = if (newSignatures == null) packagesSignatures
                    else mergeLineageWith(newSignatures, packagesSignatures)
                }
                if (!added || newSignatures == null) return@before
                setSigningDetails(thisObject, newSignatures)
            }
        }
    }

    /**
     * 取 PackageSetting 的包集合存储：Android 13 起 mPackages 是 WatchedArraySet，需读取其 mStorage
     * 得到真正的 ArraySet；不存在 mStorage 或读取失败时回退为传入对象本身。
     */
    fun getPackageStorage(packagesSettings: Any): Any {
        val storageField =
            packagesSettings.javaClass.declaredFields.firstOrNull { it.name == "mStorage" }
        if (storageField == null) return packagesSettings
        return runCatching {
            storageField.isAccessible = true
            storageField.get(packagesSettings) ?: packagesSettings
        }.onFailure {
            YLog.error("SharedUserSettingHook: failed to read package storage field", it)
        }.getOrDefault(packagesSettings)
    }

    /**
     * 读取 PackageSetting 或 SharedUserSetting 当前的 SigningDetails。
     * signatures 字段可能声明在父类，先查本类再查父类；任一步失败返回 null 由调用方跳过。
     */
    fun getSigningDetails(pkgOrSharedUser: Any): Any? {
        val signaturesField = findSignaturesField(pkgOrSharedUser) ?: return null
        return runCatching {
            signaturesField.isAccessible = true
            val signatures = signaturesField.get(pkgOrSharedUser) ?: return@runCatching null
            val mSigningDetailsField = signatures.javaClass.getDeclaredField("mSigningDetails")
            mSigningDetailsField.isAccessible = true
            mSigningDetailsField.get(signatures)
        }.onFailure {
            YLog.error("SharedUserSettingHook: failed to read signing details", it)
        }.getOrNull()
    }

    /**
     * 把新的 SigningDetails 写回 PackageSetting 或 SharedUserSetting 的 PackageSignatures。
     * 任一步失败只记录日志，不向宿主抛出异常。
     */
    fun setSigningDetails(pkgOrSharedUser: Any, signingDetails: Any?) {
        val signaturesField = findSignaturesField(pkgOrSharedUser) ?: return
        runCatching {
            signaturesField.isAccessible = true
            val signatures = signaturesField.get(pkgOrSharedUser) ?: return@runCatching
            val mSigningDetailsField = signatures.javaClass.getDeclaredField("mSigningDetails")
            mSigningDetailsField.isAccessible = true
            mSigningDetailsField.set(signatures, signingDetails)
        }.onFailure {
            YLog.error("SharedUserSettingHook: failed to write signing details", it)
        }
    }

    /** 查找 signatures 字段：先查对象自身类，再查父类，均不存在返回 null。 */
    private fun findSignaturesField(target: Any): Field? {
        val clazz = target.javaClass
        return runCatching { clazz.getDeclaredField("signatures") }.getOrNull()
            ?: clazz.superclass?.let { superClazz ->
                runCatching { superClazz.getDeclaredField("signatures") }.getOrNull()
            }
    }
}