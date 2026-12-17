package com.luckyzyx.luckytool.hook.scopes.mms

import androidx.collection.arrayMapOf
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.safeOfNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * 移除短信卡片消息中的营销按钮。
 * 在短信进程加载：拦截 JSONObject(String) 构造，在解析出的卡片 JSON 中过滤 actions，
 * 保留普通按钮，丢弃类型属于已知营销动作的按钮。
 */
object RemoveMmsCardMarketingButton : YukiBaseHooker() {

    /** 卡片 JSON 中实体数组的键名 */
    const val ENTITIES: String = "entities"
    /** 实体对象中动作数组的键名 */
    const val ACTIONS: String = "actions"
    /** 动作对象中动作类型的键名 */
    const val ACTION: String = "action"
    /** 卡片消息 ID 的键名 */
    const val MSG_ID: String = "msgId"
    /** 卡片消息日期的键名 */
    const val DATE: String = "date"

    /** 需要移除的营销动作类型到动作名称的映射，仅用于标识这些类型 */
    val SKIP_ACTION = arrayMapOf(
        3 to "openUrlByWebView",
        4 to "openUrlByWebView",
        6 to "openApp",
        12 to "openUrlByWebView",
        23 to "CMCCAction"
    )

    /** 拦截 JSONObject(String) 构造，在构造完成后过滤卡片营销按钮。 */
    override fun onHook() {
        //Source JSONObject
        JSONObject::class.resolve().apply {
            firstConstructor { parameters(String::class) }.hook {
                after {
                    val js = instance<JSONObject>()
                    // safeOfNull 兜底卡片 JSON 结构异常，避免异常抛回宿主构造流程
                    safeOfNull {  formatJson(js) }
                }
            }
        }
    }

    /**
     * 过滤卡片 JSON 中的营销动作按钮。
     * 仅处理同时包含 entities、msgId、date 的卡片消息；遍历每个实体的 actions，
     * 把动作类型属于 [SKIP_ACTION] 的项剔除后写回该实体。
     * 解析过程中若 JSON 结构异常会抛出，调用方需自行兜底。
     */
    fun formatJson(jsonObject: JSONObject) {
        if (!jsonObject.has(ENTITIES)) {
            return
        }
        if (!jsonObject.has(MSG_ID)) {
            return
        }
        if (!jsonObject.has(DATE)) {
            return
        }
        val entitiesArray = jsonObject.optJSONArray(ENTITIES) ?: JSONArray()
        if (entitiesArray.length() > 0) {
            for (i in 0 until entitiesArray.length()) {
                val entity = entitiesArray.getJSONObject(i)
                if (!entity.has(ACTIONS)) {
                    continue
                }
                val actionsArray = entity.optJSONArray(ACTIONS) ?: JSONArray()
                if (actionsArray.length() > 0) {
                    // 重新组装动作数组，只保留非营销动作
                    val mockActions = JSONArray()
                    for (j in 0 until actionsArray.length()) {
                        val action = actionsArray.optJSONObject(j) ?: continue
                        val buttonText = action.optString("buttonText")
                        val type = action.optInt(ACTION, -1)
                        if (SKIP_ACTION.keys.contains(type)) {
//                            try {
//                                throw Throwable()
//                            } catch (t: Throwable) {
//                                YLog.debug("$type | $buttonText", t)
//                            }
                            continue
                        }
                        mockActions.put(action)
                    }
                    entity.put(ACTIONS, mockActions)
                }
            }
        }
    }
}