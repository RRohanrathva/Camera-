package com.hdrcam.app.ui

import java.util.Locale
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hdrcam.app.data.*
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(s: CameraSettings, edit: ((CameraSettings) -> CameraSettings) -> Unit, info: com.hdrcam.app.camera.CameraInfo, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            SectionTitle("Capture")
            Choice("Timer",TimerMode.entries,s.timer,{if(it.seconds==0) "Off" else "${it.seconds}s"}) { v -> edit { it.copy(timer=v) } }
            Choice("Photo shape",FrameRatio.entries,s.ratio,{it.label}) { v -> edit { it.copy(ratio=v) } }
            Toggle("Keep unedited original",s.keepOriginal) { v -> edit { it.copy(keepOriginal=v) } }
            if(info.rawSupported || s.raw || s.rawHdr) {
                Toggle("RAW-assisted HDR · 1×",s.rawHdr) { v -> edit { it.copy(rawHdr=v) } }
                Toggle("Save a RAW copy (DNG)",s.raw) { v -> edit { it.copy(raw=v) } }
                androidx.compose.material3.Text(when {
                    info.photoSpec?.maxMode==true -> "RAW paused at this resolution"
                    info.rawActive && s.raw && s.rawHdr -> "DNG original and RAW highlight detail at 1×"
                    info.rawActive && s.raw -> "One full sensor DNG per capture"
                    info.rawActive && s.rawHdr -> "Extra RAW detail for bright areas at 1×. Slower capture."
                    s.rawHdr -> "Using JPEG on this lens"
                    s.raw -> "RAW unavailable on this lens"
                    else -> "Takes extra storage and capture time"
                })
            }
            SectionTitle("Focus")
            Toggle("Face priority",s.faceAf) { v -> edit { it.copy(faceAf=v) } }
            Toggle("Eye tracking",s.eyeAf) { v -> edit { it.copy(eyeAf=v,faceAf=it.faceAf || v) } }
            Toggle("Double tap to track",s.tracking) { v -> edit { it.copy(tracking=v) } }
            Toggle("Haptics",s.haptic) { v -> edit { it.copy(haptic=v) } }
            if(!info.focusable || !info.afRegions) androidx.compose.material3.Text("This lens cannot target an individual eye. Detection remains available.")
            SectionTitle("HDR & Capture Engine")
            Choice("HDR processing",HdrStyle.entries,s.style,{it.label}) { v -> edit { it.copy(style=v) } }
            Toggle("Protect foreground with depth",s.useDepth) { v -> edit { it.copy(useDepth=v) } }
            Toggle("Save short HDR test frame",s.saveShort) { v -> edit { it.copy(saveShort=v) } }
            if(s.saveShort) androidx.compose.material3.Text("Saves an extra dark JPEG in Gallery for comparison.")
            Toggle("Scene detection",s.sceneDetection) { v -> edit { it.copy(sceneDetection=v) } }
            SettingSlider("Highlight recovery",s.recovery.toFloat(),0f..100f) { v -> edit { it.copy(recovery=v.roundToInt()) } }
            SectionTitle("AI enhancement")
            Toggle("AI lighting",s.ai) { v -> edit { it.copy(ai=v) } }
            SettingSlider("AI strength",s.aiStrength.toFloat(),0f..100f) { v -> edit { it.copy(aiStrength=v.roundToInt()) } }
            Choice("Profile",AiProfile.entries,s.aiProfile,{it.label}) { v -> edit { it.copy(aiProfile=v) } }
            Toggle("Multi-frame denoise",s.stack) { v -> edit { it.copy(stack=v) } }
            Toggle("Protect people and subjects",s.aiProtect) { v -> edit { it.copy(aiProtect=v) } }
            Toggle("Smart lighting",s.smartLight) { v -> edit { it.copy(smartLight=v) } }
            Toggle("Shadow and colour noise reduction",s.noise) { v -> edit { it.copy(noise=v) } }
            Toggle("Detail recovery",s.texture) { v -> edit { it.copy(texture=v) } }
            Toggle("Natural colour",s.color) { v -> edit { it.copy(color=v) } }
            Toggle("Local haze reduction",s.dehaze) { v -> edit { it.copy(dehaze=v) } }
            Toggle("Motion protection",s.motionGuard) { v -> edit { it.copy(motionGuard=v) } }
            SectionTitle("Exposure and stabilisation")
            Choice("Underexposure (EV)", UnderExposure.entries, s.underExposure, { it.label }) { v -> edit { it.copy(underExposure = v) } }
            SettingSlider("Highlight cutoff", s.cutoff.toFloat(), 228f..254f) { v -> edit { it.copy(cutoff = v.roundToInt()) } }
            Toggle("Subject Lock", s.subjectLock) { v -> edit { it.copy(subjectLock = v) } }
            Toggle("OIS Priority", s.oisPriority) { v -> edit { it.copy(oisPriority = v) } }

            SectionTitle("Portrait & Beauty")
            Toggle("Portrait background blur",s.portraitBlur) { v -> edit { it.copy(portraitBlur=v) } }
            Toggle("Gradual blur with depth",s.portraitDepth) { v -> edit { it.copy(portraitDepth=v) } }
            Toggle("Live portrait preview",s.portraitPreview) { v -> edit { it.copy(portraitPreview=v) } }
            Choice("Blur style", BlurStyle.entries, s.blurStyle, { it.label }) { v -> edit { it.copy(blurStyle = v) } }
            SettingSlider("Aperture", s.aperture, 1.4f..16f, { String.format(Locale.US, "f/%.1f", it) }) { v ->
                edit { it.copy(aperture = v) }
            }
            SettingSlider("Edge feathering", s.feather.toFloat(), 0f..100f) { v -> edit { it.copy(feather = v.roundToInt()) } }
            BeautyControls(s, edit)

            SectionTitle("Performance & UI")
            when {
                info.photoSpec?.large==true -> androidx.compose.material3.Text("Full original JPEG · edited copies up to 4096 px")
                info.manualSize -> androidx.compose.material3.Text("Processing at ${info.photoSpec?.mp} MP before cropping")
                else -> Choice("Processing quality · Auto MP", Quality.entries, s.quality, { it.label }) { v -> edit { it.copy(quality = v) } }
            }
            Choice("Grid", GridMode.entries, s.grid, { it.label }) { v -> edit { it.copy(grid = v) } }
            Choice("Save format", SaveFormat.entries, s.format, { it.label }) { v -> edit { it.copy(format = v) } }
            Toggle("Histogram", s.histogram) { v -> edit { it.copy(histogram = v) } }
            Toggle("Pure AMOLED Black", s.amoled) { v -> edit { it.copy(amoled = v) } }
        }
    }
}
