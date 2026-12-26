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

    /** Keep the higher-resolution subject probabilities. Inverse depth may
     * supplement them, but noisy depth alone must not paint a hard sky edge. */
    fun protection(subject:Mat?,depth:Mat?,lock:Boolean):Mat? {
        if(!lock) return null
        val guard=subject?.clone() ?: Mat.zeros(N,N,CvType.CV_32F)
        val count=guard.total().toInt()
        val alpha=FloatArray(count)
        guard.get(0,0,alpha)
        var reliable=false
        if(depth!=null) {
            val d=FloatArray(depth.total().toInt())
            depth.get(0,0,d)
            if(d.all(Float::isFinite)) {
                val sorted=d.sortedArray()
                val lo=sorted[sorted.size/20]
                val span=sorted[sorted.size*19/20]-lo
                if(span>.001f) {
                    reliable=true
                    val map=ImageOps.resize(depth,guard.size())
                    val z=FloatArray(count)
                    map.get(0,0,z); map.release()
                    val samples=ArrayList<Float>()
                    for(i in alpha.indices step 13) if(alpha[i]>.65f) samples.add(z[i])
                    samples.sort()
                    val plane=if(samples.size>16) samples[samples.size/10] else lo+span*.62f
                    for(i in z.indices) {
                        val t=((z[i]-plane)/span/.23f+.55f).coerceIn(0f,1f)
                        val support=if(subject==null) 1f else (.19f+alpha[i]*1.4f).coerceAtMost(1f)
                        alpha[i]=max(alpha[i],t*t*(3-2*t)*support)
                    }
                }
            }
        }
        for(i in alpha.indices) {
            if((subject==null && !reliable) || !alpha[i].isFinite()) alpha[i]=1f
        }
        guard.put(0,0,alpha)
        return guard
    }
}
