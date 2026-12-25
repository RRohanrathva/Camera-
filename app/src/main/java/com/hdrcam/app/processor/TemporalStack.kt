package com.hdrcam.app.processor

import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.*

/** Merge one aligned equal-EV frame at a time. The immutable reference,
 * separate per-pixel counts and soft motion veto prevent ghost trails. */
class TemporalStack(private val anchor:Mat,private val strict:Boolean=true) {
    val output=anchor.clone()
    private val count=ByteArray(anchor.rows()*anchor.cols()) { 1 }

    fun add(next:Mat) {
        require(next.size()==anchor.size())
        val w=anchor.cols()
        val a=ByteArray(3*w)
        val b=ByteArray(3*w)
        val dst=ByteArray(3*w)
        val reject=ByteArray(w)
        // Use local averages to distinguish real movement from random grain.
        fun smooth(m:Mat):Mat {
            val small=ImageOps.scaledTo(m,960)
            val l=ImageOps.gray(small)
            small.release()
            Imgproc.GaussianBlur(l,l,Size(5.0,5.0),1.2)
            return l
        }
        val stat=smooth(anchor)
        val other=smooth(next)
        Core.absdiff(stat,other,stat)
        other.release()
        val kernel=Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE,Size(5.0,5.0))
        Imgproc.dilate(stat,stat,kernel)
        kernel.release()
        val change=ImageOps.resize(stat,next.size())
        stat.release()
        try {
            for(y in 0 until anchor.rows()) {
                anchor.get(y,0,a)
                next.get(y,0,b)
                output.get(y,0,dst)
                change.get(y,0,reject)
                for(x in 0 until w) {
                    val movement=reject[x].toInt() and 255
                    if(movement>=if(strict) 13 else 24) continue
                    val i=x*3
                    val d0=(b[i].toInt() and 255)-(a[i].toInt() and 255)
                    val d1=(b[i+1].toInt() and 255)-(a[i+1].toInt() and 255)
                    val d2=(b[i+2].toInt() and 255)-(a[i+2].toInt() and 255)
                    val d=abs((d0+2*d1+d2)/4)
                    if(d>if(strict) 33 else 48) continue
                    if(maxOf(abs(d0),abs(d1),abs(d2))>59) continue
                    if(b[i].toInt()==0 && b[i+1].toInt()==0 && b[i+2].toInt()==0) continue
                    val n=++count[y*w+x]
                    val alpha=(1f-movement/(if(strict) 14f else 26f))/n
                    for(j in i..i+2) {
                        val v=dst[j].toInt() and 255
                        dst[j]=(v+((b[j].toInt() and 255)-v)*alpha).roundToInt().toByte()
                    }
                }
                output.put(y,0,dst)
            }
        } finally { change.release() }
    }
    companion object {
        fun sharpness(image:Mat):Double {
            val gray=ImageOps.gray(image)
            val lap=Mat()
            Imgproc.GaussianBlur(gray,gray,Size(3.0,3.0),.75)
            Imgproc.Laplacian(gray,lap,CvType.CV_32F)
            val score=Core.norm(lap,Core.NORM_L2SQR)/lap.total()
            lap.release()
            gray.release()
            return score
        }
    }
}
