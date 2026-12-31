package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.lsposed.corepatch.Config
import org.lsposed.corepatch.XposedHelper
import org.lsposed.corepatch.hook.ApkSignatureVerifierHook
import org.lsposed.corepatch.hook.ApkSigningBlockUtilsHook
import org.lsposed.corepatch.hook.ApplicationInfoHook
import org.lsposed.corepatch.hook.AssetManagerHook
import org.lsposed.corepatch.hook.FrameworkParsingPackageUtilsHook
import org.lsposed.corepatch.hook.InstallPackageHelperHook
import org.lsposed.corepatch.hook.KeySetManagerServiceHook
import org.lsposed.corepatch.hook.MessageDigestHook
import org.lsposed.corepatch.hook.NtConfigListServiceImplHook
import org.lsposed.corepatch.hook.PackageInstallerSessionHook
import org.lsposed.corepatch.hook.PackageManagerServiceHook
import org.lsposed.corepatch.hook.PackageManagerServiceImplHook
import org.lsposed.corepatch.hook.PackageManagerServiceUtilsHook
import org.lsposed.corepatch.hook.ReconcilePackageUtilsHook
import org.lsposed.corepatch.hook.ScanPackageUtilsHook
import org.lsposed.corepatch.hook.SharedUserSettingHook
import org.lsposed.corepatch.hook.SigningDetailsHook
import org.lsposed.corepatch.hook.StrictJarVerifierHook
import org.lsposed.corepatch.hook.VerificationParamsHook
import org.lsposed.corepatch.hook.VerifyingSessionHook

/**
 * 核心破解（安装校验绕过）的装载入口，运行在 system_server 进程。
 * onHook 时先把模块偏好绑定到 CorePatch 的 Config（各子 hook 从 Config 读取开关），
 * 再把当前 hooker 上下文交给 XposedHelper 适配层，最后按固定顺序逐个初始化各子 hooker。
 */
object HookCorePatch : YukiBaseHooker() {

    /**
     * 绑定配置与宿主上下文，然后按固定顺序初始化全部核心破解子 hooker。
     * 必须先 Config.bind 与 XposedHelper.bind 再 init，子 hooker 才能在 hook() 里读到配置并注册 hook；
     * 子 hooker 通过 BaseHook.init 自行捕获异常并记日志，单个失败不影响其余 hooker。
     */
    override fun onHook() {
//        YLog.debug("onSystemServerStarting: Current sdk version is ${Build.VERSION.SDK_INT}")
        Config.bind(preferences(ModulePrefs))
        XposedHelper.bind(this)
//        Config.printAllConfig()

        listOf(
            ApkSignatureVerifierHook,
            ApkSigningBlockUtilsHook,
            ApplicationInfoHook,
            AssetManagerHook,
            FrameworkParsingPackageUtilsHook,
            InstallPackageHelperHook,
            KeySetManagerServiceHook,
            MessageDigestHook,
            NtConfigListServiceImplHook,
            PackageInstallerSessionHook,
            PackageManagerServiceHook,
            PackageManagerServiceImplHook,
            PackageManagerServiceUtilsHook,
            ReconcilePackageUtilsHook,
            ScanPackageUtilsHook,
            SharedUserSettingHook,
            SigningDetailsHook,
            StrictJarVerifierHook,
            VerificationParamsHook,
            VerifyingSessionHook,
        ).forEach { it.init() }
    }
}