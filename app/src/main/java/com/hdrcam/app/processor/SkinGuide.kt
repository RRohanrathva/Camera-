package com.hdrcam.app.processor

import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.*

/** Learn a separate chroma reference from each face's cheek patches.
 * Input mask already excludes the eyes, brows, lips and background. */
object SkinGuide {
    fun refine(rgb:Mat,mask:Mat,cheeks:List<Point>,textureKeep:Int):Int {
        val colours=Mat()
        Imgproc.cvtColor(rgb,colours,Imgproc.COLOR_RGB2YCrCb)
        val w=rgb.cols()
        val h=rgb.rows()
        val radius=max(2,w/30)
        val hist=Array(3) { IntArray(256) }
        val row=ByteArray(3*w)
        val m=ByteArray(w)
        var count=0
        for (point in cheeks) {
            val x0=point.x.roundToInt()
            val y0=point.y.roundToInt()
            for(y in max(0,y0-radius)..min(h-1,y0+radius)) {
                mask.get(y,0,m)
                colours.get(y,0,row)
                for(x in max(0,x0-radius)..min(w-1,x0+radius)) {
                    if(m[x].toInt()==0 || (row[3*x].toInt() and 255) !in 18..241) continue
                    for(c in 0..2) hist[c][row[x*3+c].toInt() and 255]++
                    count++
                }
            }
        }
        fun median(channel:Int):Int {
            var total=0
            for(i in 0..255) {
                total+=hist[channel][i]
                if(2*total>=count) return i
            }
            return 128
        }
        val valid=count>=12
        val mid=if(valid) median(0) else 128
        val cr=median(1)
        val cb=median(2)
        val gray=ImageOps.gray(rgb)
        val smooth=Mat()
        Imgproc.GaussianBlur(gray,smooth,Size(5.0,5.0),1.15)
        gray.release()
        val low=ByteArray(w)
        for(y in 0 until h) {
            mask.get(y,0,m)
            colours.get(y,0,row)
            smooth.get(y,0,low)
            for(x in 0 until w) {
                if(m[x].toInt()==0) continue
                val luma=row[3*x].toInt() and 255
                val dr=(row[3*x+1].toInt() and 255)-cr
                val db=(row[3*x+2].toInt() and 255)-cb
                val distance=dr*dr+db*db
                val match=if(valid) ((1050-distance)/850f).coerceIn(0f,1f) else .52f
                val darkness=if(valid) ((luma-mid*.26f)/(mid*.33f)).coerceIn(0f,1f) else 1f
                val detail=abs(luma-(low[x].toInt() and 255))
                // Texture controls how much fine detail survives. A grainy patch must
                // never cancel all other skin controls, including lighting.
                val retain=1f-(textureKeep*.004f)*((detail-3)/20f).coerceIn(0f,1f)
                m[x]=(255f*match*darkness*retain).roundToInt().coerceIn(0,255).toByte()
            }
            mask.put(y,0,m)
        }
        smooth.release()
        colours.release()
        return mid
    }

    /** A soft knee only above the face's own diffuse level. */
    fun reduceShine(face:Mat,mask:Mat,mid:Int,strength:Double) {
        val start=(mid+32).coerceIn(130,222)
        val line=ByteArray(face.cols()*3)
        val skin=ByteArray(face.cols())
        for(y in 0 until face.rows()) {
            face.get(y,0,line)
            mask.get(y,0,skin)
            for(x in skin.indices) {
                val i=3*x
                val light=((line[i].toInt() and 255)+2*(line[i+1].toInt() and 255)+(line[i+2].toInt() and 255))/4
                if(light<=start || skin[x].toInt()==0) continue
                val delta=light-start
                val drop=(min(38.0,delta*.62)*strength*(skin[x].toInt() and 255)/255).roundToInt()
                for(j in i..i+2) line[j]=((line[j].toInt() and 255)-drop).coerceAtLeast(0).toByte()
            }
            face.put(y,0,line)
        }
    }
}
