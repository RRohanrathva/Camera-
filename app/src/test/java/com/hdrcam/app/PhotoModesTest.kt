package com.hdrcam.app

import com.hdrcam.app.data.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class PhotoModesTest {
    @Test fun settingsAreIndependentAndPersisted() {
        for(mode in NightProfile.entries) {
            val s=CameraSettings(hdr=HdrMode.OFF,aperture=11f,portraitBlur=false,portraitDepth=false,
                portraitPreview=false,nightProfile=mode,nightLights=false,nightLift=17)
            assertEquals(s,CameraSettings.fromJson(s.toJson()))
        }
        val old=CameraSettings.fromJson("""{"hdr":"HIGH","aperture":4.5,"ai":true}""")
        assertEquals(HdrMode.HIGH,old.hdr)
        assertEquals(NightProfile.AUTO,old.nightProfile)
        assertTrue(old.ai && old.portraitDepth && old.portraitPreview)
        assertEquals(4.5f,old.aperture,0f)
        val invalid=CameraSettings.fromJson("""{"nightLift":200,"nightProfile":"OLD","aperture":22}""")
        assertEquals(100,invalid.nightLift)
        assertEquals(16f,invalid.aperture,0f)
        assertEquals(NightProfile.AUTO,invalid.nightProfile)
    }
    @Test fun apertureBehavesLikeAnIris() {
        val ordered=PortraitOptics.stops.map(PortraitOptics::strength)
        assertEquals(1f,ordered.first(),.0001f)
        assertEquals(0f,ordered.last(),.0001f)
        assertTrue(ordered.zipWithNext().all { (a,b)-> a>b })
    }
    @Test fun onlyDepthBehindTheFocusPlaneBlurs() {
        val blur=(0..9).map { PortraitOptics.defocus(it.toFloat(),7f,1f) }
        assertEquals(1f,blur.first(),0f)
        assertTrue(blur.zipWithNext().all { (a,b)-> a>=b })
        assertTrue(blur.takeLast(3).all { it==0f })
        assertEquals(0f,PortraitOptics.defocus(Float.NaN,7f,1f),0f)
        assertEquals(0f,PortraitOptics.defocus(.1f,1f,1f),0f)
    }
    @Test fun nightFrameBudgetAlwaysStartsWithSafetyJpeg() {
        for(profile in NightProfile.entries) for(motion in listOf(false,true)) for(face in listOf(false,true))
            for(lights in listOf(false,true)) for(dark in listOf(.01f,.55f,.9f)) for(bright in listOf(0f,.01f,.1f)) {
                val plan=NightPlan.exposures(profile,dark,bright,800,motion,face,lights)
                assertEquals(0f,plan.first(),0f)
                assertTrue(plan.size in 3..12)
                assertTrue(plan.count { it==0f }>=2)
                assertEquals(lights && bright>0f,plan.any { it<0 })
                if(motion) assertEquals(3,plan.size)
                if(face) assertTrue(plan.size<=5)
            }
    }
    @Test fun tripodExtendsTheStackOnlyForSteadyScenes() {
        val counts=NightProfile.entries.associateWith { NightPlan.exposures(it,.84f,.2f,1900,false,false,true).size }
        assertEquals(12,counts[NightProfile.TRIPOD])
        assertEquals(9,counts[NightProfile.AUTO])
        assertEquals(6,counts[NightProfile.HANDHELD])
        assertEquals(3,NightPlan.exposures(NightProfile.TRIPOD,.8f,.3f,1600,true,false,true).size)
    }
    @Test fun matchedManualExposureTradesTimeForSensitivity() {
        val base=SensorReading(32_000_000,1200)
        fun manual(profile:NightProfile,moving:Boolean=false,people:Boolean=false)=
            NightPlan.matched(base,profile,moving,people,100_000,500_000_000,50,6400)!!
        val tripod=manual(NightProfile.TRIPOD)
        val handheld=manual(NightProfile.HANDHELD)
        val moving=manual(NightProfile.AUTO,true)
        assertTrue(tripod.nanos>handheld.nanos && tripod.iso<handheld.iso)
        assertTrue(moving.nanos<=16_666_667)
        assertTrue(manual(NightProfile.TRIPOD,people=true).nanos<=33_333_333)
        for(e in listOf(tripod,handheld,moving)) {
            val ev=SensorReading(e.nanos,e.iso).relativeTo(base)
            assertTrue(abs(ev!!)<.01f)
            assertEquals(0f,ExposureMeter.group(0f,ev,0f)!!,0f)
        }
    }
    @Test fun impossibleRangesUseAutoExposureFallback() {
        val base=SensorReading(40_000_000,6400)
        assertNull(NightPlan.matched(base,NightProfile.AUTO,false,false,0,1,0,0))
        assertNull(NightPlan.matched(base,NightProfile.AUTO,false,false,1,2_000_000,100,800))
        val slow=NightPlan.matched(base,NightProfile.TRIPOD,true,false,1,300_000_000,100,6400)!!
        assertEquals(40_000_000L,slow.nanos)
        assertEquals(6400,slow.iso)
    }
}
