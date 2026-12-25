package com.hdrcam.app.data

import kotlin.math.*

/** A monotone curve fitted only to valid short-frame samples under clipped
 * background. The slope is bounded so a flat patch cannot magnify grain. */
object HighlightCurve {
    fun fit(level:HdrMode, hist:IntArray, ev:Float):FloatArray {
        val n=hist.sum()
        fun percentile(f:Float):Float {
            var target=(n*f).roundToInt().coerceAtLeast(1)
            for(i in hist.indices) {
                target-=hist[i]
                if(target<=0) return i.toFloat()
            }
            return 255f
        }
        val lo=percentile(.04f)
        val hi=percentile(.96f)
        val sceneWeight=if(n<64) 0f else ((hi-lo-6f)/28f).coerceIn(0f,1f)
        val midpoint=(lo+hi)*.5f
        val slope=(101f/(hi-lo).coerceAtLeast(1f)).coerceIn(.56f,1.18f)
        val shift=(abs(ev)-2f).coerceIn(-1f,4f)
        return FloatArray(256) { value ->
            val conventional=when(level) {
                HdrMode.EXTREME -> 103f+.54f*value+6f*shift
                HdrMode.HIGH -> 121f+.49f*value+5f*shift
                else -> 145f+.40f*value+3f*shift
            }
            val fitted=182f+(value-midpoint)*slope
            val mix=sceneWeight*when(level) {
                HdrMode.EXTREME -> .78f
                HdrMode.HIGH -> .48f
                else -> .18f
            }
            val y=conventional+(fitted-conventional)*mix
            // Soft shoulder retains differences between very bright sky tones.
            if(y>222f) 222f+22f*(y-222f)/(y-200f) else y
        }
    }
}
