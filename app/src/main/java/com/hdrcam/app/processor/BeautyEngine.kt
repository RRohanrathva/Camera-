package com.hdrcam.app.processor

import android.content.Context
import kotlin.math.*
import com.hdrcam.app.data.BeautyValues
import org.opencv.core.*
import org.opencv.imgproc.Imgproc


object BeautyEngine {
    private val OVAL = intArrayOf(10,338,297,332,284,251,389,356,454,323,361,288,397,365,379,378,400,377,152,148,176,149,150,136,172,58,132,93,234,127,162,21,54,103,67,109)
    private val LEFT_EYE = intArrayOf(33,7,163,144,145,153,154,155,133,173,157,158,159,160,161,246)
    private val RIGHT_EYE = intArrayOf(362,382,381,380,374,373,390,249,263,466,388,387,386,385,384,398)
    private val LEFT_BROW = intArrayOf(70,63,105,66,107,55,65,52,53,46)
    private val RIGHT_BROW = intArrayOf(336,296,334,293,300,276,283,282,295,285)
    private val LIPS = intArrayOf(61,146,91,181,84,17,314,405,321,375,291,409,270,269,267,0,37,39,40,185)
    private val MOUTH_INNER = intArrayOf(78,95,88,178,87,14,317,402,318,324,308,415,310,311,312,13,82,81,80,191)

    fun apply(context: Context, img: Mat, v: BeautyValues, density: Int, parts:PortraitParts?=null):Int {
        val d = density / 100.0
        if (d <= 0) return 0
        val scaled=ImageOps.scaledTo(img,1280)
        val bmp=ImageOps.toBitmap(scaled)
        scaled.release()
        val faces=try {
            FacePoints(context).use { model ->
                model.detect(bmp).ifEmpty {
                    // A second detection attempt on a brighter copy never changes the capture.
                    val sample=ImageOps.scaledTo(img,960)
                    try {
                        sample.convertTo(sample,-1,1.22,14.0)
                        val copy=ImageOps.toBitmap(sample)
                        try { model.detect(copy) } finally { copy.recycle() }
                    } finally { sample.release() }
                }
            }
        } finally { bmp.recycle() }
        return applyFaces(img,v,d,faces,parts)
    }

    fun applyFaces(img:Mat,v:BeautyValues,d:Double,faces:List<Mesh>,parts:PortraitParts?=null):Int {
        var processed=0
        // Process each face on its own crop to stay fast and light.
        for (face in faces) {
            if(face.size<478 || face.any { !it.first.isFinite() || !it.second.isFinite() }) continue
            val points = face.map { Point(it.first * img.cols(), it.second * img.rows()) }
            val outline=MatOfPoint(*OVAL.map { points[it] }.toTypedArray())
            val box = Imgproc.boundingRect(outline)
            outline.release()
            val pad = box.width / 4
            val x = maxOf(0, box.x - pad)
            val y = maxOf(0, box.y - pad)
            val rect = Rect(x, y, minOf(img.cols(), box.x + box.width + pad) - x,
                minOf(img.rows(), box.y + box.height + pad) - y)
            if (rect.width < 40 || rect.height < 40) continue
            val crop = img.submat(rect)
            val local=points.map { Point(it.x-x,it.y-y) }
            val hair=parts?.patch(parts.hair,rect,img)
            val skin=parts?.patch(parts.skin,rect,img)
            try {
                processFace(crop,local,v,d,hair,skin)
                reshape(crop,local,v,d)
                processed++
            } finally { hair?.release(); skin?.release(); crop.release() }
        }
        return processed
    }

    /** A smooth inverse displacement field, localized to face landmarks.
     * Work at up to 384px, then sample the original only once. */
    private fun reshape(face:Mat, p:List<Point>, v:BeautyValues, density:Double) {
        if (maxOf(v.cheeks,v.eyeSize,v.nose,v.chin,v.head,v.jaw)==0 || density<=0) return
        val w=face.cols()
        val h=face.rows()
        val scale=min(1.0,384.0/max(w,h))
        val nx=max(2,(w*scale).roundToInt())
        val ny=max(2,(h*scale).roundToInt())
        val width=hypot(p[234].x-p[454].x,p[234].y-p[454].y).coerceAtLeast(1.0)
        val mx=FloatArray(nx*ny)
        val my=FloatArray(nx*ny)
        fun move(center:Point,radius:Double,amount:Int,kx:Double,ky:Double,dy:Double=0.0) {
            if (amount==0) return
            val r=width*radius
            for (y in 0 until ny) for (x in 0 until nx) {
                val dx=(x+.5)*w/nx-center.x
                val delta=(y+.5)*h/ny-center.y
                val t=1.0-(dx*dx+delta*delta)/(r*r)
                if(t<=0) continue
                val factor=t*t*amount*.01*density
                mx[y*nx+x]+=(dx*kx*factor).toFloat()
                my[y*nx+x]+=((delta*ky+dy*width)*factor).toFloat()
            }
        }
        move(p[1],.8,v.head,.12,.12)
        move(p[2],.63,v.cheeks,.29,0.0)
        // Independent jaw control. Move each side toward the face centre.
        for(i in intArrayOf(172,397)) {
            val side=p[i]
            val direction=if(side.x<p[1].x) 1 else -1
            val jawRadius=width*.245
            if(v.jaw>0) for(y in 0 until ny) for(x in 0 until nx) {
                val dx=(x+.5)*w/nx-side.x
                val dy=(y+.5)*h/ny-side.y
                val strength=(1.0-(dx*dx+dy*dy)/(jawRadius*jawRadius)).coerceAtLeast(0.0)
                mx[y*nx+x]-=(direction*strength*strength*width*.00043*v.jaw*density).toFloat()
            }
        }
        move(p[4],.195,v.nose,.30,.07)
        move(p[152],.28,v.chin,0.0,0.0,.05)
        for (eye in intArrayOf(468,473)) move(p[eye],.16,v.eyeSize,-.24,-.24)
        fun map(data:FloatArray,horizontal:Boolean):Mat {
            val low=Mat(ny,nx,CvType.CV_32F).apply { put(0,0,data) }
            val result=ImageOps.resize(low,face.size())
            low.release()
            val row=FloatArray(w)
            for(y in 0 until h) {
                result.get(y,0,row)
                for(x in 0 until w) {
                    val edge=(minOf(min(x,w-1-x),min(y,h-1-y))/(.10*width)).coerceIn(0.0,1.0)
                    row[x]=(if(horizontal) x else y)+row[x]*edge.toFloat()
                }
                result.put(y,0,row)
            }
            return result
        }
        val x=map(mx,true)
        val y=map(my,false)
        val result=Mat()
        Imgproc.remap(face,result,x,y,Imgproc.INTER_LINEAR,Core.BORDER_REFLECT_101)
        result.copyTo(face)
        x.release(); y.release(); result.release()
    }

    private fun polygon(size: Size, p: List<Point>, vararg regions: IntArray): Mat {
        val m = Mat.zeros(size, CvType.CV_8UC1)
        for (r in regions) {
            val shape=MatOfPoint(*r.map { p[it] }.toTypedArray())
            Imgproc.fillPoly(m,listOf(shape),Scalar(255.0))
            shape.release()
        }
        return m
    }

    private fun soft(mask: Mat, sigma: Double, amount: Double): Mat {
        val f = Mat().also { mask.convertTo(it, CvType.CV_32F, 1.0 / 255) }
        if(sigma>8) {
            val small=ImageOps.scaledTo(f,max(32,(max(f.cols(),f.rows())*7/sigma).roundToInt()))
            Imgproc.GaussianBlur(small,small,Size(0.0,0.0),sigma*small.cols()/f.cols())
            Imgproc.resize(small,f,mask.size())
            small.release()
        } else Imgproc.GaussianBlur(f, f, Size(0.0, 0.0), sigma.coerceAtLeast(1.0))
        Core.multiply(f, Scalar(amount), f)
        return f
    }

    private fun processFace(face: Mat, p: List<Point>, v: BeautyValues, d: Double,hair:Mat?,parsed:Mat?) {
        val w = face.cols().toDouble()
        val sigma = w / 120

        // Skin = face oval minus eyes, brows and lips (with a safety margin).
        val skin = polygon(face.size(), p, OVAL)
        val features = polygon(face.size(), p, LEFT_EYE, RIGHT_EYE, LEFT_BROW, RIGHT_BROW, LIPS)
        val k = (w / 60).toInt().coerceAtLeast(3).toDouble()
        val kernel=Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(k, k))
        Imgproc.dilate(features,features,kernel)
        kernel.release()
        Core.subtract(skin, features, skin)
        val mid=SkinGuide.refine(face,skin,listOf(p[50],p[280],p[205],p[425]),v.textureKeep)
        val lower=polygon(face.size(),p,intArrayOf(132,98,2,327,361,397,365,379,400,377,152,148,176,149,150,136,172))
        FaceRetouch.guard(face,skin,mid,lower,hair,parsed)
        val allowed=Mat()
        skin.convertTo(allowed,CvType.CV_32F,1.0/255)
        if(v.shine>0) SkinGuide.reduceShine(face,skin,mid,v.shine*.01*d)

        // Feathered skin mask, forced back to zero on eyes, brows and lips.
        fun skinMask(amount: Double): Mat {
            val m = soft(skin, sigma, 1.0)
            Core.min(m,allowed,m)
            Core.multiply(m,Scalar(amount),m)
            return m
        }

        if(v.detail>0) {
            val detail=Mat()
            lower.convertTo(detail,CvType.CV_32F,.6/255)
            Core.subtract(detail,allowed,detail)
            Core.max(detail,Scalar(0.0),detail)
            if(hair!=null) Core.max(detail,hair,detail)
            val inside=skinMask(.19)
            Core.max(detail,inside,detail)
            FaceRetouch.detail(face,detail,v.detail*.006*d)
            inside.release(); detail.release()
        }
        lower.release()
        if (v.contour>0) {
            val map=Mat.zeros(face.size(),CvType.CV_8U)
            val center=p[6]
            Imgproc.ellipse(map,center,Size(w*.12,face.rows()*.20),0.0,0.0,360.0,Scalar(255.0),-1)
            val glow=soft(map,w*.09,1.0)
            val lit=Mat()
            face.convertTo(lit,-1,1.03,17.0)
            val skinOnly=skinMask(v.contour/100.0*d)
            Core.multiply(glow,skinOnly,glow)
            ImageOps.blend(face,lit,glow)
            val shade=Mat()
            face.convertTo(shade,-1,.91,0.0)
            val edge=Mat()
            Core.subtract(skinOnly,glow,edge)
            ImageOps.blend(face,shade,edge)
            listOf(map,glow,lit,skinOnly,shade,edge).forEach { it.release() }
        }
        if(v.blemish>0) FaceRetouch.spots(face,skin,allowed,d*v.blemish/100.0)
        if (v.smooth > 0) {
            val smooth = Mat()
            val base=ImageOps.scaledTo(face,1000)
            Imgproc.bilateralFilter(base,smooth,9,28.0+v.smooth*.47,5.0)
            base.release()
            if(smooth.size()!=face.size()) Imgproc.resize(smooth,smooth,face.size())
            val mask=skinMask(v.smooth/100.0*d*(.97-v.textureKeep*.0018))
            ImageOps.blend(face,smooth,mask)
            mask.release(); smooth.release()
        }
        if (v.tone > 0) {
            val toned = Mat()
            face.convertTo(toned,-1,.94,20.0)
            val m=skinMask(v.tone/100.0*d)
            ImageOps.blend(face,toned,m)
            m.release(); toned.release()
        }
        if (v.relight > 0) {
            val lit = Mat()
            face.convertTo(lit, -1, 1.13, 28.0)
            val shade = Mat() // darker skin receives more light
            val gray=ImageOps.gray(face)
            gray.convertTo(shade, CvType.CV_32F, -1.0 / 200, 1.0)
            gray.release()
            Core.max(shade, Scalar(0.0), shade)
            val mask = skinMask(v.relight / 100.0 * d)
            Core.multiply(mask, shade, mask)
            ImageOps.blend(face, lit, mask)
            lit.release(); mask.release(); shade.release()
        }
        if(v.underEye>0) {
            val patch=polygon(face.size(),p,
                intArrayOf(33,7,163,144,145,153,154,155,133,128,121,120,119,118,117,111),
                intArrayOf(263,249,390,373,374,380,381,382,362,357,350,349,348,347,346,340))
            val mask=soft(patch,w/100,v.underEye*.01*d)
            Core.multiply(mask,allowed,mask)
            val lit=Mat()
            face.convertTo(lit,-1,.88,31.0)
            ImageOps.blend(face,lit,mask)
            patch.release(); mask.release(); lit.release()
        }
        if (v.eyes > 0) {
            val eyes = polygon(face.size(), p, LEFT_EYE, RIGHT_EYE)
            val bright = Mat()
            face.copyTo(bright)
            unsharp(bright, 0.8, 1.2)
            bright.convertTo(bright, -1, 1.08, 6.0)
            val mask=soft(eyes,sigma/2,v.eyes/100.0*d)
            ImageOps.blend(face,bright,mask)
            eyes.release(); bright.release(); mask.release()
        }
        if (v.lips > 0) {
            val lips = polygon(face.size(), p, LIPS)
            val inner=polygon(face.size(),p,MOUTH_INNER)
            lips.setTo(Scalar(0.0),inner)
            val tint = Mat()
            Core.multiply(face, Scalar(1.12, 0.90, 0.95), tint)
            val m=soft(lips,sigma/2,v.lips/100.0*d)
            m.setTo(Scalar(0.0),inner)
            inner.release()
            ImageOps.blend(face,tint,m)
            m.release(); lips.release(); tint.release()
        }
        skin.release(); features.release(); allowed.release()
    }

    private fun unsharp(img: Mat, amount: Double, sigma: Double) {
        val blur = Mat()
        Imgproc.GaussianBlur(img, blur, Size(0.0, 0.0), sigma)
        Core.addWeighted(img, 1 + amount, blur, -amount, 0.0, img)
        blur.release()
    }
}
