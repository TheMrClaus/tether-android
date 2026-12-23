package com.tether.app.ui.theme

import android.graphics.BlendMode
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

private const val MAX_GLASS_LENSES = 12
internal const val LIQUID_GLASS_LIGHT_CACHE_EPSILON = 0.003f

internal fun computeInlineSoftenPx(blurRadiusPx: Float, singlePassSoften: Boolean): Float =
    if (singlePassSoften && blurRadiusPx.isFinite() && blurRadiusPx > 0.5f) {
        (blurRadiusPx * 0.52f).coerceIn(0.65f, 2.6f)
    } else {
        0f
    }

internal class CornerRadiusCache {
    private var lastShape: Shape? = null
    private var lastWidth: Float = Float.NaN
    private var lastHeight: Float = Float.NaN
    private var lastDensity: Float = Float.NaN
    private var lastRadiusPx: Float = 0f

    internal var outlineComputations: Int = 0
        private set

    fun resolve(shape: Shape, width: Float, height: Float, density: Density): Float {
        if (
            shape == lastShape &&
            width == lastWidth &&
            height == lastHeight &&
            density.density == lastDensity
        ) {
            return lastRadiusPx
        }
        val radiusPx = when {
            shape == CircleShape -> minOf(width, height) * 0.5f
            else -> {
                outlineComputations++
                when (val outline = shape.createOutline(Size(width, height), LayoutDirection.Ltr, density)) {
                    is Outline.Rounded -> maxOf(
                        outline.roundRect.topLeftCornerRadius.x,
                        outline.roundRect.topRightCornerRadius.x,
                        outline.roundRect.bottomLeftCornerRadius.x,
                        outline.roundRect.bottomRightCornerRadius.x,
                    )
                    else -> 0f
                }
            }
        }
        lastShape = shape
        lastWidth = width
        lastHeight = height
        lastDensity = density.density
        lastRadiusPx = radiusPx
        return radiusPx
    }
}

/**
 * Ported directly from Omnio TV's production Liquid Glass AGSL shader (`liquid-glass-design-spec.md`):
 * - Single-branch `unionBounds` rejection for the 90%+ of screen pixels outside active floating lenses
 * - Convex squircle bezel profile `h(x) = (1 - (1 - x)^4)^(1/4)` + 3D Snell refraction (IOR 1.54)
 * - Smooth convex dome magnification + edge-concentrated RGB chromatic dispersion
 * - Single-pass 5-tap rotated Gaussian optical frost ONLY inside active lens pixels (locked 60-120 fps)
 */
private const val LIQUID_GLASS_WARP_AGSL = """
uniform shader content;
uniform int lensCount;
uniform float4 unionBounds;
uniform float4 lensRects[12];
uniform float lensRadii[12];
uniform float band;
uniform float strength;
uniform float chroma;
uniform float magnification;
uniform float compositeOver;
uniform float inlineSoften;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - r;
}

half4 main(float2 fragCoord) {
    if (fragCoord.x < unionBounds.x || fragCoord.x > unionBounds.z ||
        fragCoord.y < unionBounds.y || fragCoord.y > unionBounds.w) {
        return compositeOver > 0.5 ? half4(0.0) : content.eval(fragCoord);
    }

    float hitRadius = 0.0;
    float hitSd = 1e6;
    float2 hitHalf = float2(1.0);
    float2 hitP = float2(0.0);
    bool found = false;

    for (int i = 0; i < 12; i++) {
        if (i >= lensCount) break;
        float4 rBox = lensRects[i];
        if (fragCoord.x < rBox.x - 2.0 || fragCoord.x > rBox.z + 2.0 ||
            fragCoord.y < rBox.y - 2.0 || fragCoord.y > rBox.w + 2.0) {
            continue;
        }
        float2 halfSize = (rBox.zw - rBox.xy) * 0.5;
        float2 center = (rBox.xy + rBox.zw) * 0.5;
        float minHalf = max(min(halfSize.x, halfSize.y), 1.0);
        float r = clamp(lensRadii[i], 0.0, minHalf);
        float2 p = fragCoord - center;
        float sd = sdRoundedBox(p, halfSize, r);
        if (sd <= 1.5) {
            hitRadius = r;
            hitSd = sd;
            hitHalf = halfSize;
            hitP = p;
            found = true;
        }
    }

    if (!found) {
        return compositeOver > 0.5 ? half4(0.0) : content.eval(fragCoord);
    }

    float mask = 1.0 - smoothstep(-0.75, 0.75, hitSd);
    float d = max(-hitSd, 0.0);
    float minHalf = max(min(hitHalf.x, hitHalf.y), 1.0);

    float2 q = abs(hitP) - hitHalf + float2(hitRadius);
    float2 nAbs;
    if (q.x > 0.0 && q.y > 0.0) {
        nAbs = q / max(length(q), 0.0001);
    } else if (q.x > 0.0) {
        nAbs = float2(1.0, 0.0);
    } else if (q.y > 0.0) {
        nAbs = float2(0.0, 1.0);
    } else {
        float span = min(2.5, min(-q.x, -q.y));
        float t = span > 0.001 ? smoothstep(-span, span, q.x - q.y) : 0.5;
        nAbs = normalize(float2(t, 1.0 - t));
    }
    float2 n = nAbs * float2(hitP.x < 0.0 ? -1.0 : 1.0, hitP.y < 0.0 ? -1.0 : 1.0);

    float bezel = clamp(band, 1.0, minHalf * 0.92);
    float localStrength = min(strength, minHalf * 0.76);
    float x = clamp(d / bezel, 0.0, 1.0);
    float u = 1.0 - max(x, 0.028);
    float u3 = u * u * u;
    float u4 = u3 * u;
    float slope = u3 / pow(max(1.0 - u4, 0.0004), 0.75);

    float3 normal3D = normalize(float3(n * (slope * 1.35), 1.0));
    float3 viewRay = float3(0.0, 0.0, -1.0);
    float3 refracted = refract(viewRay, normal3D, 0.6494);
    float2 rimOffset = (refracted.xy / max(-refracted.z, 0.26)) * localStrength;

    float domeScale = min(minHalf, bezel * 1.35);
    float straightHalfX = max(hitHalf.x - hitRadius, 0.0);
    float capExcess = max(abs(hitP.x) - straightHalfX, 0.0);
    float capMagX = (hitRadius > 0.5)
        ? (sign(hitP.x) * smoothstep(0.0, hitRadius, capExcess) * min(hitRadius, domeScale) * 0.78)
        : 0.0;
    float normY = clamp(hitP.y / minHalf, -1.0, 1.0);
    float normX = clamp(hitP.x / max(hitHalf.x, 1.0), -1.0, 1.0);
    float2 domeOffset = float2(
        -(normX * domeScale * 0.14 + capMagX) * magnification,
        -(normY * domeScale) * magnification
    );

    float2 warped = fragCoord + rimOffset + domeOffset;

    float rimMag = length(rimOffset);
    float2 rimDir = rimMag > 0.001 ? (rimOffset / rimMag) : float2(0.0, 0.0);
    float edgeFactor = pow(clamp(1.0 - x, 0.0, 1.0), 2.0);
    float disp = chroma * edgeFactor;

    half4 baseSample;
    if (inlineSoften > 0.1) {
        float s = inlineSoften;
        float s2 = s * 0.55;
        half4 t0 = content.eval(warped);
        half4 t1 = content.eval(warped + float2( s,  s2));
        half4 t2 = content.eval(warped + float2(-s, -s2));
        half4 t3 = content.eval(warped + float2(-s2,  s));
        half4 t4 = content.eval(warped + float2( s2, -s));
        baseSample = t0 * half(0.32) + (t1 + t2 + t3 + t4) * half(0.17);
    } else {
        baseSample = content.eval(warped);
    }
    half rChan = baseSample.r;
    half bChan = baseSample.b;
    if (disp > 0.05) {
        rChan = content.eval(warped - rimDir * disp).r;
        bChan = content.eval(warped + rimDir * disp).b;
    }

    half3 rgb = half3(rChan, baseSample.g, bChan);
    half luma = dot(rgb, half3(0.2126, 0.7152, 0.0722));
    rgb = mix(half3(luma), rgb, half(1.16));

    float edgeDepth = pow(clamp(1.0 - normal3D.z, 0.0, 1.0), 1.6);
    rgb = mix(
        rgb,
        rgb * half(0.84) + half3(0.015, 0.040, 0.065) * baseSample.a,
        half(edgeDepth * 0.50)
    );

    float fresnel = pow(clamp(1.0 - normal3D.z, 0.0, 1.0), 2.1);
    float3 lightDir = normalize(float3(-0.35, -0.75, 0.56));
    float rimSpec = pow(max(dot(normal3D, lightDir), 0.0), 5.5) * fresnel;
    float topRim = clamp(-normal3D.y, 0.0, 1.0) * fresnel;
    float sideRim = abs(normal3D.x) * fresnel;
    float bottomBounce = clamp(normal3D.y, 0.0, 1.0) * fresnel;

    half3 specLight =
        half3(0.93, 0.98, 1.00) * half((topRim * 0.22 + sideRim * 0.12 + rimSpec * 0.16) * baseSample.a) +
        half3(0.45, 0.86, 1.00) * half(bottomBounce * 0.09 * baseSample.a);
    rgb = clamp(rgb + specLight, half3(0.0), half3(baseSample.a));

    if (compositeOver > 0.5) {
        return half4(rgb * half(mask), baseSample.a * half(mask));
    }
    half4 orig = content.eval(fragCoord);
    return mix(orig, half4(rgb, baseSample.a), half(mask));
}
"""

/** A single floating glass surface registered for optical backdrop refraction. */
data class GlassLensSpec(
    val rect: Rect,
    val cornerRadiusPx: Float,
)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object LiquidGlassWarpApi33 {
    private var cachedShader: RuntimeShader? = null
    private var shaderInitFailed: Boolean = false
    private val rectBuf = FloatArray(MAX_GLASS_LENSES * 4)
    private val radiusBuf = FloatArray(MAX_GLASS_LENSES)

    @Synchronized
    fun createEffect(
        lenses: List<GlassLensSpec>,
        lensBandPx: Float,
        refractionStrength: Float,
        chromaticOffsetPx: Float,
        blurRadiusPx: Float,
        magnification: Float,
        singlePassSoften: Boolean,
    ): RenderEffect? {
        if (shaderInitFailed || lenses.isEmpty()) return null
        val shader = cachedShader ?: runCatching {
            RuntimeShader(LIQUID_GLASS_WARP_AGSL)
        }.onFailure {
            shaderInitFailed = true
        }.getOrNull()?.also {
            cachedShader = it
        } ?: return null

        val count = lenses.size.coerceAtMost(MAX_GLASS_LENSES)
        rectBuf.fill(0f)
        radiusBuf.fill(0f)
        var minL = Float.POSITIVE_INFINITY
        var minT = Float.POSITIVE_INFINITY
        var maxR = Float.NEGATIVE_INFINITY
        var maxB = Float.NEGATIVE_INFINITY
        for (i in 0 until count) {
            val l = lenses[i]
            val base = i * 4
            rectBuf[base] = l.rect.left
            rectBuf[base + 1] = l.rect.top
            rectBuf[base + 2] = l.rect.right
            rectBuf[base + 3] = l.rect.bottom
            radiusBuf[i] = l.cornerRadiusPx.coerceAtLeast(0f)
            if (l.rect.left < minL) minL = l.rect.left
            if (l.rect.top < minT) minT = l.rect.top
            if (l.rect.right > maxR) maxR = l.rect.right
            if (l.rect.bottom > maxB) maxB = l.rect.bottom
        }

        val safeBlur = if (blurRadiusPx.isFinite()) blurRadiusPx.coerceAtLeast(0f) else 0f
        val safeMag = if (magnification.isFinite()) magnification.coerceIn(0f, 0.35f) else 0f
        val useHardwareBlur = !singlePassSoften && safeBlur > 0.5f
        val inlineSoftenPx = computeInlineSoftenPx(safeBlur, singlePassSoften)
        return runCatching {
            shader.setIntUniform("lensCount", count)
            shader.setFloatUniform("unionBounds", minL - 2f, minT - 2f, maxR + 2f, maxB + 2f)
            shader.setFloatUniform("lensRects", rectBuf)
            shader.setFloatUniform("lensRadii", radiusBuf)
            shader.setFloatUniform("band", lensBandPx.coerceAtLeast(1f))
            shader.setFloatUniform("strength", refractionStrength.coerceAtLeast(0f))
            shader.setFloatUniform("chroma", chromaticOffsetPx.coerceAtLeast(0f))
            shader.setFloatUniform("magnification", safeMag)
            shader.setFloatUniform("compositeOver", if (useHardwareBlur) 1f else 0f)
            shader.setFloatUniform("inlineSoften", inlineSoftenPx)

            val lensEffect = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
            val combined = if (useHardwareBlur) {
                val sharpBackdrop = AndroidRenderEffect.createOffsetEffect(0f, 0f)
                val softBackdrop = AndroidRenderEffect.createBlurEffect(
                    safeBlur,
                    safeBlur,
                    Shader.TileMode.CLAMP,
                )
                val refractedGlass = AndroidRenderEffect.createChainEffect(lensEffect, softBackdrop)
                AndroidRenderEffect.createBlendModeEffect(
                    sharpBackdrop,
                    refractedGlass,
                    BlendMode.SRC_OVER,
                )
            } else {
                lensEffect
            }
            combined.asComposeRenderEffect()
        }.getOrNull()
    }
}

/**
 * Shared registry of floating glass lenses (in root pixel coordinates) for a backdrop layer.
 */
@Stable
class LiquidGlassLensRegistry {
    private val entries = LinkedHashMap<Any, GlassLensSpec>()
    internal var version by mutableIntStateOf(0)
        private set

    fun update(key: Any, rectInRoot: Rect, cornerRadiusPx: Float) {
        if (
            rectInRoot.isEmpty ||
            !rectInRoot.left.isFinite() ||
            !rectInRoot.top.isFinite() ||
            !rectInRoot.right.isFinite() ||
            !rectInRoot.bottom.isFinite()
        ) {
            remove(key)
            return
        }
        val prev = entries[key]
        if (
            prev != null &&
            abs(prev.rect.left - rectInRoot.left) < 0.5f &&
            abs(prev.rect.top - rectInRoot.top) < 0.5f &&
            abs(prev.rect.right - rectInRoot.right) < 0.5f &&
            abs(prev.rect.bottom - rectInRoot.bottom) < 0.5f &&
            abs(prev.cornerRadiusPx - cornerRadiusPx) < 0.5f
        ) {
            return
        }
        entries[key] = GlassLensSpec(rectInRoot, cornerRadiusPx)
        version++
    }

    fun remove(key: Any) {
        if (entries.remove(key) != null) {
            version++
        }
    }

    internal fun snapshot(): List<GlassLensSpec> =
        if (entries.isEmpty()) emptyList() else entries.values.toList()
}

val LocalLiquidGlassLensRegistry = staticCompositionLocalOf<LiquidGlassLensRegistry?> { null }

@Composable
fun rememberLiquidGlassLensRegistry(): LiquidGlassLensRegistry = remember { LiquidGlassLensRegistry() }

@Composable
fun ProvideLiquidGlassLensRegistry(
    registry: LiquidGlassLensRegistry?,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalLiquidGlassLensRegistry provides registry, content = content)
}

fun Modifier.registerLiquidGlassLens(
    shape: Shape,
    enabled: Boolean = true,
    bleedLeft: Boolean = false,
    bleedTop: Boolean = false,
    bleedRight: Boolean = false,
    bleedBottom: Boolean = false,
): Modifier {
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || isRobolectricRuntime()) {
        return this
    }
    return composed {
        if (LocalVisualStyle.current == VisualStyle.Classic) return@composed this
        val registry = LocalLiquidGlassLensRegistry.current ?: return@composed this
        val density = LocalDensity.current
        val view = LocalView.current
        val key = remember { Any() }
        val winLoc = remember { IntArray(2) }
        val bleedPx = with(density) { 48.dp.toPx() }
        val radiusCache = remember { CornerRadiusCache() }
        DisposableEffect(registry, key) {
            onDispose { registry.remove(key) }
        }
        this.onGloballyPositioned { coords ->
            if (!coords.isAttached || coords.size.width <= 0 || coords.size.height <= 0) {
                registry.remove(key)
                return@onGloballyPositioned
            }
            view.getLocationOnScreen(winLoc)
            val pos = coords.positionInRoot()
            val sx = winLoc[0] + pos.x
            val sy = winLoc[1] + pos.y
            val w = coords.size.width.toFloat()
            val h = coords.size.height.toFloat()
            val radiusPx = radiusCache.resolve(shape, w, h, density)
            val rect = Rect(
                left = sx - if (bleedLeft) bleedPx else 0f,
                top = sy - if (bleedTop) bleedPx else 0f,
                right = sx + w + if (bleedRight) bleedPx else 0f,
                bottom = sy + h + if (bleedBottom) bleedPx else 0f,
            )
            registry.update(key, rect, radiusPx)
        }
    }
}

/**
 * Applies Android 13+ thick-edge Liquid Glass optical refraction behind floating overlays
 * registered in [registry]. Safely no-ops below API 33 and under Robolectric.
 */
fun Modifier.liquidGlassBackdropHost(
    registry: LiquidGlassLensRegistry,
    bezelDp: Dp = 28.dp,
    refractionStrengthDp: Dp = 22.dp,
    chromaticOffsetDp: Dp = 1.8.dp,
    blurRadiusDp: Dp = 1.75.dp,
    magnification: Float = 0.20f,
    singlePassSoften: Boolean = true,
): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || isRobolectricRuntime()) {
        return this
    }
    return composed {
        if (LocalVisualStyle.current == VisualStyle.Classic) return@composed this
        val density = LocalDensity.current
        val view = LocalView.current
        val winLoc = remember { IntArray(2) }
        var hostOrigin by remember { mutableStateOf(Offset.Zero) }
        val bezelPx = with(density) { bezelDp.toPx() }
        val strengthPx = with(density) { refractionStrengthDp.toPx() }
        val chromaPx = with(density) { chromaticOffsetDp.toPx() }
        val blurPx = with(density) { blurRadiusDp.toPx() }

        var cachedVersion by remember { mutableIntStateOf(-1) }
        var cachedOrigin by remember { mutableStateOf(Offset.Unspecified) }
        var cachedEffect by remember { mutableStateOf<RenderEffect?>(null) }

        this
            .onGloballyPositioned { coords ->
                if (!coords.isAttached) return@onGloballyPositioned
                view.getLocationOnScreen(winLoc)
                val pos = coords.positionInRoot()
                val sx = winLoc[0] + pos.x
                val sy = winLoc[1] + pos.y
                if (abs(sx - hostOrigin.x) >= 0.5f || abs(sy - hostOrigin.y) >= 0.5f) {
                    hostOrigin = Offset(sx, sy)
                }
            }
            .graphicsLayer {
                val ver = registry.version
                val origin = hostOrigin
                if (ver != cachedVersion || origin != cachedOrigin) {
                    cachedVersion = ver
                    cachedOrigin = origin
                    val localLenses = registry.snapshot().mapNotNull { spec ->
                        val local = spec.rect.translate(-origin.x, -origin.y)
                        if (local.right > 0f && local.bottom > 0f && local.left < size.width && local.top < size.height) {
                            GlassLensSpec(local, spec.cornerRadiusPx)
                        } else {
                            null
                        }
                    }
                    cachedEffect = if (localLenses.isEmpty()) {
                        null
                    } else {
                        LiquidGlassWarpApi33.createEffect(
                            lenses = localLenses,
                            lensBandPx = bezelPx,
                            refractionStrength = strengthPx,
                            chromaticOffsetPx = chromaPx,
                            blurRadiusPx = blurPx,
                            magnification = magnification,
                            singlePassSoften = singlePassSoften,
                        )
                    }
                }
                renderEffect = cachedEffect
            }
    }
}

/**
 * Reactive Crystal Liquid Glass surface modifier supporting both Light (Daylight Crystal) and
 * Dark (Obsidian Crystal) modes, safe on API 24+ with zero draw-phase allocations.
 *
 * Set [refractBackdrop] = `true` ONLY on floating overlays (floating top bar, floating composer,
 * open modals/sheets). Keep `refractBackdrop = false` on static scrolling cards and rows.
 */
fun Modifier.liquidGlassSurface(
    shape: Shape = LiquidGlassShapes.card,
    elevated: Boolean = false,
    overlay: Boolean = false,
    focused: Boolean = false,
    accentTint: Boolean = false,
    attentionTint: Boolean = false,
    borderWidth: Dp = if (focused) 1.75.dp else 1.1.dp,
    refractBackdrop: Boolean = false,
    /** false: the fill only, no rim outline and no inner glint (the phone's straight top bar). */
    rim: Boolean = true,
    /** One even outline colour in place of the state's own (the composer well's `--glass-control-border` / `--accent`). */
    rimColor: Color = Color.Unspecified,
): Modifier = composed {
    // Classic ("Liquid Glass" off) draws no glass at all: a call site that wants a surface there draws it itself.
    if (LocalVisualStyle.current == VisualStyle.Classic) return@composed this
    val palette = LocalLiquidGlassPalette.current
    val light = LocalLiquidLight.current
    val topColor = when {
        overlay -> palette.glassOverlayTop
        elevated -> palette.glassElevatedTop
        else -> palette.glassSurfaceTop
    }
    val midColor = when {
        overlay -> palette.glassOverlayMid
        elevated -> palette.glassElevatedMid
        else -> palette.glassSurfaceMid
    }
    val bottomColor = when {
        overlay -> palette.glassOverlayBottom
        elevated -> palette.glassElevatedBottom
        else -> palette.glassSurfaceBottom
    }
    val tintColor = when {
        attentionTint -> palette.waitSoft.copy(alpha = if (palette.isDark) 0.72f else 0.88f)
        accentTint -> palette.glassAccentFill
        else -> Color.Transparent
    }

    this
        .registerLiquidGlassLens(shape = shape, enabled = refractBackdrop)
        .drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val outline = shape.createOutline(size, layoutDirection, this)
            val clipPath = Path().apply { addOutline(outline) }

            val surfaceBrush = Brush.verticalGradient(
                0.00f to topColor,
                0.50f to midColor,
                1.00f to bottomColor,
                startY = 0f,
                endY = h,
            )
            val meniscusHeightPx = 3.dp.toPx().coerceAtMost(h).coerceAtLeast(1f)
            val meniscusBrush = Brush.verticalGradient(
                colors = listOf(palette.glassSheen, Color.Transparent),
                startY = 0f,
                endY = meniscusHeightPx,
            )
            val causticHeightPx = 10.dp.toPx().coerceAtMost(h).coerceAtLeast(1f)
            val causticStartY = (h - causticHeightPx).coerceAtLeast(0f)
            val causticBrush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, palette.glassCausticBottom),
                startY = causticStartY,
                endY = h,
            )

            val borderPx = borderWidth.toPx().coerceAtLeast(0f)
            val halfBorder = borderPx * 0.5f
            val rimStroke = Stroke(width = borderPx)
            val rimOutline = shape.createOutline(
                Size((size.width - borderPx).coerceAtLeast(1f), (size.height - borderPx).coerceAtLeast(1f)),
                layoutDirection,
                this,
            )
            val innerGlintPx = 1.dp.toPx()
            val innerGlintStroke = Stroke(width = innerGlintPx)
            val innerInset = borderPx + innerGlintPx * 0.5f
            val innerOutline = if (size.width > innerInset * 2f + 1f && size.height > innerInset * 2f + 1f) {
                shape.createOutline(
                    Size(size.width - innerInset * 2f, size.height - innerInset * 2f),
                    layoutDirection,
                    this,
                )
            } else {
                null
            }

            var cachedLx = Float.NaN
            var cachedLy = Float.NaN
            var cachedRimBrush: Brush? = null
            var cachedInnerBrush: Brush? = null

            onDrawBehind {
                val lx = light.x
                val ly = light.y
                if (
                    cachedRimBrush == null ||
                    abs(lx - cachedLx) >= LIQUID_GLASS_LIGHT_CACHE_EPSILON ||
                    abs(ly - cachedLy) >= LIQUID_GLASS_LIGHT_CACHE_EPSILON
                ) {
                    cachedLx = lx
                    cachedLy = ly
                    val dx = (lx - LiquidLightState.DEFAULT_X) * w * 0.85f
                    val dy = (ly - LiquidLightState.DEFAULT_Y) * h * 0.85f
                    val start = Offset(dx, dy)
                    val end = Offset(w + dx, h + dy)

                    cachedRimBrush = when {
                        rimColor != Color.Unspecified -> SolidColor(rimColor)
                        focused -> Brush.linearGradient(
                            0.00f to palette.glassRimBright,
                            0.25f to palette.glassBorderFocused,
                            0.75f to palette.glassBorderFocused,
                            1.00f to palette.glassRimBounce,
                            start = start,
                            end = end,
                        )
                        attentionTint -> Brush.linearGradient(
                            0.00f to palette.wait.copy(alpha = 0.72f),
                            0.50f to palette.waitBorder,
                            1.00f to palette.wait.copy(alpha = 0.45f),
                            start = start,
                            end = end,
                        )
                        accentTint -> Brush.linearGradient(
                            0.00f to palette.glassRimBright,
                            0.20f to palette.accent.copy(alpha = 0.70f),
                            0.70f to palette.accent.copy(alpha = 0.35f),
                            1.00f to palette.glassRimPrism,
                            start = start,
                            end = end,
                        )
                        else -> Brush.linearGradient(
                            0.00f to palette.glassRimBright,
                            0.14f to palette.glassRimPrism,
                            0.36f to palette.glassRimMid,
                            0.74f to palette.glassRimMidBlue,
                            1.00f to palette.glassRimBounce,
                            start = start,
                            end = end,
                        )
                    }
                    cachedInnerBrush = Brush.linearGradient(
                        0.00f to palette.glassInnerGlint,
                        0.42f to Color.Transparent,
                        0.72f to Color.Transparent,
                        1.00f to palette.glassCausticBottom,
                        start = start,
                        end = end,
                    )
                }

                clipPath(clipPath) {
                    drawOutline(outline = outline, brush = surfaceBrush)
                    if (tintColor != Color.Transparent) {
                        drawOutline(outline = outline, brush = SolidColor(tintColor))
                    }
                    drawRect(brush = meniscusBrush, size = Size(w, meniscusHeightPx))
                    drawRect(
                        brush = causticBrush,
                        topLeft = Offset(0f, causticStartY),
                        size = Size(w, causticHeightPx),
                    )
                }

                if (rim && innerOutline != null && cachedInnerBrush != null) {
                    translate(left = innerInset, top = innerInset) {
                        drawOutline(outline = innerOutline, brush = cachedInnerBrush!!, style = innerGlintStroke)
                    }
                }
                if (rim && borderPx > 0f && cachedRimBrush != null) {
                    translate(left = halfBorder, top = halfBorder) {
                        drawOutline(outline = rimOutline, brush = cachedRimBrush!!, style = rimStroke)
                    }
                }
            }
        }
}
