package com.hdrcam.app.processor

import org.opencv.core.*
import kotlin.math.*

/** Upsample a confidence matte against actual output pixels. A stripe with
 * overlap supplies the same neighbours on both sides of each stripe boundary. */
object EdgeMatte {
    fun resolve(rgb:Mat,mask:Mat,hdr:Boolean):Mat {
        val w=rgb.cols(); val h=rgb.rows()
        val small=Mat()
        mask.convertTo(small,CvType.CV_8U,255.0)
        val input=ImageOps.resize(small,rgb.size())
        small.release()
        val result=Mat(h,w,CvType.CV_8U)
        val r=(max(w,h)/130).coerceIn(5,36)
        val row=ByteArray(w)
        val support=ByteArray(w*(96+2*r))
        val color=ByteArray(3*support.size)
        val offsets=intArrayOf(-1,1,w,-w,w+1,w-1,-w+1,-w-1)
        try {
            for(top in 0 until h step 96) {
                val first=max(0,top-r)
                val last=min(h,top+96+r)
                input.get(first,0,support)
                rgb.get(first,0,color)
                for(y in top until min(h,top+96)) {
                    for(x in 0 until w) {
                        val p=(y-first)*w+x
                        val a=support[p].toInt() and 255
                        var value=a/255f
                        val radius=min(r,min(min(x,w-1-x),min(y-first,last-1-y)))
                        if(radius>=2 && (a in 1..254 || hdr && a==255)) {
                            var fg=p; var bg=p
                            var hi=-1; var lo=256
                            for(offset in offsets) {
                                val t=p+radius*offset
                                val v=support[t].toInt() and 255
                                if(v>hi) { fg=t; hi=v }
                                if(v<lo) { bg=t; lo=v }
                            }
                            if(hi-lo>112) {
                                var dot=0
                                var energy=0
                                for(c in 0..2) {
                                    val back=color[3*bg+c].toInt() and 255
                                    val dir=(color[3*fg+c].toInt() and 255)-back
                                    energy+=dir*dir
                                    dot+=dir*((color[3*p+c].toInt() and 255)-back)
                                }
                                if(energy>480) {
                                    val alpha=(dot.toFloat()/energy).coerceIn(0f,1f)
                                    val trust=((energy-480)/4500f).coerceIn(0f,1f)*
                                        ((hi-lo-112)/100f).coerceIn(0f,1f)
                                    value+=(alpha-value)*trust
                                }
                            }
                        }
                        // Preserve a confident subject even on a flat white shirt.
                        val t=if(hdr) ((value-.07f)/.43f) else ((value-.035f)/.85f)
                        val v=t.coerceIn(0f,1f)
                        row[x]=(255*v*v*(3-2*v)).roundToInt().toByte()
                    }
                    result.put(y,0,row)
                }
            }
            return result
        } catch(t:Throwable) { result.release(); throw t }
        finally { input.release() }
    }
}
