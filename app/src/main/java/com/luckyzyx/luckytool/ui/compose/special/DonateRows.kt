package com.luckyzyx.luckytool.ui.compose.special

import com.luckyzyx.luckytool.data.DonateDetailInfo
import com.luckyzyx.luckytool.data.DonateInfo
import com.luckyzyx.luckytool.data.Donation
import com.luckyzyx.luckytool.ui.compose.components.matchesSearch
import com.luckyzyx.luckytool.ui.compose.components.normalizeSearchQuery
import org.json.JSONArray
import java.math.BigDecimal
import java.math.RoundingMode

/** 每次读取缓存时解析一次。保留原始顺序，切换时间排序时不需要重新读取文件。 */
internal class DonateRows(data: JSONArray) {
    private val summaries = mutableListOf<DonateInfo>()
    private val details = mutableListOf<DonateDetailInfo>()
    private val totals = mutableListOf<DonateInfo>()

    init {
        val units = listOf("RMB", "$")
        val totalMoney = units.associateWith { BigDecimal.ZERO }.toMutableMap()
        val totalCounts = units.associateWith { 0 }.toMutableMap()
        for (i in 0 until data.length()) {
            val user = data.optJSONObject(i) ?: continue
            val name = user.optString("name")
            val records = user.optJSONArray("details") ?: continue
            val amounts = mutableMapOf<String, BigDecimal>()
            val counts = mutableMapOf<String, Int>()
            for (j in 0 until records.length()) {
                val record = records.optJSONObject(j) ?: continue
                val unit = record.optString("unit")
                val money = record.optString("money").toBigDecimalOrNull() ?: continue
                if (unit in units) {
                    amounts[unit] = (amounts[unit] ?: BigDecimal.ZERO) + money
                    counts[unit] = (counts[unit] ?: 0) + 1
                }
                if (money.signum() > 0) {
                    details += DonateDetailInfo(
                        name, record.optString("time"), record.optString("channel"),
                        money.toDouble(), record.optString("order"), unit,
                    )
                }
            }
            for ((unit, amount) in amounts) {
                val count = counts.getValue(unit)
                totalMoney[unit] = totalMoney.getValue(unit) + amount
                totalCounts[unit] = totalCounts.getValue(unit) + count
                if (amount.signum() > 0) summaries += DonateInfo(name, amount.toDouble(), count, unit)
            }
        }
        for (unit in units) {
            val amount = totalMoney.getValue(unit).setScale(2, RoundingMode.HALF_EVEN)
            if (amount.signum() > 0) {
                totals += DonateInfo("develop", amount.toDouble(), totalCounts.getValue(unit), unit)
            }
        }
    }

    fun ordered(
        showDetail: Boolean,
        otherCurrency: Boolean,
        sortMode: DonateSortMode,
        isReverse: Boolean,
        develop: Boolean,
    ): List<Donation> {
        val rows: List<Donation> = if (showDetail) {
            // 明细只排除另一种已知币种，保留数据源中尚未参与汇总的单位。
            val excluded = if (otherCurrency) "RMB" else "$"
            details.filterNot { it.unit == excluded }
        } else {
            val unit = if (otherCurrency) "$" else "RMB"
            val filtered = summaries.filter { it.unit == unit }
            if (sortMode == DonateSortMode.Order) filtered.sortedBy { it.details } else filtered
        }
        val sorted = if (sortMode == DonateSortMode.Money) rows.sortedBy { it.money } else rows
        val ordered = if (isReverse) sorted.asReversed() else sorted
        // 开发者汇总始终置顶，不参与反转，详表沿用原来的时间与渠道标记。
        if (!develop || (!showDetail && rows.isEmpty())) return ordered
        return if (showDetail) {
            totals.map { DonateDetailInfo(it.name, "all", "all", it.money, "null", it.unit) } + ordered
        } else {
            totals + ordered
        }
    }
}

internal fun List<Donation>.searchDonations(query: String): List<Donation> {
    val normalized = normalizeSearchQuery(query)
    return if (normalized.isBlank()) this else filter { it.name.matchesSearch(normalized) }
}
