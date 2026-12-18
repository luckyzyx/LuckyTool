package com.luckyzyx.luckytool.ui.compose.components.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.blur.RuntimeShader
import top.yukonga.miuix.kmp.blur.asBrush
import top.yukonga.miuix.kmp.blur.isRuntimeShaderSupported

/**
 * 跟随手指的按压光斑：按下位置放大一团柔和白光，松手时弹簧收回按压点并淡出。
 *
 * [modifier] 负责绘制，[gestureModifier] 负责采集按下位置，两者要挂在同一个可点击区域上。
 */
internal class LiquidInteractiveHighlight(
    /** 驱动按压淡入与位置回弹动画的作用域，由调用方在页面销毁时取消。 */
    private val animationScope: CoroutineScope,
    /** 把原始触摸坐标换算成绘制坐标（用于适配滑块实际位置），默认原样返回。 */
    private val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset },
) {

    /** 按压进度动画的弹簧参数（阻尼与刚度偏软，配合淡出）。 */
    private val pressProgressAnimationSpec = spring(0.5f, 300f, 0.001f)
    /** 松手后位置回弹到按下点的弹簧参数。 */
    private val positionAnimationSpec = spring(0.5f, 300f, Offset.VisibilityThreshold)

    /** 当前按压进度 0..1，同时驱动底色叠加与光斑透明度。 */
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    /** 光斑中心位置动画，拖动时瞬时跟手，松手后弹回按下点。 */
    private val positionAnimation = Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)
    /** 本次按压的起点坐标，松手时作为光斑回弹目标。 */
    private var startPosition = Offset.Zero

    // 光斑用 smoothstep 着色器绘制；设备不支持 runtime shader、或着色器编译失败时，
    // 退回 radialGradient 近似（渐隐曲线是线性的，肉眼差异很小）。
    private val spotShader: RuntimeShader? =
        if (isRuntimeShaderSupported()) {
            runCatching { RuntimeShader(SPOT_SHADER) }.getOrNull()
        } else {
            null
        }

    /** 绘制修饰：进度大于 0 时先叠加一层白色底光，再按当前光斑位置画径向渐变或着色器光斑，最后绘制内容。 */
    val modifier: Modifier = Modifier.drawWithContent {
        val progress = pressProgressAnimation.value
        if (progress > 0f) {
            drawRect(
                color = Color.White.copy(alpha = 0.06f * progress),
                blendMode = BlendMode.Plus,
            )
            val pos = position(size, positionAnimation.value)
            val radius = (size.minDimension * 1.2f).coerceAtLeast(1f)
            val center = Offset(
                x = pos.x.coerceIn(0f, size.width),
                y = pos.y.coerceIn(0f, size.height),
            )
            val spotColor = Color.White.copy(alpha = 0.12f * progress)
            if (spotShader != null) {
                spotShader.setFloatUniform("size", size.width, size.height)
                spotShader.setColorUniform("color", spotColor)
                spotShader.setFloatUniform("radius", radius)
                spotShader.setFloatUniform("position", center.x, center.y)
                drawRect(
                    brush = spotShader.asBrush(),
                    blendMode = BlendMode.Plus,
                )
            } else {
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to spotColor,
                            0.5f to spotColor,
                            1.0f to Color.White.copy(alpha = 0f),
                        ),
                        center = center,
                        radius = radius,
                    ),
                    blendMode = BlendMode.Plus,
                )
            }
        }
        drawContent()
    }

    // 同样以实例自身为 key，重建本对象后手势跟着换到新实例上。
    /** 手势修饰：按下时把起点记到 startPosition 并放大进度，拖动时更新光斑位置，抬起或取消时触发回弹。 */
    val gestureModifier: Modifier = Modifier.pointerInput(this) {
        inspectDragGestures(
            onDragStart = { down ->
                startPosition = down.position
                animationScope.launch {
                    launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
                    launch { positionAnimation.snapTo(startPosition) }
                }
            },
            onDragEnd = { release() },
            onDragCancel = { release() },
        ) { change, _ ->
            animationScope.launch { positionAnimation.snapTo(change.position) }
        }
    }

    /** 松手或取消时并行执行按压淡出与位置回弹到按下点。 */
    private fun release() {
        animationScope.launch {
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
        }
    }
}

// 中心半径一半内实心、向边缘 smoothstep 渐隐的按压光斑
/** 光斑片元着色器：中心到半径一半范围内实心，之后按 smoothstep 平滑衰减到 0，输出乘上颜色的强度。 */
private const val SPOT_SHADER = """
    uniform float2 size;
    layout(color) uniform half4 color;
    uniform float radius;
    uniform float2 position;

    half4 main(float2 coord) {
        float dist = distance(coord, position);
        float intensity = smoothstep(radius, radius * 0.5, dist);
        return color * intensity;
    }"""