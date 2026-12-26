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
    private val gate=guard?.let { EdgeMatte.resolve(base,it,true) }
    private val coarse=ByteArray(w)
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
    private fun motion(frame: Mat,tracks:Mat?): Mat {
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
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE,Size(7.0,7.0))
        Imgproc.dilate(a,a,kernel)
        Imgproc.GaussianBlur(a,a,Size(5.0,5.0),1.5)
        // A moving dark silhouette must not veto its whole bright neighbourhood.
        a.setTo(Scalar(0.0),invalid)
        invalid.release()
        if(tracks!=null) {
            // Track outliers remain relevant even over a clipped window.
            val flow=ImageOps.resize(tracks,a.size())
            Core.max(a,flow,a)
            flow.release()
        }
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
                if((keep[x].toInt() and 255)>=128) continue
                val a=luma(ref,3*x)
                if(a<settings.cutoff) continue
                val b=luma(other,3*x)
                if(b in 18..231 && b<a-5) hist[b]++
            }
        }
        return HighlightCurve.fit(settings.hdr,hist,ev)
    }

    /** Two-band exposure fusion. Normalised convolution excludes dark objects
     * from the broad exposure estimate. Fine detail comes from the aligned shot. */
    private fun shortBase(frame:Mat):Mat {
        val a=ImageOps.scaledTo(base,1152)
        val b=ImageOps.scaledTo(frame,1152)
        val y=ImageOps.gray(a)
        val v=ImageOps.gray(b)
        a.release(); b.release()
        try {
            y.convertTo(y,CvType.CV_32F,1.0/52,-(settings.cutoff-54.0)/52)
            Core.max(y,Scalar.all(0.0),y)
            Core.min(y,Scalar.all(1.0),y)
            v.convertTo(v,CvType.CV_32F)
            Core.multiply(v,y,v)
            for(plane in listOf(v,y)) {
                Imgproc.blur(plane,plane,Size(15.0,15.0))
                Imgproc.blur(plane,plane,Size(15.0,15.0))
            }
            Core.max(y,Scalar.all(.001),y)
            Core.divide(v,y,v)
            v.convertTo(v,CvType.CV_8U)
            return ImageOps.resize(v,base.size())
        } finally { v.release(); y.release() }
    }

    @JvmOverloads
    fun merge(frame: Mat, ev: Float,tracks:Mat?=null) {
        val lift = ev > 0
        if (lift && !smart) return
        val curve=if(lift) null else toneCurve(frame,ev)
        val moving = motion(frame,tracks)
        var coarseFrame:Mat?=null
        try {
            val band=if(lift) null else shortBase(frame)
            coarseFrame=band
            val balance=HdrFinish.balance(base,frame,moving,settings.color)
            // Camera JPEGs are already tone mapped. Limit the compensation for the dark reference.
            val gain = 2f.pow(abs(ev)*.26f)
            for (y in 0 until h) {
                base.get(y,0,ref); frame.get(y,0,other); output.get(y,0,dst)
                moving.get(y,0,delta); gate?.get(y,0,keep); band?.get(y,0,coarse)
                for (x in 0 until w) {
                    val index = y*w+x
                    val i = 3*x
                    val a = luma(ref,i)
                    val b = luma(other,i)
                    val lock=keep[x].toInt() and 255
                    if(!lift && a>=settings.cutoff) {
                        candidates++
                        if(lock==255) protectedSamples++
                        else if(b>=a-3 || b>=248) noDarkerData++
                    }
                    if (lock==255) continue
                    val prior=confidence[index].toInt() and 255
                    val movement = (((delta[x].toInt() and 255)-23)/55f).coerceIn(0f,1f)
                    if (movement>=1 || b<=4) continue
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
                        val shoulder=ShotPlan.shoulder(a,peak,settings)
                        val broad=if(smart) max(shoulder,((a-184)/71f).coerceIn(0f,1f)) else shoulder
                        if(broad<=0f) continue
                        val detail=ShotPlan.highlightWeight(a,peak,settings,false,0f)
                        val low=coarse[x].toInt() and 255
                        val lowTone=curve!![if(low==0) b else low]
                        val texture=(curve[b]-lowTone)
                        // Only the detail band sees the narrower clipping curve.
                        // Scale the smooth pedestal less aggressively for flat highlights.
                        val pedestal=(lowTone-a).coerceIn(-94f,0f)
                        target=(a+pedestal*.82f+texture*(.70f+.30f*detail))
                            .coerceIn(a*.48f,a.toFloat())
                        val floor=if(extreme) .16f else .30f
                        val signal=((b*gain/a-floor+.045f)/.09f).coerceIn(0f,1f)
                        weight=broad*(1-movement)*signal*signal*(3-2*signal)
                        weight*=((a-b-3)/18f).coerceIn(0f,1f)
                        val wellExposed=min((b-7)/58f,(247-b)/75f).coerceIn(0f,1f)
                        if(wellExposed<=0f) continue
                        quality=(wellExposed*wellExposed*78f).roundToInt().coerceAtLeast(1)
                        weight *= settings.recovery/100f
                        weight *= ((247-b)/18f).coerceIn(0f,1f)
                        weight *= ((b-7)/25f).coerceIn(0f,1f)
                    }
                    // Limit chroma amplification on extremely dark samples without
                    // turning a white light source into a grey hole.
                    weight *= 1f-lock/255f
                    val scale = (target/b).coerceIn(.6f,3.1f)
                    if (weight < .001f || abs(target-a)*weight<.5f) continue
                    val mix=quality.toFloat()/(quality+prior)
                    for (c in i..i+2) {
                        val original = ref[c].toInt() and 255
                        val value = target + ((other[c].toInt() and 255)-b)*scale + balance[c-i]*target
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
        } finally { moving.release(); coarseFrame?.release() }
    }
    fun finish() {
        if(recovered+shadows>0 && settings.noise) HdrFinish.clean(output,confidence)
    }
    override fun close() { gate?.release() }
}
