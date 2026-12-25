package com.hdrcam.app

import com.hdrcam.app.data.*
import org.junit.Assert.*
import org.junit.Test

class PhotoSizesTest {
    private val standard=PhotoSpec(4000,3000)
    private val binned=PhotoSpec(4080,3060)
    private val maximum=PhotoSpec(8160,6120,maxMode=true)
    private val wide=PhotoSpec(3840,2160)
    private val small=PhotoSpec(2048,1536)

    @Test fun defaultUsesOriginalRegularFourThirdsPolicy() {
        val choices=PhotoCatalog(listOf(maximum,wide,small,standard,binned,PhotoSpec(4608,3456)))
        assertEquals(binned,choices.auto)
        assertEquals(maximum,choices.options.first())
        assertEquals("12.5",binned.mp)
        assertEquals("12",standard.mp)
        assertEquals("49.9",maximum.mp)
        assertNull(choices.find("8000x6000"))
        assertEquals(maximum,choices.find("8160x6120"))
        assertNull(choices.find(null))
    }

    @Test fun preferFasterDefaultPixelModeWhenStreamsOverlap() {
        val slow=PhotoSpec(5120,3840,slow=true)
        val choices=PhotoCatalog(listOf(standard.copy(maxMode=true),slow,standard.copy(slow=true),
            slow.copy(maxMode=true),PhotoSpec(0,0),standard,PhotoSpec(640,480)))
        assertEquals(listOf(slow,standard),choices.options)
        assertEquals(standard,choices.auto)
        assertTrue(slow.serial)
        assertTrue(maximum.serial)
        assertFalse(standard.serial)
    }

    @Test fun limitedCamerasAlwaysHaveAValidFallback() {
        val tiny=PhotoSpec(640,480)
        val front=PhotoCatalog(listOf(tiny,PhotoSpec(320,240)))
        assertEquals(tiny,front.auto)
        assertEquals(2,front.options.size)
        assertEquals(wide,PhotoCatalog(listOf(wide,maximum)).auto)
        assertNull(front.find(standard.key))
    }

    @Test fun exactDimensionsSurviveRounding() {
        val almost=PhotoSpec(4000,3008)
        val options=PhotoCatalog(listOf(almost,standard))
        assertEquals(almost.mp,standard.mp)
        assertEquals(standard,options.find(standard.key))
        assertEquals(almost,options.find(almost.key))
    }

    @Test fun perCameraSelectionSurvivesJsonAndOlderVersionsStartOnAuto() {
        val prefs=CameraSettings(photoSizes=mapOf("0" to binned.key, "front" to small.key),
            hdr=HdrMode.EXTREME,videoFps=60,nightProfile=NightProfile.HANDHELD)
        val read=CameraSettings.fromJson(prefs.toJson())
        assertEquals(prefs,read)
        val reset=read.copy(photoSizes=read.photoSizes-"0")
        assertEquals(mapOf("front" to small.key),reset.photoSizes)
        assertTrue(CameraSettings.fromJson("""{"hdr":"NORMAL"}""").photoSizes.isEmpty())
        val invalid=CameraSettings.fromJson("""{"photoSizes":{"front":-2,"0":"4000x3000","1":"50 MP"}}""")
        assertEquals(mapOf("0" to standard.key),invalid.photoSizes)
    }

    @Test fun cropEstimatesDoNotStretchTheCapture() {
        assertEquals(standard,standard.cropped(.75f,Quality.ULTRA))
        assertEquals(PhotoSpec(4000,2250),standard.cropped(9f/16,Quality.ULTRA))
        assertEquals(PhotoSpec(3000,3000),standard.cropped(1f,Quality.ULTRA))
        assertEquals(PhotoSpec(4000,1800),standard.cropped(.45f,Quality.ULTRA))
        assertEquals(PhotoSpec(2880,2160),wide.cropped(.75f,Quality.ULTRA))
        assertEquals(PhotoSpec(3000,2250),standard.cropped(.75f,Quality.BALANCED))
        assertEquals(small,small.cropped(.75f,Quality.BALANCED))
    }

    @Test fun aManualChoicePreservesResolutionWithoutChangingAutoOrOtherTools() {
        val prefs=CameraSettings(quality=Quality.BALANCED,ai=true,beautyOn=true,hdr=HdrMode.HIGH)
        assertEquals(prefs,standard.processing(prefs,false))
        assertEquals(prefs.copy(quality=Quality.ULTRA),standard.processing(prefs,true))
        val cap=maximum.processing(prefs,true)
        assertEquals(prefs.copy(quality=Quality.HIGH,keepOriginal=true),cap)
        assertEquals(PhotoSpec(4096,3072),maximum.cropped(.75f,cap.quality))
        assertEquals(Quality.BALANCED,prefs.quality)
        assertFalse(prefs.keepOriginal)
    }

    @Test fun focusAndExposureStayOnTheSameSubjectInMaximumMode() {
        val normal=SensorArea(8,4,4008,3004)
        val maximum=SensorArea(32,16,8032,6016)
        val tap=SensorArea(1008,1504,1208,1704)
        val mapped=normal.project(tap,maximum)
        assertEquals(SensorArea(2032,3016,2432,3416),mapped)
        assertEquals(tap,maximum.project(mapped,normal))
        assertEquals(SensorArea(4007,3003,4008,3004),
            maximum.project(SensorArea(8031,6015,8032,6016),normal))
    }
}
