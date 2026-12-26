package com.hdrcam.app.processor

import android.content.Context
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.hdrcam.app.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import org.opencv.core.*

object SubjectMasker {
    // These own separate storage. HDR protects everyone, even in a single portrait.
    data class Masks(val all:Mat?,val selected:Mat?)
    suspend fun analyze(context:Context,rgb:Mat,feather:Int,parts:PortraitParts?,
                        portrait:CameraSettings?,aim:PortraitPoint?):Masks {
        val limit=when { portrait==null -> 640; portrait.portraitUltra -> 1440; else -> 896 }
        val small=ImageOps.scaledTo(rgb,limit)
        val person=SceneModels.estimate(context,small,false)
        val mode=portrait?.portraitMode
        var general:Mat?=null
        var instance:Mat?=null
        var combined:Mat?=null
        val separate=portrait!=null && mode!=PortraitMode.GROUP
        try {
            try {
                val builder=SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask()
                if(separate) builder.enableMultipleSubjects(
                    SubjectSegmenterOptions.SubjectResultOptions.Builder().enableConfidenceMask().build())
                val client=SubjectSegmentation.getClient(builder.build())
                val bitmap=ImageOps.toBitmap(small)
                try {
                    val response=client.process(InputImage.fromBitmap(bitmap,0)).await()
                    val w=bitmap.width
                    val h=bitmap.height
                    response.foregroundConfidenceMask?.duplicate()?.let { buf ->
                        buf.rewind()
                        if(buf.remaining()>=w*h) {
                            val data=FloatArray(w*h)
                            buf.get(data)
                            general=Mat(h,w,CvType.CV_32F).apply { put(0,0,data) }
                        }
                    }
                    if(separate) {
                        var best:PortraitSelection.Region?=null
                        var score=Double.NEGATIVE_INFINITY
                        for(item in response.subjects) {
                            val cw=item.width
                            val ch=item.height
                            val buf=item.confidenceMask?.duplicate() ?: continue
                            buf.rewind()
                            if(cw !in 1..w || ch !in 1..h || item.startX !in 0..w-cw ||
                                item.startY !in 0..h-ch || buf.remaining()!=cw*ch) continue
                            val data=FloatArray(cw*ch)
                            buf.get(data)
                            val region=PortraitSelection.Region(item.startX,item.startY,cw,ch,data)
                            val rank=region.rank(w,h,aim)
                            if(rank>score) { best=region; score=rank }
                        }
                        instance=best?.mask(w,h)
                    }
                } finally { client.close(); bitmap.recycle() }
            } catch(cancel:CancellationException) { throw cancel }
              catch(e:Exception) { Log.i("SubjectMasker","Using local segmentation",e) }
            combined=PortraitMasks.combine(general,person,parts,small.size())
            val selected=if(portrait==null) null else {
                val specific=when(mode) {
                    PortraitMode.GROUP -> PortraitMasks.combine(null,person,parts,small.size())
                    PortraitMode.OBJECT -> general?.clone()
                    else -> null
                }
                try {
                    val candidate=specific?.takeIf { PortraitSelection.usable(it) } ?: combined
                    PortraitSelection.select(candidate,instance,aim,portrait.portraitMode)
                } finally { specific?.release() }
            }
            val all=combined ?: return Masks(null,selected)
            val medium=ImageOps.scaledTo(rgb,1152)
            val luma=ImageOps.gray(medium)
            val scaled=ImageOps.resize(all,medium.size())
            return try { Masks(ImageOps.guidedFilter(luma,scaled,feather,1e-3),selected) }
            finally { medium.release(); luma.release(); scaled.release() }
        } finally {
            small.release(); person?.release(); general?.release(); instance?.release(); combined?.release()
        }
    }
}
