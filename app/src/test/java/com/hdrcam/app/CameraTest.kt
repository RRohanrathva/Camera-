package com.hdrcam.app

import com.hdrcam.app.data.*
import org.junit.Assert.*
import org.junit.Test

class CameraTest {
    private val natural=CameraSettings()
    @Test fun independentSwitchesAndShotSnapshots() {
        for (mode in HdrMode.entries) for (ai in listOf(false,true)) for (beauty in listOf(false,true)) {
            val s=natural.copy(hdr=mode,ai=ai,beautyOn=beauty,aiStrength=91,faceAf=false,
                beauty=BeautyValues(2,3,4,5,6,7,8,9,10,11,12,13,14),filterAmount=37,look=Look.CINEMA,
                style=HdrStyle.SMART,ratio=FrameRatio.WIDE,underExposure=UnderExposure.EV4,
                raw=true,rawHdr=true,grid=GridMode.GOLDEN,keepOriginal=true)
            assertEquals(s,CameraSettings.fromJson(s.toJson()))
        }
    }
    @Test fun safeMigrationFromVersionOne() {
        val saved=CameraSettings.fromJson("""{"hdr":"PRO","cutoff":150,"smooth":32,"under":"EV2","density":128}""")
        assertEquals(242,saved.cutoff)
        assertEquals(32,saved.beauty.smooth)
        assertEquals(100,saved.density)
        assertEquals(UnderExposure.EV2,saved.underExposure)
        assertEquals(HdrMode.HIGH,saved.hdr)
        assertEquals(Look.ORIGINAL,saved.look)
        assertEquals(natural,CameraSettings.fromJson("bad"))
    }
    @Test fun naturalNeverLiftsDarkAreas() {
        assertEquals(listOf(0f),ShotPlan.exposures(natural,0f,.8f,false))
        assertEquals(listOf(0f,-4f,-4f),ShotPlan.exposures(natural,.25f,.45f,false))
        assertEquals(listOf(0f,-3f,-3f),ShotPlan.exposures(natural.copy(underExposure=UnderExposure.EV3),0f,.7f,false))
        assertEquals(listOf(0f),ShotPlan.exposures(natural.copy(hdr=HdrMode.OFF),.5f,.55f,false))
    }
    @Test fun smartShortensTheBurstForMotion() {
        val s=natural.copy(style=HdrStyle.SMART)
        assertEquals(listOf(0f,-4f,1.5f),ShotPlan.exposures(s,.21f,.56f,false))
        assertEquals(listOf(0f,-4f),ShotPlan.exposures(s,.21f,.56f,true))
    }
    @Test fun preserveSubjectAndMotionAcrossFullRange() {
        for (i in 0..255) {
            assertEquals(0f,ShotPlan.highlightWeight(i,255,242,true,0f),0f)
            assertEquals(0f,ShotPlan.highlightWeight(i,255,242,false,1f),0f)
            if (i<=242) assertEquals(0f,ShotPlan.highlightWeight(i,255,242,false,0f),0f)
        }
        assertEquals(1f,ShotPlan.highlightWeight(255,255,242,false,0f),0f)
    }
    @Test fun previewAndCaptureUseOneCenteredCrop() {
        for (r in FrameRatio.entries) {
            val out=r.portrait(.45f)
            val crop=Crop.center(.75f,out)
            assertEquals(out,.75f*crop.width/crop.height,1e-5f)
            assertEquals(.5f,crop.x(.5f),1e-5f)
            assertEquals(.5f,crop.y(.5f),1e-5f)
            assertTrue(crop.left>=0 && crop.top>=0 && crop.x(1f)<=1 && crop.y(1f)<=1)
        }
    }
    @Test fun allFiltersNeutralAtZeroAndUniqueAtFullStrength() {
        val identity=Look.ORIGINAL.matrix(100)
        for(look in Look.entries) {
            assertArrayEquals(identity,look.matrix(0),0f)
            val full=look.matrix(100)
            val half=look.matrix(50)
            for (i in full.indices) assertEquals((full[i]+identity[i])/2f,half[i],1e-5f)
        }
        assertEquals(Look.entries.size,Look.entries.map { it.matrix(100).toList() }.distinct().size)
    }
    @Test fun settingsForVideoAndPhotosAreIndependent() {
        val s=natural.copy(saveShort=true,look=Look.ICE,videoLook=Look.CINEMA,videoAmount=89,videoHeight=2160,
            videoFps=60,sceneDetection=false,aiProfile=AiProfile.ULTRA,stack=false,aiProtect=false,
            smartLight=false,texture=false,noise=false,color=false,dehaze=false,motionGuard=false,recovery=74)
        assertEquals(s,CameraSettings.fromJson(s.toJson()))
        assertEquals(Look.ICE,s.copy(videoLook=Look.NOIR).look)
    }
    @Test fun supportedVideoChoicePreservesResolution() {
        val choices=listOf(VideoSpec(),VideoSpec(1080,60),VideoSpec(2160,30))
        assertEquals(VideoSpec(2160,30),VideoSpec.choose(choices,VideoSpec(2160,60)))
        assertEquals(VideoSpec(1080,60),VideoSpec.choose(choices,VideoSpec(720,60)))
        assertEquals(3840,VideoSpec(2160,30).width)
        assertTrue(VideoSpec(1080,60).bitrate>VideoSpec().bitrate)
    }
    @Test fun aiNeverBracketsWithHdrOff() {
        for(profile in AiProfile.entries) {
            val ai=natural.copy(hdr=HdrMode.OFF,ai=true,aiProfile=profile)
            assertEquals(List(profile.maxFrames){0f},ShotPlan.exposures(ai,.4f,.5f,false))
            assertEquals(listOf(0f),ShotPlan.exposures(ai,.4f,.5f,true))
            assertEquals(listOf(0f),ShotPlan.exposures(ai.copy(stack=false),.4f,.5f,false))
            assertEquals(listOf(0f),ShotPlan.exposures(ai.copy(aiStrength=0),.4f,.5f,false))
        }
    }
    @Test fun hdrBurstSizesAndPeopleProtection() {
        for((level,n) in listOf(HdrMode.OFF to 1,HdrMode.AUTO to 9,HdrMode.NORMAL to 3,HdrMode.HIGH to 5,HdrMode.EXTREME to 9)) {
            val s=natural.copy(hdr=level)
            val plan=ShotPlan.exposures(s,.1f,.1f,false)
            assertEquals(n,plan.size)
            val expected=when(level) {
                HdrMode.OFF -> emptySet()
                HdrMode.NORMAL -> setOf(-3f)
                HdrMode.HIGH -> setOf(-3f,-1.5f)
                HdrMode.AUTO, HdrMode.EXTREME -> setOf(-4f,-2f,-5.5f)
            }
            assertEquals(expected,plan.drop(1).toSet())
            assertTrue(ShotPlan.exposures(s,.1f,.5f,false,Scene.GROUP).size<=4)
            assertTrue(ShotPlan.exposures(s,.1f,.5f,true).size<=2)
        }
    }
    @Test fun everyCaptureStartsWithASafetyFrame() {
        for(scene in Scene.entries) for(hdr in HdrMode.entries) for(style in HdrStyle.entries)
            for(ai in AiProfile.entries) for(bright in listOf(0f,.02f,.9f)) for(motion in listOf(true,false)) {
                val s=natural.copy(hdr=hdr,style=style,ai=true,aiProfile=ai)
                val plan=ShotPlan.exposures(s,bright,.7f,motion,scene)
                assertEquals(0f,plan.first(),0f)
                assertTrue(plan.size in 1..12)
                if(style==HdrStyle.NATURAL) assertTrue(plan.none { it>0 })
                if(hdr==HdrMode.OFF) assertTrue(plan.all { it==0f })
            }
    }
    @Test fun scenePriorityRespectsMovement() {
        assertEquals(Scene.MOVEMENT,Scene.detect(1,true,.2f,.2f,.2f,.3f))
        assertEquals(Scene.GROUP,Scene.detect(3,false,.2f,.2f,.2f,.3f))
        assertEquals(Scene.LANDSCAPE,Scene.detect(0,false,.01f,.1f,.1f,.4f))
        assertEquals(Scene.NATURE,Scene.detect(0,false,.01f,.1f,.6f,.4f))
        assertEquals(Scene.BACKLIGHT,Scene.detect(0,false,.10f,.42f,.1f,.4f))
        assertEquals(Scene.LOW_LIGHT,Scene.detect(0,false,0f,.8f,0f,0f))
    }
    @Test fun encoderUsesSameTransformAsPreview() {
        for(look in Look.entries) for(t in listOf(0,48,100)) {
            val rows=com.hdrcam.app.camera.VideoPipe.rgbRows(look,t)
            val preview=look.matrix(t)
            for(r in 0..2) {
                for(c in 0..2) assertEquals(preview[5*r+c],rows[4*r+c],1e-6f)
                assertEquals(preview[5*r+4],rows[4*r+3]*255f,1e-4f)
            }
        }
    }
    @Test fun failedPublicationNeverDeletesTheSafetyImage() {
        var removed=false
        for(rows in listOf(0,2,-1)) {
            val failure=runCatching {
                Delivery.finish(false,7L,{7L},{ Delivery.requirePublished(rows) },{ removed=true })
            }
            assertTrue(failure.isFailure)
            assertFalse(removed)
        }
        assertTrue(runCatching {
            Delivery.finish(false,7L,{7L},{ throw java.io.IOException("storage unavailable") },{ removed=true })
        }.isFailure)
        assertFalse(removed)
    }
    @Test fun editOrKeepSettingPreventsReplacement() {
        for(version in listOf(8L,null,7L)) for(keep in listOf(true,false)) {
            val order=mutableListOf<String>()
            val result=Delivery.finish(keep,7L,{version},{
                Delivery.requirePublished(1)
                order.add("published")
                "ready"
            },{ order.add("retired") })
            assertEquals("ready",result)
            assertEquals("published",order.first())
            assertEquals(!keep && version==7L,order.contains("retired"))
        }
    }

    @Test fun journalAtomicallyCommitsEachFrame() {
        val dir=java.nio.file.Files.createTempDirectory("camera").toFile()
        try {
            val bytes=ByteArray(8192) { (it%256).toByte() }
            val file=com.hdrcam.app.camera.ShotStore.write(dir,0,bytes)
            assertArrayEquals(bytes,file.readBytes())
            assertFalse(java.io.File(dir,"0.part").exists())
            java.io.File(dir,"1.part").mkdir()
            assertTrue(runCatching { com.hdrcam.app.camera.ShotStore.write(dir,1,bytes) }.isFailure)
            assertArrayEquals(bytes,file.readBytes())
            assertFalse(java.io.File(dir,"1.jpg").exists())
        } finally { dir.deleteRecursively() }
    }
    @Test fun extremeSamplesMoreThanOneShortExposureEvenForBacklitPeople() {
        val s=natural.copy(hdr=HdrMode.EXTREME)
        assertEquals(listOf(0f,-4f,-2f,-5.5f),ShotPlan.exposures(s,.10f,.40f,false,Scene.PORTRAIT))
        assertEquals(listOf(0f,-4f),ShotPlan.exposures(s,.10f,.40f,true,Scene.MOVEMENT))
        assertTrue(ShotPlan.exposures(s,.0f,.1f,false).any { it<0 })
        assertTrue(ShotPlan.exposures(s.copy(underExposure=UnderExposure.EV3),.1f,.1f,false)
            .drop(1).all { it==-3f })
    }
    @Test fun rolledOffWindowPassesExtremeAndProtectionRemainsAbsolute() {
        val extreme=natural.copy(hdr=HdrMode.EXTREME)
        assertEquals(0f,ShotPlan.highlightWeight(247,248,natural,false,0f),0f)
        assertTrue(ShotPlan.highlightWeight(247,248,extreme,false,0f)>.95f)
        for(l in 0..255) {
            assertEquals(0f,ShotPlan.highlightWeight(l,255,extreme,true,0f),0f)
            assertEquals(0f,ShotPlan.highlightWeight(l,255,extreme,false,1f),0f)
            if(l<=234) assertEquals(0f,ShotPlan.highlightWeight(l,255,extreme,false,0f),0f)
        }
    }
}
