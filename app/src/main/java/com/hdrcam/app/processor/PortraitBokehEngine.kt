package com.hdrcam.app.processor

import com.hdrcam.app.data.PortraitMode
import com.hdrcam.app.data.PortraitPoint
import com.hdrcam.app.data.BlurStyle
import com.hdrcam.app.data.PortraitOptics
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.*

object PortraitBokehEngine {
    enum class Result { DISABLED, NO_SUBJECT, MASK, DEPTH }

    /** All large intermediates stay on the working grid, apart from the final
     * RGB layer and its 8-bit alpha. Only the last operation touches the input. */
    @JvmOverloads
    fun apply(img:Mat, subject:Mat?, depth:Mat?, style:BlurStyle, aperture:Float,
              preview:Boolean=false,ultra:Boolean=false,mode:PortraitMode=PortraitMode.AUTO,
              aim:PortraitPoint?=null,all:Mat?=null):Result {
        val strength=PortraitOptics.strength(aperture)
        if(strength<=.001f) return Result.DISABLED
        if(subject==null) return Result.NO_SUBJECT
        val small=ImageOps.scaledTo(img,if(preview) 384 else 1280)
        val owned=mutableListOf(small)
        fun own(m:Mat)=m.also { owned.add(it) }
        try {
            val size=small.size()
            val mask=own(ImageOps.resize(subject,size))
            val gray=own(ImageOps.gray(small))
            val matte=own(ImageOps.guidedFilter(gray,mask,if(preview) 3 else 5,.0012))
            // The guided filter can erase thin hair or a glasses frame.
            // Refine the outer edge without ever reducing original confidence.
            Core.max(matte,mask,matte)
            val pixels=small.total().toInt()
            val opacity=FloatArray(pixels)
            matte.get(0,0,opacity)
            if(!PortraitMasks.valid(opacity)) return Result.NO_SUBJECT

            val falloff=if(!preview && depth!=null) separation(depth,mask,gray,aim,mode) else null
            val isolate=mode==PortraitMode.SINGLE || mode==PortraitMode.OBJECT || (mode==PortraitMode.AUTO && aim!=null)
            if(falloff!=null && all!=null && mode!=PortraitMode.GROUP) {
                val others=own(ImageOps.resize(all,size))
                val a=FloatArray(pixels)
                others.get(0,0,a)
                for(i in a.indices) {
                    val excluded=(a[i]-opacity[i]).coerceIn(0f,1f)
                    val floor=if(isolate) .5f else .22f
                    falloff[i]=max(falloff[i],floor*smooth(.05f,.8f,excluded))
                }
            }
            val radius=max(1,(max(size.width,size.height)*.025*strength).roundToInt())
            val amount=FloatArray(pixels)
            val weights=FloatArray(pixels)
            val brightness=ByteArray(pixels)
            gray.get(0,0,brightness)
            val surround=own(Mat())
            Imgproc.GaussianBlur(gray,surround,Size(0.0,0.0),max(1.5,radius*.55))
            val average=ByteArray(pixels)
            surround.get(0,0,average)
            for(i in 0 until pixels) {
                val person=opacity[i].takeIf { it.isFinite() }?.coerceIn(0f,1f) ?: 1f
                // Exclude uncertain hair and silhouettes from the blur source
                // before convolution. Feather only the destination boundary.
                val bg=1f-smooth(.035f,.34f,person)
                val sep=falloff?.get(i) ?: 1f
                val light=brightness[i].toInt() and 255
                val diff=light-(average[i].toInt() and 255)
                val sparkle=smooth(194f,249f,light.toFloat())*smooth(8f,90f,diff.toFloat())
                weights[i]=bg*(1f+sparkle*9f)*(.04f+.96f*smooth(.015f,.32f,sep))
                amount[i]=(if(ultra) 1f else 1f-smooth(.06f,.66f,person))*smooth(.005f,.34f,sep)*
                    (strength*4.5f).coerceAtMost(1f)
            }
            val w=own(Mat(size,CvType.CV_32F).apply { put(0,0,weights) })
            val linear=own(Mat())
            small.convertTo(linear,CvType.CV_32FC3,1.0/255)
            Core.multiply(linear,linear,linear)
            multiplyChannels(linear,w)
            val composite=own(Mat.zeros(size,CvType.CV_32FC3))
            val coverage=FloatArray(pixels)
            val levels=if(falloff==null || radius<4) 1 else if(ultra) 5 else 3
            val blend=FloatArray(pixels)
            for(level in 0 until levels) {
                val r=if(levels==1) radius else max(1,(radius*(.18+level*.82/(levels-1))).roundToInt())
                val zones=if(style==BlurStyle.CAT_EYE && !preview && level==levels-1) 5 else 1
                for(zone in 0 until zones) {
                    val k=kernel(style,r,zone)
                    val values=Mat()
                    val norm=Mat()
                    val share=Mat(size,CvType.CV_32F)
                    try {
                        Imgproc.filter2D(linear,values,-1,k)
                        Imgproc.filter2D(w,norm,-1,k)
                        norm.get(0,0,blend)
                        for(i in blend.indices) {
                            val support=blend[i]
                            if(support<.003f || amount[i]<=0f) { blend[i]=0f; continue }
                            val position=if(levels==1) 0f else falloff!![i]*(levels-1)
                            var mix=(1f-abs(position-level)).coerceAtLeast(0f)
                            if(zones>1) mix*=catWeight(i,small.cols(),small.rows(),zone)
                            coverage[i]+=mix
                            blend[i]=mix/support
                        }
                        share.put(0,0,blend)
                        multiplyChannels(values,share)
                        Core.add(composite,values,composite)
                    } finally { k.release(); values.release(); norm.release(); share.release() }
                }
            }
            // At depth discontinuities a small kernel can have no clean
            // neighbours. Renormalise the remaining bands or retain the source.
            val alpha=ByteArray(pixels)
            for(i in 0 until pixels) {
                alpha[i]=(amount[i]*smooth(.01f,.6f,coverage[i])*255).roundToInt().toByte()
                blend[i]=1f/coverage[i].coerceAtLeast(.001f)
            }
            w.put(0,0,blend)
            multiplyChannels(composite,w)
            Core.max(composite,Scalar.all(0.0),composite)
            Core.sqrt(composite,composite)
            val rgb=own(Mat())
            composite.convertTo(rgb,CvType.CV_8UC3,255.0)
            val alphaSmall=own(Mat(size,CvType.CV_8U).apply { put(0,0,alpha) })
            val layer=own(ImageOps.resize(rgb,img.size()))
            val full=own(ImageOps.resize(alphaSmall,img.size()))
            if(ultra) {
                val protect=own(EdgeMatte.resolve(img,subject,false))
                Core.bitwise_not(protect,protect)
                Core.multiply(full,protect,full,1.0/255)
            } else {
                val veto=own(Mat())
                subject.convertTo(veto,CvType.CV_8U,255.0)
                val protect=own(ImageOps.resize(veto,img.size()))
                Imgproc.threshold(protect,protect,150.0,255.0,Imgproc.THRESH_BINARY)
                full.setTo(Scalar(0.0),protect)
            }
            blend8(img,layer,full)
            return if(falloff==null) Result.MASK else Result.DEPTH
        } finally { owned.forEach { it.release() } }
    }

    private fun smooth(low:Float,high:Float,x:Float):Float {
        val v=((x-low)/(high-low)).coerceIn(0f,1f)
        return v*v*(3f-2f*v)
    }

    private fun separation(depth:Mat,mask:Mat,gray:Mat,aim:PortraitPoint?,mode:PortraitMode):FloatArray? {
        val grid=ImageOps.resize(mask,depth.size())
        val n=depth.total().toInt()
        val z=FloatArray(n)
        val people=FloatArray(n)
        grid.get(0,0,people)
        grid.release()
        depth.get(0,0,z)
        if(z.any { !it.isFinite() }) return null
        val subject=FloatArray(n)
        val scene=FloatArray(n)
        var a=0
        var b=0
        for(i in z.indices) {
            if(people[i]>.72f) subject[a++]=z[i]
            if(people[i]<.08f) scene[b++]=z[i]
        }
        if(a<16 || b<32) return null
        subject.sort(0,a)
        scene.sort(0,b)
        var focus=subject[a/3]
        if(aim!=null && mode!=PortraitMode.GROUP) {
            val sample=FloatArray(n)
            var count=0
            val width=depth.cols()
            val height=depth.rows()
            for(i in 0 until n) if(people[i]>.48f &&
                abs((i%width+.5f)/width-aim.x)<.045f && abs((i/width+.5f)/height-aim.y)<.045f)
                sample[count++]=z[i]
            if(count>=6) { sample.sort(0,count); focus=sample[count/2] }
        }
        val far=scene[b/20]
        val spread=scene[b*19/20]-far
        if(focus-far<=max(.0001f,spread*.14f)) return null
        val nearBlur=mode==PortraitMode.SINGLE || mode==PortraitMode.OBJECT || mode==PortraitMode.AUTO && aim!=null
        for(i in z.indices) {
            val distance=if(nearBlur && z[i]>focus) 2*focus-z[i] else z[i]
            z[i]=PortraitOptics.defocus(distance,focus,far)
        }
        val plane=Mat(depth.size(),CvType.CV_32F).apply { put(0,0,z) }
        val coarse=ImageOps.resize(plane,gray.size())
        plane.release()
        val refined=ImageOps.guidedFilter(gray,coarse,7,.003)
        coarse.release()
        val result=FloatArray(gray.total().toInt())
        refined.get(0,0,result)
        refined.release()
        // A collapsed depth map otherwise silently produces an all-sharp frame.
        if(result.count { it>.12f } < result.size/800) return null
        return result
    }

    private fun multiplyChannels(rgb:Mat,mask:Mat) {
        val triplet=Mat()
        try {
            Core.merge(listOf(mask,mask,mask),triplet)
            Core.multiply(rgb,triplet,rgb)
        } finally { triplet.release() }
    }

    private fun blend8(img:Mat,layer:Mat,alpha:Mat) {
        val row=ByteArray(img.cols()*3)
        val blur=ByteArray(row.size)
        val mask=ByteArray(img.cols())
        for(y in 0 until img.rows()) {
            img.get(y,0,row)
            layer.get(y,0,blur)
            alpha.get(y,0,mask)
            for(x in mask.indices) {
                val w=mask[x].toInt() and 255
                if(w==0) continue
                for(i in 3*x..3*x+2) {
                    val base=row[i].toInt() and 255
                    val top=blur[i].toInt() and 255
                    row[i]=((base*(255-w)+top*w+127)/255).toByte()
                }
            }
            img.put(y,0,row)
        }
    }

    private fun catWeight(i:Int,w:Int,h:Int,zone:Int):Float {
        val x=2f*(i%w+.5f)/w-1f
        val y=2f*(i/w+.5f)/h-1f
        val corner=max(abs(x),abs(y))
        if(zone==0) return 1f-corner
        val u=if(zone==1 || zone==3) 1f-x else 1f+x
        val v=if(zone<=2) 1f-y else 1f+y
        return u*v*corner*.25f
    }

    private fun kernel(style:BlurStyle,r:Int,zone:Int):Mat {
        val size=2*r+1
        val values=FloatArray(size*size)
        val dx=if(zone==1 || zone==3) .38 else -.38
        val dy=if(zone<=2) .38 else -.38
        for(y in -r..r) for(x in -r..r) {
            val distance=when {
                style==BlurStyle.HEXAGON -> max(abs(y)/.866,abs(x)+abs(y)*.57735)
                style==BlurStyle.CAT_EYE && zone!=0 ->
                    max(hypot(x+dx*r,y+dy*r),hypot(x-dx*r,y-dy*r))
                else -> hypot(x.toDouble(),y.toDouble())
            }
            values[(y+r)*size+x+r]=(r+.62-distance).coerceIn(0.0,1.0).toFloat()
        }
        val sum=values.sum().coerceAtLeast(1f)
        for(i in values.indices) values[i]/=sum
        return Mat(size,size,CvType.CV_32F).apply { put(0,0,values) }
    }
}
