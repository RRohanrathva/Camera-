package com.hdrcam.app.processor

import android.content.Context
import android.util.Log
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.*
import java.nio.channels.FileChannel
import kotlin.math.*

/** Keeps only the two small probability maps in memory. Depth is relative inverse depth. */
object SceneModels {
    private const val N = 256
    /** The viewfinder owns one reusable interpreter. A capture worker gets
     * its own instance, so preview and rendering never share tensor buffers. */
    class Session(context:Context,private val depth:Boolean):AutoCloseable {
        private val name=if(depth) "depth.tflite" else "selfie.tflite"
        private val model=context.assets.openFd(name).use { asset ->
            FileInputStream(asset.fileDescriptor).channel.use {
                it.map(FileChannel.MapMode.READ_ONLY,asset.startOffset,asset.declaredLength)
            }
        }
        private val engine=Interpreter(model,Interpreter.Options().setNumThreads(2))
        private val bytes=ByteArray(N*N*3)
        private val input=ByteBuffer.allocateDirect(bytes.size*4).order(ByteOrder.nativeOrder())
        private val output=ByteBuffer.allocateDirect(N*N*4).order(ByteOrder.nativeOrder())
        private val values=FloatArray(N*N)
        private val mean=floatArrayOf(.485f,.456f,.406f)
        private val deviation=floatArrayOf(.229f,.224f,.225f)
        fun infer(rgb:Mat):Mat {
            val small=ImageOps.resize(rgb,Size(N.toDouble(),N.toDouble()),Imgproc.INTER_AREA)
            small.get(0,0,bytes)
            small.release()
            input.rewind()
            for(i in bytes.indices) {
                val value=(bytes[i].toInt() and 255)/255f
                input.putFloat(if(depth) (value-mean[i%3])/deviation[i%3] else value)
            }
            input.rewind()
            output.rewind()
            engine.run(input,output)
            output.rewind()
            output.asFloatBuffer().get(values)
            return Mat(N,N,CvType.CV_32F).apply { put(0,0,values) }
        }
        override fun close() { engine.close() }
    }

    fun estimate(context: Context, rgb: Mat, depth: Boolean): Mat? = try {
        Session(context,depth).use { it.infer(rgb) }
    } catch (e: Exception) {
        Log.w("SceneModels","Inference unavailable",e)
        null
    }

    // Use the most distant decile of the subject as the boundary. Ambiguous areas stay protected.
    fun protection(subject: Mat?, depth: Mat?, lock: Boolean): Mat? {
        if (!lock) return null
        if (subject == null && depth == null) return Mat.ones(N,N,CvType.CV_32F)
        val count = N*N
        val soft = FloatArray(count)
        subject?.let {
            val small = ImageOps.resize(it,Size(256.0,256.0))
            small.get(0,0,soft)
            small.release()
        }
        val z = FloatArray(count)
        depth?.get(0,0,z)
        val sorted = z.sortedArray()
        val lo = sorted[count/20]
        val span = sorted[count*19/20]-lo
        val samples = FloatArray(count)
        var n = 0
        for (i in z.indices) if (soft[i] > .65f) samples[n++] = z[i]
        samples.sort(0,n)
        val boundary = if (n > 100) samples[n/10] - span * .06f else lo + span * .52f
        val hasDepth = depth != null && span > .001f
        // A valid empty segmentation is expected for a landscape. Failure of
        // both models still locks the frame, as does an unusable depth-only map.
        val uncertain = subject==null && !hasDepth
        for (i in z.indices) {
            val nearer = hasDepth && z[i] >= boundary
            soft[i] = if (soft[i] > .12f || nearer || uncertain || !soft[i].isFinite()) 1f else 0f
        }
        val guard = Mat(N,N,CvType.CV_32F).apply { put(0,0,soft) }
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE,Size(5.0,5.0))
        Imgproc.dilate(guard,guard,kernel)
        kernel.release()
        return guard
    }
}
