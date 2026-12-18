package com.luckyzyx.luckytool.ui.activity

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.highcapable.betterandroid.ui.extension.component.startActivity
import com.luckyzyx.luckytool.ui.compose.PageHost
import com.luckyzyx.luckytool.ui.compose.PageRoute
import com.luckyzyx.luckytool.ui.compose.pages.ThemeScreen
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.utils.ThemeUtils

/**
 * 二级页宿主：主题设置页与全部功能页共用一个 Activity，
 * 由 intent extra 决定本次实例渲染哪个页面；子页跳转再叠一个同类实例压栈，
 * 返回即 finish()，转场交给系统 Activity 动画。
 */
class PageActivity : AppCompatActivity() {

    /** 页面参数与打开入口：以 intent extra 传递页面类型、pageKey、标题与搜索定位参数。 */
    companion object {

        /** 页面类型 extra：theme 或 feature */
        private const val EXTRA_PAGE_TYPE = "page_type"
        /** 功能页注册键 extra（pageKey） */
        private const val EXTRA_PAGE_KEY = "page_key"
        /** 功能页顶栏标题 extra，页面未登记固定标题时兜底 */
        private const val EXTRA_TITLE = "title"
        /** 搜索定位条目 key extra，为空表示不定位 */
        private const val EXTRA_SCROLL_KEY = "scroll_key"
        /** 搜索定位条目序号 extra，-1 表示不定位 */
        private const val EXTRA_SCROLL_POSITION = "scroll_position"

        /** 页面类型值：主题设置页 */
        private const val PAGE_THEME = "theme"
        /** 页面类型值：功能页 */
        private const val PAGE_FEATURE = "feature"

        /** 打开主题设置页。 */
        fun openTheme(activity: Context) {
            activity.startActivity<PageActivity> {
                putExtra(EXTRA_PAGE_TYPE, PAGE_THEME)
            }
        }

        /** 打开一个功能页。 */
        fun openPage(activity: Context, pageKey: String, title: String) {
            openPage(activity, PageRoute(pageKey, title))
        }

        /** 打开一个功能页（带搜索定位参数）。 */
        fun openPage(activity: Context, route: PageRoute) {
            activity.startActivity<PageActivity> {
                putExtra(EXTRA_PAGE_TYPE, PAGE_FEATURE)
                putExtra(EXTRA_PAGE_KEY, route.pageKey)
                putExtra(EXTRA_TITLE, route.title)
                putExtra(EXTRA_SCROLL_KEY, route.scrollKey)
                putExtra(EXTRA_SCROLL_POSITION, route.scrollPosition)
            }
        }
    }

    /** 初始化主题与边到边显示，按 intent extra 还原路由并渲染主题页或功能页宿主。 */
    @SuppressLint("ReplaceWithSystemBarsController")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeUtils.initTheme(this)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false

        val route = PageRoute(
            pageKey = intent.getStringExtra(EXTRA_PAGE_KEY).orEmpty(),
            title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
            scrollKey = intent.getStringExtra(EXTRA_SCROLL_KEY).orEmpty(),
            scrollPosition = intent.getIntExtra(EXTRA_SCROLL_POSITION, -1),
        )
        setContent {
            AppTheme {
                when (intent.getStringExtra(EXTRA_PAGE_TYPE)) {
                    PAGE_THEME -> ThemeScreen(onBack = { finish() })
                    else -> PageHost(
                        route = route,
                        onBack = { finish() },
                        onNavigate = { key, title ->
                            openPage(
                                this@PageActivity,
                                key,
                                title.orEmpty()
                            )
                        },
                    )
                }
            }
        }
    }
}