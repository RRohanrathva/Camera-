package com.hdrcam.app.processor

import com.hdrcam.app.data.*
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.*

object Finish {
    fun filter(image: Mat, look: Look, amount: Int) {
        if (look == Look.ORIGINAL || amount<=0) return
        val m = look.matrix(amount)
        val rgb = Mat(3,4,CvType.CV_32F)
        for (i in 0..2) rgb.put(i,0,floatArrayOf(m[5*i],m[5*i+1],m[5*i+2],m[5*i+4]))
        Core.transform(image,image,rgb)
        rgb.release()
    }

    /** Subject-aware local tone mapping. Filter detail separately from the lighting layer. */
    @JvmOverloads fun enhance(image: Mat, mask: Mat?, strength: Int, s:CameraSettings=CameraSettings()) {
        if (strength <= 0) return
        val amount = (strength/100f*s.aiProfile.gain).coerceAtMost(1f)
        val grain=if(s.noise) NoiseModel.estimate(image) else 0f
        val noiseLevel=(grain/8f).coerceIn(0f,1f)
        val small = ImageOps.scaledTo(image,640)
        val mean = Core.mean(small).`val`
        val avg = (mean[0]+mean[1]+mean[2])/3
        val wb = FloatArray(3) { ((avg - mean[it])*.24).coerceIn(-7.0,7.0).toFloat() }
        val light = ImageOps.gray(small)
        val shadowBoost = (1.25f - avg.toFloat()/275f).coerceIn(.55f,1.2f)
        // Preserve the light boundary between a dark face and a bright window.
        val luminance=Mat()
        light.convertTo(luminance,CvType.CV_32F,1.0/255)
        val lighting=ImageOps.guidedFilter(light,luminance,18,.013)
        lighting.convertTo(lighting,CvType.CV_8U,255.0)
        val local = ImageOps.resize(lighting,image.size())
        small.release(); light.release(); luminance.release(); lighting.release()
        val person = mask?.takeIf { s.aiProtect }?.let {
            val m = Mat()
            it.convertTo(m,CvType.CV_8U,255.0)
            ImageOps.resize(m,image.size()).also { m.release() }
        }
        val w = image.cols()
        val line = ByteArray(w*3)
        val avgLine = ByteArray(w)
        val skin = ByteArray(w)
        val smooth = ByteArray(3*w)
        val detailMap=ByteArray(w)
        // Low-resolution chroma reference. Reject samples that cross a strong colour or light edge.
        val colour=if(s.noise) {
            val width=max(1,w/4)
            val height=max(1,(image.rows()+3)/4)
            ImageOps.resize(image,Size(width.toDouble(),height.toDouble()),Imgproc.INTER_AREA).also {
                Imgproc.GaussianBlur(it,it,Size(3.0,3.0),.85)
            }
        } else null
        val coarse=ByteArray(w*3)
        val strengthNoise=((if(s.cleanBeauty) max(.80f,amount) else amount)*(1.12f+.45f*noiseLevel)).coerceAtMost(1f)
        // Texture guide at a lower frequency than the grain. Separate luminance
        // and chroma suppression so a flat shadow never gets the hair treatment.
        val guide=ImageOps.scaledTo(image,1080)
        val gray=ImageOps.gray(guide)
        guide.release()
        val blurred=Mat()
        Imgproc.GaussianBlur(gray,blurred,Size(7.0,7.0),1.8)
        Core.absdiff(gray,blurred,gray)
        Imgproc.blur(gray,gray,Size(3.0,3.0))
        val edges=ImageOps.resize(gray,image.size())
        gray.release()
        blurred.release()
        var start = 0
        var overlap:Mat?=null
        while (start<image.rows()) {
            val stop = min(start+192,image.rows())
            val top = max(0,start-3)
            val src=image.rowRange(top,min(stop+3,image.rows()))
            val roi=src.clone()
            src.release()
            // The previous strip has already been edited. Supply its original three
            // rows so the bilateral filter never sees an artificial horizontal edge.
            overlap?.let {
                val first=roi.rowRange(0,it.rows())
                it.copyTo(first)
                first.release()
                it.release()
            }
            overlap=if(stop<image.rows()) {
                val tail=image.rowRange(stop-3,stop)
                tail.clone().also { tail.release() }
            } else null
            val colourRows=colour?.let {
                val first=start/4
                val last=if(stop==image.rows()) it.rows() else stop/4
                val piece=it.rowRange(first.coerceAtMost(it.rows()-1),last)
                ImageOps.resize(piece, Size(w.toDouble(), (stop-start).toDouble())).also { piece.release() }
            }
            val denoise = Mat()
            Imgproc.bilateralFilter(roi,denoise,if(grain>=4) 7 else 5,32.0+noiseLevel*32,2.4)
            for (row in start until stop) {
                image.get(row,0,line)
                denoise.get(row-top,0,smooth)
                local.get(row,0,avgLine)
                person?.get(row,0,skin)
                edges.get(row,0,detailMap)
                colourRows?.get(row-start,0,coarse)
                for (x in 0 until w) {
                    val i = x*3
                    val l = (avgLine[x].toInt() and 255)/255f
                    val protect = (skin[x].toInt() and 255)/255f
                    val r = (line[i].toInt() and 255).toFloat()
                    val g = (line[i+1].toInt() and 255).toFloat()
                    val b = (line[i+2].toInt() and 255).toFloat()
                    val y = .2126f*r+.7152f*g+.0722f*b
                    val sky = b>r+12 && b>=g && row<image.rows()*.72
                    val leaf = g>r*1.08f && g>b*1.08f
                    val change = amount*(1f-.74f*protect)
                    val low = (1-l)*(1-l)
                    val edge=(((detailMap[x].toInt() and 255)-grain*.33f)/10f).coerceIn(0f,1f)
                    val cleanY=(54*(smooth[i].toInt() and 255)+183*(smooth[i+1].toInt() and 255)+
                        19*(smooth[i+2].toInt() and 255))/256f
                    val fine=y-cleanY
                    val lift=if(s.smartLight) shadowBoost*low*(cleanY*.35f).coerceAtMost(28f)*
                        (cleanY/32f).coerceAtMost(1f)*(1f-.23f*noiseLevel) else 0f
                    val rolloff=if(s.smartLight) ((y-196f)/59f).coerceIn(0f,1f)*l*13f else 0f
                    val contrast=if(s.dehaze) ((cleanY-l*255)*.08f).coerceIn(-7f,7f)*l else 0f
                    val sharpen=if(s.texture && abs(fine)>grain*1.6f)
                        (fine*edge*.28f*(1-low)).coerceIn(-5f,5f) else 0f
                    val lumaNoise=if(s.noise) (.32f+low*.42f+.42f*noiseLevel).coerceAtMost(.98f)*(1f-edge*.88f) else 0f
                    val colorNoise=if(s.noise) (.61f+low*.27f+noiseLevel*.2f).coerceAtMost(.99f)*(1f-edge*.62f) else 0f
                    val j=i
                    val coarseY=((coarse[j].toInt() and 255)+2*(coarse[j+1].toInt() and 255)+
                        (coarse[j+2].toInt() and 255))/4f
                    val blend=(1f-abs(cleanY-coarseY)/20f).coerceIn(0f,1f)*(1f-edge)*(.42f+.33f*noiseLevel)
                    for (c in 0 until 3) {
                        val original=(line[i+c].toInt() and 255).toFloat()
                        val fineColour=original-(smooth[i+c].toInt() and 255)-fine
                        val wideColour=original-y-((coarse[j+c].toInt() and 255)-coarseY)
                        val residual=fineColour+blend*(wideColour-fineColour)*(1f-abs(wideColour)/40f).coerceIn(0f,1f)
                        val chroma=if(s.color) (original-y)*(if(sky) .065f else if(leaf) .045f else .022f)+
                            wb[c]*(y/96f).coerceAtMost(1f) else 0f
                        val tone=lift-rolloff+contrast+chroma+sharpen
                        val noise=(fine*lumaNoise*(1f-(if(s.cleanBeauty) .08f else .40f)*protect)+residual*colorNoise*(1f-.16f*protect))*strengthNoise
                        line[i+c]=(original+change*tone-noise).roundToInt().coerceIn(0,255).toByte()
                    }
                }
                image.put(row,0,line)
            }
            denoise.release(); roi.release(); colourRows?.release()
            start=stop
        }
        local.release()
        edges.release()
        person?.release()
        colour?.release()
    }

    fun crop(image: Mat, ratio: Float): Mat {
        val w = image.cols()
        val h = image.rows()
        val target = if (w>h) 1f/ratio else ratio
        val c = Crop.center(w.toFloat()/h,target)
        val width = (w*c.width).roundToInt().coerceIn(1,w)
        val height = (h*c.height).roundToInt().coerceIn(1,h)
        return image.submat(Rect((w-width)/2,(h-height)/2,width,height))
    }
}
