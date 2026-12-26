package com.hdrcam.app.processor

import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import org.opencv.photo.Photo
import kotlin.math.*

/** Face landmarks supply the outline, parts supply the hairline. Beard and
 * moustache use a separate local contrast guard below the nose. */
object FaceRetouch {
    fun guard(rgb:Mat,mask:Mat,mid:Int,lower:Mat,hair:Mat?,face:Mat?) {
        val w=rgb.cols()
        val gray=ImageOps.gray(rgb)
        val local=Mat()
        val delta=Mat()
        val row=ByteArray(w)
        val y8=ByteArray(w)
        val low=ByteArray(w)
        val tex=ByteArray(w)
        val jaw=ByteArray(w)
        val strands=FloatArray(w)
        val skin=FloatArray(w)
        try {
            Imgproc.blur(gray,local,Size(9.0,9.0))
            Core.absdiff(gray,local,delta)
            Imgproc.blur(delta,delta,Size(7.0,7.0))
            for(y in 0 until rgb.rows()) {
                gray.get(y,0,y8); mask.get(y,0,row); lower.get(y,0,jaw)
                local.get(y,0,low); delta.get(y,0,tex)
                hair?.get(y,0,strands); face?.get(y,0,skin)
                for(x in row.indices) {
                    if(row[x].toInt()==0) continue
                    val dark=((mid*.88f-(low[x].toInt() and 255))/(mid*.34f+1)).coerceIn(0f,1f)
                    val texture=(((tex[x].toInt() and 255)-3)/10f).coerceIn(0f,1f)
                    val filament=(((low[x].toInt() and 255)-(y8[x].toInt() and 255)-3)/16f).coerceIn(0f,1f)
                    val beard=if(jaw[x].toInt()!=0) max(dark*(.66f+.34f*texture),filament*texture) else 0f
                    val exclude=max(beard,(strands[x]*1.8f).coerceIn(0f,1f))
                    val weight=if(face==null) 1f else .65f+.35f*(skin[x]*2f).coerceIn(0f,1f)
                    row[x]=((row[x].toInt() and 255)*(1f-exclude)*weight).roundToInt().toByte()
                }
                mask.put(y,0,row)
            }
        } finally { gray.release(); local.release(); delta.release() }
    }

    /** Only repair compact dark outliers, never long contours or broad shadows.
     * Work at a stable face scale so both small and high-MP faces behave alike. */
    fun spots(rgb:Mat,skin:Mat,allowed:Mat,amount:Double) {
        val small=ImageOps.scaledTo(rgb,720)
        val luma=ImageOps.gray(small)
        val gate=ImageOps.resize(skin,small.size())
        val baseline=Mat()
        val delta=Mat()
        val components=Mat()
        val stats=Mat()
        val centers=Mat()
        val healed=Mat()
        val blend=Mat()
        val source=Mat()
        val mask=Mat()
        try {
            val diameter=((small.cols()/35) or 1).coerceIn(5,21)
            Imgproc.GaussianBlur(luma,luma,Size(3.0,3.0),.8)
            Imgproc.medianBlur(luma,baseline,diameter)
            Core.subtract(baseline,luma,delta)
            Imgproc.threshold(delta,delta,8.0,255.0,Imgproc.THRESH_BINARY)
            Imgproc.threshold(gate,gate,90.0,255.0,Imgproc.THRESH_BINARY)
            Core.bitwise_and(delta,gate,delta)
            val n=Imgproc.connectedComponentsWithStats(delta,components,stats,centers)
            val keep=BooleanArray(n)
            val info=IntArray(5)
            for(i in 1 until n) {
                stats.get(i,0,info)
                val w=info[2]; val h=info[3]; val area=info[4]
                keep[i]=area in 2..diameter*diameter && max(w,h)<=diameter &&
                    max(w,h)<=min(w,h)*3 && area>=w*h*.28
            }
            if(!keep.any { it }) return
            val ids=IntArray(small.cols())
            val row=ByteArray(ids.size)
            for(y in 0 until small.rows()) {
                components.get(y,0,ids)
                for(x in row.indices) row[x]=if(keep[ids[x]]) 255.toByte() else 0
                delta.put(y,0,row)
            }
            val k=Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE,Size(3.0,3.0))
            try { Imgproc.dilate(delta,delta,k) } finally { k.release() }
            Core.bitwise_and(delta,gate,delta)
            Photo.inpaint(small,delta,healed,3.0,Photo.INPAINT_TELEA)
            Imgproc.GaussianBlur(delta,delta,Size(5.0,5.0),.9)
            delta.convertTo(blend,CvType.CV_32F,amount/255)
            Imgproc.resize(blend,mask,rgb.size())
            Core.multiply(mask,allowed,mask)
            Imgproc.resize(healed,source,rgb.size())
            ImageOps.blend(rgb,source,mask)
        } finally {
            listOf(small,luma,gate,baseline,delta,components,stats,centers,healed,blend,source,mask).forEach { it.release() }
        }
    }

    /** Sharpen coherent detail above the measured noise floor without adding chroma noise. */
    fun detail(rgb:Mat,area:Mat,amount:Double) {
        val floor=max(3f,NoiseModel.estimate(rgb)*2.4f)
        val gray=ImageOps.gray(rgb)
        val low=Mat()
        val bytes=ByteArray(rgb.cols()*3)
        val raw=ByteArray(rgb.cols())
        val soft=ByteArray(rgb.cols())
        val weight=FloatArray(rgb.cols())
        try {
            Imgproc.GaussianBlur(gray,low,Size(7.0,7.0),1.35)
            for(y in 0 until rgb.rows()) {
                rgb.get(y,0,bytes); gray.get(y,0,raw); low.get(y,0,soft); area.get(y,0,weight)
                for(x in raw.indices) {
                    val diff=(raw[x].toInt() and 255)-(soft[x].toInt() and 255)
                    if(abs(diff)<=floor || weight[x]<=0) continue
                    val delta=(sign(diff.toFloat())*(abs(diff)-floor)*weight[x]*amount).roundToInt().coerceIn(-9,9)
                    for(i in x*3..x*3+2) bytes[i]=((bytes[i].toInt() and 255)+delta).coerceIn(0,255).toByte()
                }
                rgb.put(y,0,bytes)
            }
        } finally { gray.release(); low.release() }
    }
}
