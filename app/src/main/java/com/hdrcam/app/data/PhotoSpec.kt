package com.hdrcam.app.data

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Exact Camera2 JPEG stream size. Rounded MP is presentation only. */
data class PhotoSpec(
    val width: Int,
    val height: Int,
    val maxMode: Boolean = false,
    val slow: Boolean = false
) {
    val key get() = "${width}x$height"
    val pixels get() = width.toLong() * height
    val large get() = pixels > 20_000_000L
    val serial get() = large || slow || maxMode
    val standard get() = abs(width * 3L - height * 4L) < height / 20
    val mp get() = String.format(Locale.US, "%.1f", pixels / 1e6).removeSuffix(".0")
    val dimensions get() = "$width × $height"

    /** Worker settings for this shot only. Never mutate the user's Auto preferences. */
    fun processing(settings: CameraSettings, manual: Boolean): CameraSettings = when {
        large -> settings.copy(keepOriginal = true, quality = Quality.HIGH)
        manual -> settings.copy(quality = Quality.ULTRA)
        else -> settings
    }

    /** Size of a processed copy, in landscape order, after the same centre crop as Finish. */
    fun cropped(ratio: Float, quality: Quality): PhotoSpec {
        val scale = minOf(1f, quality.maxSide.toFloat() / maxOf(width, height))
        val w = (width * scale).roundToInt().coerceAtLeast(1)
        val h = (height * scale).roundToInt().coerceAtLeast(1)
        val crop = Crop.center(w.toFloat() / h, if (w > h) 1f / ratio else ratio)
        return PhotoSpec((w * crop.width).roundToInt().coerceIn(1,w),
            (h * crop.height).roundToInt().coerceIn(1,h))
    }
}

/** Default, slower JPEG streams and maximum sensor mode can advertise overlapping sizes. */
class PhotoCatalog(sizes: List<PhotoSpec>) {
    private val all = sizes.filter { it.width > 0 && it.height > 0 }
        .sortedWith(compareBy<PhotoSpec> { it.maxMode }.thenBy { it.slow })
        .distinctBy { it.key }
    private val regular = all.filter { !it.maxMode && !it.slow }
        .ifEmpty { all.filter { !it.maxMode } }.ifEmpty { all }
    val auto = regular.filter { it.standard && it.pixels <= 13_000_000L }.maxByOrNull { it.pixels }
        ?: regular.maxByOrNull { it.pixels } ?: error("No JPEG sizes available")
    private val lowResOnly = all.none { it.pixels >= 1_000_000L }
    val options = all.filter { lowResOnly || it.pixels >= 1_000_000L || it == auto }
        .sortedByDescending { it.pixels }

    fun find(key: String?) = options.firstOrNull { it.key == key }
}

/** Map edges of a metering rectangle between the two sensor active arrays. */
data class SensorArea(val left:Int, val top:Int, val right:Int, val bottom:Int) {
    fun project(region:SensorArea, dest:SensorArea):SensorArea {
        require(right>left && bottom>top && dest.right>dest.left && dest.bottom>dest.top)
        fun x(edge:Int) = dest.left + ((edge-left).toDouble()*(dest.right-dest.left)/(right-left)).roundToInt()
        fun y(edge:Int) = dest.top + ((edge-top).toDouble()*(dest.bottom-dest.top)/(bottom-top)).roundToInt()
        val l=x(region.left).coerceIn(dest.left,dest.right-1)
        val t=y(region.top).coerceIn(dest.top,dest.bottom-1)
        return SensorArea(l,t,x(region.right).coerceIn(l+1,dest.right),y(region.bottom).coerceIn(t+1,dest.bottom))
    }
}
