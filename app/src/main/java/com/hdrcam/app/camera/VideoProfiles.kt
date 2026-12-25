package com.hdrcam.app.camera

import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.MediaCodecList
import android.media.MediaRecorder
import android.util.Range
import com.hdrcam.app.data.VideoSpec

/** Regular capture sessions only. Never advertise a slow-motion-only FPS. */
object VideoProfiles {
    fun options(chars:CameraCharacteristics,map:StreamConfigurationMap):Map<VideoSpec,Range<Int>> {
        val ranges=chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES).orEmpty()
        val textures=map.getOutputSizes(SurfaceTexture::class.java).toSet()
        val caps=MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter {
            it.isEncoder && it.supportedTypes.contains("video/avc")
        }.mapNotNull { runCatching { it.getCapabilitiesForType("video/avc").videoCapabilities }.getOrNull() }
        val profiles=linkedMapOf<VideoSpec,Range<Int>>()
        for(size in map.getOutputSizes(MediaRecorder::class.java).sortedBy { it.height }) {
            if(size !in textures || size.height !in setOf(720,1080,2160) || size.width*9!=size.height*16) continue
            val ns=runCatching { maxOf(map.getOutputMinFrameDuration(MediaRecorder::class.java,size),
                map.getOutputMinFrameDuration(SurfaceTexture::class.java,size)) }.getOrDefault(0L)
            for(fps in listOf(24,25,30,50,60)) {
                val range=ranges.filter { it.upper==fps }.maxByOrNull { it.lower } ?: continue
                if((ns==0L && fps>30) || ns*fps>1_010_000_000L) continue
                val spec=VideoSpec(size.height,fps)
                if(caps.none { it.areSizeAndRateSupported(size.width,size.height,fps.toDouble()) &&
                    it.bitrateRange.contains(spec.bitrate) }) continue
                profiles[spec]=range
            }
        }
        return profiles
    }
}
