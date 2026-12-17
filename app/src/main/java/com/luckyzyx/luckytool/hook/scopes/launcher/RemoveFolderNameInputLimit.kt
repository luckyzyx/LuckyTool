package com.luckyzyx.luckytool.hook.scopes.launcher

import android.text.Editable
import android.text.TextWatcher
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 移除文件夹重命名输入框的字符长度限制。
 * 在桌面进程加载，在 OplusFolder 构造完成后用空实现的 TextWatcher 替换宿主原有的长度限制监听。
 */
object RemoveFolderNameInputLimit : YukiBaseHooker() {
    /** 拦截 OplusFolder 构造方法，在对象创建后替换 TextWatcher 字段。 */
    override fun onHook() {
        //Source OplusFolder
        "com.android.launcher3.folder.OplusFolder".toClass().resolve().apply {
            firstConstructor().hook {
                after {
                    val watcher = firstFieldOrNull { type = TextWatcher::class }?.of(instance)
                    if (watcher == null) {
                        YLog.debug("RemoveFolderNameInputLimit -> 未找到 TextWatcher 字段，跳过")
                        return@after
                    }
                    watcher.set(object : TextWatcher {
                        /** 文本变化后不处理，留给宿主自身逻辑。 */
                        override fun afterTextChanged(s: Editable?) {

                        }

                        /** 文本变化前不处理，避免触发长度截断。 */
                        override fun beforeTextChanged(
                            s: CharSequence?, start: Int, count: Int, after: Int
                        ) {

                        }

                        /** 文本变化中不处理，避免限制输入长度。 */
                        override fun onTextChanged(
                            s: CharSequence?, start: Int, before: Int, count: Int
                        ) {

                        }
                    })
                }
            }
        }
    }
}