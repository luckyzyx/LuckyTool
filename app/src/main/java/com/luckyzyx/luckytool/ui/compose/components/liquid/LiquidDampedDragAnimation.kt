package com.luckyzyx.luckytool.ui.compose.components.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.fastFirstOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.time.TimeSource

/**
 * 带阻尼与惯性回弹的拖动状态机：维护位移值、按压进度与缩放三条动画。
 *
 * [modifier] 负责手势，[value]、[pressProgress]、[scaleX]/[scaleY] 负责绘制，
 * 松开后按弹簧收敛到最近的整格位置。改样式重建本实例时，[modifier] 上的手势会随实例一起重建。
 */
internal class LiquidDampedDragAnimation(
    /** 驱动全部动画的协程作用域，由调用方持有并在页面销毁时取消。 */
    private val animationScope: CoroutineScope,
    /** 选中项下标的初始值。 */
    val initialValue: Float,
    /** 允许的位移范围，动画目标会被夹到这个区间内。 */
    val valueRange: ClosedRange<Float>,
    /** 动画停止阈值：距目标小于该值即视为收敛。 */
    val visibilityThreshold: Float,
    /** 未按下时的缩放值。 */
    val initialScale: Float,
    /** 按下时的缩放值。 */
    val pressedScale: Float,
    /** 手势是否从该位置开始/继续响应，用于排除胶囊外的按压。 */
    val canDrag: (Offset) -> Boolean = { true },
    /** 手势按下时的回调，参数为按下位置。 */
    val onDragStarted: LiquidDampedDragAnimation.(position: Offset) -> Unit,
    /** 手势正常抬起时的回调，通常在这里回写选中项并收起面板位移。 */
    val onDragStopped: LiquidDampedDragAnimation.() -> Unit,
    /** 手势被系统取消时的回调，默认与 onDragStopped 相同。 */
    val onDragCancelled: LiquidDampedDragAnimation.() -> Unit = onDragStopped,
    /** 拖动过程中的回调，参数为容器尺寸与本次位移。 */
    val onDrag: LiquidDampedDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit,
) {

    /** 位移吸附动画的弹簧参数（阻尼 1、刚度 1000）。 */
    private val valueAnimationSpec = spring(1f, 1000f, visibilityThreshold)
    /** 惯性速度衰减动画的弹簧参数（阻尼 0.5、刚度 300）。 */
    private val velocityAnimationSpec = spring(0.5f, 300f, visibilityThreshold * 10f)
    /** 按压进度动画的弹簧参数（阻尼 1、刚度 1000）。 */
    private val pressProgressAnimationSpec = spring(1f, 1000f, 0.001f)
    /** 横向缩放动画的弹簧参数（阻尼 0.6、刚度 250）。 */
    private val scaleXAnimationSpec = spring(0.6f, 250f, 0.001f)
    /** 纵向缩放动画的弹簧参数（阻尼 0.7、刚度 250）。 */
    private val scaleYAnimationSpec = spring(0.7f, 250f, 0.001f)

    /** 当前选中项位置的动画值。 */
    private val valueAnimation = Animatable(initialValue, visibilityThreshold)
    /** 拖动速度的动画值，用于松手后的形变反馈。 */
    private val velocityAnimation = Animatable(0f, 5f)
    /** 按压进度（0 未按、1 按满），驱动缩放与高亮。 */
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    /** 横向缩放动画值。 */
    private val scaleXAnimation = Animatable(initialScale, 0.001f)
    /** 纵向缩放动画值。 */
    private val scaleYAnimation = Animatable(initialScale, 0.001f)

    /** 串行化外部跳转与手势动画，避免同一时刻两套动画互相抢占。 */
    private val mutatorMutex = MutatorMutex()

    /** 当前按压动画任务，新的按压或释放会取消旧任务。 */
    private var pressJob: Job? = null
    /** 当前释放回弹任务，新的按压会取消尚未完成的释放。 */
    private var releaseJob: Job? = null

    /** 记录位移随时间变化以估算拖动速度。 */
    private val velocityTracker = VelocityTracker()

    /** 状态机创建时刻，用于给速度采样打单调时间戳。 */
    private val startMark = TimeSource.Monotonic.markNow()

    /** 相对状态机创建时刻的毫秒数，供速度采样器使用。 */
    private fun nowMillis(): Long = startMark.elapsedNow().inWholeMilliseconds

    /** 当前选中项位置（浮点下标），绘制时读取并随动画更新。 */
    val value: Float get() = valueAnimation.value
    /** 动画正在收敛到的目标位置，松手判定用它取整得到目标下标。 */
    val targetValue: Float get() = valueAnimation.targetValue
    /** 当前按压进度 0..1，驱动滑块放大与高亮透明度。 */
    val pressProgress: Float get() = pressProgressAnimation.value
    /** 当前横向缩放值。 */
    val scaleX: Float get() = scaleXAnimation.value
    /** 当前纵向缩放值。 */
    val scaleY: Float get() = scaleYAnimation.value
    /** 当前拖动速度（归一化到下标/秒），用于松手后的形变反馈。 */
    val velocity: Float get() = velocityAnimation.value

    // 手势以实例自身作为 key：换样式重建本对象后，旧手势块随之废弃并绑定到新实例，
    // 否则页面能切换但滑块仍由已丢弃的旧对象驱动、视觉不动。
    val modifier: Modifier = Modifier.pointerInput(this) {
        inspectDragGestures(
            onDragStart = { down ->
                onDragStarted(down.position)
                press()
            },
            onDragEnd = {
                onDragStopped()
                release()
            },
            onDragCancel = {
                onDragCancelled()
                release()
            },
        ) { change, dragAmount ->
            val isInside = canDrag(change.position)
            val wasInside = canDrag(change.previousPosition)
            if (isInside && wasInside) {
                onDrag(size, dragAmount)
            }
        }
    }

    /** 进入按压态：取消待执行的释放动画，清空速度采样，并并行把按压进度与缩放推到按下值。 */
    fun press() {
        releaseJob?.cancel()
        pressJob?.cancel()
        velocityTracker.resetTracking()
        pressJob = animationScope.launch {
            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(pressedScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(pressedScale, scaleYAnimationSpec) }
        }
    }

    /** 松手回弹：若位移动画还没到目标，先等它收敛（距目标 2.5% 行程内）再并行收回按压进度与缩放。 */
    fun release() {
        releaseJob?.cancel()
        releaseJob = animationScope.launch {
            withFrameMillis { }
            if (value != targetValue) {
                val threshold = (valueRange.endInclusive - valueRange.start) * 0.025f
                snapshotFlow { valueAnimation.value }.first { abs(it - valueAnimation.targetValue) < threshold }
            }
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(initialScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(initialScale, scaleYAnimationSpec) }
        }
    }

    /** 把位移动画驱动到 value（先夹到 valueRange），动画每帧回调更新速度采样，供形变反馈使用。 */
    fun updateValue(value: Float) {
        val targetValue = value.coerceIn(valueRange)
        animationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            valueAnimation.animateTo(targetValue, valueAnimationSpec) { updateVelocity() }
        }
    }

    /** 外部切换选中项：串行执行按压、位移与速度归零动画，结束时收起按压态。 */
    fun animateToValue(value: Float) {
        animationScope.launch {
            mutatorMutex.mutate {
                press()
                val targetValue = value.coerceIn(valueRange)
                launch { valueAnimation.animateTo(targetValue, valueAnimationSpec) }
                if (velocity != 0f) {
                    launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
                }
                release()
            }
        }
    }

    /** 把当前位移与时间戳喂给速度采样器，归一化到整个行程后写入速度动画。 */
    private fun updateVelocity() {
        velocityTracker.addPosition(nowMillis(), Offset(value, 0f))
        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-6f)
        val targetVelocity = velocityTracker.calculateVelocity().x / span
        animationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            velocityAnimation.snapTo(targetVelocity)
        }
    }
}

/**
 * 统一按下/拖动/抬起事件序列：按下立即回报一次零位移拖动，抬起交给 [onDragEnd]，
 * 被系统取消时交给 [onDragCancel]，便于调用方在取消时恢复原状态。
 */
internal suspend fun PointerInputScope.inspectDragGestures(
    onDragStart: (down: PointerInputChange) -> Unit = {},
    onDragEnd: (change: PointerInputChange) -> Unit = {},
    onDragCancel: () -> Unit = {},
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(
            requireUnconsumed = false,
            pass = PointerEventPass.Initial,
        )
        onDragStart(down)
        onDrag(down, Offset.Zero)
        val upEvent = drag(
            pointerId = down.id,
            onDrag = { onDrag(it, it.positionChangeIgnoreConsumed()) },
        )
        if (upEvent == null) {
            onDragCancel()
        } else {
            onDragEnd(upEvent)
        }
    }
}

/** 跟踪指定指针直到抬起或取消：有位移时回调 onDrag，抬起返回该事件，取消返回 null。 */
private suspend inline fun AwaitPointerEventScope.drag(
    pointerId: PointerId,
    onDrag: (PointerInputChange) -> Unit,
): PointerInputChange? {
    val isPointerUp = currentEvent.changes.fastFirstOrNull { it.id == pointerId }?.pressed != true
    if (isPointerUp) return null
    var pointer = pointerId
    while (true) {
        val change = awaitDragOrUp(pointer) ?: return null
        if (change.changedToUpIgnoreConsumed()) return change
        onDrag(change)
        pointer = change.id
    }
}

/** 等待指定指针发生拖动或抬起；指针移出变化列表或事件被吞时返回 null 表示取消。 */
private suspend inline fun AwaitPointerEventScope.awaitDragOrUp(
    pointerId: PointerId,
): PointerInputChange? {
    var pointer = pointerId
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val dragEvent = event.changes.fastFirstOrNull { it.id == pointer } ?: return null
        if (dragEvent.changedToUpIgnoreConsumed()) {
            // Compose 将 ACTION_CANCEL 转成已消费的抬起事件；取消时恢复选中项。
            if (dragEvent.isConsumed) return null
            val otherDown = event.changes.fastFirstOrNull { it.pressed }
            if (otherDown == null) {
                return dragEvent
            } else {
                pointer = otherDown.id
            }
        } else {
            val hasDragged = dragEvent.previousPosition != dragEvent.position
            if (hasDragged) return dragEvent
        }
    }
}