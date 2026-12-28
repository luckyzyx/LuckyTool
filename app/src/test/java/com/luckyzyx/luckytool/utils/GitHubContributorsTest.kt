package com.luckyzyx.luckytool.utils

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 贡献者接口解析：过滤机器人、跳过坏条目、按贡献次数与登录名排序，坏响应返回 null。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GitHubContributorsTest {

    /** 构造一条接口返回的贡献者记录；url 字段可单独覆盖以覆盖坏条目场景。 */
    private fun contributor(
        login: String,
        contributions: Int,
        type: String = "User",
        avatarUrl: String = "https://avatars.githubusercontent.com/u/1?v=4",
        htmlUrl: String = "https://github.com/$login",
    ): JSONObject = JSONObject()
        .put("login", login)
        .put("contributions", contributions)
        .put("type", type)
        .put("avatar_url", avatarUrl)
        .put("html_url", htmlUrl)

    @Test
    fun `parse filters bots and sorts by contributions then login`() {
        val array = JSONArray()
            .put(contributor("bob", 2))
            .put(contributor("BotUser", 99, type = "Bot"))
            .put(contributor("dependabot[bot]", 50, type = "User"))
            .put(contributor("alice", 5))
            .put(contributor("carol", 5))
        val parsed = GitHubContributors.parse(array.toString())!!
        assertEquals(listOf("alice", "carol", "bob"), parsed.map { it.login })
        assertEquals(listOf(5, 5, 2), parsed.map { it.contributions })
        assertEquals("https://github.com/alice", parsed.first().htmlUrl)
        assertEquals("https://avatars.githubusercontent.com/u/1?v=4", parsed.first().avatarUrl)
    }

    @Test
    fun `parse skips entries without usable identity or links`() {
        val valid = contributor("valid", 3)
        val missingLogin = JSONObject()
            .put("contributions", 2)
            .put("type", "User")
            .put("avatar_url", "https://avatars.githubusercontent.com/u/2?v=4")
            .put("html_url", "https://github.com/missing-login")
        val missingAvatar = contributor("missing-avatar", 2, avatarUrl = "")
        val badAvatar = contributor("bad-avatar", 2, avatarUrl = "file:///tmp/a.png")
        val missingHome = contributor("missing-home", 2, htmlUrl = "")
        val array = JSONArray()
            .put(missingLogin)
            .put(missingAvatar)
            .put(badAvatar)
            .put(missingHome)
            .put(valid)
        val parsed = GitHubContributors.parse(array.toString())!!
        assertEquals(listOf("valid"), parsed.map { it.login })
    }

    @Test
    fun `parse distinguishes empty array from unusable response`() {
        assertEquals(emptyList<String>(), GitHubContributors.parse("[]")!!.map { it.login })
        assertNull(GitHubContributors.parse("{\"message\":\"rate limited\"}"))
        assertNull(GitHubContributors.parse("not json"))
        assertTrue(GitHubContributors.parse("[]")!!.isEmpty())
    }
}