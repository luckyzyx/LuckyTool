/*
 * ColorOSNotifyIcon - Optimize notification icons for ColorOS and adapt to native notification icon specifications.
 * Copyright (C) 2019-2022 Fankes Studio(qzmmcn@163.com)
 * https://github.com/fankes/ColorOSNotifyIcon
 *
 * This software is non-free but opensource software: you can redistribute it
 * and/or modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either
 * version 3 of the License, or any later version.
 * <p>
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * and eula along with this software.  If not, see
 * <https://www.gnu.org/licenses/>
 *
 * This file is Created by fankes on 2022/3/13.
 */
@file:Suppress("unused", "UnusedReceiverParameter")

package com.luckyzyx.luckytool.utils

import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 执行 [result]，捕获其中抛出的任何 Throwable；发生异常时返回 null。
 * 用于把可能失败的系统调用/反射结果降级为「未知」，避免异常向上逃逸。
 * @param result 待执行且允许失败的计算
 * @return 正常执行的返回值；抛出异常时为 null
 */
inline fun <T> safeOfNull(result: () -> T): T? = safeOf(default = null, result)

/**
 * 执行 [result]，捕获其中抛出的任何 Throwable；发生异常时返回 false。
 * 适用于布尔查询：失败时按「不支持/未启用」处理。
 * @param result 待执行且允许失败的条件计算
 * @return 正常结果；异常时为 false
 */
inline fun safeOfFalse(result: () -> Boolean) = safeOf(default = false, result)

/**
 * 执行 [result]，捕获其中抛出的任何 Throwable；发生异常时返回 true。
 * 适用于容错开关：失败时放行而非拦截。
 * @param result 待执行且允许失败的条件计算
 * @return 正常结果；异常时为 true
 */
inline fun safeOfTrue(result: () -> Boolean) = safeOf(default = true, result)

/**
 * 执行 [result]，捕获其中抛出的任何 Throwable；发生异常时返回空字符串。
 * 适用于文本读取，避免把异常显示到界面。
 * @param result 待执行且允许失败的文本计算
 * @return 正常结果；异常时为 ""
 */
inline fun safeOfNothing(result: () -> String) = safeOf(default = "", result)

/**
 * 执行 [result]，捕获其中抛出的任何 Throwable；发生异常时返回 0。
 * 适用于数值读取，失败时以 0 作为中性值。
 * @param result 待执行且允许失败的整数计算
 * @return 正常结果；异常时为 0
 */
inline fun safeOfNan(result: () -> Int) = safeOf(default = 0, result)

/**
 * 执行 [result] 并捕获任何 Throwable，失败时返回调用方指定的 [default]。
 * @param default 发生异常时的回退值
 * @param result 正常执行的计算
 * @return 正常结果；异常时为 [default]
 */
inline fun <T> safeOf(default: T, result: () -> T) = try {
    result()
} catch (_: Throwable) {
    default
}

/**
 * 忽略异常执行 [block]；异常时可用 [msg] 记录一条 YLog 错误日志。
 * 适合非关键路径的副作用操作，保证失败不影响主流程。
 * @param msg 出错时输出的日志消息；为空时不记日志
 * @param block 需要保护执行的代码块
 */
inline fun <T> T.runInSafe(msg: String = "", block: () -> Unit) {
    runCatching(block).onFailure { if (msg.isNotBlank()) YLog.error(msg = msg, e = it) }
}