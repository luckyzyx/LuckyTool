package com.luckyzyx.luckytool.enums

/**
 * 应用 intent 的类型标识：用于隐藏/筛选 intent 列表时区分分享、文本处理、
 * 内容、文件与链接等入口；[UNKNOWN] 作为无法归类时的兜底类型。
 */
enum class IntentType {
    /** 单应用分享入口（ACTION_SEND） */
    SINGLE_SHARE,
    /** 多应用分享入口（ACTION_SEND_MULTIPLE） */
    MULTI_SHARE,
    /** 选中文本后的处理入口（ACTION_PROCESS_TEXT） */
    PROCESS_TEXT,
    /** 以 content 类型打开数据的入口（ACTION_VIEW） */
    CONTENT,
    /** 以 file 类型打开文件的入口（ACTION_VIEW） */
    FILE,
    /** 以 http 协议打开的链接入口（ACTION_VIEW） */
    HTTP_LINK,
    /** 以 https 协议打开的链接入口（ACTION_VIEW） */
    HTTPS_LINK,
    /** 无法归类时的兜底类型，筛选时不匹配任何入口 */
    UNKNOWN;
}