package com.luckyzyx.luckytool.data

/**
 * GitHub 仓库贡献者快照：记录登录名、头像、主页与贡献次数，
 * 用于贡献者页展示列表并在点击时跳转对应 GitHub 主页。
 */
data class ContributorInfo(
    /** GitHub 登录名，列表内唯一标识 */
    val login: String,
    /** GitHub 头像地址，供列表打开时自动加载 */
    val avatarUrl: String,
    /** GitHub 个人主页地址 */
    val htmlUrl: String,
    /** 对该仓库的贡献次数（GitHub contributors 接口返回的 contributions） */
    val contributions: Int,
)