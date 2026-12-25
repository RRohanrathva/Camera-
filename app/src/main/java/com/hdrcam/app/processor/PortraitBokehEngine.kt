package com.hdrcam.app.processor

import com.hdrcam.app.data.BlurStyle
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.*

object PortraitBokehEngine {
    fun apply(img: Mat, subject: Mat, style: BlurStyle, aperture: Float) {
        val strength = ((8f - aperture) / (8f - 1.4f)).coerceIn(0f, 1f)
        if (strength <= 0.01f) return
        val small = ImageOps.scaledTo(img, 1000)
        val radius = (2 + strength * 20).roundToInt()

        val color = Mat().also { small.convertTo(it, CvType.CV_32FC3, 1.0 / 255) }
        // Boost highlights so they become visible bokeh balls.
        val luma = Mat().also { ImageOps.gray(small).convertTo(it, CvType.CV_32F, 1.0 / 255) }
        val boost = Mat()
        Core.pow(luma, 12.0, boost)
        Core.multiply(boost, Scalar(3.0), boost)
        Core.add(boost, Scalar(1.0), boost)
        Core.multiply(color, merge3(boost), color)

        // Premultiply by background weight so the subject does not bleed into the blur.
        val weight = Mat()
        Core.subtract(Mat.ones(small.size(), CvType.CV_32FC1),
            ImageOps.resize(subject, small.size()), weight)
        Core.max(weight, Scalar(0.001), weight)
        Core.multiply(color, merge3(weight), color)

        val blurred = if (style == BlurStyle.CAT_EYE) catEye(color, weight, radius)
        else normalized(color, weight, kernel(style, radius, 0.0, 0.0))

        val full = Mat()
        ImageOps.resize(blurred, img.size()).convertTo(full, CvType.CV_8UC3, 255.0)
        val alpha = Mat()
        Core.subtract(Mat.ones(subject.size(), CvType.CV_32FC1), subject, alpha)
        ImageOps.blend(img, full, alpha)
    }

    private fun merge3(m: Mat) = Mat().also { Core.merge(listOf(m, m, m), it) }

    private fun normalized(color: Mat, weight: Mat, k: Mat): Mat {
        val c = Mat().also { Imgproc.filter2D(color, it, -1, k) }
        val w = Mat().also { Imgproc.filter2D(weight, it, -1, k) }
        Core.max(w, Scalar(0.001), w)
        Core.divide(c, merge3(w), c)
        return c
    }

    /** Disk, hexagon, or (for cat eye) the overlap of two shifted disks. */
    private fun kernel(style: BlurStyle, r: Int, dx: Double, dy: Double): Mat {
        val size = 2 * r + 1
        val values = FloatArray(size * size)
        for (y in -r..r) for (x in -r..r) {
            val inside = when (style) {
                BlurStyle.HEXAGON -> abs(y) <= r * 0.866 && abs(x) * 0.866 + abs(y) * 0.5 <= r * 0.866
                BlurStyle.CIRCULAR -> hypot(x.toDouble(), y.toDouble()) <= r + 0.3
                BlurStyle.CAT_EYE -> hypot(x.toDouble(), y.toDouble()) <= r + 0.3 &&
                        hypot(x - dx * r, y - dy * r) <= r + 0.3
            }
            if (inside) values[(y + r) * size + x + r] = 1f
        }
        val sum = values.sum().coerceAtLeast(1f)
        for (i in values.indices) values[i] /= sum
        return Mat(size, size, CvType.CV_32FC1).apply { put(0, 0, values) }
    }

    /** 3x3 zones with different kernel shapes, mixed with smooth bilinear weights. */
    private fun catEye(color: Mat, weight: Mat, r: Int): Mat {
        val w = color.cols()
        val h = color.rows()
        val out = Mat.zeros(color.size(), color.type())
        fun hat(t: Float, i: Int) = (1f - abs(t * 2f - i)).coerceAtLeast(0f)
        for (gy in 0..2) for (gx in 0..2) {
            val part = normalized(color, weight,
                kernel(BlurStyle.CAT_EYE, r, (1 - gx) * 0.7, (1 - gy) * 0.7))
            val row = FloatArray(w) { hat(it / (w - 1f), gx) }
            val map = Mat(h, w, CvType.CV_32FC1)
            val line = FloatArray(w)
            for (y in 0 until h) {
                val wy = hat(y / (h - 1f), gy)
                for (x in 0 until w) line[x] = row[x] * wy
                map.put(y, 0, line)
            }
            Core.multiply(part, merge3(map), part)
            Core.add(out, part, out)
            part.release(); map.release()
        }
        return out
    }
}
