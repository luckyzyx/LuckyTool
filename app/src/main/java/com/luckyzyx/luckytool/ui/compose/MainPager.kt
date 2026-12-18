package com.luckyzyx.luckytool.ui.compose

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.luckyzyx.luckytool.ui.compose.gestures.PagerSnapSpring
import com.luckyzyx.luckytool.ui.compose.gestures.VerticalScrollOnlyConnection
import com.luckyzyx.luckytool.ui.compose.gestures.crossAxisPagerDrag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * 底栏目标与实际分页位置的协调器。
 * 切页任务可被后续点击或拖动打断，选中项随最终落定页面同步。
 */
@Stable
internal class MainPagerState(
    val pagerState: PagerState,
    private val coroutineScope: CoroutineScope,
) {
    /** 底栏当前选中项：点击时立即更新，切页被拖动打断或落定后同步为实际页面。 */
    var selectedPage by mutableIntStateOf(pagerState.currentPage)
        private set

    /** 是否正在执行由点击触发的切页动画。 */
    var isNavigating by mutableStateOf(false)
        private set

    /** 最近一次切页动画任务；新点击先取消它，旧任务结束时据此判断是否还能清理状态。 */
    private var navigationJob: Job? = null

    /** 动画切到目标页：越界或已在目标页时忽略，新请求会取消上一次仍在进行的切页。 */
    fun animateToPage(target: Int) {
        if (target !in 0 until pagerState.pageCount || target == selectedPage) return
        navigationJob?.cancel()
        selectedPage = target
        isNavigating = true
        // 先登记任务再启动，确保立即完成或取消时也能正确清理自己的状态。
        val job = coroutineScope.launch(start = CoroutineStart.LAZY) {
            val currentJob = coroutineContext.job
            try {
                pagerState.animateScrollToPage(target, animationSpec = PagerSnapSpring)
            } finally {
                if (navigationJob == currentJob) {
                    isNavigating = false
                    selectedPage = pagerState.currentPage
                }
            }
        }
        navigationJob = job
        job.start()
    }

    /** 用户手势翻页落定后同步选中项；点击切页动画进行中不改选中项，避免底栏闪烁。 */
    fun syncPage() {
        if (!isNavigating) selectedPage = pagerState.currentPage
    }
}

/** 在组合期记住与给定 [pagerState] 配套的切页协调器（随 pagerState 与当前协程作用域重建）。 */
@Composable
internal fun rememberMainPagerState(pagerState: PagerState): MainPagerState {
    val scope = rememberCoroutineScope()
    return remember(pagerState, scope) { MainPagerState(pagerState, scope) }
}

/** 根页面返回只切回主页；二级栈或阻塞弹层出现时交还返回处理权。 */
@Composable
internal fun MainPagerBackHandler(state: MainPagerState, enabled: Boolean) {
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = enabled && state.selectedPage != MainTab.Home.ordinal,
        onBackCompleted = { state.animateToPage(MainTab.Home.ordinal) },
    )
}

/**
 * 五个一级页面的横向分页容器。
 *
 * 横向拖动由 [crossAxisPagerDrag] 直接接管：列表还在惯性滚动或从顶端回弹时也能翻页，
 * 纵向手势整颗交给页面内容。分页器自己的横向手势关掉，否则两套手势会互相打架。
 */
@Composable
internal fun MainPager(
    state: MainPagerState,
    modifier: Modifier = Modifier,
    gesturesEnabled: Boolean = true,
    pageKey: (Int) -> Any = { it },
    content: @Composable (Int) -> Unit,
) {
    val pager = state.pagerState
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val gestureScope = rememberCoroutineScope()
    var contentReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // 首屏完成一帧后再保留其他页，避免首次绘制同时加载所有页面。
        withFrameNanos { }
        withFrameNanos { }
        contentReady = true
    }
    LaunchedEffect(pager.currentPage) { state.syncPage() }

    HorizontalPager(
        state = pager,
        modifier = modifier
            .fillMaxSize()
            .crossAxisPagerDrag(pager, gestureScope, enabled = gesturesEnabled, rtl = rtl),
        key = pageKey,
        beyondViewportPageCount = if (contentReady) (pager.pageCount - 1).coerceAtLeast(0) else 0,
        overscrollEffect = null,
        userScrollEnabled = false,
        pageNestedScrollConnection = VerticalScrollOnlyConnection,
    ) { page ->
        if (contentReady || page == pager.settledPage) content(page)
    }
}