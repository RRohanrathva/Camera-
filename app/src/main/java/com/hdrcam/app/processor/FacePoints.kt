package com.hdrcam.app.processor

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker

typealias Mesh = List<Pair<Double,Double>>

class FacePoints(context: Context) : AutoCloseable {
    private val model = FaceLandmarker.createFromOptions(context,
        FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
            .setNumFaces(4).setRunningMode(RunningMode.IMAGE).build())
    fun detect(bitmap: Bitmap):List<Mesh> {
        // MPImage owns the supplied bitmap. Keep the caller's preview valid.
        val frame=BitmapImageBuilder(bitmap.copy(Bitmap.Config.ARGB_8888,false)).build()
        return try {
            model.detect(frame).faceLandmarks().map { face ->
                face.map { it.x().toDouble() to it.y().toDouble() }
            }
        } finally { frame.close() }
    }
    override fun close() = model.close()
}
