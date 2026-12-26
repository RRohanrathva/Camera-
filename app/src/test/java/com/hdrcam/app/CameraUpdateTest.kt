package com.hdrcam.app

import com.hdrcam.app.camera.FrameStabilizer
import com.hdrcam.app.data.*
import com.hdrcam.app.processor.PortraitMasks
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class CameraUpdateTest {
    @Test fun settingsSurviveRestartAndLensSwitch() {
        for(level in Steady.entries) for(band in AntiBanding.entries) for(grid in GridMode.entries) {
            val s=CameraSettings(mirrorSelfie=true,grid=grid,antiBanding=band,steady=level,
                beautyClean=false,beauty=BeautyValues(underEye=75,jaw=23))
            assertEquals(s,CameraSettings.fromJson(s.toJson()))
            assertTrue(s.forLens(true).mirrorSelfie)
            assertFalse(s.forLens(false).mirrorSelfie)
        }
        val migrated=CameraSettings.fromJson("""{"ois":false,"grid":"THIRDS","beautyOn":true}""")
        assertFalse(migrated.oisPriority)
        assertEquals(GridMode.THIRDS,migrated.grid)
        assertFalse(migrated.mirrorSelfie)
        assertEquals(0,migrated.beauty.jaw)
    }

    @Test fun switchingBeautyBackOnAfterResetRecoversAnActivePreset() {
        val empty=CameraSettings(beauty=BeautyValues(),density=0)
        val enabled=empty.setRetouch(true)
        assertTrue(enabled.beautyOn && enabled.density>0 && enabled.beauty.smooth>0)
        assertEquals(enabled,enabled.setRetouch(false).setRetouch(true))
    }

    @Test fun bandingMustBeSupported() {
        val modes=listOf(AntiBanding.AUTO,AntiBanding.HZ50)
        assertEquals(AntiBanding.HZ50,AntiBanding.HZ50.resolve(modes))
        assertEquals(AntiBanding.AUTO,AntiBanding.HZ60.resolve(modes))
        assertNull(AntiBanding.HZ60.resolve(emptyList()))
    }

    @Test fun wideLensUsesSensorSizeAndCorrectCameraScale() {
        assertNull(LensScale.relative(5f,8f,2f,2f)) // small-sensor macro
        assertNull(LensScale.relative(5f,8f,0f,6f))
        val ratio=checkNotNull(LensScale.relative(5f,8f,1.5f,4f))
        assertEquals(.6f,ratio,1e-5f)
        assertEquals(1.5f,LensScale.digital(.9f,ratio,1f,4f),1e-5f)
        for(z in listOf(1f,1.5f,2f,3.8f)) assertEquals(z,LensScale.digital(z,1f,.6f,4f),1e-5f)
    }

    @Test fun beautyCanStackWithAiAndHdrOff() {
        val s=CameraSettings(ai=false,hdr=HdrMode.OFF,beautyOn=true)
        fun count(settings:CameraSettings,moving:Boolean=false) =
            ShotPlan.exposures(settings,.1f,.7f,moving,Scene.PORTRAIT,1600).size
        assertEquals(8,count(s))
        assertEquals(4,count(s.copy(quality=Quality.BALANCED)))
        assertEquals(1,count(s,true))
        assertEquals(1,count(s.copy(beautyClean=false)))
        assertEquals(1,count(s.copy(stack=false)))
        assertEquals(1,count(s.copy(noise=false)))
        assertEquals(1,count(s.copy(beautyOn=false)))
        val plan=ShotPlan.exposures(s.copy(hdr=HdrMode.EXTREME),.25f,.7f,false,Scene.PORTRAIT,1600)
        assertTrue(plan.size<=12 && plan.any { it<0 })
    }

    @Test fun tightPortraitMayFillMoreThan98Percent() {
        assertTrue(PortraitMasks.valid(FloatArray(10000) { if(it<60) 0f else .99f }))
        assertFalse(PortraitMasks.valid(FloatArray(10000) { 1f }))
        assertFalse(PortraitMasks.valid(FloatArray(10000)))
    }

    private val w=FrameStabilizer.W
    private val h=FrameStabilizer.H
    private val rng=Random(492)
    private val reference=IntArray(w*h) { rng.nextInt(20,220) }
    private fun shifted(x:Int,y:Int,light:Int=0) = IntArray(w*h) { i ->
        reference[Math.floorMod(i/w-y,h)*w+Math.floorMod(i%w-x,w)]+light
    }
    @Test fun followsGlobalMotionInBothDirectionsAndIgnoresBrightness() {
        var previous=-1f
        for(level in Steady.entries) {
            val engine=FrameStabilizer(level)
            engine.push(reference,1_000_000_000L)
            engine.push(shifted(3,-2,15),1_033_333_333L)
            val x=engine.tx*w
            if(level==Steady.OFF) assertEquals(0f,x,0f) else {
                assertTrue("wrong sign or gain $level $x",x in 1.9f..3.05f)
                assertTrue(engine.ty*h in -2.1f.. -1.3f)
            }
            assertTrue(x>previous)
            previous=x
        }
    }
    @Test fun noDriftOnFlatSceneAndNoBlackCornersDuringPan() {
        for(level in Steady.entries) {
            val engine=FrameStabilizer(level)
            val margin=(1f-1f/level.crop)/2
            for(i in 1..60) {
                engine.push(shifted(4*i,3*i),i*33_333_333L)
                assertTrue(abs(engine.tx)<=margin+.00001f && abs(engine.ty)<=margin+.00001f)
            }
            engine.push(IntArray(w*h),3_000_000_000L)
            engine.push(IntArray(w*h) { 127 },3_033_333_333L)
            assertEquals(0f,engine.tx,0f)
            assertEquals(0f,engine.ty,0f)
        }
    }
}
