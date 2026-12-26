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

    private val sixteen=PhotoSpec(4608,3456)
    private val prefs=CameraSettings(quality=Quality.BALANCED,ai=true,beautyOn=true,hdr=HdrMode.HIGH)

    @Test fun onlyThreePresetsInOrderEvenWithDozensOfStreams() {
        val sizes=listOf(maximum,wide,small,binned,sixteen,standard,PhotoSpec(4000,3008),
            PhotoSpec(640,480),PhotoSpec(5120,3840),PhotoSpec(8000,6000))
        assertEquals(listOf("12 MP","16 MP","50 MP"),PhotoPreset.entries.map { it.label })
        for(order in listOf(sizes,sizes.reversed())) {
            val catalog=PhotoCatalog(order)
            assertEquals(listOf(standard,sixteen,maximum),PhotoPreset.entries.map { catalog[it]?.source })
            assertEquals(standard,catalog.default.source)
            assertNull(catalog.find("Auto"))
            assertNull(catalog.find(null))
            assertNull(catalog.find("8"))
            assertNull(catalog.find(small.key))
            assertNull(catalog.find("8000x6000"))
        }
    }

    @Test fun preferOrdinaryStreamAndNativeResolution() {
        val catalog=PhotoCatalog(listOf(standard.copy(maxMode=true),standard.copy(slow=true),
            PhotoSpec(0,0),standard,PhotoSpec(4032,3024),sixteen.copy(slow=true),maximum))
        assertEquals(standard,catalog.find("12")!!.source)
        assertTrue(catalog.find("16")!!.source.slow)
        assertEquals(0,catalog.find("16")!!.resizeSide)
        assertTrue(maximum.serial)
        assertFalse(standard.serial)
    }

    @Test fun unsupportedPresetsNeverUpscaleOrPreventOpening() {
        val tiny=PhotoSpec(640,480)
        for(source in listOf(tiny,wide,small,PhotoSpec(3840,2880))) {
            val lens=PhotoCatalog(listOf(source,PhotoSpec(320,240)))
            assertEquals(source,lens.default.source)
            assertNull(lens.default.preset)
            assertTrue(PhotoPreset.entries.all { lens[it]==null })
        }
        val lens=PhotoCatalog(listOf(standard,small))
        assertNull(lens.find("16"))
        assertNull(lens.find("50"))
        assertNull(PhotoCatalog(listOf(PhotoSpec(8000,6000))).find("50"))
        assertEquals(PhotoPreset.MP12,lens.default.preset)
        val mixed=PhotoCatalog(listOf(wide,maximum))
        assertEquals(PhotoPreset.MP12,mixed.default.preset)
        assertEquals(standard,mixed.default.edited(.75f,prefs))
        assertEquals(wide,PhotoCatalog(listOf(wide,small)).default.source)
    }

    @Test fun largerStreamsProduceRealSmallerOutputsBeforeCrop() {
        val rear=PhotoCatalog(listOf(binned,maximum))
        val choice=rear.find("16")!!
        assertEquals(maximum,choice.source)
        assertEquals(4608,choice.resizeSide)
        assertEquals(sixteen,choice.edited(.75f,prefs))
        assertEquals(PhotoSpec(4608,2592),choice.edited(9f/16,prefs))
        assertEquals(PhotoSpec(3456,3456),choice.edited(1f,prefs))
        assertFalse(choice.fullOriginal)
        assertEquals(prefs.copy(quality=Quality.ULTRA),choice.processing(prefs))
        assertTrue(choice.processing(prefs.copy(keepOriginal=true)).keepOriginal)
        val front=PhotoCatalog(listOf(sixteen))
        assertEquals(standard,front.find("12")!!.edited(.75f,prefs))
        assertEquals(sixteen,front.find("16")!!.edited(.75f,prefs))
        // A later change of preset cannot change the previous shot.
        assertEquals(4608,choice.resizeSide)
        assertEquals(0,rear.find("50")!!.resizeSide)
    }

    @Test fun perCameraChoiceSurvivesJsonAndLegacyValuesAreMigrated() {
        val settings=prefs.copy(photoSizes=mapOf("0" to "50", "front" to "16","aux" to "12"))
        val read=CameraSettings.fromJson(settings.toJson())
        assertEquals(settings,read)
        val old=CameraSettings.fromJson("""{"photoSizes":{"0":"8160x6120","1":"4608x3456","2":"4080x3060",
            "3":"2048x1536","4":"8000x6000","5":-2,"6":"50 MP","7":"4000x3000","8":"999999x999999","9":"4096x3072"}}""")
        assertEquals(mapOf("0" to "50","1" to "16","2" to "12","7" to "12","9" to "12"),old.photoSizes)
        assertTrue(CameraSettings.fromJson("""{"hdr":"NORMAL"}""").photoSizes.isEmpty())
        val lens=PhotoCatalog(listOf(binned,sixteen,maximum))
        assertEquals(lens.find("50"),lens.find(maximum.key))
        assertEquals(lens.find("12"),lens.find(binned.key))
        assertNull(lens.find("13"))
    }

    @Test fun rejectedMaximumStreamCannotBeReselectedByAStalePreference() {
        val available=listOf(binned,maximum,small)
        val failed=PhotoCatalog(available).find("50")!!
        val retry=PhotoCatalog(available.filterNot { it==failed.source })
        assertNull(retry.find("50"))
        assertNull(retry.find("16"))
        assertEquals(PhotoPreset.MP12,retry.default.preset)
        assertEquals(binned,retry.default.source)
    }

    @Test fun cropEstimatesDoNotStretchTheCapture() {
        assertEquals(standard,standard.cropped(.75f,Int.MAX_VALUE))
        assertEquals(PhotoSpec(4000,2250),standard.cropped(9f/16,Int.MAX_VALUE))
        assertEquals(PhotoSpec(3000,3000),standard.cropped(1f,Int.MAX_VALUE))
        assertEquals(PhotoSpec(4000,1800),standard.cropped(.45f,Int.MAX_VALUE))
        assertEquals(PhotoSpec(2880,2160),wide.cropped(.75f,Int.MAX_VALUE))
        assertEquals(PhotoSpec(3000,2250),standard.cropped(.75f,Quality.BALANCED.maxSide))
        assertEquals(small,small.cropped(.75f,Quality.BALANCED.maxSide))
    }

    @Test fun preserveFullNativeJpegAndKeepEditsWithinTheMemoryBudget() {
        val lens=PhotoCatalog(listOf(maximum,standard))
        assertEquals(prefs,PhotoChoice(small,null).processing(prefs))
        assertEquals(prefs.copy(quality=Quality.ULTRA),lens.default.processing(prefs))
        val high=lens.find("50")!!
        assertTrue(high.fullOriginal)
        assertEquals(prefs.copy(quality=Quality.HIGH,keepOriginal=true),high.processing(prefs))
        assertEquals(PhotoSpec(4096,3072),high.edited(.75f,prefs))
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
