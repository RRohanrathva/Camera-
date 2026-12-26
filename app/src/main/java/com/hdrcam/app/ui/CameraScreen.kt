package com.hdrcam.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.camera2.CaptureRequest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hdrcam.app.CameraViewModel
import com.hdrcam.app.data.*
import java.util.Locale
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun CameraScreen(vm:CameraViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val stage by vm.stage.collectAsStateWithLifecycle()
    var panel by remember { mutableStateOf("") }
    var settings by remember { mutableStateOf(false) }
    var sample by remember { mutableStateOf<Bitmap?>(null) }
    var showPro by remember { mutableStateOf(false) }
    var compare by remember { mutableStateOf(false) }
    val context=LocalContext.current
    val video=vm.mode==CaptureMode.VIDEO
    val mic=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if(it) vm.selectMode(CaptureMode.VIDEO) else vm.message="Allow microphone to record video"
    }
    fun dismiss() {
        if(panel.isNotEmpty()) vm.commit()
        panel=""
        compare=false
        showPro=false
    }
    fun toggle(name:String) {
        val changed=panel!=name
        dismiss()
        if(changed) panel=name
    }
    fun choose(m:CaptureMode) {
        if(vm.recording || vm.busy) return
        dismiss()
        if(m==CaptureMode.VIDEO && ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
            mic.launch(Manifest.permission.RECORD_AUDIO)
        else vm.selectMode(m)
    }
    BackHandler(panel.isNotEmpty() || showPro || vm.locked || vm.recording) {
        when {
            panel.isNotEmpty() || showPro -> dismiss()
            vm.recording -> vm.shutter()
            else -> vm.resetFocus()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.onPause() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.resume() }
    LaunchedEffect(vm.message) { if(vm.message!=null) { delay(3500); vm.message=null } }
    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
        val compactBar=maxWidth<340.dp
        val menuMaxHeight=(maxHeight-216.dp).coerceAtLeast(128.dp)
        val screen=(maxWidth/maxHeight).coerceIn(.3f,1f)
        SideEffect { vm.screenRatio=screen }
        val ratio=if(video) 9f/16f else s.ratio.portrait(screen)
        val height by animateDpAsState(minOf(maxHeight,maxWidth/ratio),tween(220),label="frame height")
        val width by animateDpAsState(minOf(maxWidth,maxHeight*ratio),tween(220),label="frame width")
        val top=((maxHeight-height-146.dp)/2+26.dp).coerceIn(0.dp,(maxHeight-height).coerceAtLeast(0.dp))
        val pad=maxOf(if(vm.mode==CaptureMode.PRO) 182.dp else 149.dp,maxHeight-top-height+10.dp)
        Finder(vm,s,panel,compare,{ sample=it },{ step ->
            choose(modeOrder[(modeOrder.indexOf(vm.mode)+step).coerceIn(modeOrder.indices)])
        },Modifier.align(Alignment.TopCenter)
            .offset(y=top).size(width,height))
        // Above the finder, below the controls. No tap-through AF, including letterboxing.
        if(panel.isNotEmpty() || showPro) {
            Box(Modifier.fillMaxSize().pointerInput(panel,showPro) {
                detectTapGestures(onTap={ dismiss() },onLongPress={ dismiss() })
            })
        }
        if(panel!="Filters" && panel!="Beauty" && !showPro) {
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom=pad).fillMaxWidth()
                .padding(horizontal=12.dp),contentAlignment=Alignment.BottomCenter) {
                ToolButton("Filters",if(video) vm.info.videoFilters && s.videoLook!=Look.ORIGINAL else s.look!=Look.ORIGINAL,
                    Modifier.align(Alignment.BottomStart), {
                        if(!video || vm.info.videoFilters) toggle("Filters")
                        else vm.message="Video filters unavailable for this profile"
                    }) { Icon(Icons.Default.FilterVintage,null) }
                if(!video) {
                    ToolButton("Beauty",s.beautyOn,Modifier.align(Alignment.BottomEnd),
                        { toggle("Beauty") }) { Icon(Icons.Default.AutoFixHigh,null) }
                }
                Column(horizontalAlignment=Alignment.CenterHorizontally) {
                    ModeTool(vm,s,panel,::toggle)
                    ZoomPills(vm)
                }
            }
        }
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().background(Color.Black.copy(.6f)).height(56.dp)
                .padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.SpaceBetween) {
                if(video) {
                    VideoBar(vm,panel,::toggle)
                } else {
                IconButton(onClick={ toggle("Flash") }) {
                    Icon(when(s.flash) {
                        FlashMode.AUTO -> if(vm.mode==CaptureMode.NIGHT) Icons.Default.FlashOff else Icons.Default.FlashAuto
                        FlashMode.ON -> Icons.Default.FlashOn
                        FlashMode.OFF -> Icons.Default.FlashOff
                    },"Flash",tint=if(s.flash==FlashMode.OFF || video || (vm.mode==CaptureMode.NIGHT && s.flash==FlashMode.AUTO)) Color.White else Accent)
                }
                if(vm.mode==CaptureMode.NIGHT) {
                    Column(Modifier.width(if(compactBar) 60.dp else 68.dp).height(50.dp).clickable(enabled=!vm.busy) { toggle("Night") },
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                        Icon(Icons.Default.NightsStay,"Night settings",Modifier.size(20.dp),tint=Color(0xffffd689))
                        Text(s.nightProfile.label,fontSize=if(compactBar) 10.sp else 11.sp,maxLines=1,lineHeight=14.sp,color=Color(0xffffd689))
                    }
                } else {
                    val allowsHdr=vm.mode==CaptureMode.PHOTO || vm.mode==CaptureMode.PORTRAIT
                    Column(Modifier.width(60.dp).height(50.dp).pointerInput(allowsHdr) {
                        detectTapGestures(onTap={ if(allowsHdr) toggle("HDR") },
                            onLongPress={ if(allowsHdr) { dismiss(); settings=true } })
                    },horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                        Text("HDR",fontSize=16.sp,color=if(allowsHdr) Color.White else Color.Gray)
                        Text(if(allowsHdr) s.hdr.label else "—",fontSize=11.sp,lineHeight=13.sp,
                            color=if(s.hdr==HdrMode.OFF || !allowsHdr) Color.Gray else Accent)
                    }
                }
                MegapixelButton(vm,panel=="Megapixels") { toggle("Megapixels") }
                Box(Modifier.size(44.dp).clip(CircleShape)
                    .background(if(s.ai && !video) Accent else Color.Transparent)
                    .clickable { toggle("AI") },contentAlignment=Alignment.Center) {
                    Text("AI",fontWeight=FontWeight.SemiBold,color=if(video) Color.Gray else if(s.ai) Color.Black else Color.White)
                }
                Box(Modifier.size(54.dp,48.dp).clickable(enabled=!video) { toggle("Ratio") },
                    contentAlignment=Alignment.Center) {
                    Text(if(video) "16:9" else s.ratio.label,Modifier.border(1.dp,Color.White,RoundedCornerShape(5.dp))
                        .padding(horizontal=6.dp,vertical=2.dp),fontSize=13.sp)
                }
                }
                if(!vm.recording) IconButton(onClick={ dismiss(); settings=true }) {
                    Icon(Icons.Default.Settings,"Settings")
                }
            }
            AnimatedContent(panel.takeIf { it in listOf("Flash","Ratio","HDR","Megapixels","AI","Resolution","FPS","Steady","Portrait","Night") }.orEmpty(),
                transitionSpec={ (fadeIn(tween(140))+expandVertically(expandFrom=Alignment.Top)) togetherWith
                    (fadeOut(tween(100))+shrinkVertically(shrinkTowards=Alignment.Top)) },
                label="Quick menu") { active ->
                if(active.isEmpty()) Spacer(Modifier.height(0.dp)) else
                Column(Modifier.fillMaxWidth().heightIn(max=menuMaxHeight)
                    .background(Color(0xF01C2023)).verticalScroll(rememberScrollState()).padding(16.dp)) {
                    when(active) {
                        "Steady" -> {
                            StabilizationControls(s,vm.info,vm::edit)
                        }
                        "Portrait" -> PortraitPanel(vm,s)
                        "Night" -> NightPanel(vm,s)
                        "Megapixels" -> MegapixelPanel(vm,s,ratio) { spec ->
                            dismiss()
                            vm.configurePhoto(spec)
                        }
                        "Resolution" -> {
                            val spec=vm.info.videoSpec
                            Choice("Video resolution",vm.info.videoOptions.map { it.height }.distinct(),
                                spec.height,{VideoSpec(it).label}) { height ->
                                dismiss(); vm.configureVideo(spec.copy(height=height))
                            }
                        }
                        "FPS" -> {
                            val spec=vm.info.videoSpec
                            Choice("Frame rate · ${spec.label}",vm.info.videoOptions.filter { it.height==spec.height },
                                spec,{"${it.fps} fps"}) { rate ->
                                dismiss(); vm.configureVideo(rate)
                            }
                        }
                        "AI" -> {
                            Toggle("AI enhancement",s.ai) { on -> vm.edit { it.copy(ai=on) } }
                            Choice("Profile",AiProfile.entries,s.aiProfile,{ it.label }) { option ->
                                vm.edit { it.copy(ai=true,aiProfile=option) }
                            }
                            SettingSlider("Strength",s.aiStrength.toFloat(),0f..100f) { v ->
                                vm.edit { it.copy(ai=true,aiStrength=v.roundToInt()) }
                            }
                        }
                        "Flash" -> Choice("Flash",if(vm.mode==CaptureMode.NIGHT) listOf(FlashMode.OFF,FlashMode.ON) else FlashMode.entries,
                            if(vm.mode==CaptureMode.NIGHT && s.flash==FlashMode.AUTO) FlashMode.OFF else s.flash,{it.label}) { value ->
                            vm.edit { it.copy(flash=value) }; panel=""
                        }
                        "Ratio" -> Choice("Photo ratio",FrameRatio.entries,s.ratio,{it.label}) { value ->
                            vm.edit { it.copy(ratio=value) }; panel=""
                        }
                        "HDR" -> {
                            Choice("HDR",HdrMode.entries,s.hdr,{it.label}) { value ->
                                vm.edit { it.copy(hdr=value) }
                            }
                            Choice("Style",HdrStyle.entries,s.style,{it.label}) { value ->
                                vm.edit { it.copy(style=value) }
                            }
                            Text(when {
                                s.hdr==HdrMode.EXTREME && s.underExposure!=UnderExposure.AUTO -> "Manual EV · choose Auto in Settings for multiple exposures"
                                s.hdr!=HdrMode.OFF && s.flash==FlashMode.ON -> "Turn off flash for multi-frame HDR"
                                s.hdr==HdrMode.AUTO -> "Auto picks Off, Normal, High or Extreme from the scene"
                                s.style==HdrStyle.NATURAL -> "Recover bright highlights only"
                                else -> "Balance highlights and shadows"
                            },fontSize=12.sp,color=Accent)
                        }
                    }
                }
            }
            vm.message?.let {
                Text(it,Modifier.align(Alignment.CenterHorizontally).padding(8.dp)
                    .clip(RoundedCornerShape(14.dp)).background(Pill).padding(12.dp))
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
            if (vm.mode==CaptureMode.PRO && panel.isEmpty()) {
                Text(if (showPro) "Hide controls" else "ISO  ·  Focus  ·  WB",
                    Modifier.clip(CircleShape).background(Pill).clickable { showPro=!showPro }
                        .padding(horizontal=14.dp,vertical=7.dp),color=Accent,fontSize=12.sp)
            }
            AnimatedContent(if(panel=="Beauty" || panel=="Filters") panel else "",
                transitionSpec={ fadeIn(tween(160)) togetherWith fadeOut(tween(110)) },label="Looks") { tool ->
                if(tool.isNotEmpty()) {
                    LooksPanel(vm,s,tool,sample,{ compare=it },::dismiss)
                } else Column {
                if(vm.mode==CaptureMode.PRO && showPro) {
                    Box(Modifier.heightIn(max=208.dp).fillMaxWidth().verticalScroll(rememberScrollState())) {
                        ProPanel(vm)
                    }
                }
                    ModeRail(vm.mode,!vm.busy && !vm.recording,::choose)
                }
            }
            Row(Modifier.fillMaxWidth().height(96.dp).background(Color.Black.copy(.82f))
                .padding(horizontal=18.dp),horizontalArrangement=Arrangement.SpaceBetween,
                verticalAlignment=Alignment.CenterVertically) {
                ProcessingRing(vm.thumbnail,stage,vm.count) {
                    dismiss()
                    vm.lastUri?.let { uri ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        }.onFailure { vm.message=if(vm.count>0) "Still processing" else "Gallery unavailable" }
                    }
                }
                Shutter(vm) { dismiss() }
                Box(Modifier.width(80.dp),contentAlignment=Alignment.Center) {
                    IconButton(onClick={ dismiss(); vm.flip() },enabled=!vm.recording) {
                        Icon(Icons.Default.Cameraswitch,"Switch camera",Modifier.size(32.dp))
                    }
                }
            }
        }
    }
    if(settings) SettingsSheet(s,vm::edit,vm.info) { settings=false }
}

@Composable
private fun ToolButton(title:String,active:Boolean,modifier:Modifier,action:()->Unit,icon:@Composable ()->Unit) {
    CompositionLocalProvider(LocalContentColor provides if(active) Accent else Color.White) {
        Column(modifier.width(64.dp).clip(RoundedCornerShape(20.dp)).background(Pill)
            .clickable(onClick=action).padding(vertical=7.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            icon()
            Text(title,fontSize=11.sp,lineHeight=15.sp)
        }
    }
}
@Composable
private fun ProPanel(vm: CameraViewModel) {
    val p = vm.pro
    val info = vm.info
    Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Pill).padding(12.dp)) {
        SettingSlider("ISO", p.iso.toFloat(), 0f..info.isoRange.upper.toFloat(),
            { if (it < info.isoRange.lower) "Auto" else it.roundToInt().toString() }) {
            vm.setProControls(p.copy(iso = if (it < info.isoRange.lower) 0 else it.roundToInt()))
        }
        val speeds = listOf<Long>(0L, 250_000, 500_000, 1_000_000, 2_000_000, 4_000_000, 8_000_000,
            16_666_667, 33_333_333, 66_666_667, 100_000_000)
        SettingSlider("Shutter", speeds.indexOf(p.shutterNs).coerceAtLeast(0).toFloat(), 0f..(speeds.size - 1f), {
            val ns = speeds[it.roundToInt()]
            if (ns == 0L) "Auto" else String.format(Locale.US, "1/%d s", (1e9 / ns).roundToInt())
        }) { vm.setProControls(p.copy(shutterNs = speeds[it.roundToInt()])) }
        if (info.minFocus > 0) SettingSlider("Focus", p.focus, -1f..info.minFocus,
            { if (it < 0) "Auto" else String.format(Locale.US, "%.1f", it) }) { vm.setProControls(p.copy(focus = it)) }
        Choice("White balance", listOf(
            CaptureRequest.CONTROL_AWB_MODE_AUTO to "Auto",
            CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT to "Sun",
            CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT to "Cloud",
            CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT to "Bulb"
        ).map { it.first }, p.wb, {
            when (it) {
                CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT -> "Sun"
                CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT -> "Cloud"
                CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT -> "Bulb"
                else -> "Auto"
            }
        }) { vm.setProControls(p.copy(wb = it)) }
    }
}

@Composable
private fun Shutter(vm: CameraViewModel, closeTools:()->Unit) {
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed || vm.busy) 0.85f else 1f, spring(dampingRatio = 0.4f), label = "shutter")
    val corner by animateDpAsState(if (vm.recording) 10.dp else 36.dp, spring(), label = "corner")
    val inner by animateDpAsState(if (vm.recording) 34.dp else 60.dp, spring(), label = "inner")
    Box(Modifier.size(76.dp).scale(scale).border(4.dp, Color.White, CircleShape)
        .clickable(source, indication = null) {
            if(vm.settings.value.haptic) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            closeTools()
            vm.shutter()
        }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(inner).clip(RoundedCornerShape(corner))
            .background(if (vm.mode == CaptureMode.VIDEO) Color.Red else Color.White))
    }
}
