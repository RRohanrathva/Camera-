package com.hdrcam.app.processor

import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.*

/** Keep the camera's reference white balance, including in warm indoor light. */
object HdrFinish {
    fun balance(base:Mat,short:Mat,moving:Mat,enabled:Boolean):FloatArray {
        val correction=FloatArray(3)
        if(!enabled) return correction
        val w=base.cols(); val h=base.rows()
        val step=max(2,max(w,h)/280)
        val r=ByteArray(w*3); val d=ByteArray(w*3); val motion=ByteArray(w)
        val red=IntArray(161); val blue=IntArray(161)
        var count=0
        for(y in 0 until h step step) {
            base.get(y,0,r); short.get(y,0,d); moving.get(y,0,motion)
            for(x in 0 until w step step) {
                if((motion[x].toInt() and 255)>22) continue
                val i=3*x
                val rg=r[i+1].toInt() and 255; val dg=d[i+1].toInt() and 255
                if(rg !in 75..216 || dg !in 32..210) continue
                val rr=r[i].toInt() and 255; val rb=r[i+2].toInt() and 255
                if(max(abs(rr-rg),abs(rb-rg))>rg*.16f) continue
                val dr=d[i].toInt() and 255; val db=d[i+2].toInt() and 255
                val u=rr.toFloat()/rg-dr.toFloat()/dg
                val v=rb.toFloat()/rg-db.toFloat()/dg
                if(abs(u)>.16f || abs(v)>.16f) continue
                red[80+(u*500).roundToInt()]++
                blue[80+(v*500).roundToInt()]++
                count++
            }
        }
        if(count<64) return correction
        fun median(hist:IntArray):Float {
            var n=0
            for(i in hist.indices) {
                n+=hist[i]
                if(n*2>=count) return ((i-80)/500f).coerceIn(-.055f,.055f)
            }
            return 0f
        }
        val u=median(red); val v=median(blue)
        val luma=(54*u+19*v)/256f
        correction[0]=u-luma; correction[1]=-luma; correction[2]=v-luma
        return correction
    }

    /** Bilateral cleanup in overlapping stripes. Apply only to pixels with
     * accepted contributions. A low-confidence mix gets stronger denoising. */
    fun clean(rgb:Mat,confidence:ByteArray) {
        val w=rgb.cols(); val h=rgb.rows()
        val noise=NoiseModel.estimate(rgb).coerceIn(2f,14f)
        val a=ByteArray(w*3); val b=ByteArray(w*3)
        val filtered=Mat()
        val prior=Mat()
        try {
            for(y in 0 until h step 192) {
                val end=min(y+192,h)
                val start=max(0,y-2)
                val source=rgb.rowRange(start,min(end+2,h))
                val strip=try { source.clone() } finally { source.release() }
                try {
                    if(y>0) {
                        val halo=strip.rowRange(0,2)
                        try { prior.copyTo(halo) } finally { halo.release() }
                    }
                    if(end<h) {
                        val carry=strip.rowRange(end-start-2,end-start)
                        try { carry.copyTo(prior) } finally { carry.release() }
                    }
                    Imgproc.bilateralFilter(strip,filtered,5,12.0+noise*2.1,1.6)
                } finally { strip.release() }
                for(i in y until end) {
                    rgb.get(i,0,a); filtered.get(i-start,0,b)
                    for(x in 0 until w) {
                        val value=confidence[i*w+x].toInt() and 255
                        if(value==0) continue
                        val mix=(.30f+noise*.025f)*(1f-.45f*min(value/156f,1f))
                        for(c in 3*x until 3*x+3) {
                            val p=a[c].toInt() and 255
                            a[c]=(p+((b[c].toInt() and 255)-p)*mix).roundToInt().toByte()
                        }
                    }
                    rgb.put(i,0,a)
                }
            }
        } finally { filtered.release(); prior.release() }
    }
}
