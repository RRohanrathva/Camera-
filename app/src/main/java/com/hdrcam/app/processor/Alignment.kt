package com.hdrcam.app.processor

import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import org.opencv.photo.Photo
import org.opencv.video.Video
import kotlin.math.*

object Alignment {
    /** ECC at reduced resolution followed by a single resampling of the source.
     * Fallback is median-threshold translation. A poor match is never forced. */
    fun align(base: Mat, moving: Mat): Mat? {
        if (moving.size()!=base.size()) return null
        val a = ImageOps.scaledTo(base,880)
        val b = ImageOps.resize(moving,a.size(),Imgproc.INTER_AREA)
        val g0 = ImageOps.gray(a)
        val g1 = ImageOps.gray(b)
        val warp = Mat.eye(2,3,CvType.CV_32F)
        val scale = base.cols().toDouble()/a.cols()
        a.release(); b.release()
        try {
            val ok = try {
                val score = Video.findTransformECC(g0,g1,warp,Video.MOTION_EUCLIDEAN,
                    TermCriteria(TermCriteria.COUNT + TermCriteria.EPS,55,1e-5))
                score > .55 && abs(warp.get(0,1)[0]) < .115
            } catch (_: CvException) { false }
            if (!ok) {
                val shift = Photo.createAlignMTB().calculateShift(g0,g1)
                warp.put(0,0,floatArrayOf(1f,0f,-shift.x.toFloat(),0f,1f,-shift.y.toFloat()))
            }
            for (r in 0..1) {
                val displacement = warp.get(r,2)[0]*scale
                if (!displacement.isFinite() || abs(displacement) > min(base.cols(),base.rows())*.09) return null
                warp.put(r,2,floatArrayOf(displacement.toFloat()))
            }
            return Mat().also {
                Imgproc.warpAffine(moving,it,warp,base.size(),
                    Imgproc.INTER_LINEAR + Imgproc.WARP_INVERSE_MAP,Core.BORDER_CONSTANT)
            }
        } catch (_:CvException) {
            // One failed optional exposure must not discard the other aligned frames.
            return null
        } finally { g0.release(); g1.release(); warp.release() }
    }
}
