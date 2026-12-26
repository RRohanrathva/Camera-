package com.hdrcam.app

import com.hdrcam.app.data.*
import com.hdrcam.app.processor.PortraitSelection.Region
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class PortraitFocusTest {
    @Test fun activeSettingsSurviveAQueuedShot() {
        for(m in PortraitMode.entries) for(ultra in listOf(false,true)) {
            val s=CameraSettings(portraitMode=m,portraitUltra=ultra,photoSizes=mapOf("rear" to "16"))
            assertEquals(s,CameraSettings.fromJson(s.toJson()))
        }
        assertEquals(PortraitMode.AUTO,CameraSettings.fromJson("{}").portraitMode)
        assertTrue(CameraSettings.fromJson("{}").portraitUltra)
    }
    @Test fun aimInSensorCoordinatesMirrorsOnlyOnce() {
        assertNull(PortraitPoint.read(-1f,-1f))
        assertNull(PortraitPoint.read(.2f,Float.NaN))
        val front=PortraitPoint.fromPreview(.1f,.25f,true,.75f,.75f)
        assertEquals(.9f,front.x,.0001f)
        assertEquals(.25f,front.y,.0001f)
        val rear=PortraitPoint.fromPreview(.1f,.25f,false,9f/16,.75f)
        assertEquals(.2f,rear.x,.0001f)
        assertEquals(.25f,rear.y,.0001f)
    }
    @Test fun aTapCanSelectASmallerPersonBehindTheMainOne() {
        val person=Region(180,100,220,310,FloatArray(220*310) { 1f })
        val other=Region(30,100,65,150,FloatArray(65*150) { 1f })
        val point=PortraitPoint(.1f,.35f)
        assertTrue(person.rank(640,480,null)>other.rank(640,480,null))
        assertTrue(other.rank(640,480,point)>person.rank(640,480,point))
        assertTrue(other.rank(640,480,PortraitPoint(.8f,.5f)).isInfinite())
    }
    @Test fun shoulderHasNoSwitchWhenAChannelClips() {
        for(hdr in listOf(HdrMode.NORMAL,HdrMode.HIGH,HdrMode.EXTREME)) {
            val s=CameraSettings(hdr=hdr)
            for(tint in listOf(0,22,48)) {
                val blend=(196..255).map { ShotPlan.shoulder(it-tint,it,s) }
                assertTrue(blend.zipWithNext().all { (a,b) -> b>=a && abs(b-a)<.055f })
            }
            assertEquals(0f,ShotPlan.shoulder(154,255,s),0f)
        }
    }
}
