package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.lsposed.corepatch.Config
import org.lsposed.corepatch.hook.ApkSignatureVerifierHook
import org.lsposed.corepatch.hook.ApkSigningBlockUtilsHook
import org.lsposed.corepatch.hook.ApplicationInfoHook
import org.lsposed.corepatch.hook.AssetManagerHook
import org.lsposed.corepatch.hook.InstallPackageHelperHook
import org.lsposed.corepatch.hook.KeySetManagerServiceHook
import org.lsposed.corepatch.hook.MessageDigestHook
import org.lsposed.corepatch.hook.NtConfigListServiceImplHook
import org.lsposed.corepatch.hook.PackageManagerServiceHook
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
 * 再逐一加载签名校验、包扫描、安装校验与密钥管理等子 hooker。
 */
object HookCorePatch : YukiBaseHooker() {

    /**
     * 绑定模块偏好并加载全部核心破解子 hooker。
     * 必须先 Config.bind 再 loadHooker，使各子 hooker 能从 Config 读到模块配置的开关。
     */
    override fun onHook() {
//        YLog.debug("onSystemServerStarting: Current sdk version is ${Build.VERSION.SDK_INT}")
        Config.bind(preferences(ModulePrefs))
//        Config.printAllConfig()

        loadHooker(ApkSignatureVerifierHook)
        loadHooker(ApkSigningBlockUtilsHook)
        loadHooker(ApplicationInfoHook)
        loadHooker(AssetManagerHook)
        loadHooker(InstallPackageHelperHook)
        loadHooker(KeySetManagerServiceHook)
        loadHooker(MessageDigestHook)
        loadHooker(NtConfigListServiceImplHook)
        loadHooker(PackageManagerServiceHook)
        loadHooker(PackageManagerServiceUtilsHook)
        loadHooker(ReconcilePackageUtilsHook)
        loadHooker(ScanPackageUtilsHook)
        loadHooker(SharedUserSettingHook)
        loadHooker(SigningDetailsHook)
        loadHooker(StrictJarVerifierHook)
        loadHooker(VerificationParamsHook)
        loadHooker(VerifyingSessionHook)
    }
}