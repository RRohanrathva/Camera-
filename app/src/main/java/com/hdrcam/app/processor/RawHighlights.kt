package com.hdrcam.app.processor

import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import java.io.*
import java.nio.*
import kotlin.math.*

/** Use locally consistent linear RAW structure to supplement the short JPEG stack.
 * The JPEG supplies colour and global tone. Never write to the reference exposure.
 */
object RawHighlights {
    private fun read(file:File):Mat {
        DataInputStream(file.inputStream().buffered()).use { stream ->
            val width=stream.readInt()
            val height=stream.readInt()
            val rotation=stream.readInt()
            val white=stream.readInt()
            require(width in 1..8192 && height in 1..8192 && white in 1..65535)
            require(file.length()==16+2L*width*height)
            val m=Mat(height,width,CvType.CV_16U)
            val row=ByteBuffer.allocate(2*width).order(ByteOrder.LITTLE_ENDIAN)
            val pixels=ShortArray(width)
            for(y in 0 until height) {
                stream.readFully(row.array())
                row.asShortBuffer().get(pixels)
                m.put(y,0,pixels)
            }
            when(rotation) {
                90 -> Core.rotate(m,m,Core.ROTATE_90_CLOCKWISE)
                270 -> Core.rotate(m,m,Core.ROTATE_90_COUNTERCLOCKWISE)
                180 -> Core.rotate(m,m,Core.ROTATE_180)
            }
            val linear=Mat()
            m.convertTo(linear,CvType.CV_32F,1.0/white)
            m.release()
            return linear
        }
    }

    fun apply(jpeg:Mat, frames:List<File>):Boolean {
        val guides=frames.mapNotNull { f ->
            val stamp=File(f.parentFile,f.nameWithoutExtension+".stamp")
            if(!stamp.exists()) null else stamp.readText().toLongOrNull()?.let {
                File(f.parentFile,"$it.green").takeIf(File::exists)
            }
        }
        if(guides.isEmpty()) return false
        // At most a few 1.4MP float maps are retained.
        val small=ImageOps.scaledTo(jpeg,1440)
        val g=ImageOps.gray(small)
        small.release()
        val average=Mat.zeros(g.size(),CvType.CV_32F)
        val weights=Mat.zeros(g.size(),CvType.CV_32F)
        try {
            var n=0
            for(file in guides) {
                val raw=read(file)
                try { if(accumulate(g,raw,average,weights)) n++ }
                finally { raw.release() }
            }
            if(n==0) return false
            val valid=Mat()
            Imgproc.threshold(weights,valid,.5,1.0,Imgproc.THRESH_BINARY)
            val kernel=Imgproc.getStructuringElement(Imgproc.MORPH_RECT,Size(11.0,11.0))
            Imgproc.erode(valid,valid,kernel)
            kernel.release()
            Core.max(weights,Scalar(1.0),weights)
            Core.divide(average,weights,average)
            // Convert to display-like brightness and transfer only small local details.
            Core.sqrt(average,average)
            val blur=Mat()
            Imgproc.GaussianBlur(average,blur,Size(9.0,9.0),2.0)
            Core.subtract(average,blur,average)
            blur.release()
            Core.multiply(average,valid,average)
            valid.release()
            Core.multiply(average,Scalar(86.0),average)
            Core.max(average,Scalar(-10.0),average)
            Core.min(average,Scalar(10.0),average)
            val fine=ImageOps.resize(average,jpeg.size())
            val change=FloatArray(jpeg.cols())
            val row=ByteArray(3*jpeg.cols())
            for(y in 0 until jpeg.rows()) {
                fine.get(y,0,change)
                jpeg.get(y,0,row)
                for(x in change.indices) {
                    val v=change[x].roundToInt()
                    if(v!=0) for(c in 3*x..3*x+2) row[c]=((row[c].toInt() and 255)+v).coerceIn(0,255).toByte()
                }
                jpeg.put(y,0,row)
            }
            fine.release()
            return true
        } finally { g.release(); average.release(); weights.release() }
    }

    fun accumulate(g:Mat, raw:Mat, sum:Mat, count:Mat):Boolean {
        if(abs(raw.cols().toDouble()/raw.rows()-g.cols().toDouble()/g.rows())>.045) return false
        val scaled=ImageOps.resize(raw,g.size(),Imgproc.INTER_AREA)
        val test=Mat()
        val warp=Mat.eye(2,3,CvType.CV_32F)
        val moved=Mat()
        val ref=Mat()
        val weights=Mat()
        try {
            Core.sqrt(scaled,test)
            g.convertTo(ref,CvType.CV_32F,1.0/255)
            val score=org.opencv.video.Video.findTransformECC(ref,test,warp,
                org.opencv.video.Video.MOTION_EUCLIDEAN,TermCriteria(TermCriteria.COUNT+TermCriteria.EPS,24,1e-4))
            if(score<.78 || !score.isFinite() || abs(warp[0,1][0])>.05 ||
                abs(warp[0,2][0])>g.cols()*.05 || abs(warp[1,2][0])>g.rows()*.05) return false
            Imgproc.warpAffine(scaled,moved,warp,g.size(),Imgproc.INTER_LINEAR+Imgproc.WARP_INVERSE_MAP,
                Core.BORDER_REPLICATE)
            // Reject local movement using contrast-normalized luminance.
            Core.sqrt(moved,test)
            Core.normalize(test,test,0.0,1.0,Core.NORM_MINMAX)
            Core.normalize(ref,ref,0.0,1.0,Core.NORM_MINMAX)
            Core.absdiff(test,ref,weights)
            Imgproc.threshold(weights,weights,.18,1.0,Imgproc.THRESH_BINARY_INV)
            Core.multiply(moved,weights,moved)
            Core.add(sum,moved,sum)
            Core.add(count,weights,count)
            return true
        } catch(e:CvException) { return false }
        finally { listOf(scaled,test,warp,moved,ref,weights).forEach { it.release() } }
    }
}
