package org.lsposed.corepatch.hook

import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.log.YLog
import org.lsposed.corepatch.Config

/**
 * Nothing Phone 系统服务 NtConfigListServiceImpl 的安装/启动拦截 hook。
 *
 * 仅在“绕过应用拦截”开启时让 isInstallingAppForbidden 与 isStartingAppForbidden 返回 false；
 * 非 Nothing 机型或宿主不存在该类时直接跳过，不影响其他机型。
 */
object NtConfigListServiceImplHook : BaseHook() {

    /** hook 名称，用于日志输出与框架识别。 */
    override val name = "NtConfigListServiceImplHook"

    /**
     * 解析 Nothing 专有服务类并 hook 安装/启动禁止判断。
     * 类或目标方法缺失时只记录日志并跳过，不抛异常中断其他 hook。
     */
    override fun hook() {
        // 该服务仅存在于 Nothing 机型，缺失时安全跳过
        val ntConfigListServiceImplClazz =
            "com.nothing.server.ex.NtConfigListServiceImpl".toClassOrNull()
        if (ntConfigListServiceImplClazz == null) {
            YLog.debug("NtConfigListServiceImplHook: class not found, skip")
            return
        }
        //Source NtConfigListServiceImpl
        val isInstallingAppForbiddenMethod =
            ntConfigListServiceImplClazz.declaredMethods.firstOrNull { m -> m.name == "isInstallingAppForbidden" }
        if (isInstallingAppForbiddenMethod == null) {
            YLog.error("NtConfigListServiceImplHook: isInstallingAppForbidden not found")
        } else {
            isInstallingAppForbiddenMethod.hook {
                before {
                    // 返回 false 表示不禁止安装
                    if (Config.isBypassBlockEnabled()) result = false
                }
            }
        }
        //Source NtConfigListServiceImpl
        val isStartingAppForbiddenMethod =
            ntConfigListServiceImplClazz.declaredMethods.firstOrNull { m -> m.name == "isStartingAppForbidden" }
        if (isStartingAppForbiddenMethod == null) {
            YLog.error("NtConfigListServiceImplHook: isStartingAppForbidden not found")
        } else {
            isStartingAppForbiddenMethod.hook {
                before {
                    // 返回 false 表示不禁止启动
                    if (Config.isBypassBlockEnabled()) result = false
                }
            }
        }
    }
}