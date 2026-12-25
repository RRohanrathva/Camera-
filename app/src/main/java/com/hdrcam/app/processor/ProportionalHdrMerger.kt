package com.hdrcam.app.processor

import com.hdrcam.app.data.*
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.*

/** Merge in strips. Every frame is compared with the untouched reference, never
 * with the partially processed output. Blend multiple short exposures in
 * proportion to usable signal, tapering off near both clipping and the noise floor. */
class ProportionalHdrMerger(private val base: Mat, guard: Mat?, private val settings: CameraSettings) : AutoCloseable {
    val output = base.clone()
    private val w = base.cols()
    private val h = base.rows()
    private val gate = guard?.let {
        val g = Mat()
        it.convertTo(g,CvType.CV_8U,255.0)
        ImageOps.resize(g,base.size()).also { g.release() }
    }
    // Feather on the background side only. The original binary veto is checked first.
    private val fringe=guard?.let {
        val softened=Mat()
        Imgproc.GaussianBlur(it,softened,Size(7.0,7.0),1.25)
        softened.convertTo(softened,CvType.CV_8U,255.0)
        ImageOps.resize(softened,base.size()).also { softened.release() }
    }
    private val edge=ByteArray(w)
    private val confidence=ByteArray(w*h)
    var recovered=0
        private set
    var shadows=0
        private set
    var candidates=0L
        private set
    var protectedSamples=0L
        private set
    var noDarkerData=0L
        private set
    private val extreme=settings.hdr==HdrMode.EXTREME
    private val high=settings.hdr==HdrMode.HIGH
    private val ref = ByteArray(w*3)
    private val other = ByteArray(w*3)
    private val dst = ByteArray(w*3)
    private val keep = ByteArray(w)
    private val delta = ByteArray(w)
    private val smart = settings.style == HdrStyle.SMART

    /** Detect local changes after mapping the two luminance distributions together.
     * A dilation keeps moving edges out of the merge, including the clipped side. */
    private fun motion(frame: Mat): Mat {
        fun mono(m: Mat): Mat {
            val scaled = ImageOps.scaledTo(m,1024)
            val gray = ImageOps.gray(scaled)
            scaled.release()
            Imgproc.GaussianBlur(gray,gray, Size(5.0,5.0),0.0)
            return gray
        }
        val a = mono(base)
        val b = mono(frame)
        // Clipped pixels contain no texture. Exclude them from the motion comparison
        // so that real detail in a darker sky is not mistaken for movement.
        val invalid=Mat()
        val clipped=when { extreme -> settings.cutoff-6; high -> settings.cutoff-2; else -> 248 }
        Core.inRange(a,Scalar(clipped.toDouble()),Scalar(255.0),invalid)
        Imgproc.equalizeHist(a,a)
        Imgproc.equalizeHist(b,b)
        Core.absdiff(a,b,a)
        a.setTo(Scalar(0.0),invalid)
        invalid.release()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE,Size(7.0,7.0))
        Imgproc.dilate(a,a,kernel)
        Imgproc.GaussianBlur(a,a,Size(5.0,5.0),1.5)
        return ImageOps.resize(a,base.size()).also { a.release(); b.release(); kernel.release() }
    }

    private fun luma(a: ByteArray, i: Int) =
        (54*(a[i].toInt() and 255)+183*(a[i+1].toInt() and 255)+19*(a[i+2].toInt() and 255)+128) shr 8

    private fun toneCurve(frame:Mat,ev:Float):FloatArray {
        val hist=IntArray(256)
        val stride=maxOf(1,maxOf(w,h)/420)
        for (y in 0 until h step stride) {
            base.get(y,0,ref)
            frame.get(y,0,other)
            gate?.get(y,0,keep)
            for(x in 0 until w step stride) {
                if(keep[x].toInt()!=0) continue
                val a=luma(ref,3*x)
                if(a<settings.cutoff) continue
                val b=luma(other,3*x)
                if(b in 18..231 && b<a-5) hist[b]++
            }
        }
        return HighlightCurve.fit(settings.hdr,hist,ev)
    }

    fun merge(frame: Mat, ev: Float) {
        val lift = ev > 0
        if (lift && !smart) return
        val curve=if(lift) null else toneCurve(frame,ev)
        val moving = motion(frame)
        try {
            // Camera JPEGs are already tone mapped. Limit the compensation for the dark reference.
            val gain = 2f.pow(abs(ev)*.26f)
            for (y in 0 until h) {
                base.get(y,0,ref); frame.get(y,0,other); output.get(y,0,dst)
                moving.get(y,0,delta); gate?.get(y,0,keep); fringe?.get(y,0,edge)
                for (x in 0 until w) {
                    val index = y*w+x
                    val i = 3*x
                    val a = luma(ref,i)
                    val b = luma(other,i)
                    if(!lift && a>=settings.cutoff) {
                        candidates++
                        if(keep[x].toInt()!=0) protectedSamples++
                        else if(b>=a-3 || b>=248) noDarkerData++
                    }
                    if (keep[x].toInt()!=0) continue
                    val prior=confidence[index].toInt() and 255
                    val movement = (((delta[x].toInt() and 255)-23)/55f).coerceIn(0f,1f)
                    if (movement>=1 || b<=4 || (!lift && b*gain<a*(if(extreme) .16f else .30f))) continue
                    var quality=1
                    var weight: Float
                    var target: Float
                    if (lift) {
                        if (prior>0 || a>=95 || b <= a+2 || b>=223) continue
                        weight = .65f*(1-a/95f)*(1-movement)
                        target = min(a+48f,b.toFloat())
                    } else {
                        if (b>=248 || b>=a-3) continue
                        val r = ref[i].toInt() and 255
                        val g = ref[i+1].toInt() and 255
                        val blue = ref[i+2].toInt() and 255
                        val peak = maxOf(r,g,blue)
                        // Channel clipping matters in vivid skies, too.
                        val signal = if (peak>=254 && a>175) max(a, (a+3*peak)/4) else a
                        val clippedWeight=ShotPlan.highlightWeight(signal,peak,settings,false,movement)
                        weight=if(smart) max(clippedWeight,((signal-184)/71f).coerceIn(0f,1f)*(1-movement))
                            else clippedWeight
                        if (weight<=0) continue
                        target=min(a.toFloat(),curve!![b].coerceAtLeast(a*.48f))
                        val wellExposed=min((b-7)/58f,(247-b)/75f).coerceIn(0f,1f)
                        if(wellExposed<=0f) continue
                        quality=(wellExposed*wellExposed*78f).roundToInt().coerceAtLeast(1)
                        weight *= settings.recovery/100f
                        weight *= ((247-b)/18f).coerceIn(0f,1f)
                        weight *= ((b-7)/25f).coerceIn(0f,1f)
                    }
                    // Limit chroma amplification on extremely dark samples without
                    // turning a white light source into a grey hole.
                    weight *= 1f-(edge[x].toInt() and 255)/255f
                    val scale = (target/b).coerceIn(.6f,3.1f)
                    if (weight < .01f || abs(target-a)*weight<1f) continue
                    val mix=quality.toFloat()/(quality+prior)
                    for (c in i..i+2) {
                        val original = ref[c].toInt() and 255
                        val value = target + ((other[c].toInt() and 255)-b)*scale
                        val old=dst[c].toInt() and 255
                        val proposal=original+(value-original)*weight
                        dst[c]=(old+(proposal-old)*mix).roundToInt().coerceIn(0,255).toByte()
                    }
                    if(prior==0) {
                        if(lift) shadows++ else recovered++
                    }
                    confidence[index]=minOf(255,prior+quality).toByte()
                }
                output.put(y,0,dst)
            }
        } finally { moving.release() }
    }
    override fun close() { gate?.release(); fringe?.release() }
}
