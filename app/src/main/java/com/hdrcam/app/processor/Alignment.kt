package com.hdrcam.app.processor

import org.opencv.calib3d.Calib3d
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import org.opencv.photo.Photo
import org.opencv.video.Video
import kotlin.math.*

object Alignment {
    class Registered(val rgb:Mat,val motion:Mat?):AutoCloseable {
        override fun close() { rgb.release(); motion?.release() }
    }

    /** Equal-EV stacks retain their own temporal rejection. */
    fun align(base:Mat,moving:Mat):Mat? {
        val frame=register(base,moving) ?: return null
        frame.motion?.release()
        return frame.rgb
    }

    /** Track corners both ways after matching the brightness distributions.
     * RANSAC finds a global similarity transform. Confident tracks moving
     * independently provide additional evidence for the HDR rejection mask. */
    private fun track(g0:Mat,g1:Mat,warp:Mat,ghost:Mat):Boolean {
        val a=Mat(); val b=Mat()
        val corners=MatOfPoint()
        val p=MatOfPoint2f(); val q=MatOfPoint2f(); val back=MatOfPoint2f()
        val s1=MatOfByte(); val s2=MatOfByte()
        val e1=MatOfFloat(); val e2=MatOfFloat()
        val inliers=Mat()
        try {
            Imgproc.equalizeHist(g0,a); Imgproc.equalizeHist(g1,b)
            Imgproc.goodFeaturesToTrack(a,corners,450,.012,9.0)
            if(corners.total()<15) return false
            corners.convertTo(p,CvType.CV_32F)
            Video.calcOpticalFlowPyrLK(a,b,p,q,s1,e1)
            Video.calcOpticalFlowPyrLK(b,a,q,back,s2,e2)
            val x=p.toArray(); val y=q.toArray(); val z=back.toArray()
            val f=s1.toArray(); val r=s2.toArray()
            val src=ArrayList<Point>(); val dst=ArrayList<Point>()
            for(i in x.indices) {
                if(f[i].toInt()==0 || r[i].toInt()==0 || hypot(x[i].x-z[i].x,x[i].y-z[i].y)>1.15) continue
                if(y[i].x !in 1.0..b.cols()-2.0 || y[i].y !in 1.0..b.rows()-2.0) continue
                src.add(x[i]); dst.add(y[i])
            }
            if(src.size<12) return false
            p.fromList(src); q.fromList(dst)
            val fitted=Calib3d.estimateAffinePartial2D(p,q,inliers,Calib3d.RANSAC,1.6,1500L,.995,10L)
            try {
                if(fitted.empty() || Core.countNonZero(inliers)<max(10,src.size*55/100)) return false
                val m=DoubleArray(6)
                fitted.get(0,0,m)
                if(m.any { !it.isFinite() } || hypot(m[0],m[1]) !in .975..1.025 ||
                    abs(m[1])>.115 || max(abs(m[2]),abs(m[5]))>min(a.cols(),a.rows())*.09) return false
                val flags=ByteArray(src.size)
                inliers.get(0,0,flags)
                val tiles=HashSet<Int>()
                for(i in src.indices) if(flags[i].toInt()!=0)
                    tiles.add((src[i].y*3/a.rows()).toInt()*3+(src[i].x*3/a.cols()).toInt())
                if(tiles.size<3) return false
                fitted.convertTo(warp,CvType.CV_32F)
                for(i in src.indices) if(flags[i].toInt()==0) {
                    val t=src[i]
                    val u=m[0]*t.x+m[1]*t.y+m[2]
                    val v=m[3]*t.x+m[4]*t.y+m[5]
                    val dx=dst[i].x-u; val dy=dst[i].y-v
                    if(hypot(dx,dy)<2.6) continue
                    Imgproc.line(ghost,t,Point(t.x+dx,t.y+dy),Scalar.all(255.0),15)
                }
                Imgproc.GaussianBlur(ghost,ghost,Size(15.0,15.0),3.0)
                return true
            } finally { fitted.release() }
        } finally {
            listOf(a,b,corners,p,q,back,s1,s2,e1,e2,inliers).forEach { it.release() }
        }
    }

    /** Estimate at a bounded scale. Warp the full RGB data only once. */
    fun register(base:Mat,moving:Mat):Registered? {
        if(moving.size()!=base.size()) return null
        val a=ImageOps.scaledTo(base,880)
        val b=ImageOps.resize(moving,a.size(),Imgproc.INTER_AREA)
        val g0=ImageOps.gray(a)
        val g1=ImageOps.gray(b)
        val warp=Mat.eye(2,3,CvType.CV_32F)
        val ghost=Mat.zeros(a.size(),CvType.CV_8U)
        val scale=base.cols().toDouble()/a.cols()
        a.release(); b.release()
        try {
            val tracked=try { track(g0,g1,warp,ghost) } catch(_:CvException) { false }
            val ok=tracked || try {
                Core.setIdentity(warp)
                val score=Video.findTransformECC(g0,g1,warp,Video.MOTION_EUCLIDEAN,
                    TermCriteria(TermCriteria.COUNT+TermCriteria.EPS,55,1e-5))
                score>.55 && abs(warp.get(0,1)[0])<.115
            } catch(_:CvException) { false }
            if(!ok) {
                val mtb=Photo.createAlignMTB()
                val shift=try { mtb.calculateShift(g0,g1) } finally { mtb.clear() }
                warp.put(0,0,floatArrayOf(1f,0f,-shift.x.toFloat(),0f,1f,-shift.y.toFloat()))
            }
            for(r in 0..1) {
                val displacement=warp.get(r,2)[0]*scale
                if(!displacement.isFinite() || abs(displacement)>min(base.cols(),base.rows())*.09) return null
                warp.put(r,2,floatArrayOf(displacement.toFloat()))
            }
            val out=Mat()
            try {
                Imgproc.warpAffine(moving,out,warp,base.size(),
                    Imgproc.INTER_LINEAR+Imgproc.WARP_INVERSE_MAP,Core.BORDER_CONSTANT)
                return Registered(out,if(tracked && Core.countNonZero(ghost)>0) ghost.clone() else null)
            } catch(e:Throwable) { out.release(); throw e }
        } catch(_:CvException) { return null }
        finally { g0.release(); g1.release(); warp.release(); ghost.release() }
    }
}
