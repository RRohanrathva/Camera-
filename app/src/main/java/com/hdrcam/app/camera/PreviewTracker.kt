package com.hdrcam.app.camera

import android.content.Context
import android.graphics.Bitmap
import com.hdrcam.app.data.*
import com.hdrcam.app.processor.*
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import kotlin.math.*

data class FocusTarget(val x:Float,val y:Float,val width:Float,val height:Float,
                       val type:String, val faces:List<FaceBox> = emptyList())
data class FaceBox(val x:Float,val y:Float,val width:Float,val height:Float)
data class Analysis(val histogram:IntArray,val clipped:Float,val shadows:Float,val moving:Boolean,
                    val target:FocusTarget?,val preview:Bitmap?, val scene:Scene,val hasPortrait:Boolean=false)

/** Used on one background thread at a time. No preview images are stored on disk. */
class PreviewTracker(private val context:Context):AutoCloseable {
    private val faceSession = PreviewFaceSession(
        create = { FacePoints(context) },
        onFailure = { android.util.Log.w("PreviewTracker","Face landmarks unavailable. Keeping camera AF.",it) },
        onReady = { android.util.Log.i("PreviewTracker","Face landmark inference ready") }
    )
    private var segmenter:SceneModels.Session?=null
    private var failures=0
    private var last:FaceBox?=null
    private var previous:IntArray?=null
    private var missed=0
    private var track:Patch?=null
    private var selected=false
    private var chosen:Pair<Float,Float>?=null
    private var oldZoom=1f
    private var requested:Pair<Float,Float>?=null
    fun select(point:Pair<Float,Float>?) {
        track=null; last=null; chosen=null; missed=0
        selected=point!=null; requested=point
    }

    /** Track a non-face tap by comparing a small, mean-subtracted luminance patch. */
    private class Patch(var x:Int,var y:Int,val ref:IntArray) {
        fun find(frame:IntArray,w:Int,h:Int):FocusTarget? {
            val mid=y*w+x
            if(mid !in ref.indices || mid !in frame.indices || ref.size!=frame.size) return null
            var error=Double.POSITIVE_INFINITY
            var bestX=x; var bestY=y
            for (j in max(6,y-12)..min(h-7,y+12) step 2) for(i in max(6,x-12)..min(w-7,x+12) step 2) {
                var sum=0
                var squares=0
                for (dy in -6..6 step 2) for(dx in -6..6 step 2) {
                    val d=ref[mid+dy*w+dx]-frame[(j+dy)*w+i+dx]
                    sum+=d
                    squares+=d*d
                }
                val score=squares-sum*sum/49.0 + .7*((x-i)*(x-i)+(y-j)*(y-j))
                if(score<error) { error=score; bestX=i; bestY=j }
            }
            if(error>49*38*38) return null
            x=bestX; y=bestY
            if (error<49*20*20) frame.copyInto(ref)
            return FocusTarget(x.toFloat()/w,y.toFloat()/h,.14f,.11f,"Track")
        }
    }

    fun analyze(bitmap:Bitmap, s:CameraSettings, zoom:Float, beautyPreview:Boolean, portrait:Boolean=false,aim:PortraitPoint?=null):Analysis {
        val w=bitmap.width
        val h=bitmap.height
        val pixels=IntArray(w*h)
        bitmap.getPixels(pixels,0,w,0,0,w,h)
        val hist=IntArray(64)
        val gray=IntArray(w/2*(h/2))
        var green=0; var sky=0; var tiles=IntArray(48)
        var clipped=0; var dark=0; var changes=0
        val prev=previous
        for(y in 0 until h/2) for(x in 0 until w/2) {
            val c=pixels[2*y*w+2*x]
            val r=c shr 16 and 255
            val g=c shr 8 and 255
            val b=c and 255
            if(g>r+10 && g>b+8) green++
            if(y<h/4 && b>r+15 && b>=g && b>125) sky++
            val light=((c shr 16 and 255)*54+(c shr 8 and 255)*183+(c and 255)*19) shr 8
            val i=y*(w/2)+x
            gray[i]=light
            if(prev!=null && prev.size==gray.size && abs(prev[i]-light)>25) {
                changes++
                tiles[(y*12/h)*8+x*16/w]++
            }
            hist[light shr 2]++
            if(light>=(if(s.hdr==HdrMode.EXTREME || s.hdr==HdrMode.AUTO) 237 else 245) || maxOf(r,g,b)>=254 && light>190) clipped++
            if(light<55) dark++
        }
        previous=gray
        if (abs(zoom-oldZoom)>.14) { track=null; last=null }
        oldZoom=zoom
        val faces:List<Mesh> = if (s.faceAf || beautyPreview)
            faceSession.detect { it.detect(bitmap) } else emptyList()
        val boxes=faces.map { p ->
            val l=p.minOf { it.first }; val t=p.minOf { it.second }
            val r=p.maxOf { it.first }; val b=p.maxOf { it.second }
            FaceBox(((l+r)/2).toFloat(),((t+b)/2).toFloat(),(r-l).toFloat(),(b-t).toFloat())
        }
        val point=requested
        if (point!=null) {
            val face=boxes.firstOrNull { abs(it.x-point.first)<it.width*.65 && abs(it.y-point.second)<it.height*.65 }
            if(face!=null && s.faceAf) { last=face; chosen=point }
            else track=Patch((point.first*w/2).toInt().coerceIn(6,w/2-7),
                (point.second*h/2).toInt().coerceIn(6,h/2-7),gray.copyOf())
            requested=null
        }
        val before=last
        val pick=if(!s.faceAf) null else if (before==null) boxes.indices.maxByOrNull { boxes[it].width }
        else boxes.indices.minByOrNull { hypot(boxes[it].x-before.x,boxes[it].y-before.y) }
            ?.takeIf { hypot(boxes[it].x-before.x,boxes[it].y-before.y)<max(.16f,before.width) }
        val target=when {
            track!=null -> track?.find(gray,w/2,h/2)
            pick==null -> null
            else -> {
                val f=boxes[pick]
                last=f
                val mesh=faces[pick]
                val eyes=listOf(468,473).map { mesh[it] }.filter { it.first in .0..1.0 && it.second in .0..1.0 }
                val user=chosen
                val eye=if(user!=null) eyes.minByOrNull { abs(it.first-user.first) }
                    else if (abs(mesh[33].first-mesh[133].first) >= abs(mesh[263].first-mesh[362].first))
                        mesh[468] else mesh[473]
                if(s.eyeAf && eye!=null && f.width>.13f && eye in eyes) {
                    val size=(f.width*.24f).coerceIn(.055f,.16f)
                    FocusTarget(eye.first.toFloat(),eye.second.toFloat(),size,size*w/h*.62f,"Eye AF",boxes)
                } else FocusTarget(f.x,f.y,f.width,f.height,"Face AF",boxes)
            }
        }
        if (target==null) {
            missed++
            if (missed>if(selected) 8 else 3) select(null)
        } else missed=0
        val motion=changes>gray.size*.055 || tiles.any { it>gray.size/48*.24 }
        val beauty=beautyPreview && faces.isNotEmpty() && s.beautyOn && s.density>0
        val bokeh=portrait && s.portraitMode!=PortraitMode.OBJECT && failures<3 && s.portraitBlur &&
            s.portraitPreview && s.aperture<16f
        var hasPortrait=false
        val edited = if(beauty || bokeh) runCatching {
            check(OpenCVLoader.initLocal())
            val rgb=Mat()
            Utils.bitmapToMat(bitmap,rgb)
            Imgproc.cvtColor(rgb,rgb,Imgproc.COLOR_RGBA2RGB)
            var mask:Mat?=null
            try {
                if(bokeh) {
                    try {
                        mask=(segmenter ?: SceneModels.Session(context,false).also { segmenter=it }).infer(rgb)
                        failures=0
                        val point=aim ?: if(selected && target!=null) PortraitPoint(target.x,target.y) else null
                        val subject=PortraitSelection.select(mask,null,point,s.portraitMode)
                        mask.release()
                        mask=subject
                        hasPortrait=PortraitBokehEngine.apply(rgb,mask,null,s.blurStyle,s.aperture,true)==
                            PortraitBokehEngine.Result.MASK
                    } catch(e:Exception) {
                        failures++
                        android.util.Log.w("Portrait","Preview unavailable",e)
                    }
                }
                if(beauty) BeautyEngine.applyFaces(rgb,s.beauty,s.density/100.0,faces)
                when {
                    beauty -> ImageOps.toBitmap(rgb)
                    hasPortrait && mask!=null -> backgroundOverlay(rgb,mask)
                    else -> null
                }
            } finally { mask?.release(); rgb.release() }
        }.getOrNull() else null
        val scene=Scene.detect(faces.size,motion,clipped.toFloat()/gray.size,dark.toFloat()/gray.size,
            green.toFloat()/gray.size,sky.toFloat()/gray.size)
        return Analysis(hist,clipped.toFloat()/gray.size,dark.toFloat()/gray.size,
            motion,target,edited,scene,hasPortrait)
    }

    // Leave the high-resolution live view visible through the foreground.
    private fun backgroundOverlay(rgb:Mat,mask:Mat):Bitmap {
        val alpha=ImageOps.resize(mask,rgb.size())
        val rgba=Mat()
        try {
            alpha.convertTo(alpha,org.opencv.core.CvType.CV_8U,-510.0,255.0)
            Imgproc.cvtColor(rgb,rgba,Imgproc.COLOR_RGB2RGBA)
            org.opencv.core.Core.insertChannel(alpha,rgba,3)
            val bmp=Bitmap.createBitmap(rgb.cols(),rgb.rows(),Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(rgba,bmp,true)
            return bmp
        } finally { alpha.release(); rgba.release() }
    }
    override fun close() {
        faceSession.close()
        segmenter?.close()
        segmenter=null
        previous=null
    }
}
