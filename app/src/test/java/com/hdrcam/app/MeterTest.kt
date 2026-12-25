package com.hdrcam.app

import com.hdrcam.app.data.*
import org.junit.Assert.*
import org.junit.Test

class MeterTest {
    @Test fun readsActualGainAndShutter() {
        val base=SensorReading(16_000_000,200,200)
        assertEquals(-4f,SensorReading(2_000_000,200,100).relativeTo(base)!!,.001f)
        assertNull(SensorReading(0,100).relativeTo(base))
        assertNull(base.relativeTo(null))
        assertEquals(-2f,ExposureMeter.group(-5.5f,-2.04f,-5.5f)!!,0f)
        assertEquals(-2f,ExposureMeter.group(-4f,null,-2f)!!,0f)
    }
    @Test fun discardsWrongDirectionAndDuplicates() {
        assertNull(ExposureMeter.group(-4f,0f,-4f))
        assertNull(ExposureMeter.group(-4f,1f,-4f))
        assertNull(ExposureMeter.group(1f,-1f,1f))
        assertNull(ExposureMeter.group(0f,-2f,0f))
        assertNull(ExposureMeter.group(-4f,null,0f))
        assertEquals(0f,ExposureMeter.group(0f,.07f,0f)!!,0f)
    }
    @Test fun autoAvoidsUnnecessaryPicturesAndRespectsManual() {
        val auto=CameraSettings(hdr=HdrMode.AUTO)
        assertEquals(listOf(0f),ShotPlan.exposures(auto,0f,.50f,false))
        assertEquals(HdrMode.NORMAL,ExposureMeter.autoLevel(.001f,0f,Scene.GENERAL))
        assertEquals(HdrMode.HIGH,ExposureMeter.autoLevel(.02f,.1f,Scene.LANDSCAPE))
        assertEquals(HdrMode.EXTREME,ExposureMeter.autoLevel(.04f,.1f,Scene.PORTRAIT))
        assertTrue(ShotPlan.exposures(auto.copy(underExposure=UnderExposure.EV2),0f,0f,false).contains(-2f))
        assertEquals(listOf(0f,-4f),ShotPlan.exposures(auto,.12f,.3f,true))
    }
    @Test fun meterRespondsToClippingInProbe() {
        val scene=LightSample.measure(intArrayOf(0xffffff,0xeeeeee,0x000000,0x808080))!!
        assertEquals(.5f,scene.bright,0f)
        assertEquals(.25f,scene.white,0f)
        assertEquals(.25f,scene.dark,0f)
        assertEquals(-7f,ExposureMeter.refineDeepStop(scene,scene,-5.5f),0f)
        assertEquals(-3f,ExposureMeter.refineDeepStop(scene,LightSample(0f,1f,0f),-5.5f),0f)
        assertEquals(-4f,ExposureMeter.refineDeepStop(scene,scene,-4f),0f)
        assertEquals(-5f,ExposureMeter.refineDeepStop(scene,null,-5f),0f)
        assertNull(LightSample.measure(intArrayOf()))
    }
    @Test fun onlyMeterBrightRegionsInSensorCoordinates() {
        val jpeg=IntArray(80*120) { 0x808080 }
        assertNull(LightSample.measure(jpeg,80,90)!!.hotspot)
        for(y in 15 until 30) for(x in 60 until 70) jpeg[80*y+x]=0xffffff
        val sensor=LightSample.measure(jpeg,80,90)!!.hotspot!!
        assertEquals(.1875f,sensor.first,0f)
        assertEquals(.1875f,sensor.second,0f)
        val other=LightSample.measure(jpeg,80,270)!!.hotspot!!
        assertEquals(.8125f,other.first,0f)
        assertEquals(.8125f,other.second,0f)
    }
    @Test fun toneRampsRemainOrderedInBrightSky() {
        val hist=IntArray(256) { if(it in 150..225) 9 else 0 }
        for(level in listOf(HdrMode.NORMAL,HdrMode.HIGH,HdrMode.EXTREME)) {
            val curve=HighlightCurve.fit(level,hist,-5.5f)
            for(i in 1..255) assertTrue(curve[i] > curve[i-1])
            assertTrue(curve[230]<245)
            if(level==HdrMode.EXTREME) assertTrue(curve[220]-curve[180]>30f)
        }
    }
    @Test fun retouchPresetsPreserveGeometry() {
        for(p in BeautyPreset.entries) {
            val v=p.values
            assertEquals(0,v.cheeks+v.chin+v.head+v.eyeSize+v.nose)
            val s=CameraSettings(beauty=v,beautyOn=true)
            assertEquals(s,CameraSettings.fromJson(s.toJson()))
        }
        val old=CameraSettings.fromJson("""{"smooth":30}""")
        assertEquals(0,old.beauty.shine)
        assertEquals(0,old.beauty.textureKeep)
    }
    @Test fun stationaryLowLightPortraitStacksMoreExposures() {
        val settings=CameraSettings(hdr=HdrMode.OFF,ai=true)
        assertEquals(List(5){0f},ShotPlan.exposures(settings,.3f,.25f,false,Scene.PORTRAIT,640))
        assertEquals(listOf(0f),ShotPlan.exposures(settings,.3f,.25f,true,Scene.PORTRAIT,640))
    }
}
