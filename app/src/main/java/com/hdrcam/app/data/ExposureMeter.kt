package com.hdrcam.app.data

import kotlin.math.*

/** Equivalent light in a JPEG, including post-RAW sensitivity boost where reported. */
data class SensorReading(val nanos: Long, val iso: Int, val boost: Int = 100) {
    private val light get() = nanos.toDouble()*iso*boost
    fun relativeTo(base: SensorReading?): Float? {
        if (base == null || light <= 0 || base.light <= 0) return null
        return log2(light/base.light).toFloat().takeIf { it.isFinite() }
    }
}

data class LightSample(val bright: Float, val dark: Float, val white: Float,
    val hotspot: Pair<Float,Float>? = null) {
    companion object {
        fun measure(pixels: IntArray, width:Int=0, rotation:Int=0): LightSample? {
            if (pixels.isEmpty()) return null
            var bright = 0
            var dark = 0
            var white = 0
            val height=if(width>0) pixels.size/width else 0
            val cells=IntArray(8*8)
            for (index in pixels.indices) {
                val c=pixels[index]
                val r = c shr 16 and 255
                val g = c shr 8 and 255
                val b = c and 255
                val luma = (54*r + 183*g + 19*b) shr 8
                if (luma >= 237 || maxOf(r,g,b) >= 254 && luma > 190) bright++
                if (luma >= 247) white++
                if(luma>=239 && height>0 && height*width==pixels.size) {
                    val col=(index%width)*8/width
                    val row=(index/width)*8/height
                    cells[row*8+col]+=luma-238
                }
                if (luma < 55) dark++
            }
            val n = pixels.size.toFloat()
            val best=cells.indices.maxBy { cells[it] }
            // BitmapFactory returns stored pixel order. Only undo an actual JPEG
            // rotation when the buffer dimensions show that the HAL rotated it.
            val hotspot=if(cells[best] < maxOf(48f,n/64f*.8f)) null else {
                val x=((best%8)+.5f)/8f
                val y=((best/8)+.5f)/8f
                when {
                    height>width && rotation==90 -> y to 1f-x
                    height>width && rotation==270 -> 1f-y to x
                    else -> x to y
                }
            }
            return LightSample(bright/n, dark/n, white/n,hotspot)
        }
    }
}

object ExposureMeter {
    fun autoLevel(bright: Float, dark: Float, scene: Scene, manual: Boolean = false): HdrMode = when {
        bright >= .09f || (bright >= .025f && (dark >= .12f || scene in
            listOf(Scene.PORTRAIT, Scene.GROUP, Scene.BACKLIGHT))) -> HdrMode.EXTREME
        bright >= .009f || (bright > .001f && dark > .20f) -> HdrMode.HIGH
        bright > .0003f || manual -> HdrMode.NORMAL
        else -> HdrMode.OFF
    }

    // A second 0 EV image must never masquerade as a short exposure. Quantise
    // the observed EV so repeated readings with small timing jitter stack together.
    fun group(request: Float, measured: Float?, fallback: Float): Float? {
        val delta = measured?.takeIf { it.isFinite() } ?: fallback
        if (!delta.isFinite()) return null
        if (request == 0f) return if (abs(delta) <= .30f) 0f else null
        if (delta*request <= 0f || abs(delta) < .35f) return null
        return round(delta.coerceIn(-10f, 5f)*4f)/4f
    }

    /** Reuse the last slot in each bracket. Don't add extra shutter delay for a retry. */
    fun refineDeepStop(original: LightSample?, probe: LightSample?, planned: Float): Float {
        if (planned > -5f || original == null || probe == null || original.bright < .001f) return planned
        return when {
            probe.white > max(.001f, original.bright*.22f) -> -7f
            probe.bright > max(.0005f, original.bright*.07f) -> -6f
            probe.bright < .0001f && probe.dark > .93f -> -3f
            else -> planned
        }
    }
}
