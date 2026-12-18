package com.tether.app.ui.theme

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

private const val LIGHT_MIN = 0.06f
private const val LIGHT_MAX = 0.94f
private const val FOCUS_MIN = 0.10f
private const val FOCUS_MAX = 0.90f
private const val SCROLL_OFFSET_LIMIT = 0.18f
private const val TILT_OFFSET_LIMIT = 0.26f
private const val TILT_LOW_PASS_ALPHA = 0.14f
private const val NEUTRAL_PITCH_GRAVITY = 6.2f
private const val EARTH_GRAVITY = 9.81f

private val LiquidLightSpring = spring<Float>(
    dampingRatio = 0.82f,
    stiffness = 55f,
    visibilityThreshold = Spring.DefaultDisplacementThreshold,
)

internal fun isRobolectricRuntime(): Boolean =
    Build.FINGERPRINT?.equals("robolectric", ignoreCase = true) == true

/**
 * Shared normalized light source (`[0.06..0.94]` on both axes) that drives reactive Liquid Glass
 * specular highlights and Fresnel rims.
 *
 * Read [x] and [y] inside draw phases only (`drawWithCache` `onDrawBehind`) so animation frames
 * invalidate drawing without triggering recompositions.
 */
@Stable
class LiquidLightState internal constructor(
    initialX: Float,
    initialY: Float,
    private val readOnly: Boolean,
) {
    constructor(
        initialX: Float = DEFAULT_X,
        initialY: Float = DEFAULT_Y,
    ) : this(initialX = initialX, initialY = initialY, readOnly = false)

    private var focusTargetX by mutableFloatStateOf(initialX.coerceIn(LIGHT_MIN, LIGHT_MAX))
    private var focusTargetY by mutableFloatStateOf(initialY.coerceIn(LIGHT_MIN, LIGHT_MAX))
    private var scrollOffsetY by mutableFloatStateOf(0f)
    private var tiltOffsetX by mutableFloatStateOf(0f)
    private var tiltOffsetY by mutableFloatStateOf(0f)

    private var xSource: State<Float>? = null
    private var ySource: State<Float>? = null

    val targetX: Float
        get() = (focusTargetX + tiltOffsetX).coerceIn(LIGHT_MIN, LIGHT_MAX)

    val targetY: Float
        get() = (focusTargetY + scrollOffsetY + tiltOffsetY).coerceIn(LIGHT_MIN, LIGHT_MAX)

    val x: Float
        get() = (xSource?.value ?: targetX).coerceIn(LIGHT_MIN, LIGHT_MAX)

    val y: Float
        get() = (ySource?.value ?: targetY).coerceIn(LIGHT_MIN, LIGHT_MAX)

    fun focusAt(normalizedX: Float, normalizedY: Float) {
        if (readOnly || !normalizedX.isFinite() || !normalizedY.isFinite()) return
        focusTargetX = normalizedX.coerceIn(FOCUS_MIN, FOCUS_MAX)
        focusTargetY = normalizedY.coerceIn(FOCUS_MIN, FOCUS_MAX)
    }

    fun setScrollFraction(fraction: Float) {
        if (readOnly || !fraction.isFinite()) return
        val clamped = fraction.coerceIn(0f, 1f)
        scrollOffsetY = ((clamped - 0.35f) * 0.26f).coerceIn(-SCROLL_OFFSET_LIMIT, SCROLL_OFFSET_LIMIT)
    }

    internal fun setTilt(dx: Float, dy: Float) {
        if (readOnly || !dx.isFinite() || !dy.isFinite()) return
        tiltOffsetX = dx.coerceIn(-TILT_OFFSET_LIMIT, TILT_OFFSET_LIMIT)
        tiltOffsetY = dy.coerceIn(-TILT_OFFSET_LIMIT, TILT_OFFSET_LIMIT)
    }

    internal fun bindAnimated(xState: State<Float>, yState: State<Float>) {
        if (readOnly) return
        xSource = xState
        ySource = yState
    }

    internal fun clearAnimated() {
        if (readOnly) return
        xSource = null
        ySource = null
    }

    companion object {
        const val DEFAULT_X = 0.22f
        const val DEFAULT_Y = 0.18f
    }
}

internal fun staticDefaultLiquidLight(): LiquidLightState =
    LiquidLightState(
        initialX = LiquidLightState.DEFAULT_X,
        initialY = LiquidLightState.DEFAULT_Y,
        readOnly = true,
    )

val LocalLiquidLight = staticCompositionLocalOf { staticDefaultLiquidLight() }

@Composable
fun ProvideLiquidLight(
    enableTiltSensor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val state = remember { LiquidLightState() }
    LiquidLightAnimator(state)
    if (enableTiltSensor && !isRobolectricRuntime()) {
        LiquidLightTiltSensor(state)
    }
    CompositionLocalProvider(LocalLiquidLight provides state, content = content)
}

@Composable
private fun LiquidLightAnimator(state: LiquidLightState) {
    val animX = animateFloatAsState(
        targetValue = state.targetX,
        animationSpec = LiquidLightSpring,
        label = "tetherLiquidLightX",
    )
    val animY = animateFloatAsState(
        targetValue = state.targetY,
        animationSpec = LiquidLightSpring,
        label = "tetherLiquidLightY",
    )
    SideEffect { state.bindAnimated(animX, animY) }
    DisposableEffect(state) { onDispose { state.clearAnimated() } }
}

@Composable
private fun LiquidLightTiltSensor(state: LiquidLightState) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(context, lifecycleOwner, state) {
        val sensorManager = runCatching {
            context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        }.getOrNull()
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (sensorManager == null || sensor == null) {
            return@DisposableEffect onDispose {}
        }

        var registered = false
        var initialized = false
        var gx = 0f
        var gy = 0f

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.values.size < 2) return
                val rawX = event.values[0]
                val rawY = event.values[1] - NEUTRAL_PITCH_GRAVITY
                if (!rawX.isFinite() || !rawY.isFinite()) return
                if (!initialized) {
                    gx = rawX
                    gy = rawY
                    initialized = true
                } else {
                    gx += TILT_LOW_PASS_ALPHA * (rawX - gx)
                    gy += TILT_LOW_PASS_ALPHA * (rawY - gy)
                }
                state.setTilt(
                    dx = (-gx / EARTH_GRAVITY) * 0.34f,
                    dy = (gy / EARTH_GRAVITY) * 0.28f,
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun animationsEnabled(): Boolean = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) > 0f
        }.getOrDefault(true)

        fun register() {
            if (registered || !animationsEnabled()) return
            registered = runCatching {
                sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            }.getOrDefault(false)
        }

        fun unregister() {
            if (!registered) return
            registered = false
            runCatching { sensorManager.unregisterListener(listener) }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE -> unregister()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            register()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }
}
