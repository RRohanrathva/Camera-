package com.hdrcam.app.processor

import android.content.Context
import android.util.Log
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.exp
import kotlin.math.max

/** Small soft masks shared between final portrait and beauty. Do not run the
 * heavier model on every finder frame. Model labels and normalization are from
 * the bundled selfie_multiclass_256x256 metadata. */
class PortraitParts(val subject:Mat,val hair:Mat,val skin:Mat):AutoCloseable {
    override fun close() { subject.release(); hair.release(); skin.release() }

    /** Map normalized coordinates of an upright photo crop into the model grid. */
    fun patch(map:Mat,rect:Rect,img:Mat):Mat {
        val transform=Mat(2,3,CvType.CV_32F)
        val x=map.cols().toFloat()/img.cols()
        val y=map.rows().toFloat()/img.rows()
        transform.put(0,0,floatArrayOf(x,0f,(rect.x+.5f)*x-.5f,0f,y,(rect.y+.5f)*y-.5f))
        return try {
            Mat().also { Imgproc.warpAffine(map,it,transform,rect.size(),
                Imgproc.INTER_LINEAR or Imgproc.WARP_INVERSE_MAP,Core.BORDER_REPLICATE) }
        } finally { transform.release() }
    }

    companion object {
        private const val SIDE=256
        private const val COUNT=SIDE*SIDE
        fun detect(context:Context,rgb:Mat):PortraitParts? = try {
            val model=context.assets.openFd("portrait.tflite").use { asset ->
                FileInputStream(asset.fileDescriptor).channel.use {
                    it.map(FileChannel.MapMode.READ_ONLY,asset.startOffset,asset.declaredLength)
                }
            }
            val bytes=ByteArray(COUNT*3)
            val resized=ImageOps.resize(rgb,Size(256.0,256.0),Imgproc.INTER_AREA)
            try { resized.get(0,0,bytes) } finally { resized.release() }
            val input=ByteBuffer.allocateDirect(bytes.size*4).order(ByteOrder.nativeOrder())
            for(v in bytes) input.putFloat((v.toInt() and 255)/127.5f-1f)
            input.rewind()
            val output=ByteBuffer.allocateDirect(COUNT*6*4).order(ByteOrder.nativeOrder())
            Interpreter(model,Interpreter.Options().setNumThreads(2)).use { it.run(input,output) }
            output.rewind()
            val logits=FloatArray(COUNT*6)
            output.asFloatBuffer().get(logits)
            decode(logits)
        } catch(e:Exception) {
            Log.w("Portrait","Using local contour masks",e)
            null
        } catch(e:LinkageError) { null }

        fun decode(logits:FloatArray):PortraitParts {
            require(logits.size==COUNT*6)
            val all=FloatArray(COUNT)
            val hair=FloatArray(COUNT)
            val face=FloatArray(COUNT)
            for(i in all.indices) {
                val j=i*6
                var peak=logits[j]
                for(c in 1..5) peak=max(peak,logits[j+c])
                var sum=0f
                for(c in 0..5) {
                    logits[j+c]=exp(logits[j+c]-peak)
                    sum+=logits[j+c]
                }
                require(sum.isFinite() && sum>0f)
                hair[i]=logits[j+1]/sum
                face[i]=logits[j+3]/sum
                all[i]=((1f-logits[j]/sum-.11f)/.83f).coerceIn(0f,1f)
            }
            fun map(values:FloatArray)=Mat(SIDE,SIDE,CvType.CV_32F).apply { put(0,0,values) }
            return PortraitParts(map(all),map(hair),map(face))
        }
    }
}
