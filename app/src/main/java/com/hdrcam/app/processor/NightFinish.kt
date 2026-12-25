package com.hdrcam.app.processor

import com.hdrcam.app.data.*
import org.opencv.core.*
import kotlin.math.*

/** Finish at full output resolution, limiting lift near the noise floor.
 * Noise and optional AI colour/detail share one pass, so Night + AI does not
 * apply two independent spatial smoothers or double the exposure adjustment. */
object NightFinish {
    fun apply(image:Mat,subject:Mat?,settings:CameraSettings) {
        val ai=settings.ai && settings.aiStrength>0
        val grain=NoiseModel.estimate(image)
        val base=if(ai) settings else settings.copy(aiProfile=AiProfile.BALANCED,
            texture=false,color=false,dehaze=false)
        val finish=base.copy(noise=true,smartLight=false,aiProtect=true)
        val clean=(46f+grain*4f).roundToInt().coerceIn(46,87)
        Finish.enhance(image,subject,if(ai) max(clean,settings.aiStrength) else clean,finish)
        if(settings.nightLift<=0) return
        val small=ImageOps.scaledTo(image,512)
        val gray=ImageOps.gray(small)
        small.release()
        val guide=Mat()
        gray.convertTo(guide,CvType.CV_32F,1.0/255)
        val light=ImageOps.guidedFilter(gray,guide,12,.007)
        guide.release()
        gray.release()
        val mean=Core.mean(light).`val`[0].toFloat()
        light.convertTo(light,CvType.CV_8U,255.0)
        val full=ImageOps.resize(light,image.size())
        light.release()
        val maxGain=settings.nightLift/100f*(1.32f-mean).coerceIn(.45f,1.25f)*
            (1f-(grain/60f).coerceAtMost(.25f))
        val w=image.cols()
        val level=ByteArray(w)
        val row=ByteArray(3*w)
        try {
            for(y in 0 until image.rows()) {
                image.get(y,0,row)
                full.get(y,0,level)
                for(x in 0 until w) {
                    val i=x*3
                    val r=row[i].toInt() and 255
                    val g=row[i+1].toInt() and 255
                    val b=row[i+2].toInt() and 255
                    val l=(54*r+183*g+19*b)/256f
                    val peak=maxOf(r,g,b)
                    if(l<=5f || peak>=232) continue
                    val surround=(level[x].toInt() and 255)/255f
                    val knee=((232-peak)/90f).coerceIn(0f,1f)
                    val toe=((l-5f)/23f).coerceIn(0f,1f)
                    val lift=maxGain*toe*knee*(1f-surround)*(1f-l/255f)*min(l*1.25f,64f)
                    val scale=1f+lift/l
                    for(c in i..i+2) {
                        row[c]=((row[c].toInt() and 255)*scale).roundToInt().coerceIn(0,255).toByte()
                    }
                }
                image.put(y,0,row)
            }
        } finally { full.release() }
    }
}
