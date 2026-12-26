package com.hdrcam.app.camera

import com.hdrcam.app.data.Steady
import kotlin.math.*

/** Coordinates are in bottom-up GL texture space, before SurfaceTexture's transform.
 * Find a consensus of local block translations, then remove the fast part of the
 * camera trajectory. Keep the slower movement so a deliberate pan is possible. */
class FrameStabilizer(private val level:Steady) {
    companion object { const val W=160; const val H=90 }
    private val old=IntArray(W*H)
    private val dx=FloatArray(40)
    private val dy=FloatArray(40)
    private val errors=IntArray(13*13)
    private var time=0L
    var tx=0f; private set
    var ty=0f; private set
    private val limit=.5f*(1f-1f/level.crop)
    fun reset() { time=0L; tx=0f; ty=0f }

    fun push(frame:IntArray, ns:Long) {
        val dt=(ns-time)*1e-9
        if(level==Steady.OFF || time==0L || dt<=0 || dt>.18) {
            reset()
        } else {
            var n=0
            // Eight columns, five rows, including the edges outside a central subject.
            for(y in 13..77 step 16) for(x in 13..146 step 19) {
                val base=y*W+x
                var gradient=0
                for(j in -3..3 step 2) for(i in -3..3 step 2) {
                    val p=base+j*W+i
                    gradient+=abs(old[p]-old[p+1])+abs(old[p]-old[p+W])
                }
                if(gradient<170) continue
                var lowest=Int.MAX_VALUE
                var index=0
                var slot=0
                for(v in -6..6) for(u in -6..6) {
                    val offset=v*W+u
                    var sum=0
                    var squares=0
                    for(j in -3..3 step 2) for(i in -3..3 step 2) {
                        val p=base+j*W+i
                        val d=frame[p+offset]-old[p]
                        sum+=d
                        squares+=d*d
                    }
                    // Mean-subtracted SSD ignores uniform exposure changes.
                    val error=16*squares-sum*sum
                    errors[slot]=error
                    if(error<lowest) { index=slot; lowest=error }
                    slot++
                }
                val ix=index%13
                val iy=index/13
                if(lowest>256*20*20 || ix !in 1..11 || iy !in 1..11) continue
                var rival=Int.MAX_VALUE
                for(i in errors.indices) if(abs(i%13-ix)>1 || abs(i/13-iy)>1) rival=min(rival,errors[i])
                if(rival<lowest*1.25+64) continue
                fun refine(stride:Int):Float {
                    val a=errors[index-stride]-lowest
                    val b=errors[index+stride]-lowest
                    return .5f*(a-b)/(a+b).coerceAtLeast(1)
                }
                dx[n]=ix-6+refine(1)
                dy[n]=iy-6+refine(13)
                n++
            }
            var mx=0f; var my=0f
            var valid=false
            if(n>=5) {
                var support=0
                for(i in 0 until n) {
                    var k=0; var sx=0f; var sy=0f
                    for(j in 0 until n) if(abs(dx[i]-dx[j])<1.2f && abs(dy[i]-dy[j])<1.2f) {
                        k++; sx+=dx[j]; sy+=dy[j]
                    }
                    if(k>support) { support=k; mx=sx/k; my=sy/k }
                }
                valid=support>=max(4,(n+1)/2)
            }
            val decay=exp(-dt/(if(valid) level.seconds else .09)).toFloat()
            fun smooth(last:Float, motion:Float, scale:Int):Float {
                val shift=if(valid && abs(motion)>.08f) motion else 0f
                return ((last+shift)*decay).coerceIn(-limit*scale,limit*scale)
            }
            tx=smooth(tx*W,mx,W)/W
            ty=smooth(ty*H,my,H)/H
        }
        frame.copyInto(old)
        time=ns
    }
}
