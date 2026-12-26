package com.hdrcam.app.processor

import com.hdrcam.app.data.*
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.*

/** Rank actual foreground pixels, not the overlap of two bounding boxes. */
object PortraitSelection {
    data class Region(val left:Int,val top:Int,val w:Int,val h:Int,val data:FloatArray) {
        fun rank(width:Int,height:Int,aim:PortraitPoint?):Double {
            val x=(aim?.x ?: .5f)*width-left
            val y=(aim?.y ?: .48f)*height-top
            var nearest=Double.POSITIVE_INFINITY
            var n=0
            for(i in data.indices) if(data[i]>.48f) {
                val dx=(i%w-x)/width
                val dy=(i/w-y)/height
                nearest=min(nearest,(dx*dx+dy*dy).toDouble())
                n++
            }
            if(n<12 || aim!=null && nearest>.016) return Double.NEGATIVE_INFINITY
            val r=sqrt(n.toDouble()/(width*height))
            return if(aim!=null) .01*r-8*sqrt(nearest) else 1.35*r-2.2*sqrt(nearest)-
                hypot((left+w*.5)/width-.5,(top+h*.5)/height-.5)*.35
        }
        fun mask(width:Int,height:Int):Mat {
            val out=Mat.zeros(height,width,CvType.CV_32F)
            val region=out.submat(top,top+h,left,left+w)
            try { region.put(0,0,data) } finally { region.release() }
            return out
        }
    }

    fun usable(mask:Mat):Boolean {
        val v=FloatArray(mask.total().toInt())
        mask.get(0,0,v)
        return PortraitMasks.valid(v)
    }

    /** Local fallback for devices without Play Services, also used for the live preview. */
    fun select(all:Mat?,instance:Mat?,aim:PortraitPoint?,mode:PortraitMode):Mat? {
        if(mode==PortraitMode.GROUP) return all?.clone()
        if(instance!=null && usable(instance)) {
            if(all==null || instance.size()!=all.size()) return instance.clone()
            // Restore nearby hair and accessories, never union an entire second subject.
            val near=layer(instance,7)
            Core.min(near,all,near)
            Core.max(near,instance,near)
            return near
        }
        if(all==null || !usable(all)) return null
        val binary=Mat()
        val labels=Mat()
        val stats=Mat()
        val centroids=Mat()
        try {
            Core.compare(all,Scalar(.41),binary,Core.CMP_GT)
            val count=Imgproc.connectedComponentsWithStats(binary,labels,stats,centroids)
            val w=all.cols()
            val h=all.rows()
            val ids=IntArray(w*h)
            labels.get(0,0,ids)
            val distance=FloatArray(count) { 10f }
            val tx=aim?.x ?: .5f
            val ty=aim?.y ?: .48f
            for(i in ids.indices) {
                val id=ids[i]
                if(id==0) continue
                val dx=(i%w+.5f)/w-tx
                val dy=(i/w+.5f)/h-ty
                distance[id]=min(distance[id],dx*dx+dy*dy)
            }
            var best=-1
            var score=Double.NEGATIVE_INFINITY
            val row=IntArray(5)
            for(i in 1 until count) {
                stats.get(i,0,row)
                if(row[4]<max(6,w*h/9000)) continue
                val d=sqrt(distance[i].toDouble())
                if(aim!=null && d>.13) continue
                val area=sqrt(row[4].toDouble()/(w*h))
                val rank=if(aim==null) area-1.75*d else .01*area-8*d
                if(rank>score) { best=i; score=rank }
            }
            if(best<0) return null
            val chosen=FloatArray(w*h) { if(ids[it]==best) 1f else 0f }
            val seed=Mat(h,w,CvType.CV_32F).apply { put(0,0,chosen) }
            val near=try { layer(seed,if(max(w,h)>640) 9 else 3) } finally { seed.release() }
            Core.min(near,all,near)
            return near
        } finally { binary.release(); labels.release(); stats.release(); centroids.release() }
    }

    private fun layer(mask:Mat,r:Int):Mat {
        val k=Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE,Size(2.0*r+1,2.0*r+1))
        return try { Mat().also { Imgproc.dilate(mask,it,k) } } finally { k.release() }
    }

    fun refine(image:Mat,selected:Mat?,all:Mat?,depth:Mat?,aim:PortraitPoint?,s:CameraSettings):Mat? {
        val mode=s.portraitMode
        val group=mode==PortraitMode.GROUP
        val source=selected?.takeIf(::usable)
        val fallback=if(source==null && depth!=null && !group)
            PortraitMasks.depthSubject(depth,aim) else null
        val seed=source ?: fallback ?: return null
        val small=ImageOps.scaledTo(image,if(s.portraitUltra) 1920 else 1152)
        val gray=ImageOps.gray(small)
        small.release()
        val mask=ImageOps.resize(seed,gray.size())
        fallback?.release()
        try {
            if(!group && depth!=null) {
                val z=ImageOps.resize(depth,gray.size())
                val other=all?.let { ImageOps.resize(it,gray.size()) }
                try { depthTrim(mask,z,other,aim,mode) } finally { z.release(); other?.release() }
            }
            if(s.portraitUltra) restoreLines(gray,mask)
            val edge=ImageOps.guidedFilter(gray,mask,2+s.feather/15,.00065)
            return edge
        } finally { gray.release(); mask.release() }
    }

    /** Prune rear sections that touch the primary silhouette. Expand only into
     * nearby, independently detected material consistent with the focal depth. */
    private fun depthTrim(mask:Mat,z:Mat,all:Mat?,aim:PortraitPoint?,mode:PortraitMode) {
        val w=mask.cols()
        val h=mask.rows()
        val n=w*h
        val alpha=FloatArray(n); mask.get(0,0,alpha)
        val depth=FloatArray(n); z.get(0,0,depth)
        val focal=ArrayList<Float>()
        val scene=ArrayList<Float>()
        for(y in 0 until h step 6) for(x in 0 until w step 6) {
            val i=y*w+x
            if(!depth[i].isFinite()) return
            scene.add(depth[i])
            if(alpha[i]>.72f && (aim==null || abs(x.toFloat()/w-aim.x)<.065f &&
                abs(y.toFloat()/h-aim.y)<.065f)) focal.add(depth[i])
        }
        if(focal.size<10 || scene.size<50) return
        scene.sort(); focal.sort()
        val span=scene[scene.size*97/100]-scene[scene.size*3/100]
        if(span<.001f) return
        val plane=focal[focal.size/2]
        val margin=if(mode==PortraitMode.OBJECT) .46f else .34f
        val nearby=layer(mask,12)
        val near=FloatArray(n); nearby.get(0,0,near); nearby.release()
        val extras=all?.let { FloatArray(n).also { dst -> it.get(0,0,dst) } }
        for(i in alpha.indices) {
            val offset=(plane-depth[i])/span
            if(!offset.isFinite()) continue
            val far=((offset-margin)/.28f).coerceIn(0f,1f)
            val retain=1f-far*far*(3f-2f*far)
            val attach=if(extras!=null && abs(offset)<.16f) min(near[i],extras[i]) else 0f
            alpha[i]=max(alpha[i],attach)*retain
        }
        mask.put(0,0,alpha)
    }

    /** Trace high-contrast straight features across gaps, e.g. mirror stems,
     * brake cables or spokes. Both ends must meet the selected silhouette. */
    fun restoreLines(gray:Mat,mask:Mat) {
        val lines=Mat()
        val detector=Imgproc.createLineSegmentDetector(Imgproc.LSD_REFINE_NONE)
        val w=gray.cols(); val h=gray.rows()
        val n=max(w,h)
        val alpha=FloatArray(w*h); mask.get(0,0,alpha)
        val support=layer(mask,5)
        val endpoints=FloatArray(w*h); support.get(0,0,endpoints); support.release()
        val light=ByteArray(w*h); gray.get(0,0,light)
        fun pixel(x:Float,y:Float) = y.roundToInt().coerceIn(0,h-1)*w+x.roundToInt().coerceIn(0,w-1)
        try {
            detector.detect(gray,lines)
            val line=FloatArray(4)
            for(j in 0 until min(lines.rows(),6000)) {
                lines.get(j,0,line)
                val dx=line[2]-line[0]; val dy=line[3]-line[1]
                val len=hypot(dx,dy)
                if(len !in n*.009f..n*.28f) continue
                if(endpoints[pixel(line[0],line[1])]<.48f || endpoints[pixel(line[2],line[3])]<.48f) continue
                val vx=-dy/len; val vy=dx/len
                val radius=(n/150).coerceIn(6,14)
                for(k in 0..len.toInt()) {
                    val x=line[0]+dx*k/len; val y=line[1]+dy*k/len
                    val a=light[pixel(x-radius*vx,y-radius*vy)].toInt() and 255
                    val b=light[pixel(x+radius*vx,y+radius*vy)].toInt() and 255
                    if(abs(a-b)>38) continue
                    for(d in 1-radius until radius) {
                        val p=pixel(x+d*vx,y+d*vy)
                        val diff=abs((light[p].toInt() and 255)-(a+b)/2)
                        if(diff>32) alpha[p]=max(alpha[p],((diff-30)/45f).coerceIn(0f,1f))
                    }
                }
            }
            mask.put(0,0,alpha)
        } finally { detector.clear(); lines.release() }
    }
}
