package com.hdrcam.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.hdrcam.app.CameraViewModel
import com.hdrcam.app.data.*
import java.util.Locale
import kotlin.math.*

private fun stopLabel(value:Float)=String.format(Locale.US,"f/%.1f",value)
private val NightGold=Color(0xffffd689)

@Composable
fun ModeTool(vm:CameraViewModel,s:CameraSettings,panel:String,open:(String)->Unit) {
    val night=vm.mode==CaptureMode.NIGHT
    if(!night && vm.mode!=CaptureMode.PORTRAIT) return
    if(panel.isNotEmpty() || vm.countdown>0) return
    val color=if(night) NightGold else Accent
    val step=vm.nightProgress
    val flash=night && s.flash==FlashMode.ON && vm.info.torchAvailable
    val label=when {
        night && flash -> "Flash · single photo"
        night && vm.busy -> if(step==null) "Hold still" else "Hold still   ${step.first} / ${step.second}"
        night && vm.sceneMoving -> "Motion · short burst"
        night && s.nightProfile==NightProfile.TRIPOD -> "Tripod · keep steady"
        night -> "Night · ${s.nightProfile.label}"
        !s.portraitBlur || s.aperture>=16f -> "Blur off"
        s.portraitMode==PortraitMode.OBJECT -> stopLabel(s.aperture)+"  ·  Object"
        !s.portraitPreview -> stopLabel(s.aperture)+"  ·  Portrait"
        vm.portraitReady -> stopLabel(s.aperture)+"  ·  Ready"
        vm.sceneMoving -> stopLabel(s.aperture)+"  ·  Hold still"
        else -> stopLabel(s.aperture)+"  ·  Frame subject"
    }
    Row(Modifier.padding(bottom=9.dp).clip(CircleShape).background(Color(0xD0181B20))
        .clickable(enabled=!vm.busy) { open(if(night) "Night" else "Portrait") }
        .padding(horizontal=14.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(7.dp)) {
        if(night && step!=null) {
            CircularProgressIndicator(progress={ step.first.toFloat()/step.second },
                modifier=Modifier.size(18.dp),color=color,strokeWidth=2.dp)
        } else Icon(if(night) Icons.Default.NightsStay else Icons.Default.Camera,
            null,Modifier.size(18.dp),tint=color)
        Text(label,Modifier.widthIn(max=192.dp),fontSize=13.sp,color=Color.White,
            fontWeight=FontWeight.Medium,maxLines=1,overflow=TextOverflow.Ellipsis)
        if(!vm.busy) Icon(Icons.Default.ExpandLess,null,Modifier.size(16.dp),tint=color)
    }
}

@Composable
fun SubjectControls(s:CameraSettings,edit:((CameraSettings)->CameraSettings)->Unit) {
    Choice("Subject",PortraitMode.entries,s.portraitMode,{ it.label }) { mode ->
        edit { it.copy(portraitMode=mode) }
    }
    Text(when(s.portraitMode) {
        PortraitMode.AUTO -> "Tap a subject or let the camera choose near the centre."
        PortraitMode.SINGLE -> "Tap one person to separate them from other people."
        PortraitMode.GROUP -> "Keep the people in the group in focus."
        PortraitMode.OBJECT -> "Tap the object. Fine edges are checked after capture."
    },fontSize=12.sp,color=Color.LightGray)
    Toggle("Ultra Quality",s.portraitUltra) { value -> edit { it.copy(portraitUltra=value) } }
    if(s.portraitUltra) Text("Extra edge processing takes longer after capture.",
        fontSize=12.sp,color=Color.LightGray)
}

@Composable
fun PortraitPanel(vm:CameraViewModel,s:CameraSettings) {
    val stops=PortraitOptics.stops
    val current=stops.indices.minBy { abs(stops[it]-s.aperture) }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Icon(Icons.Default.Camera,null,tint=Accent)
        Text("  Background blur",Modifier.weight(1f),fontWeight=FontWeight.Medium)
        Text(stopLabel(s.aperture),color=Accent,fontSize=16.sp,modifier=Modifier.padding(end=10.dp))
        Switch(s.portraitBlur,{ enabled -> vm.edit { it.copy(portraitBlur=enabled) } })
    }
    Slider(current.toFloat(),{ index ->
        val f=stops[index.roundToInt().coerceIn(stops.indices)]
        vm.adjust { it.copy(aperture=f) }
    },enabled=s.portraitBlur,steps=stops.size-2,valueRange=0f..stops.lastIndex.toFloat(),
        onValueChangeFinished=vm::commit)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        Text("f/1.4   Strong",fontSize=12.sp,color=Accent)
        Text("Clear   f/16",fontSize=12.sp,color=Color.LightGray)
    }
    Spacer(Modifier.height(12.dp))
    SubjectControls(s,vm::edit)
    Choice("Bokeh",BlurStyle.entries,s.blurStyle,{ it.label }) { style ->
        vm.edit { it.copy(blurStyle=style,portraitBlur=true) }
    }
    if(s.portraitMode==PortraitMode.OBJECT) Text("Object blur is applied after capture.",fontSize=12.sp,color=Accent)
    else Toggle("Live preview",s.portraitPreview) { value -> vm.edit { it.copy(portraitPreview=value) } }
    Text("Depth and light effects are refined after capture.",fontSize=12.sp,color=Color.LightGray)
}

@Composable
fun NightPanel(vm:CameraViewModel,s:CameraSettings) {
    Choice("Night capture",NightProfile.entries,s.nightProfile,{ it.label }) { option ->
        vm.edit { it.copy(nightProfile=option) }
    }
    Text(when {
        s.flash==FlashMode.ON && vm.info.torchAvailable -> "Turn flash off for multiple frames."
        s.nightProfile==NightProfile.TRIPOD -> "Rest the phone on a stable surface for a longer capture."
        s.nightProfile==NightProfile.HANDHELD -> "Shorter capture for handheld shots."
        else -> "Adjusts to low light and movement."
    },color=NightGold,fontSize=12.sp)
    Toggle("Protect street lights",s.nightLights) { value -> vm.edit { it.copy(nightLights=value) } }
    SettingSlider("Shadow brightness",s.nightLift.toFloat(),0f..100f) { value ->
        vm.edit { it.copy(nightLift=value.roundToInt()) }
    }
}
