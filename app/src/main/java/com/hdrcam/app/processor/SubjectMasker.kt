package com.hdrcam.app.processor

import android.content.Context
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import org.opencv.core.*

object SubjectMasker {
    /** Combine local person segmentation with general subject segmentation when installed. */
    suspend fun mask(context: Context, rgb: Mat, feather: Int): Mat? {
        val small = ImageOps.scaledTo(rgb,640)
        val person = SceneModels.estimate(context,small,false)
        val general = try {
            val client = SubjectSegmentation.getClient(
                SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build())
            val bitmap = ImageOps.toBitmap(small)
            try {
                val buffer = client.process(InputImage.fromBitmap(bitmap,0)).await().foregroundConfidenceMask
                buffer?.let {
                    val pixels = FloatArray(bitmap.width*bitmap.height)
                    it.rewind()
                    it.get(pixels)
                    Mat(bitmap.height,bitmap.width,CvType.CV_32F).apply { put(0,0,pixels) }
                }
            } finally { client.close(); bitmap.recycle() }
        } catch (cancel: CancellationException) { throw cancel }
          catch (e:Exception) { Log.i("SubjectMasker","Using bundled segmentation", e); null }
        val mask = general ?: Mat.zeros(small.size(),CvType.CV_32F)
        if (person != null) {
            val scaled = ImageOps.resize(person,small.size())
            Core.max(mask,scaled,mask)
            scaled.release()
            person.release()
        }
        small.release()
        if (general == null && person == null) { mask.release(); return null }
        val medium = ImageOps.scaledTo(rgb,1152)
        val luma = ImageOps.gray(medium)
        val scaled = ImageOps.resize(mask,medium.size())
        val result = ImageOps.guidedFilter(luma,scaled,feather,1e-3)
        listOf(mask,medium,luma,scaled).forEach { it.release() }
        return result
    }
}
