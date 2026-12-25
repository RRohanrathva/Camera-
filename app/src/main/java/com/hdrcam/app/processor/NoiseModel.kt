package com.hdrcam.app.processor

import org.opencv.core.Mat
import kotlin.math.*

/** Estimate fine grain from a sparse set of dark, low-gradient 2x2 blocks.
 * Mixed differences cancel a constant or a linear light gradient. */
object NoiseModel {
    fun estimate(rgb:Mat):Float {
        val w=rgb.cols()
        val hist=IntArray(256)
        val a=ByteArray(w*3)
        val b=ByteArray(w*3)
        var n=0
        fun y(row:ByteArray,i:Int)=((row[i].toInt() and 255)+2*(row[i+1].toInt() and 255)+
            (row[i+2].toInt() and 255)) shr 2
        val stride=max(2,max(w,rgb.rows())/240)
        for(row in 0 until rgb.rows()-1 step stride) {
            rgb.get(row,0,a)
            rgb.get(row+1,0,b)
            for(x in 0 until w-1 step stride) {
                val i=x*3
                val tl=y(a,i)
                val tr=y(a,i+3)
                val bl=y(b,i)
                val br=y(b,i+3)
                val total=tl+tr+bl+br
                if(total !in 48..620 || abs(tl+tr-bl-br)>54 || abs(tl+bl-tr-br)>54) continue
                hist[min(255,abs(tl-tr-bl+br))]++
                n++
            }
        }
        if(n<40) return 2f
        var count=0
        for(i in hist.indices) {
            count+=hist[i]
            if(count*2>=n) return (i/1.349f).coerceAtMost(18f)
        }
        return 2f
    }
}
