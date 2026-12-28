package com.luckyzyx.luckytool.data

import java.io.Serializable

sealed interface Donation {
    val name: String
    val money: Double
    val unit: String
}

/**
 * 捐赠汇总条目：按捐赠者汇总某一币种的金额与明细笔数，
 * 用于捐赠页汇总表的展示、搜索与排序。
 */
data class DonateInfo(
    /** 捐赠者名称；内部统计条目使用固定标识（如 develop） */
    override val name: String,
    /** 汇总金额 */
    override val money: Double,
    /** 该金额对应的捐赠明细笔数 */
    val details: Int,
    /** 币种单位，默认 RMB，其他币种使用 "$" */
    override val unit: String = "RMB"
) : Donation, Serializable

/**
 * 单条捐赠明细：记录捐赠者、时间、渠道、金额与订单号，
 * 用于捐赠页明细表的展示与搜索。
 */
data class DonateDetailInfo(
    /** 捐赠者名称；内部统计条目使用固定标识（如 develop） */
    override val name: String,
    /** 捐赠时间文本，原样取自数据源 */
    val time: String,
    /** 捐赠渠道文本，原样取自数据源 */
    val channel: String,
    /** 捐赠金额 */
    override val money: Double,
    /** 订单号文本，数据源缺失时通常为 "null" */
    val order: String,
    /** 币种单位，默认 RMB，其他币种使用 "$" */
    override val unit: String = "RMB",
) : Donation, Serializable
