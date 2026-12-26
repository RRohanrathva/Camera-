package com.hdrcam.app.data

import kotlin.math.*

enum class PortraitMode(val label:String) {
    AUTO("Auto"), SINGLE("Single Subject"), GROUP("Group"), OBJECT("Object")
}

/** Finder coordinates are already relative to the uncropped, zoomed preview. */
data class PortraitPoint(val x:Float,val y:Float) {
    companion object {
        fun read(x:Float,y:Float)=if(x in 0f..1f && y in 0f..1f) PortraitPoint(x,y) else null

        fun fromPreview(x:Float,y:Float,front:Boolean,previewAspect:Float,photoAspect:Float):PortraitPoint {
            val crop=Crop.center(photoAspect,previewAspect)
            // Mirroring of the saved photo is applied only after bokeh.
            return PortraitPoint(crop.x(if(front) 1f-x else x).coerceIn(0f,1f),
                crop.y(y).coerceIn(0f,1f))
        }
    }
}

enum class NightProfile(val label:String) {
    AUTO("Auto"), HANDHELD("Handheld"), TRIPOD("Tripod")
}

data class NightExposure(val nanos:Long,val iso:Int)

object NightPlan {
    /** Keep the published zero-EV JPEG first. Short exposures are reserved for
     * neon and lamps. All normal frames can still be aligned and averaged. */
    fun exposures(profile:NightProfile, dark:Float, bright:Float, iso:Int, moving:Boolean,
                  people:Boolean, protectLights:Boolean): List<Float> = buildList {
        val dim=dark>.42f || iso>=800
        val veryDark=dark>.68f || iso>=1600
        val count=when {
            moving -> 3
            people -> if(dim) 5 else 4
            profile==NightProfile.TRIPOD -> if(veryDark) 12 else if(dim) 10 else 7
            profile==NightProfile.HANDHELD -> if(dim) 6 else 4
            veryDark -> 9
            dim -> 7
            else -> 5
        }
        val lights=protectLights && bright>.0006f
        add(0f)
        if(lights) add(if(bright>.02f) -3f else -2f)
        if(lights && !moving && count>=7 && bright>.012f) add(-1.5f)
        while(size<count) add(0f)
    }

    /** Change shutter time in exchange for ISO, staying at reference brightness.
     * Bound by manual sensor limits, including a low max ISO on some lenses. */
    fun matched(base:SensorReading, profile:NightProfile, moving:Boolean, people:Boolean,
                minNs:Long,maxNs:Long,minIso:Int,maxIso:Int):NightExposure? {
        if(minNs<=0 || minNs>maxNs || minIso<=0 || minIso>maxIso ||
            base.iso<=0 || base.nanos<=0) return null
        val light=base.nanos.toDouble()*base.iso
        val floor=max(minNs,ceil(light/maxIso).toLong())
        val ceiling=min(maxNs,(light/minIso).toLong())
        if(floor>ceiling) return null
        val cap=when {
            moving -> 16_666_667L
            people -> 33_333_333L
            profile==NightProfile.TRIPOD -> 250_000_000L
            profile==NightProfile.HANDHELD -> 41_666_667L
            else -> 66_666_667L
        }
        val factor=when {
            moving || people -> 1.0
            profile==NightProfile.TRIPOD -> 6.0
            profile==NightProfile.HANDHELD -> 1.25
            else -> 2.0
        }
        val time=min(cap,(base.nanos*factor).toLong()).coerceIn(floor,ceiling)
        val gain=(light/time).roundToInt().coerceIn(minIso,maxIso)
        if(abs(log2(time.toDouble()*gain/light))>.12) return null
        return NightExposure(time,gain)
    }
}

object PortraitOptics {
    val stops=listOf(1.4f,1.6f,1.8f,2f,2.2f,2.5f,2.8f,3.2f,3.5f,4f,4.5f,5.6f,6.3f,8f,11f,16f)
    fun strength(aperture:Float):Float {
        val f=aperture.coerceIn(1.4f,16f)
        return ((1.4f/f-.0875f)/.9125f).coerceIn(0f,1f).pow(.67f)
    }

    // Inverse depth grows towards the camera. Keep the focal plane and
    // everything in front of it sharp. Use a smooth transition behind it.
    fun defocus(z:Float,focus:Float,far:Float):Float {
        val range=focus-far
        if(!range.isFinite() || range<.0001f || !z.isFinite()) return 0f
        val x=(((focus-z)/range-.075f)/.925f).coerceIn(0f,1f)
        return x*x*(3f-2f*x)
    }
}
