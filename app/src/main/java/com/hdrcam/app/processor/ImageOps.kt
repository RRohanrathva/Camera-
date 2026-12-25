package com.hdrcam.app.processor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import java.io.File

/** Small OpenCV helpers. Images are CV_8UC3 RGB; masks are CV_32FC1 in 0..1. */
object ImageOps {
    fun load(file: File, maxSide: Int): Mat {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        var bmp = checkNotNull(BitmapFactory.decodeFile(file.path,
            BitmapFactory.Options().apply { inSampleSize = sample })) { "Decode failed" }
        val rotation = ExifInterface(file.path).rotationDegrees
        val scale = minOf(1f, maxSide.toFloat() / maxOf(bmp.width, bmp.height))
        if (rotation != 0 || scale < 1f) {
            val m = Matrix().apply { postScale(scale, scale); postRotate(rotation.toFloat()) }
            val prior=bmp
            bmp = Bitmap.createBitmap(prior, 0, 0, prior.width, prior.height, m, true)
            if(prior!==bmp) prior.recycle()
        }
        val rgba = Mat()
        Utils.bitmapToMat(bmp, rgba)
        bmp.recycle()
        val rgb = Mat()
        Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
        rgba.release()
        return rgb
    }

    fun toBitmap(rgb: Mat): Bitmap {
        val bmp = Bitmap.createBitmap(rgb.cols(), rgb.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(rgb, bmp)
        return bmp
    }

    fun resize(src: Mat, size: Size, interpolation: Int = Imgproc.INTER_LINEAR): Mat =
        Mat().also { Imgproc.resize(src, it, size, 0.0, 0.0, interpolation) }

    fun scaledTo(src: Mat, maxSide: Int): Mat {
        val s = minOf(1.0, maxSide.toDouble() / maxOf(src.cols(), src.rows()))
        return resize(src, Size(src.cols() * s, src.rows() * s), Imgproc.INTER_AREA)
    }

    fun gray(rgb: Mat): Mat = Mat().also { Imgproc.cvtColor(rgb, it, Imgproc.COLOR_RGB2GRAY) }

    /** Gray guided filter built from box filters (ximgproc is not in the Maven OpenCV build). */
    fun guidedFilter(guide8u: Mat, mask: Mat, radius: Int, eps: Double): Mat {
        val g = Mat()
        guide8u.convertTo(g, CvType.CV_32F, 1.0 / 255)
        val k = Size(2.0 * radius + 1, 2.0 * radius + 1)
        fun box(m: Mat) = Mat().also { Imgproc.boxFilter(m, it, -1, k) }
        fun mul(a: Mat, b: Mat) = Mat().also { Core.multiply(a, b, it) }
        val meanI = box(g)
        val meanP = box(mask)
        fun covariance(u:Mat,v:Mat,left:Mat,right:Mat):Mat {
            val uv=mul(u,v)
            val mean=box(uv)
            uv.release()
            val product=mul(left,right)
            Core.subtract(mean,product,mean)
            product.release()
            return mean
        }
        val cov=covariance(g,mask,meanI,meanP)
        val variance=covariance(g,g,meanI,meanI)
        Core.add(variance,Scalar(eps),variance)
        val a=Mat().also { Core.divide(cov,variance,it) }
        val b=mul(a,meanI)
        Core.subtract(meanP,b,b)
        val meanA=box(a)
        val meanB=box(b)
        val q=mul(meanA,g)
        Core.add(q,meanB,q)
        meanA.release()
        meanB.release()
        Core.min(q, Scalar(1.0), q)
        Core.max(q, Scalar(0.0), q)
        listOf(g, meanI, meanP, cov, variance, a, b).forEach { it.release() }
        return q
    }

    /** result = base * (1 - alpha) + top * alpha, done in strips to limit memory. Writes into base. */
    fun blend(base: Mat, top: Mat, alpha: Mat) {
        var y = 0
        while (y < base.rows()) {
            val end = minOf(y + 384, base.rows())
            val roi = base.submat(y, end, 0, base.cols())
            val b = Mat().also { roi.convertTo(it, CvType.CV_32FC3) }
            val upper=top.submat(y,end,0,top.cols())
            val t=Mat().also { upper.convertTo(it,CvType.CV_32FC3) }
            val a3 = Mat()
            val a = alpha.submat(y, end, 0, alpha.cols())
            Core.merge(listOf(a, a, a), a3)
            Core.subtract(t, b, t)
            Core.multiply(t, a3, t)
            Core.add(b, t, b)
            b.convertTo(roi, CvType.CV_8UC3)
            listOf(roi,upper,a,b,t,a3).forEach { it.release() }
            y = end
        }
    }
}
