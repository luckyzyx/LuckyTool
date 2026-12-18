// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.luckyzyx.luckytool.ui.compose.components.animation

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
 * 阻尼拖拽动画：为滑条、可拖拽条带等控件提供一套带按压回弹的数值与速度动画。
 *
 * 数值和速度各自用独立弹簧推进，按压缩放由 [press]/[release] 驱动；触摸手势经 [modifier] 接入，
 * 松手后等数值动画接近目标再恢复缩放。实例与控件一一对应，重建实例会因 key 变化重新装入手势。
 *
 * @param animationScope 驱动弹簧与按压任务的协程作用域（通常为组合的 rememberCoroutineScope）。
 * @param initialValue 数值动画的初值，也是 [value] 在首次组合时的读数。
 * @param valueRange 允许的数值区间，所有外部写入都会夹进区间。
 * @param visibilityThreshold 数值弹簧的可见阈值，同时放大后用作速度弹簧的阈值。
 * @param initialScale 未按压时的缩放比例，松手后恢复到该比例。
 * @param pressedScale 按住时的缩放目标比例。
 * @param canDrag 按下位置是否允许拖动，默认整个区域可拖；进入或离开区域外的那一帧不派发拖动。
 * @param onDragStarted 按下并开始拖动时回调，参数为按下位置。
 * @param onDragStopped 手势正常抬起时回调。
 * @param onDragCancelled 手势被取消（如被父容器抢走）时回调，默认与 [onDragStopped] 相同。
 * @param onDrag 拖动过程中回调，传入当前控件尺寸与本次位移。
 */
internal class DampedDragAnimation(
    private val animationScope: CoroutineScope,
    val initialValue: Float,
    val valueRange: ClosedRange<Float>,
    val visibilityThreshold: Float,
    val initialScale: Float,
    val pressedScale: Float,
    val canDrag: (Offset) -> Boolean = { true },
    val onDragStarted: DampedDragAnimation.(position: Offset) -> Unit,
    val onDragStopped: DampedDragAnimation.() -> Unit,
    val onDragCancelled: DampedDragAnimation.() -> Unit = onDragStopped,
    val onDrag: DampedDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit,
) {

    /** 数值弹簧：刚度 1000、阻尼 1、带可见阈值，使滑条数值紧跟手指又不过冲。 */
    private val valueAnimationSpec = spring(1f, 1000f, visibilityThreshold)
    /** 速度弹簧：比数值弹簧更软、阈值放大十倍，让速度读数平滑回落到 0。 */
    private val velocityAnimationSpec = spring(0.5f, 300f, visibilityThreshold * 10f)
    /** 按压进度弹簧：驱动 0..1 的按下进度，阈值 0.001 让按到底才算完成。 */
    private val pressProgressAnimationSpec = spring(1f, 1000f, 0.001f)
    /** 横向缩放弹簧：较低阻尼带来轻微的按压缩放回弹。 */
    private val scaleXAnimationSpec = spring(0.6f, 250f, 0.001f)
    /** 纵向缩放弹簧：阻尼与横向略有差异，让按压缩放带一点不对称的弹性。 */
    private val scaleYAnimationSpec = spring(0.7f, 250f, 0.001f)

    /** 数值动画：保存当前值与目标值，拖拽或程序写入都经它推进。 */
    private val valueAnimation = Animatable(initialValue, visibilityThreshold)
    /** 速度动画：保存归一化拖动速度，供外部读取，松手后可回落到 0。 */
    private val velocityAnimation = Animatable(0f, 5f)
    /** 按压进度动画：0 为松开、1 为完全按下，供按压类效果读取。 */
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    /** 横向缩放动画：当前横向缩放值。 */
    private val scaleXAnimation = Animatable(initialScale, 0.001f)
    /** 纵向缩放动画：当前纵向缩放值。 */
    private val scaleYAnimation = Animatable(initialScale, 0.001f)

    /** 串行化 [animateToValue] 的动画变更，避免多次程序跳转同时 mutate 互相打断。 */
    private val mutatorMutex = MutatorMutex()

    /** 最近的按压动画任务；再次按压或松手前会取消旧任务。 */
    private var pressJob: Job? = null
    /** 最近的松手恢复任务；重复松手或再次按压前会取消旧任务。 */
    private var releaseJob: Job? = null

    /** 拖动速度采样器：回调中逐帧记录数值与时间，用于换算归一化速度。 */
    private val velocityTracker = VelocityTracker()

    /** 单调时钟起点：把系统时间换算成相对毫秒，供速度采样器使用。 */
    private val startMark = TimeSource.Monotonic.markNow()

    /** 距 [startMark] 的相对毫秒数，速度采样的时间轴。 */
    private fun nowMillis(): Long = startMark.elapsedNow().inWholeMilliseconds

    /** 当前数值（动画进行中的实时值）。 */
    val value: Float get() = valueAnimation.value
    /** 数值动画的目标值，松手后 [release] 等它收敛。 */
    val targetValue: Float get() = valueAnimation.targetValue
    /** 当前按压进度，0 为松开、1 为完全按下。 */
    val pressProgress: Float get() = pressProgressAnimation.value
    /** 当前横向缩放比例。 */
    val scaleX: Float get() = scaleXAnimation.value
    /** 当前纵向缩放比例。 */
    val scaleY: Float get() = scaleYAnimation.value
    /** 当前归一化拖动速度（每秒跨过整个数值区间的比例）。 */
    val velocity: Float get() = velocityAnimation.value

    /**
     * 接入拖拽手势的修饰符：处理按压、拖动回调和松手恢复；以实例自身作 pointerInput 的 key，
     * 换实例（如切换底栏样式重建动画）时手势随之重装。
     */
    // `pointerInput` 的协程只在 key 变化时重装，换实例（如切换底栏样式重建动画）后它仍然驱动旧对象，
    // 表现是页面照常切换但滑块停着不动，所以拿实例自己当 key：换实例就重装手势。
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

    /** 开始按压：取消松手任务、清空速度采样，并把按压进度与横向/纵向缩放弹到按下态。 */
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

    /**
     * 松手恢复：若数值动画尚未到达目标，先等它收敛到区间宽度的 2.5% 以内（拖动中途松手需先减速），
     * 再把按压进度与缩放弹回初始值；等待期间数值继续由动画推进。
     */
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

    /** 外部写入数值：先夹进 [valueRange]，再以不分派启动立即推进数值动画，动画每帧回写速度。 */
    fun updateValue(value: Float) {
        val targetValue = value.coerceIn(valueRange)
        animationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            valueAnimation.animateTo(targetValue, valueAnimationSpec) { updateVelocity() }
        }
    }

    /** 程序化跳到指定数值：串行执行一次完整的按下 → 数值与速度归零 → 松手流程。 */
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

    /** 采样当前数值与时间换算归一化速度并立即写入速度动画；区间宽度按极小值兜底防止除零。 */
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
 * 自定义拖拽手势循环：逐次等待按下，派发开始回调与零位移拖动，再跟踪该指针直到抬起或取消。
 *
 * 首帧就回调零位移拖动，方便按下即更新按压态；只跟踪单指针，多点时自动换到仍按下的指针。
 *
 * @param onDragStart 首个指针按下时回调。
 * @param onDragEnd 手势以正常抬起结束时的回调，参数为抬起事件。
 * @param onDragCancel 指针丢失或被取消时的回调。
 * @param onDrag 按下与拖动过程中每帧回调，参数为当前指针事件与相对上次的位移。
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

/** 跟踪一个指针直到抬起或丢失；丢失（取消 / 指针消失）返回 null，正常抬起返回抬起事件。 */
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

/**
 * 等待当前指针发生拖动或抬起：拖动返回该事件；
 * 抬起且未被消费返回抬起事件；被取消（已消费）或指针丢失返回 null。
 * 原指针抬起而仍有其他手指按下时，切换到另一根指针继续跟踪。
 */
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