package com.hdrcam.app.processor

import org.opencv.core.*
import kotlin.math.*

/** A zoomed portrait can occupy almost the entire frame. Reject only masks
 * which have no useful foreground/background separation. */
object PortraitMasks {
    fun valid(m:FloatArray):Boolean {
        val minimum=max(12,m.size/1200)
        return m.count { it>.65f }>=minimum && m.count { it<.32f }>=minimum
    }

    /** All inputs refer to the same zoomed image. Never crop a second time.
     * On a tight crop a generic segmenter can select the entire wall too. */
    fun combine(general:Mat?,person:Mat?,parts:PortraitParts?,size:Size):Mat? {
        if(general==null && person==null && parts==null) return null
        val count=size.width.toInt()*size.height.toInt()
        fun samples(m:Mat?):FloatArray? {
            if(m==null) return null
            val scaled=ImageOps.resize(m,size)
            val data=FloatArray(count)
            try { scaled.get(0,0,data) } finally { scaled.release() }
            return data.takeIf { it.all(Float::isFinite) }
        }
        val a=samples(general)
        val b=samples(person)
        val c=samples(parts?.subject)
        val hair=samples(parts?.hair)
        val validA=a?.let(::valid)==true
        val validB=b?.let(::valid)==true
        val validC=c?.let(::valid)==true
        val result=FloatArray(count)
        for(i in result.indices) {
            val global=a?.get(i) ?: 0f
            val human=b?.get(i) ?: 0f
            val parsed=c?.get(i) ?: 0f
            val strand=hair?.get(i) ?: 0f
            result[i]=when {
                validC && validB -> max(max(parsed,.86f*human),max(strand,if(validA) global else 0f))
                validC -> max(parsed,if(validA) global else 0f)
                validB -> max(human,if(validA) global else 0f)
                validA -> global
                else -> max(global,max(human,parsed))
            }
        }
        // If the union absorbed the whole background, use the most specific valid mask.
        val chosen=if(valid(result)) result else when {
            validC -> checkNotNull(c)
            validB -> checkNotNull(b)
            validA -> checkNotNull(a)
            else -> result
        }
        return Mat(size,CvType.CV_32F).apply { put(0,0,chosen) }
    }

    /** A depth fallback for a frame-filling subject. Only use it when the
     * perimeter is measurably farther than the centre and the map has contrast. */
    @JvmOverloads
    fun depthSubject(depth:Mat,aim:com.hdrcam.app.data.PortraitPoint?=null):Mat? {
        val w=depth.cols()
        val h=depth.rows()
        val d=FloatArray(w*h)
        depth.get(0,0,d)
        if(d.any { !it.isFinite() }) return null
        val middle=ArrayList<Float>()
        val rim=ArrayList<Float>()
        for(y in 0 until h step 2) for(x in 0 until w step 2) {
            val u=abs((x+.5f)/w-.5f)
            val v=abs((y+.5f)/h-.5f)
            if(if(aim==null) u<.13f && v<.16f else
                abs((x+.5f)/w-aim.x)<.055f && abs((y+.5f)/h-aim.y)<.055f) middle.add(d[y*w+x])
            if(u>.44f || v>.45f) rim.add(d[y*w+x])
        }
        if(middle.size<16 || rim.size<16) return null
        middle.sort(); rim.sort()
        val near=middle[middle.size/2]
        val far=rim[rim.size/5]
        if(near-far<=max(.001f,(rim.last()-far)*.25f)) return null
        for(i in d.indices) d[i]=((d[i]-far)/(near-far)*2.5f-.72f).coerceIn(0f,1f)
        if(!valid(d)) return null
        return Mat(h,w,CvType.CV_32F).apply { put(0,0,d) }
    }
}
