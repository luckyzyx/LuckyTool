package com.luckyzyx.luckytool.ui.compose.special

import com.luckyzyx.luckytool.data.DonateDetailInfo
import com.luckyzyx.luckytool.data.DonateInfo
import com.luckyzyx.luckytool.data.Donation
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 捐赠表的排序维度、方向、搜索匹配与两个筛选片：表格内容只由这些参数决定，可脱离开机流程断言。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DonateFormatTest {

    private fun detail(
        money: Double,
        unit: String = "RMB",
        time: String = "202601010000",
        channel: String = "wx",
    ): JSONObject = JSONObject()
        .put("money", money)
        .put("unit", unit)
        .put("time", time)
        .put("channel", channel)
        .put("order", "1")

    private fun user(name: String, vararg details: JSONObject): JSONObject = JSONObject()
        .put("name", name)
        .put("details", JSONArray().apply { details.forEach { put(it) } })

    private fun data(vararg users: JSONObject): JSONArray = JSONArray().apply { users.forEach { put(it) } }

    private fun names(list: List<Donation>): List<String> = list.map { it.name }

    private fun simple(
        array: JSONArray,
        sortMode: DonateSortMode = DonateSortMode.Time,
        reverse: Boolean = false,
        query: String = "",
        otherCurrency: Boolean = false,
        develop: Boolean = false,
    ): List<Donation> = DonateRows(array)
        .ordered(false, otherCurrency, sortMode, reverse, develop)
        .searchDonations(query)

    private fun detailed(
        array: JSONArray,
        sortMode: DonateSortMode = DonateSortMode.Time,
        reverse: Boolean = false,
        query: String = "",
        otherCurrency: Boolean = false,
    ): List<Donation> = DonateRows(array)
        .ordered(true, otherCurrency, sortMode, reverse, false)
        .searchDonations(query)

    @Test
    fun `simple list sorts by money and mirrors on reverse`() {
        val array = data(
            user("bob", detail(10.0)),
            user("alice", detail(30.0)),
        )
        assertEquals(listOf("bob", "alice"), names(simple(array, DonateSortMode.Money)))
        assertEquals(listOf("alice", "bob"), names(simple(array, DonateSortMode.Money, reverse = true)))
    }

    @Test
    fun `simple list sorts by order count`() {
        val array = data(
            user("alice", detail(30.0)),
            user("bob", detail(5.0), detail(5.0)),
        )
        assertEquals(listOf("alice", "bob"), names(simple(array, DonateSortMode.Order)))
        assertEquals(listOf("bob", "alice"), names(simple(array, DonateSortMode.Order, reverse = true)))
    }

    @Test
    fun `time keeps the data order of donate json`() {
        val array = data(
            user("zed", detail(1.0)),
            user("alice", detail(50.0)),
        )
        assertEquals(listOf("zed", "alice"), names(simple(array, DonateSortMode.Time)))
    }

    @Test
    fun `simple list search ignores case and surrounding blanks`() {
        val array = data(
            user("Alice", detail(10.0)),
            user("bob", detail(10.0)),
        )
        assertEquals(listOf("Alice"), names(simple(array, query = "  ALI  ")))
        assertEquals(listOf("Alice", "bob"), names(simple(array, query = "   ")))
    }

    @Test
    fun `simple list keeps the selected currency only`() {
        val array = data(
            user("rmbUser", detail(10.0)),
            user("usdUser", detail(9.0, unit = "\$")),
        )
        assertEquals(listOf("rmbUser"), names(simple(array)))
        assertEquals(listOf("usdUser"), names(simple(array, otherCurrency = true)))
    }

    @Test
    fun `develop rows come first and carry the totals`() {
        val array = data(
            user("bob", detail(10.0)),
            user("alice", detail(30.0)),
        )
        val rows = simple(array, develop = true)
        assertEquals(listOf("develop", "bob", "alice"), names(rows))
        assertEquals(DonateInfo("develop", 40.0, 2, "RMB"), rows.first())
    }

    @Test
    fun `detail list sorts by money and filters by name`() {
        val array = data(
            user("bob", detail(10.0)),
            user("Alice", detail(30.0)),
        )
        assertEquals(listOf("bob", "Alice"), names(detailed(array, DonateSortMode.Money)))
        assertEquals(listOf("Alice"), names(detailed(array, query = "ali")))
    }

    @Test
    fun `detail list hides the order dimension but still renders in data order`() {
        val array = data(user("bob", detail(10.0)))
        assertEquals(listOf("bob"), names(detailed(array, DonateSortMode.Order)))
    }

    @Test
    fun `nicknames are literal and fractions add without display artifacts`() {
        val array = data(user("A|**B**", detail(0.1), detail(0.2)))
        assertEquals(DonateInfo("A|**B**", 0.3, 2), simple(array, query = "|**").single())
        assertEquals(
            DonateDetailInfo("A|**B**", "202601010000", "wx", 0.1, "1"),
            detailed(array).first(),
        )
    }

    @Test
    fun `detail keeps units outside the two summary currencies`() {
        val array = data(user("Ada", detail(2.5, unit = "EUR")))
        assertEquals(emptyList<Donation>(), simple(array))
        assertEquals("EUR", detailed(array).single().unit)
        assertEquals("EUR", detailed(array, otherCurrency = true).single().unit)
    }

    @Test
    fun `detail totals stay pinned even when the selected currency is empty`() {
        val data = DonateRows(data(user("USD", detail(2.5, unit = "$"))))
        val rows = data.ordered(true, false, DonateSortMode.Time, isReverse = true, develop = true)
        assertEquals(DonateDetailInfo("develop", "all", "all", 2.5, "null", "$"), rows.single())
    }

    @Test
    fun `switching currencies and sort order preserves the original list`() {
        val data = DonateRows(data(
            user("Z", detail(1.5, unit = "$"), detail(23.0)),
            user("A", detail(5.5, unit = "$"), detail(11.0)),
        ))
        assertEquals(listOf("A", "Z"), names(data.ordered(false, false, DonateSortMode.Money, false, false)))
        assertEquals(listOf("A", "Z"), names(data.ordered(true, true, DonateSortMode.Money, true, false)))
        val original = data.ordered(false, false, DonateSortMode.Time, false, true)
        assertEquals(listOf(DonateInfo("develop", 34.0, 2), DonateInfo("develop", 7.0, 2, "$")), original.take(2))
        assertEquals(listOf("Z", "A"), names(original.drop(2)))
        assertEquals(emptyList<Donation>(), original.searchDonations("missing"))
    }
}
