package com.hdrcam.app.ui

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
fun BeautySheet(settings: CameraSettings, edit: ((CameraSettings) -> CameraSettings) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            SectionTitle("Beauty")
            BeautyControls(settings, edit)
        }
    }
}

@Composable
fun BeautyControls(s: CameraSettings, edit: ((CameraSettings) -> CameraSettings) -> Unit) {
    Toggle("Beauty", s.beautyOn) { on -> edit { it.setRetouch(on) } }
    Choice("Preset", BeautyPreset.entries, BeautyPreset.entries.firstOrNull { it.values == s.beauty }, { it!!.label }) { p ->
        edit { if(p==BeautyPreset.OFF) it.setRetouch(false) else it.setRetouch(true).copy(beauty=p!!.values) }
    }
    SettingSlider("Density %", s.density.toFloat(), 0f..100f) { v -> edit { it.copy(density = v.roundToInt()) } }

    @Composable
    fun item(title: String, value: Int, set: BeautyValues.(Int) -> BeautyValues) =
        SettingSlider(title, value.toFloat(), 0f..100f) { v -> edit { it.setRetouch(true).copy(beauty=it.beauty.set(v.roundToInt())) } }

    val b = s.beauty
    item("Skin Smooth", b.smooth) { copy(smooth = it) }
    item("Keep skin texture", b.textureKeep) { copy(textureKeep = it) }
    item("Reduce shine", b.shine) { copy(shine = it) }
    item("Blemish / Acne Clean", b.blemish) { copy(blemish = it) }
    item("Skin Tone / Brightening", b.tone) { copy(tone = it) }
    item("Face Lighting", b.relight) { copy(relight = it) }
    item("Eye Brighten & Sharpen", b.eyes) { copy(eyes = it) }
    item("Lip Tint", b.lips) { copy(lips = it) }
    item("Under-eye light",b.underEye) { copy(underEye=it) }
    item("Jawline",b.jaw) { copy(jaw=it) }
    item("Cheeks",b.cheeks) { copy(cheeks=it) }
    item("Eye size",b.eyeSize) { copy(eyeSize=it) }
    item("Nose",b.nose) { copy(nose=it) }
    item("Chin",b.chin) { copy(chin=it) }
    item("Head",b.head) { copy(head=it) }
    item("3D contour",b.contour) { copy(contour=it) }
    item("Face detail", b.detail) { copy(detail = it) }
}
