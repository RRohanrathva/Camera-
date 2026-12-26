package com.hdrcam.app.data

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
    val dimensions get() = "$width × $height"

    /** Size of a processed copy, in landscape order, after the same centre crop as Finish. */
    fun cropped(ratio: Float, maxSide: Int): PhotoSpec {
        val scale = minOf(1f, maxSide.toFloat() / maxOf(width, height))
        val w = (width * scale).roundToInt().coerceAtLeast(1)
        val h = (height * scale).roundToInt().coerceAtLeast(1)
        val crop = Crop.center(w.toFloat() / h, if (w > h) 1f / ratio else ratio)
        return PhotoSpec((w * crop.width).roundToInt().coerceIn(1,w),
            (h * crop.height).roundToInt().coerceIn(1,h))
    }
}

/** The picker is fixed. Stream dimensions and menu labels are separate. */
enum class PhotoPreset(val mp:Int, val targetWidth:Int) {
    MP12(12,4000), MP16(16,4608), MP50(50,8160);

    val key get() = mp.toString()
    val label get() = "$mp MP"
    fun nativeSize(spec:PhotoSpec) = spec.standard &&
        (spec.pixels + 500_000L) / 1_000_000L == mp.toLong()

    companion object {
        // Older versions saved a Camera2 width x height, including arbitrary small sizes.
        fun fromSaved(value:String?):PhotoPreset? {
            entries.firstOrNull { it.key==value }?.let { return it }
            val (w,h)=legacy.matchEntire(value ?: return null)?.destructured ?: return null
            val old=PhotoSpec(w.toInt(),h.toInt())
            if(old.standard && old.pixels in 12_500_000L..12_600_000L) return MP12
            return entries.firstOrNull { it.nativeSize(old) }
        }
        private val legacy=Regex("([1-9][0-9]{0,5})x([1-9][0-9]{0,5})")
    }
}

/** A null preset keeps a low-resolution lens usable without inventing a fourth choice. */
data class PhotoChoice(val source:PhotoSpec, val preset:PhotoPreset?) {
    val resizeSide = if(preset!=null && !preset.nativeSize(source)) preset.targetWidth else 0
    val fullOriginal get() = source.large && resizeSide==0

    fun processing(settings:CameraSettings) = when {
        fullOriginal -> settings.copy(keepOriginal=true,quality=Quality.HIGH)
        preset!=null -> settings.copy(quality=Quality.ULTRA)
        else -> settings
    }

    fun edited(ratio:Float, settings:CameraSettings) =
        source.cropped(ratio, if(resizeSide>0) resizeSide else processing(settings).quality.maxSide)
}

class PhotoCatalog(sizes:List<PhotoSpec>) {
    private val streams=sizes.filter { it.width>0 && it.height>0 }
        .sortedWith(compareBy<PhotoSpec> { it.maxMode }.thenBy { it.slow })
        .distinctBy { it.key }

    private fun pick(preset:PhotoPreset):PhotoChoice? {
        // Prefer a native, ordinary stream. Smaller outputs may use a larger 4:3
        // stream. Never interpolate a smaller JPEG or call a 48 MP stream 50 MP.
        val native=streams.filter(preset::nativeSize).minWithOrNull(
            compareBy<PhotoSpec> { it.maxMode }.thenBy { it.slow }
                .thenBy { abs(it.pixels - preset.mp*1_000_000L) })
        if(native!=null) return PhotoChoice(native,preset)
        if(preset==PhotoPreset.MP50) return null
        val larger=streams.filter { it.standard && it.width>=preset.targetWidth &&
            it.height>=preset.targetWidth*3/4 }
            .minWithOrNull(compareBy<PhotoSpec> { it.pixels }.thenBy { it.maxMode }.thenBy { it.slow })
        return larger?.let { PhotoChoice(it,preset) }
    }

    private val choices=PhotoPreset.entries.mapNotNull(::pick)
    operator fun get(preset:PhotoPreset) = choices.firstOrNull { it.preset==preset }
    fun find(key:String?) = PhotoPreset.fromSaved(key)?.let { get(it) }

    // Prefer a regular stream, then the other supported presets. For a lens
    // below all three, keep its best regular JPEG even if it is not 4:3.
    val default=choices.firstOrNull { !it.source.serial } ?: choices.firstOrNull()
        ?: PhotoChoice(streams.minWithOrNull(compareBy<PhotoSpec> { it.maxMode }
            .thenBy { it.slow }.thenByDescending { it.pixels })
            ?: error("No JPEG sizes available"),null)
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
