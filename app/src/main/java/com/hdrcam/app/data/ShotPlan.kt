package com.hdrcam.app.data

import kotlin.math.*

/** normalized coordinates on the un-cropped, upright camera buffer. */
data class Crop(val left: Float, val top: Float, val width: Float, val height: Float) {
    fun x(u: Float) = left + u * width
    fun y(v: Float) = top + v * height
    companion object {
        fun center(source: Float, target: Float): Crop {
            val w = (target / source).coerceIn(.001f, 1f)
            val h = (source / target).coerceIn(.001f, 1f)
            return Crop((1-w)/2, (1-h)/2, w, h)
        }
    }
}
fun FrameRatio.portrait(screen: Float): Float = when (this) {
    FrameRatio.STANDARD -> .75f
    FrameRatio.SQUARE -> 1f
    FrameRatio.WIDE -> 9f/16f
    FrameRatio.FULL -> screen.coerceIn(.3f, 1f)
}

object ShotPlan {
    // Frame 0 is always the safety JPEG. Equal EV groups are stacked before tone mapping.
    fun exposures(s: CameraSettings, clipped: Float, shadows: Float, moving: Boolean,
                  scene:Scene=Scene.GENERAL, iso:Int=100): List<Float> = buildList {
        if (s.hdr==HdrMode.AUTO) {
            val level=ExposureMeter.autoLevel(clipped,shadows,if(s.sceneDetection) scene else Scene.GENERAL,
                s.underExposure!=UnderExposure.AUTO)
            addAll(exposures(s.copy(hdr=level),clipped,shadows,moving,scene,iso))
            return@buildList
        }
        add(0f)
        val type=if(s.sceneDetection) scene else Scene.GENERAL
        val people=type==Scene.PORTRAIT || type==Scene.GROUP
        val motion=moving || type==Scene.MOVEMENT
        val darkScene=shadows>.23f || iso>=400 || type==Scene.LOW_LIGHT
        if (s.stack && (s.ai && s.aiStrength>0 || s.cleanBeauty && darkScene)) {
            val limit=s.aiProfile.maxFrames
            val n=when {
                motion && (s.motionGuard || s.cleanBeauty) -> 1
                darkScene && s.cleanBeauty -> when {
                    s.quality==Quality.BALANCED -> 4
                    s.quality==Quality.HIGH -> 5
                    iso>=1250 || shadows>.55f -> 8
                    else -> 6
                }
                people && darkScene -> minOf(5,limit)
                people -> minOf(3,limit)
                darkScene -> limit
                else -> minOf(3,limit)
            }
            repeat(n-1) { add(0f) }
        }
        if (s.hdr==HdrMode.OFF) return@buildList
        val manual=s.underExposure!=UnderExposure.AUTO
        // Extreme always probes for highlights. A small preview can hide a window.
        val bright=manual || clipped>.0003f || s.hdr==HdrMode.EXTREME
        val lift=s.style==HdrStyle.SMART && shadows>.12f && !motion
        val stops=when {
            manual -> s.underExposure.ev
            clipped>.18f -> -4f
            clipped>.055f || type==Scene.BACKLIGHT -> -3f
            clipped>.012f || type==Scene.LANDSCAPE -> -2f
            else -> -1.5f
        }
        val maxExtra=when(s.hdr) {
            HdrMode.OFF, HdrMode.AUTO -> 0
            HdrMode.NORMAL -> 2
            HdrMode.HIGH -> 4
            HdrMode.EXTREME -> if(darkScene || clipped>.055f || type==Scene.NATURE || type==Scene.LANDSCAPE) 8 else 6
        }
        val budget=minOf(12-size,when {
            motion -> 1
            people -> minOf(3,maxExtra)
            else -> maxExtra
        })
        if(bright) {
            val slots=budget - if(lift) 1 else 0
            val ladder=when {
                manual || s.hdr==HdrMode.NORMAL -> listOf(stops)
                s.hdr==HdrMode.HIGH -> listOf(minOf(stops,-3f),-1.5f)
                else -> {
                    // Spend the first short exposure on the window, even when
                    // movement leaves room for just one extra capture.
                    val deep=if(clipped>.045f || type==Scene.BACKLIGHT) -5.5f else -5f
                    if(slots==2) listOf(-4f,-2f)
                    else listOf(-4f,-2f,deep)
                }
            }
            repeat(slots) { add(ladder[it%ladder.size]) }
        }
        if(lift) add(if(shadows>.40f) 1.5f else 1f)
    }

    /** The device ISP may roll an entire clipped window down to 245–249.
     * Feather just the top of the tonal range, after the hard subject veto. */
    fun highlightWeight(luma:Int,peak:Int,settings:CameraSettings,protected:Boolean,movement:Float):Float {
        if(protected || movement>=1f) return 0f
        if(settings.hdr==HdrMode.NORMAL || settings.hdr==HdrMode.OFF || settings.hdr==HdrMode.AUTO)
            return highlightWeight(luma,peak,settings.cutoff,false,movement)
        val margin=if(settings.hdr==HdrMode.EXTREME) 8 else 4
        val floor=settings.cutoff-margin
        if(luma<=floor) return 0f
        val end=minOf(255,settings.cutoff+if(settings.hdr==HdrMode.EXTREME) 6 else 9)
        val x=((luma-floor).toFloat()/(end-floor)).coerceIn(0f,1f)
        return x*x*(3f-2f*x)*ramp(peak,232,244)*(1f-movement)
    }

    private fun ramp(value:Int,low:Int,high:Int):Float {
        val t=((value-low).toFloat()/(high-low)).coerceIn(0f,1f)
        return t*t*(3f-2f*t)
    }

    // A wide shoulder for low frequencies. A single saturated channel enters
    // continuously rather than changing the luma formula at a fixed code value.
    fun shoulder(luma:Int,peak:Int,s:CameraSettings):Float {
        val extra=when(s.hdr) { HdrMode.EXTREME -> 9; HdrMode.HIGH -> 5; else -> 0 }
        val white=ramp(luma,s.cutoff-30-extra,254-extra)
        val color=ramp(peak,218-extra,255)*ramp(luma,176,236)
        return max(white,color*.8f)
    }


    fun highlightWeight(luma: Int, peak: Int, cutoff: Int, protected: Boolean, movement: Float): Float {
        if (protected || movement >= 1f || luma <= cutoff) return 0f
        val t = ((luma - cutoff).toFloat() / (255 - cutoff).coerceAtLeast(1)).coerceIn(0f,1f)
        return t*t*(3f-2f*t) * ramp(peak,248,255) * (1f - movement.coerceAtLeast(0f))
    }
}
